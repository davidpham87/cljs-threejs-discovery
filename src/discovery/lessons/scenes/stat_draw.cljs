(ns discovery.lessons.scenes.stat-draw
  "Zero-allocation delta-driven 60fps InstancedMesh renderer for Lesson 12
   universal random-draw modes (:histogram-fill and :leaf-towers).
   Updates only newly landed observations, active falling pips, and dirty
   bins/slots each frame."
  (:require [applied-science.js-interop :as j]
            [discovery.distributions :as dist]
            [discovery.distributions-draw :as draw]
            [discovery.lessons.scenes.stat-live :as slive]
            [discovery.lessons.scenes.stat-morph :as morph]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(def max-draw-obs 3200)
(def fall-dur draw/default-fall-dur)

(defn- alloc-obs-arrays
  [n]
  {:wx (js/Float32Array. n) :wx-raw (js/Float32Array. n)
   :ty (js/Float32Array. n) :z (js/Float32Array. n)
   :bw (js/Float32Array. n) :uh (js/Float32Array. n)
   :t0 (js/Float32Array. n) :val (js/Float32Array. n)
   :slot (js/Int32Array. n) :bin (js/Int32Array. n)
   :rank (js/Int32Array. n)})

(defn- fill-obs-arrays!
  [arrs draws n]
  (dotimes [i n]
    (let [o (nth draws i)]
      (aset (:wx arrs) i (:obs/wx o))
      (aset (:wx-raw arrs) i (or (:obs/wx-raw o) (:obs/wx o)))
      (aset (:ty arrs) i (:obs/target-y o))
      (aset (:z arrs) i (:obs/z o))
      (aset (:bw arrs) i (:obs/bin-w o))
      (aset (:uh arrs) i (:obs/unit-h o))
      (aset (:t0 arrs) i (:obs/arrive-t o))
      (aset (:val arrs) i (or (:obs/value o) 0.0))
      (aset (:slot arrs) i (:obs/slot-idx o))
      (aset (:bin arrs) i (:obs/bin-idx o))
      (aset (:rank arrs) i (or (:obs/rank o) 0)))))

(defn- pack-bin-meta
  [groups n-slots n-bins global-max-d]
  (let [tot (* n-slots n-bins)
        bwx (js/Float32Array. tot) bz (js/Float32Array. tot)
        bw (js/Float32Array. tot) buh (js/Float32Array. tot)
        dy (js/Float32Array. n-slots)]
    (dotimes [s n-slots]
      (let [g (nth groups s) bins (:group/bins g) z (:group/z g)
            mh (get-in g [:panel/bounds :panel/max-h] dist/max-h)
            bwidth (if-let [b (first bins)] (:bin/width b) 1.0)
            uh (draw/unit-leaf-height (count (:group/samples g))
                                      bwidth mh global-max-d)]
        (aset dy s (+ dist/floor-y mh 0.65))
        (dotimes [b n-bins]
          (let [bn (nth bins b nil) k (+ (* s n-bins) b)]
            (aset bwx k (if bn (:bin/wx bn) 0.0))
            (aset bz k z)
            (aset bw k (if bn (:bin/w bn) 0.01))
            (aset buh k uh)))))
    {:bin-wx bwx :bin-z bz :bin-w bw :bin-uh buh :drop-y dy}))

(defn build-draw-pack
  "Compiles Lesson 12 spec into time-sorted typed arrays for delta animation."
  [spec]
  (let [groups (:dist/groups spec)
        dom (:dist/domain spec)
        max-d (:dist/max-density spec)
        seed (or (:stat/draw-seed spec) 42)
        raw (draw/compile-all-draws groups dom max-d seed)
        draws (vec (sort-by (fn [o] [(:obs/arrive-t o) (:obs/slot-idx o)]) raw))
        n (min max-draw-obs (count draws))
        n-slots (min morph/max-slots (count groups))
        n-bins (if-let [g (first groups)]
                 (min morph/max-bins (count (:group/bins g))) 0)
        n-rug (max 1 (quot morph/max-rug (max 1 n-slots)))
        arrs (alloc-obs-arrays n)
        bmeta (pack-bin-meta groups n-slots n-bins max-d)]
    (fill-obs-arrays! arrs draws n)
    (merge arrs bmeta
           {:n-obs n :n-slots n-slots :n-bins n-bins :n-rug n-rug
            :colors (mapv :group/color (subvec groups 0 n-slots))})))

(defn color-draw-inst!
  "Colors each observation instance once from its owning group slot color."
  [^js inst ^js scol {:keys [n-obs slot colors]}]
  (when inst
    (dotimes [i n-obs]
      (let [col (nth colors (aget slot i) "#38bdf8")]
        (r3f/set-instance-hex-color! inst i scol col)))
    (r3f/mark-instance-colors-dirty! inst)))

(defn- hide-inst! [^js inst dummy n]
  (when inst
    (j/assoc! inst :count n)
    (dotimes [i n] (r3f/apply-instance! inst i dummy 0 -99 0 0 0 0 0 0 0))
    (r3f/mark-instances-dirty! inst)))

(defn- init-zero-hist!
  [^js hist-inst dummy pack depth]
  (when hist-inst
    (let [tot (* (:n-slots pack) (:n-bins pack))]
      (j/assoc! hist-inst :count tot)
      (dotimes [k tot]
        (r3f/apply-instance! hist-inst k dummy (aget (:bin-wx pack) k)
                             (+ dist/floor-y 0.003) (aget (:bin-z pack) k)
                             0 0 0 (aget (:bin-w pack) k) 0.006 depth))
      (r3f/mark-instances-dirty! hist-inst))))

(defn- reset-all-insts!
  [refs dummy pack lst depth]
  (hide-inst! (:leaf refs) dummy (:n-obs pack))
  (hide-inst! (:rug refs) dummy (* (:n-slots pack) (:n-rug pack)))
  (init-zero-hist! (:hist refs) dummy pack depth)
  (slive/reset-live-state! lst))

(defn- place-leaf-landed!
  [^js inst dummy pack i depth active-slot]
  (let [s (aget (:slot pack) i)
        sxz (if (= s active-slot) 1.08 1.0)]
    (r3f/apply-instance! inst i dummy (aget (:wx pack) i)
                         (aget (:ty pack) i) (aget (:z pack) i) 0 0 0
                         (* 0.88 (aget (:bw pack) i) sxz)
                         (max 0.018 (* 0.78 (aget (:uh pack) i)))
                         (* depth sxz))))

(defn- place-falling!
  [^js inst dummy pack i p mode depth active-slot]
  (let [t0 (aget (:t0 pack) i)
        s (aget (:slot pack) i)
        u (draw/ease-out-quad (/ (- p t0) fall-dur))
        y (m/lerp (aget (:drop-y pack) s) (aget (:ty pack) i) u)
        bw (aget (:bw pack) i) uh (aget (:uh pack) i)
        leaf? (= mode :leaf-towers)
        sxz (if (and leaf? (= s active-slot)) 1.08 1.0)
        boost (if leaf? (+ 1.0 (* 0.14 (- 1.0 u))) 1.0)]
    (r3f/apply-instance!
     inst i dummy (aget (:wx pack) i) y (aget (:z pack) i)
     0 (* (- 1.0 u) (if leaf? 1.35 1.2)) 0
     (* (if leaf? 0.88 0.70) bw sxz boost)
     (if leaf? (max 0.018 (* 0.78 uh)) (max 0.038 (* 1.6 uh)))
     (* (if leaf? 1.0 0.75) depth sxz))))

(defn- place-rug-dot!
  [^js rug-inst dummy pack obs-i s land-n z-off]
  (let [per-slot (:n-rug pack)
        idx (dec land-n)]
    (when (and rug-inst (< idx per-slot))
      (let [ri (+ (* s per-slot) idx)]
        (r3f/apply-instance! rug-inst ri dummy (aget (:wx-raw pack) obs-i)
                             (+ dist/floor-y 0.025)
                             (+ (aget (:z pack) obs-i) z-off) 0 0 0 1 1 1)))))

(defn- commit-landed-range!
  [refs dummy pack lst from-i to-i mode depth active-slot z-off]
  (let [leaf (:leaf refs) rug (:rug refs)]
    (loop [i from-i]
      (when (< i to-i)
        (let [s (aget (:slot pack) i) b (aget (:bin pack) i)
              land-n (slive/commit-obs! lst s b (aget (:val pack) i)
                                        (aget (:rank pack) i))]
          (if (= mode :leaf-towers)
            (place-leaf-landed! leaf dummy pack i depth active-slot)
            (r3f/apply-instance! leaf i dummy 0 -99 0 0 0 0 0 0 0))
          (place-rug-dot! rug dummy pack i s land-n z-off)
          (recur (inc i)))))))

(defn- apply-dirty-bin! [hist-inst dummy pack ^js cnts k nb depth active-slot]
  (let [s (quot k (max 1 nb)) c (aget cnts k)
        h (if (pos? c) (max 0.02 (* (double c) (aget (:bin-uh pack) k))) 0.006)
        sxz (if (= s active-slot) 1.08 1.0)]
    (r3f/apply-instance! hist-inst k dummy (aget (:bin-wx pack) k)
                         (+ dist/floor-y (* 0.5 h)) (aget (:bin-z pack) k)
                         0 0 0 (* sxz (aget (:bin-w pack) k)) h (* sxz depth))))

(defn- sync-dirty-bins!
  [^js hist-inst dummy pack lst depth active-slot]
  (when hist-inst
    (let [nb (:n-bins pack) tot (* (:n-slots pack) nb)
          ^js bd (:bin-dirty lst) ^js cnts (:counts lst)]
      (loop [k 0 touched? false]
        (if (>= k tot)
          (when touched? (r3f/mark-instances-dirty! hist-inst))
          (if (zero? (aget bd k))
            (recur (inc k) touched?)
            (do (aset bd k 0)
                (apply-dirty-bin! hist-inst dummy pack cnts k nb depth
                                  active-slot)
                (recur (inc k) true))))))))

(defn- advance-cursors!
  [refs dummy pack lst p mode depth active-slot z-off]
  (let [n (:n-obs pack) ^js t0 (:t0 pack) ^js cur (:cursor-ref lst)
        prev-land (aget cur 0)
        new-land (loop [i prev-land]
                   (if (and (< i n) (<= (+ (aget t0 i) fall-dur) p))
                     (recur (inc i)) i))
        new-spawn (loop [i (max new-land (aget cur 1))]
                    (if (and (< i n) (< (aget t0 i) p))
                      (recur (inc i)) i))]
    (when (> new-land prev-land)
      (commit-landed-range! refs dummy pack lst prev-land new-land mode
                            depth active-slot z-off))
    (loop [i new-land]
      (when (< i new-spawn)
        (place-falling! (:leaf refs) dummy pack i p mode depth active-slot)
        (recur (inc i))))
    (aset cur 0 new-land)
    (aset cur 1 new-spawn)
    (or (> new-land prev-land) (> new-spawn new-land))))

(defn- resync-slot-leafs!
  [leaf dummy pack lst slot-id depth active-slot]
  (let [landed (aget (:cursor-ref lst) 0)]
    (dotimes [i landed]
      (when (= (aget (:slot pack) i) slot-id)
        (place-leaf-landed! leaf dummy pack i depth active-slot)))))

(defn highlight-slot-change!
  "Updates only old/new hovered slot matrices during live draw animation."
  [refs dummy pack lst mode depth old-slot new-slot]
  (let [nb (:n-bins pack) ^js bd (:bin-dirty lst)]
    (doseq [s [old-slot new-slot] :when (and (some? s) (< s (:n-slots pack)))]
      (aset (:slot-dirty lst) s 1)
      (dotimes [b nb] (aset bd (+ (* s nb) b) 1))
      (when (= mode :leaf-towers)
        (resync-slot-leafs! (:leaf refs) dummy pack lst s depth new-slot)))
    (when (:leaf refs) (r3f/mark-instances-dirty! (:leaf refs)))
    (sync-dirty-bins! (:hist refs) dummy pack lst depth new-slot)))

(defn step-draw-delta!
  "Advances live draw animation by delta at progress [0..1]. Returns true
   when any slot's statistical state or visual layer changed."
  [refs dummy pack lst mode progress depth active-slot z-off force-reset?]
  (let [p (m/clamp (double progress) 0.0 1.0)
        prev-p (aget (:prev-p-ref lst) 0)
        reset? (or force-reset? (< p (- prev-p 1e-4)))]
    (when reset? (reset-all-insts! refs dummy pack lst depth))
    (aset (:prev-p-ref lst) 0 p)
    (let [moved? (advance-cursors! refs dummy pack lst p mode depth
                                   active-slot z-off)]
      (when (and (:leaf refs) (or reset? moved?))
        (r3f/mark-instances-dirty! (:leaf refs)))
      (when (and (:rug refs) (or reset? moved?))
        (r3f/mark-instances-dirty! (:rug refs)))
      (sync-dirty-bins! (:hist refs) dummy pack lst depth active-slot)
      (or reset? moved?))))
