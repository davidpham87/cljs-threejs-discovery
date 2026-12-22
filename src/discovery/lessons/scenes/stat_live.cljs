(ns discovery.lessons.scenes.stat-live
  "Zero-allocation typed-array online statistical engine for Lesson 12.
   Maintains per-slot Fenwick trees (O(log N) exact ranks/quantiles/whiskers),
   Pebay Float64 central moments (O(1) mean/SD/skew), local-support additive
   Gaussian KDE buffers, and dirty bitmasks for delta-only GPU updates."
  (:require [applied-science.js-interop :as j]
            [discovery.distributions :as dist]
            [discovery.distributions-facet :as facet]
            [discovery.distributions-live :as live]
            [discovery.lessons.scenes.stat-morph :as morph]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- highest-pow2 [n]
  (loop [p 1]
    (if (> (* 2 p) n) p (recur (* 2 p)))))

(defn- tbit-add!
  [^js bit n rank delta]
  (loop [i (inc rank)]
    (when (<= i n)
      (aset bit i (+ (aget bit i) delta))
      (recur (+ i (bit-and i (- i)))))))

(defn- tbit-sum
  [^js bit rank]
  (loop [i (inc rank) acc 0]
    (if (<= i 0)
      acc
      (recur (- i (bit-and i (- i))) (+ acc (aget bit i))))))

(defn- tbit-select
  [^js bit n k]
  (if (<= n 0)
    0
    (loop [step (highest-pow2 n) pos 0 rem-k k]
      (if (zero? step)
        (min (dec n) pos)
        (let [cand (+ pos step)]
          (if (and (<= cand n) (<= (aget bit cand) rem-k))
            (recur (bit-shift-right step 1) cand (- rem-k (aget bit cand)))
            (recur (bit-shift-right step 1) pos rem-k)))))))

(defn- tbit-quantile
  [^js bit ^js sv n-full n p]
  (cond
    (<= n 0) 0.0
    (= n 1) (aget sv (tbit-select bit n-full 0))
    :else
    (let [idx (* (m/clamp p 0.0 1.0) (dec n))
          lo (int (js/Math.floor idx))
          hi (min (dec n) (inc lo))
          vlo (aget sv (tbit-select bit n-full lo))
          vhi (if (= lo hi) vlo (aget sv (tbit-select bit n-full hi)))]
      (m/lerp vlo vhi (- idx lo)))))

(defn- t-lower-bound
  [^js sv n x]
  (loop [lo 0 hi n]
    (if (>= lo hi)
      lo
      (let [mid (bit-shift-right (+ lo hi) 1)]
        (if (< (aget sv mid) x)
          (recur (inc mid) hi)
          (recur lo mid))))))

(defn- t-upper-bound
  [^js sv n x]
  (loop [lo 0 hi n]
    (if (>= lo hi)
      lo
      (let [mid (bit-shift-right (+ lo hi) 1)]
        (if (<= (aget sv mid) x)
          (recur (inc mid) hi)
          (recur lo mid))))))

(defn- fill-slot-kde!
  [grp ^js sv ^js kxs ^js kwx sv-vec n]
  (dotimes [i n] (aset sv i (nth sv-vec i)))
  (dotimes [k morph/kde-n]
    (let [p (nth (:group/kde-points grp) k)]
      (aset kxs k (:kde/x p))
      (aset kwx k (:kde/wx p)))))

(defn- init-slot
  [grp domain max-d]
  (let [xs (:group/samples grp) n (count xs)
        sv-vec (:rank/sorted (live/compile-rank-index xs))
        sv (js/Float32Array. n)
        bw (max 1e-6 (double (:group/bandwidth grp)))
        mh (get-in grp [:panel/bounds :panel/max-h] dist/max-h)
        kxs (js/Float32Array. morph/kde-n) kwx (js/Float32Array. morph/kde-n)
        inv (/ 1.0 (* (double (max 1 n)) bw (js/Math.sqrt m/two-pi)))
        wy (doto (js/Float32Array. morph/kde-n) (.fill dist/floor-y))]
    (fill-slot-kde! grp sv kxs kwx sv-vec n)
    {:n-full n :domain domain :panel (:panel/bounds grp)
     :z (:group/z grp) :sorted sv :bit (js/Int32Array. (inc n))
     :mom (js/Float64Array. 4) :bw bw :kde-scale (* (/ mh (max 1e-6 max-d)) inv)
     :kde-xs kxs :kde-wx kwx :kde-wy wy}))

(defn- copy-kde-wx!
  [^js dst ^js sz slots n-slots]
  (dotimes [s n-slots]
    (let [sl (nth slots s) src (:kde-wx sl) off (* s morph/kde-n)]
      (aset sz s (:z sl))
      (dotimes [k morph/kde-n] (aset dst (+ off k) (aget src k))))))

(defn- alloc-live-bufs []
  {:kde-wx (js/Float32Array. (* morph/max-slots morph/kde-n))
   :kde-wy (doto (js/Float32Array. (* morph/max-slots morph/kde-n))
             (.fill dist/floor-y))
   :slot-z (js/Float32Array. morph/max-slots)
   :box (js/Float32Array. (* morph/max-slots 6))
   :counts (js/Int32Array. morph/max-hist)
   :bin-dirty (js/Uint8Array. morph/max-hist)
   :slot-dirty (js/Uint8Array. morph/max-slots)
   :cursor-ref (js/Int32Array. 2) :prev-p-ref (js/Float64Array. 1)
   :out-scratch (js/Float32Array. morph/max-outliers)
   :out-slots (js/Int32Array. morph/max-outliers)})

(defn build-live-state
  "Allocates per-slot BITs, Float64 moments, KDE buffers, and dirty flags."
  [spec]
  (let [groups (:dist/groups spec)
        n-slots (min morph/max-slots (count groups))
        n-bins (if-let [g (first groups)]
                 (min morph/max-bins (count (:group/bins g))) 0)
        dom (:dist/domain spec) max-d (:dist/max-density spec)
        slots (mapv #(init-slot (nth groups %) dom max-d) (range n-slots))
        bufs (alloc-live-bufs)]
    (copy-kde-wx! (:kde-wx bufs) (:slot-z bufs) slots n-slots)
    (merge bufs {:n-slots n-slots :n-bins n-bins :slots slots})))

(defn- reset-slot!
  [sl]
  (.fill ^js (:bit sl) 0)
  (.fill ^js (:mom sl) 0.0)
  (.fill ^js (:kde-wy sl) dist/floor-y))

(defn reset-live-state!
  "Zero-alloc reset of all online BITs, moments, KDE arrays, and cursors."
  [lst]
  (let [slots (:slots lst)
        ns (:n-slots lst)
        nb (:n-bins lst)]
    (.fill (:counts lst) 0 0 (* ns nb))
    (.fill (:bin-dirty lst) 0 0 (* ns nb))
    (.fill (:slot-dirty lst) 1 0 ns)
    (.fill (:kde-wy lst) dist/floor-y 0 (* ns morph/kde-n))
    (.fill (:cursor-ref lst) 0)
    (aset (:prev-p-ref lst) 0 0.0)
    (dotimes [s ns] (reset-slot! (nth slots s)))))

(defn- push-mom!
  [^js mom x]
  (let [n (aget mom 0) mean (aget mom 1) m2 (aget mom 2) m3 (aget mom 3)
        n1 (+ n 1.0)
        d (- x mean)
        dn (/ d n1)
        t1 (* d dn n)
        nm3 (+ m3 (* t1 dn (- n1 2.0)) (* -3.0 dn m2))]
    (aset mom 0 n1)
    (aset mom 1 (+ mean dn))
    (aset mom 2 (+ m2 t1))
    (aset mom 3 nm3)))

(defn- add-kde-local!
  [sl ^js global-wy s-off x]
  (let [bw (:bw sl) inv-bw (/ 1.0 bw) cutoff (* 4.5 bw)
        scale (:kde-scale sl) ^js kxs (:kde-xs sl) ^js swy (:kde-wy sl)]
    (dotimes [k morph/kde-n]
      (let [dx (- (aget kxs k) x)]
        (when (<= (js/Math.abs dx) cutoff)
          (let [z (* dx inv-bw)
                nv (+ (aget swy k) (* scale (js/Math.exp (* -0.5 z z))))]
            (aset swy k nv)
            (aset global-wy (+ s-off k) nv)))))))

(defn commit-obs!
  "Commits one landed observation into slot BIT, moments, bins, and local KDE."
  [lst s b val rank]
  (let [sl (nth (:slots lst) s)
        k (+ (* s (:n-bins lst)) b)
        prev-n (int (aget (:mom sl) 0))]
    (tbit-add! (:bit sl) (:n-full sl) rank 1)
    (push-mom! (:mom sl) val)
    (add-kde-local! sl (:kde-wy lst) (* s morph/kde-n) val)
    (aset (:counts lst) k (inc (aget (:counts lst) k)))
    (aset (:bin-dirty lst) k 1)
    (aset (:slot-dirty lst) s 1)
    (inc prev-n)))

(defn- domain-wx [x domain panel]
  (if panel
    (facet/local-domain->wx x domain panel)
    (dist/domain->wx x domain)))

(defn- slot-fences
  [sl n q1 med q3]
  (let [bit (:bit sl) sv (:sorted sl) nf (:n-full sl)
        iqr (- q3 q1) lf (- q1 (* 1.5 iqr)) uf (+ q3 (* 1.5 iqr))
        cb (tbit-sum bit (dec (t-lower-bound sv nf lf)))
        cu (tbit-sum bit (dec (t-upper-bound sv nf uf)))
        in-cnt (- cu cb)
        wlo (if (pos? in-cnt) (aget sv (tbit-select bit nf cb)) med)
        whi (if (pos? in-cnt) (aget sv (tbit-select bit nf (dec cu))) med)]
    [iqr lf uf cb cu wlo whi]))

(defn write-slot-box!
  "Writes exact live Tukey coordinates [wlo q1 med mean q3 whi] into box buf."
  [lst s]
  (let [sl (nth (:slots lst) s)
        n (int (aget (:mom sl) 0))
        ^js bbuf (:box lst) s6 (* 6 s)]
    (when (pos? n)
      (let [bit (:bit sl) sv (:sorted sl) nf (:n-full sl)
            dom (:domain sl) pan (:panel sl)
            q1 (tbit-quantile bit sv nf n 0.25)
            med (tbit-quantile bit sv nf n 0.50)
            q3 (tbit-quantile bit sv nf n 0.75)
            [_ _ _ _ _ wlo whi] (slot-fences sl n q1 med q3)]
        (aset bbuf s6 (domain-wx wlo dom pan))
        (aset bbuf (+ s6 1) (domain-wx q1 dom pan))
        (aset bbuf (+ s6 2) (domain-wx med dom pan))
        (aset bbuf (+ s6 3) (domain-wx (aget (:mom sl) 1) dom pan))
        (aset bbuf (+ s6 4) (domain-wx q3 dom pan))
        (aset bbuf (+ s6 5) (domain-wx whi dom pan))))
    n))

(defn- push-outlier-range!
  [sl s ^js out-wx ^js out-sl start-k end-k oi]
  (let [bit (:bit sl) sv (:sorted sl) nf (:n-full sl)
        dom (:domain sl) pan (:panel sl)]
    (loop [k start-k idx oi]
      (if (or (>= k end-k) (>= idx morph/max-outliers))
        idx
        (let [v (aget sv (tbit-select bit nf k))]
          (aset out-wx idx (domain-wx v dom pan))
          (aset out-sl idx s)
          (recur (inc k) (inc idx)))))))

(defn- collect-slot-outliers!
  [sl s ^js out-wx ^js out-sl oi]
  (let [n (int (aget (:mom sl) 0))]
    (if (zero? n)
      oi
      (let [bit (:bit sl) sv (:sorted sl) nf (:n-full sl)
            q1 (tbit-quantile bit sv nf n 0.25)
            med (tbit-quantile bit sv nf n 0.50)
            q3 (tbit-quantile bit sv nf n 0.75)
            [_ _ _ cb cu _ _] (slot-fences sl n q1 med q3)
            oi1 (push-outlier-range! sl s out-wx out-sl 0 cb oi)]
        (push-outlier-range! sl s out-wx out-sl cu n oi1)))))

(defn sync-live-outliers!
  "Rebuilds the shared outlier InstancedMesh from all slots' live BITs."
  [^js om ^js dummy lst rain?]
  (when om
    (let [^js ow (:out-scratch lst) ^js os (:out-slots lst)
          ^js zs (:slot-z lst)
          z-off (if rain? 0.20 0.0)
          by (+ dist/floor-y (if rain? 0.24 0.55))
          oc (loop [s 0 oi 0]
               (if (>= s (:n-slots lst))
                 oi
                 (recur (inc s) (collect-slot-outliers!
                                 (nth (:slots lst) s) s ow os oi))))]
      (dotimes [i oc]
        (r3f/apply-instance! om i dummy (aget ow i) by
                             (+ (aget zs (aget os i)) z-off) 0 0 0 1 1 1))
      (j/assoc! om :count oc)
      (r3f/mark-instances-dirty! om))))

(defn slot-landed-count
  "Returns current live landed observation count for slot s."
  [lst s]
  (if (and lst (< s (:n-slots lst)))
    (int (aget (:mom (nth (:slots lst) s)) 0))
    0))

(defn- build-summary-map
  [sl n mn mx q1 med q3]
  (let [mom (:mom sl)
        mean (aget mom 1) m2 (aget mom 2) m3 (aget mom 3)
        sd (if (<= n 1) 0.0 (js/Math.sqrt (/ (max 0.0 m2) (double (dec n)))))
        sk (if (or (< n 3) (<= sd 1e-9))
             0.0 (/ m3 (* (double n) (js/Math.pow sd 3))))
        [iqr lf uf cb cu wlo whi] (slot-fences sl n q1 med q3)
        out-cnt (+ cb (- n cu))]
    {:stat/n n :stat/n-full (:n-full sl) :stat/min mn :stat/q1 q1
     :stat/median med :stat/q3 q3 :stat/max mx :stat/iqr iqr
     :stat/lower-fence lf :stat/upper-fence uf
     :stat/whisker-low wlo :stat/whisker-high whi
     :stat/mean mean :stat/sd sd :stat/skew sk
     :stat/outlier-count out-cnt :stat/live? true}))

(defn slot-live-summary
  "Reads exact live Tukey summary + Pebay moments for tooltip display."
  [lst s]
  (when (and lst (< s (:n-slots lst)))
    (let [sl (nth (:slots lst) s)
          n (int (aget (:mom sl) 0))]
      (if (zero? n)
        {:stat/n 0 :stat/n-full (:n-full sl) :stat/min 0.0 :stat/q1 0.0
         :stat/median 0.0 :stat/q3 0.0 :stat/max 0.0 :stat/iqr 0.0
         :stat/mean 0.0 :stat/sd 0.0 :stat/skew 0.0
         :stat/outlier-count 0 :stat/live? true}
        (let [bit (:bit sl) sv (:sorted sl) nf (:n-full sl)
              mn (aget sv (tbit-select bit nf 0))
              mx (aget sv (tbit-select bit nf (dec n)))
              q1 (tbit-quantile bit sv nf n 0.25)
              med (tbit-quantile bit sv nf n 0.50)
              q3 (tbit-quantile bit sv nf n 0.75)]
          (build-summary-map sl n mn mx q1 med q3))))))

(defn- hide-slot-box! [refs dummy s]
  (doseq [k [:iqr :med :mean :whi :cap-lo :cap-hi]]
    (when-let [^js m (get refs k)]
      (r3f/apply-instance! m s dummy 0 -99 0 0 0 0 0 0 0))))

(defn- write-tukey-matrices!
  [refs dummy ^js bbuf s z by bd sc]
  (let [s6 (* 6 s) wlo (aget bbuf s6) q1 (aget bbuf (+ s6 1))
        med (aget bbuf (+ s6 2)) mn (aget bbuf (+ s6 3))
        q3 (aget bbuf (+ s6 4)) whi (aget bbuf (+ s6 5))
        iqr (max 0.05 (- q3 q1)) wsp (max 0.02 (- whi wlo))]
    (r3f/apply-instance! (:iqr refs) s dummy (* 0.5 (+ q1 q3)) by z
                         0 0 0 iqr (* 0.85 bd sc) (* bd sc))
    (r3f/apply-instance! (:med refs) s dummy med by z
                         0 0 0 0.045 (* 0.96 bd) (* 1.08 bd))
    (r3f/apply-instance! (:mean refs) s dummy mn by (+ z (* 0.62 bd))
                         0 0 0 1 1 1)
    (r3f/apply-instance! (:whi refs) s dummy (* 0.5 (+ wlo whi)) by z
                         0 0 m/half-pi 1 wsp 1)
    (r3f/apply-instance! (:cap-lo refs) s dummy wlo by z 0 0 0 1 bd bd)
    (r3f/apply-instance! (:cap-hi refs) s dummy whi by z 0 0 0 1 bd bd)))

(defn- apply-live-box!
  [refs dummy lst s rain? active-slot]
  (if (zero? (write-slot-box! lst s))
    (hide-slot-box! refs dummy s)
    (let [z (+ (aget (:slot-z lst) s) (if rain? 0.20 0.0))
          by (+ dist/floor-y (if rain? 0.24 0.55))
          bd (if rain? 0.22 0.42) sc (if (= s active-slot) 1.08 1.0)]
      (write-tukey-matrices! refs dummy (:box lst) s z by bd sc))))

(defn- apply-live-markers!
  [^js med-i ^js mean-i dummy lst s]
  (when (and med-i mean-i)
    (if (zero? (write-slot-box! lst s))
      (do (r3f/apply-instance! med-i s dummy 0 -99 0 0 0 0 0 0 0)
          (r3f/apply-instance! mean-i s dummy 0 -99 0 0 0 0 0 0 0))
      (let [^js bbuf (:box lst) s6 (* 6 s) z (aget (:slot-z lst) s)]
        (r3f/apply-instance! med-i s dummy (aget bbuf (+ s6 2))
                             (+ dist/floor-y 0.32) (+ z 0.14) 0 0 0 1 1 1)
        (r3f/apply-instance! mean-i s dummy (aget bbuf (+ s6 3))
                             (+ dist/floor-y 0.14) (+ z 0.16)
                             0 0 0 1 1 1)))))

(defn- mark-box-counts! [trefs n-slots]
  (doseq [k [:iqr :med :mean :whi :cap-lo :cap-hi]]
    (when-let [^js m (get trefs k)]
      (j/assoc! m :count n-slots)
      (r3f/mark-instances-dirty! m))))

(defn- update-dirty-kde! [gpu lst s rain? lay fm]
  (let [d (cond rain? 0.12 (= fm :grid) 0.16 (= lay :overlaid) 0.14 :else 0.28)
        hd (* 0.5 d) zo (if rain? -0.11 0.0)
        z (+ (aget (:slot-z lst) s) zo)
        off (* s morph/kde-n)]
    (morph/update-morph-ridge! (nth (:ridge-geoms gpu) s)
                               (:kde-wx lst) (:kde-wy lst) off z hd)
    (morph/update-morph-crest! (nth (:crest-geoms gpu) s)
                               (:kde-wx lst) (:kde-wy lst) off
                               (+ z hd 0.012))))

(defn- finalize-dirty-flush! [gpu lst box? mk? rain? ns]
  (when box?
    (mark-box-counts! (:tukey gpu) ns)
    (sync-live-outliers! (:outlier (:tukey gpu)) (:dummy gpu) lst rain?))
  (when (and mk? (:med-mk gpu) (:mean-mk gpu))
    (j/assoc! (:med-mk gpu) :count ns)
    (j/assoc! (:mean-mk gpu) :count ns)
    (r3f/mark-instances-dirty! (:med-mk gpu))
    (r3f/mark-instances-dirty! (:mean-mk gpu))))

(defn- flush-one-slot! [gpu lst s spec active-slot]
  (let [pt (:stat/plot-type spec) rain? (= pt :raincloud)]
    (when (#{:density :raincloud} pt)
      (update-dirty-kde! gpu lst s rain? (:stat/layout-mode spec)
                         (:stat/facet-mode spec)))
    (when (#{:boxplot :raincloud} pt)
      (apply-live-box! (:tukey gpu) (:dummy gpu) lst s rain? active-slot))
    (when (and (:stat/show-markers? spec) (#{:density :histogram} pt))
      (apply-live-markers! (:med-mk gpu) (:mean-mk gpu) (:dummy gpu) lst s))))

(defn flush-dirty-slots!
  "Flushes ONLY dirty slots' live KDE, Tukey box, marker, and outlier GPU data."
  [gpu lst spec active-slot]
  (let [pt (:stat/plot-type spec) ns (:n-slots lst)
        box? (#{:boxplot :raincloud} pt) rain? (= pt :raincloud)
        mk? (and (:stat/show-markers? spec) (#{:density :histogram} pt))
        ^js sd (:slot-dirty lst)]
    (loop [s 0 any? false]
      (if (>= s ns)
        (when any? (finalize-dirty-flush! gpu lst box? mk? rain? ns))
        (if (zero? (aget sd s))
          (recur (inc s) any?)
          (do (aset sd s 0)
              (flush-one-slot! gpu lst s spec active-slot)
              (recur (inc s) true)))))))

