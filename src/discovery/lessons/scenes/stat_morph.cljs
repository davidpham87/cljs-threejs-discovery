(ns discovery.lessons.scenes.stat-morph
  "Zero-allocation BufferGeometry & InstancedMesh morphing engine for
   Lesson 12 Statistical Distributions across facets and epoch keyframes."
  (:require ["three" :as THREE]
            [applied-science.js-interop :as j]
            [discovery.distributions :as dist]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(def kde-n 64)
(def max-slots 20)
(def max-bins 32)
(def max-hist (* max-slots max-bins))
(def max-rug 3200)
(def max-outliers 160)

(defn- push-quad!
  [arr idx a b c d]
  (aset arr idx a) (aset arr (+ idx 1) b) (aset arr (+ idx 2) c)
  (aset arr (+ idx 3) a) (aset arr (+ idx 4) c) (aset arr (+ idx 5) d)
  (+ idx 6))

(def ^:private ridge-indices
  (let [n (dec kde-n)
        arr (js/Uint16Array. (* 6 (+ (* 3 n) 2)))
        m kde-n m2 (* 2 m) m3 (* 3 m)]
    (loop [i 0 idx 0]
      (if (< i n)
        (let [idx (push-quad! arr idx i (inc i) (+ m (inc i)) (+ m i))
              idx (push-quad! arr idx (+ m2 i) (+ m3 i)
                                    (+ m3 (inc i)) (+ m2 (inc i)))
              idx (push-quad! arr idx (+ m i) (+ m (inc i))
                                    (+ m3 (inc i)) (+ m3 i))]
          (recur (inc i) idx))
        (let [r (dec m)
              idx (push-quad! arr idx m2 0 m m3)]
          (push-quad! arr idx r (+ m2 r) (+ m3 r) (+ m r))
          arr)))))

(defn make-morph-ridge-geom
  "Allocates a fixed-topology ribbon BufferGeometry for 64 KDE stations."
  []
  (let [arr (js/Float32Array. (* 12 kde-n))]
    (doto (THREE/BufferGeometry.)
      (.setAttribute "position" (THREE/BufferAttribute. arr 3))
      (.setIndex (THREE/BufferAttribute. ridge-indices 1)))))

(defn make-morph-crest-geom
  "Allocates a fixed-topology LineSegments geometry for a KDE crest."
  []
  (let [arr (js/Float32Array. (* 6 (dec kde-n)))]
    (doto (THREE/BufferGeometry.)
      (.setAttribute "position" (THREE/BufferAttribute. arr 3)))))

(defn update-morph-ridge!
  "Mutates fixed-topology ribbon vertices in place for slot off at (z, hd)."
  [^js geom ^js wx ^js wy off z hd]
  (let [pos (.getAttribute geom "position")
        arr (.-array pos)
        fy dist/floor-y zf (+ z hd) zb (- z hd)
        m kde-n m2 (* 2 m) m3 (* 3 m)]
    (dotimes [k m]
      (let [x (aget wx (+ off k)) y (aget wy (+ off k))
            p0 (* 3 k) p1 (* 3 (+ m k))
            p2 (* 3 (+ m2 k)) p3 (* 3 (+ m3 k))]
        (aset arr p0 x) (aset arr (+ p0 1) fy) (aset arr (+ p0 2) zf)
        (aset arr p1 x) (aset arr (+ p1 1) y) (aset arr (+ p1 2) zf)
        (aset arr p2 x) (aset arr (+ p2 1) fy) (aset arr (+ p2 2) zb)
        (aset arr p3 x) (aset arr (+ p3 1) y) (aset arr (+ p3 2) zb)))
    (j/assoc! pos :needsUpdate true)
    (.computeVertexNormals geom)
    (.computeBoundingSphere geom)))

(defn update-morph-crest!
  "Mutates fixed-topology KDE crest LineSegments vertices in place."
  [^js geom ^js wx ^js wy off zf]
  (let [pos (.getAttribute geom "position")
        arr (.-array pos)]
    (dotimes [k (dec kde-n)]
      (let [i (+ off k) j (inc i) o (* 6 k)]
        (aset arr o (aget wx i))
        (aset arr (+ o 1) (+ 0.012 (aget wy i)))
        (aset arr (+ o 2) zf)
        (aset arr (+ o 3) (aget wx j))
        (aset arr (+ o 4) (+ 0.012 (aget wy j)))
        (aset arr (+ o 5) zf)))
    (j/assoc! pos :needsUpdate true)
    (.computeBoundingSphere geom)))

(defn- write-slot-kde!
  [grp ^js wx ^js wy off]
  (let [pts (:group/kde-points grp)]
    (dotimes [k (min kde-n (count pts))]
      (let [p (nth pts k)]
        (aset wx (+ off k) (:kde/wx p))
        (aset wy (+ off k) (:kde/wy p))))))

(defn- write-slot-box!
  [grp ^js bbuf off z ^js zbuf]
  (let [b (:group/box3d grp) s6 (* 6 off)]
    (aset zbuf off z)
    (aset bbuf s6 (:box/wlo-wx b))
    (aset bbuf (+ s6 1) (:box/q1-wx b))
    (aset bbuf (+ s6 2) (:box/med-wx b))
    (aset bbuf (+ s6 3) (:box/mean-wx b))
    (aset bbuf (+ s6 4) (:box/q3-wx b))
    (aset bbuf (+ s6 5) (:box/whi-wx b))))

(defn- write-slot-bins!
  [grp ^js hbuf s-off n-bins z]
  (let [bins (:group/bins grp)]
    (dotimes [k n-bins]
      (let [bn (nth bins k nil) i (* 5 (+ s-off k))]
        (aset hbuf i (if bn (:bin/wx bn) 0.0))
        (aset hbuf (+ i 1) (if bn (:bin/wy bn) dist/floor-y))
        (aset hbuf (+ i 2) z)
        (aset hbuf (+ i 3) (if bn (:bin/w bn) 0.01))
        (aset hbuf (+ i 4) (if bn (:bin/h bn) 0.01))))))

(defn- write-slot-rug!
  [grp ^js rbuf r-off n-rug]
  (let [rw (:group/rug-wx grp) m (count rw)]
    (dotimes [k n-rug]
      (aset rbuf (+ r-off k)
            (if (pos? m) (nth rw (min (dec m) k)) 0.0)))))

(defn- pack-frame
  [entries n-slots n-bins n-rug]
  (let [wx (js/Float32Array. (* n-slots kde-n))
        wy (js/Float32Array. (* n-slots kde-n))
        zs (js/Float32Array. n-slots)
        bx (js/Float32Array. (* n-slots 6))
        hs (js/Float32Array. (* n-slots n-bins 5))
        rg (js/Float32Array. (* n-slots n-rug))]
    (dotimes [s n-slots]
      (let [g (nth entries s) z (:group/z g)]
        (write-slot-kde! g wx wy (* s kde-n))
        (write-slot-box! g bx s z zs)
        (write-slot-bins! g hs (* s n-bins) n-bins z)
        (write-slot-rug! g rg (* s n-rug) n-rug)))
    {:kde-wx wx :kde-wy wy :slot-z zs :box bx :hist hs :rug rg}))

(defn- slot-outliers
  [[k0 k1 k2] n-slots]
  (vec (for [s (range n-slots)]
         [(:box/outliers-wx (:group/box3d (nth k0 s)))
          (:box/outliers-wx (:group/box3d (nth k1 s)))
          (:box/outliers-wx (:group/box3d (nth k2 s)))])))

(defn build-kf-pack
  "Compiles 3 spec keyframes into flat Float32Array buffers for 60fps morphing."
  [spec]
  (let [kfs (:stat/keyframes spec)
        k0 (first kfs)
        n-slots (min max-slots (count k0))
        n-bins (if-let [g (first k0)] (min max-bins (count (:group/bins g))) 0)
        per-slot (max 1 (quot max-rug (max 1 n-slots)))
        n-rug (if-let [g (first k0)] (min per-slot (count (:group/rug-wx g))) 0)
        frames (mapv #(pack-frame (subvec % 0 n-slots) n-slots n-bins n-rug)
                     kfs)]
    {:n-slots n-slots :n-bins n-bins :n-rug n-rug
     :frames frames :outliers (slot-outliers kfs n-slots)
     :colors (mapv :group/color (subvec k0 0 n-slots))}))

(defn alloc-morph-bufs
  "Allocates paired current and target Float32Arrays at max Lesson 12 cap."
  []
  (let [mk (fn []
             {:kde-wx (js/Float32Array. (* max-slots kde-n))
              :kde-wy (doto (js/Float32Array. (* max-slots kde-n))
                        (.fill dist/floor-y))
              :slot-z (js/Float32Array. max-slots)
              :box (js/Float32Array. (* max-slots 6))
              :hist (js/Float32Array. (* max-hist 5))
              :rug (js/Float32Array. max-rug)})]
    {:curr (mk) :targ (mk)}))

(defn- lerp-buf!
  [^js dst ^js a ^js b alpha n]
  (dotimes [i n]
    (let [va (aget a i)]
      (aset dst i (+ va (* (- (aget b i) va) alpha))))))

(defn sample-pack-into!
  "Samples keyframe pack at epoch [0..1] into preallocated targ Float32Arrays."
  [{:keys [n-slots n-bins n-rug frames]} epoch targ]
  (when (pos? n-slots)
    (let [t (m/clamp (double (or epoch 0.0)) 0.0 1.0)
          [fa fb al] (if (<= t 0.5)
                       [(nth frames 0) (nth frames 1) (* 2.0 t)]
                       [(nth frames 1) (nth frames 2) (* 2.0 (- t 0.5))])]
      (lerp-buf! (:kde-wx targ) (:kde-wx fa) (:kde-wx fb) al (* n-slots kde-n))
      (lerp-buf! (:kde-wy targ) (:kde-wy fa) (:kde-wy fb) al (* n-slots kde-n))
      (lerp-buf! (:slot-z targ) (:slot-z fa) (:slot-z fb) al n-slots)
      (lerp-buf! (:box targ) (:box fa) (:box fb) al (* n-slots 6))
      (lerp-buf! (:hist targ) (:hist fa) (:hist fb) al (* n-slots n-bins 5))
      (lerp-buf! (:rug targ) (:rug fa) (:rug fb) al (* n-slots n-rug)))))

(defn damp-arr!
  "Damps curr[0..n-1] toward targ[0..n-1], returning max absolute residual."
  [^js curr ^js targ n lambda dt snap?]
  (if snap?
    (do (dotimes [i n] (aset curr i (aget targ i))) 0.0)
    (loop [i 0 diff 0.0]
      (if (>= i n)
        diff
        (let [c (aget curr i) t (aget targ i) nxt (m/damp c t lambda dt)]
          (aset curr i nxt)
          (recur (inc i) (max diff (js/Math.abs (- t nxt)))))))))

(defn damp-all-bufs!
  "Damps all morph channels and returns max residual across active channels."
  [{:keys [n-slots n-bins n-rug]} {:keys [curr targ]} lambda dt snap?]
  (let [d1 (damp-arr! (:kde-wx curr) (:kde-wx targ) (* n-slots kde-n)
                      lambda dt snap?)
        d2 (damp-arr! (:kde-wy curr) (:kde-wy targ) (* n-slots kde-n)
                      lambda dt snap?)
        d3 (damp-arr! (:slot-z curr) (:slot-z targ) n-slots lambda dt snap?)
        d4 (damp-arr! (:box curr) (:box targ) (* n-slots 6) lambda dt snap?)
        d5 (damp-arr! (:hist curr) (:hist targ) (* n-slots n-bins 5)
                      lambda dt snap?)
        d6 (damp-arr! (:rug curr) (:rug targ) (* n-slots n-rug)
                      lambda dt snap?)]
    (max d1 d2 d3 d4 d5 d6)))

(defn sync-hist-inst!
  "Uploads damped histogram matrices for active slot*bin instances."
  [^js inst ^js dummy ^js hbuf n depth active-slot n-bins]
  (when inst
    (j/assoc! inst :count n)
    (dotimes [i n]
      (let [b (* 5 i) s (quot i (max 1 n-bins))
            sxz (if (= s active-slot) 1.08 1.0)]
        (r3f/apply-instance!
         inst i dummy (aget hbuf b) (aget hbuf (+ b 1)) (aget hbuf (+ b 2))
         0.0 0.0 0.0 (* sxz (aget hbuf (+ b 3))) (aget hbuf (+ b 4))
         (* sxz depth))))
    (r3f/mark-instances-dirty! inst)))

(defn sync-rug-inst!
  "Uploads damped floor rug points across all slots into one InstancedMesh."
  [^js inst ^js dummy ^js rbuf ^js zbuf n-slots n-rug z-off]
  (when inst
    (let [tot (* n-slots n-rug)]
      (j/assoc! inst :count tot)
      (dotimes [s n-slots]
        (let [z (+ (aget zbuf s) z-off) r0 (* s n-rug)]
          (dotimes [k n-rug]
            (let [idx (+ r0 k)]
              (r3f/apply-instance! inst idx dummy (aget rbuf idx)
                                   (+ dist/floor-y 0.025) z
                                   0.0 0.0 0.0 1.0 1.0 1.0)))))
      (r3f/mark-instances-dirty! inst))))

(defn- apply-slot-box!
  [refs dummy bbuf s z rain? active-slot]
  (let [s6 (* 6 s) by (+ dist/floor-y (if rain? 0.24 0.55))
        bd (if rain? 0.22 0.42) sc (if (= s active-slot) 1.08 1.0)
        wlo (aget bbuf s6) q1 (aget bbuf (+ s6 1)) med (aget bbuf (+ s6 2))
        mn (aget bbuf (+ s6 3)) q3 (aget bbuf (+ s6 4)) whi (aget bbuf (+ s6 5))
        iqr (max 0.05 (- q3 q1)) wsp (max 0.02 (- whi wlo))]
    (r3f/apply-instance! (:iqr refs) s dummy (* 0.5 (+ q1 q3)) by z
                         0 0 0 iqr (* 0.85 bd sc) (* bd sc))
    (r3f/apply-instance! (:med refs) s dummy med by z
                         0 0 0 0.045 (* 0.96 bd) (* 1.08 bd))
    (r3f/apply-instance! (:mean refs) s dummy mn by (+ z (* 0.62 bd))
                         0 0 0 1.0 1.0 1.0)
    (r3f/apply-instance! (:whi refs) s dummy (* 0.5 (+ wlo whi)) by z
                         0 0 m/half-pi 1.0 wsp 1.0)
    (r3f/apply-instance! (:cap-lo refs) s dummy wlo by z 0 0 0 1.0 bd bd)
    (r3f/apply-instance! (:cap-hi refs) s dummy whi by z 0 0 0 1.0 bd bd)))

(defn- sync-outliers-inst!
  [^js om ^js dummy ^js zbuf n-slots z-off by outs kf-idx]
  (when om
    (let [oc (loop [s 0 oi 0]
               (if (or (>= s n-slots) (>= oi max-outliers))
                 oi
                 (let [oz (+ (aget zbuf s) z-off)
                       xs (nth (nth outs s) kf-idx)]
                   (recur (inc s)
                          (loop [k 0 oi oi]
                            (if (or (>= k (count xs)) (>= oi max-outliers))
                              oi
                              (do (r3f/apply-instance!
                                   om oi dummy (nth xs k) by oz 0 0 0 1 1 1)
                                  (recur (inc k) (inc oi)))))))))]
      (j/assoc! om :count oc)
      (r3f/mark-instances-dirty! om))))

(defn sync-tukey-insts!
  "Syncs 6 instanced layers for all Tukey boxes + outlier spheres."
  [refs ^js dummy ^js bbuf ^js zbuf n-slots rain? active-slot outs kf-idx]
  (let [z-off (if rain? 0.20 0.0)
        by (+ dist/floor-y (if rain? 0.24 0.55))]
    (doseq [k [:iqr :med :mean :whi :cap-lo :cap-hi]]
      (when-let [^js m (get refs k)] (j/assoc! m :count n-slots)))
    (dotimes [s n-slots]
      (apply-slot-box! refs dummy bbuf s (+ (aget zbuf s) z-off) rain?
                       active-slot))
    (sync-outliers-inst! (:outlier refs) dummy zbuf n-slots z-off by
                         outs kf-idx)
    (doseq [k [:iqr :med :mean :whi :cap-lo :cap-hi]]
      (r3f/mark-instances-dirty! (get refs k)))))

(defn sync-marker-insts!
  "Syncs median slabs + golden mean octahedra behind KDE or histogram peaks."
  [^js med-inst ^js mean-inst ^js dummy ^js bbuf ^js zbuf n-slots]
  (when (and med-inst mean-inst)
    (j/assoc! med-inst :count n-slots)
    (j/assoc! mean-inst :count n-slots)
    (dotimes [s n-slots]
      (let [s6 (* 6 s) z (aget zbuf s)
            med (aget bbuf (+ s6 2)) mn (aget bbuf (+ s6 3))]
        (r3f/apply-instance! med-inst s dummy med (+ dist/floor-y 0.32)
                             (+ z 0.14) 0 0 0 1 1 1)
        (r3f/apply-instance! mean-inst s dummy mn (+ dist/floor-y 0.14)
                             (+ z 0.16) 0 0 0 1 1 1)))
    (r3f/mark-instances-dirty! med-inst)
    (r3f/mark-instances-dirty! mean-inst)))
