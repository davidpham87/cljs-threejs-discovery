(ns discovery.lessons.scenes.stat-draw
  "Zero-allocation 60fps InstancedMesh renderer for Lesson 12 random-draw
   animation modes (:histogram-fill and :leaf-towers)."
  (:require [applied-science.js-interop :as j]
            [discovery.distributions :as dist]
            [discovery.distributions-draw :as draw]
            [discovery.lessons.scenes.stat-morph :as morph]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(def max-draw-obs 3200)
(def fall-dur draw/default-fall-dur)

(defn- alloc-obs-arrays
  [n]
  {:wx (js/Float32Array. n) :ty (js/Float32Array. n)
   :z (js/Float32Array. n) :bw (js/Float32Array. n)
   :uh (js/Float32Array. n) :t0 (js/Float32Array. n)
   :slot (js/Int32Array. n) :bin (js/Int32Array. n)})

(defn- fill-obs-arrays!
  [arrs draws n]
  (dotimes [i n]
    (let [o (nth draws i)]
      (aset (:wx arrs) i (:obs/wx o))
      (aset (:ty arrs) i (:obs/target-y o))
      (aset (:z arrs) i (:obs/z o))
      (aset (:bw arrs) i (:obs/bin-w o))
      (aset (:uh arrs) i (:obs/unit-h o))
      (aset (:t0 arrs) i (:obs/arrive-t o))
      (aset (:slot arrs) i (:obs/slot-idx o))
      (aset (:bin arrs) i (:obs/bin-idx o)))))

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
  "Compiles Lesson 12 spec into flat typed arrays for random-draw animations."
  [spec]
  (let [groups (:dist/groups spec)
        dom (:dist/domain spec)
        max-d (:dist/max-density spec)
        seed (or (:stat/draw-seed spec) 42)
        draws (draw/compile-all-draws groups dom max-d seed)
        n (min max-draw-obs (count draws))
        n-slots (min morph/max-slots (count groups))
        n-bins (if-let [g (first groups)]
                 (min morph/max-bins (count (:group/bins g))) 0)
        arrs (alloc-obs-arrays n)
        bmeta (pack-bin-meta groups n-slots n-bins max-d)]
    (fill-obs-arrays! arrs draws n)
    (merge arrs bmeta
           {:n-obs n :n-slots n-slots :n-bins n-bins
            :colors (mapv :group/color (subvec groups 0 n-slots))})))

(defn alloc-draw-scratch
  "Allocates reusable scratch Int32Array for per-bin fill counts."
  []
  {:counts (js/Int32Array. morph/max-hist)})

(defn color-draw-inst!
  "Colors each observation instance once from its owning group slot color."
  [^js inst ^js scol {:keys [n-obs slot colors]}]
  (when inst
    (dotimes [i n-obs]
      (let [col (nth colors (aget slot i) "#38bdf8")]
        (r3f/set-instance-hex-color! inst i scol col)))
    (r3f/mark-instance-colors-dirty! inst)))

(defn- apply-leaf-obs!
  [inst dummy pack i p depth active-slot]
  (let [t0 (aget (:t0 pack) i)
        s (aget (:slot pack) i)]
    (if (<= p t0)
      (r3f/apply-instance! inst i dummy 0 -99 0 0 0 0 0 0 0)
      (let [wx (aget (:wx pack) i) ty (aget (:ty pack) i)
            z (aget (:z pack) i) bw (aget (:bw pack) i)
            uh (aget (:uh pack) i) dy (aget (:drop-y pack) s)
            t1 (+ t0 fall-dur) falling? (< p t1)
            u (if falling? (draw/ease-out-quad (/ (- p t0) fall-dur)) 1.0)
            y (if falling? (m/lerp dy ty u) ty)
            ry (if falling? (* (- 1.0 u) 1.35) 0.0)
            sxz (if (= s active-slot) 1.08 1.0)
            boost (if falling? (+ 1.0 (* 0.14 (- 1.0 u))) 1.0)]
        (r3f/apply-instance! inst i dummy wx y z 0 ry 0
                             (* 0.88 bw sxz boost)
                             (max 0.018 (* 0.78 uh))
                             (* depth sxz))))))

(defn- apply-falling-pip!
  [inst dummy pack i s t0 p depth]
  (let [wx (aget (:wx pack) i) ty (aget (:ty pack) i)
        z (aget (:z pack) i) bw (aget (:bw pack) i)
        uh (aget (:uh pack) i) dy (aget (:drop-y pack) s)
        u (draw/ease-out-quad (/ (- p t0) fall-dur))
        y (m/lerp dy ty u)]
    (r3f/apply-instance! inst i dummy wx y z 0 (* (- 1.0 u) 1.2) 0
                         (* 0.70 bw) (max 0.038 (* 1.6 uh)) (* 0.75 depth))))

(defn- apply-fill-obs!
  [inst dummy pack counts i p depth]
  (let [t0 (aget (:t0 pack) i)
        s (aget (:slot pack) i)
        b (aget (:bin pack) i)]
    (cond
      (<= p t0)
      (r3f/apply-instance! inst i dummy 0 -99 0 0 0 0 0 0 0)
      (< p (+ t0 fall-dur))
      (apply-falling-pip! inst dummy pack i s t0 p depth)
      :else
      (let [k (+ (* s (:n-bins pack)) b)]
        (aset counts k (inc (aget counts k)))
        (r3f/apply-instance! inst i dummy 0 -99 0 0 0 0 0 0 0)))))

(defn- sync-filled-hist!
  [^js hist-inst ^js dummy pack ^js counts depth active-slot]
  (when hist-inst
    (let [nb (:n-bins pack)
          tot (* (:n-slots pack) nb)]
      (j/assoc! hist-inst :count tot)
      (dotimes [k tot]
        (let [s (quot k (max 1 nb))
              c (aget counts k)
              uh (aget (:bin-uh pack) k)
              h (if (pos? c) (max 0.02 (* (double c) uh)) 0.006)
              wy (+ dist/floor-y (* 0.5 h))
              sxz (if (= s active-slot) 1.08 1.0)]
          (r3f/apply-instance! hist-inst k dummy (aget (:bin-wx pack) k)
                               wy (aget (:bin-z pack) k) 0 0 0
                               (* sxz (aget (:bin-w pack) k)) h
                               (* sxz depth))))
      (r3f/mark-instances-dirty! hist-inst))))

(defn sync-draw-frame!
  "Updates leaf-tower or histogram-fill InstancedMeshes at progress [0..1]."
  [^js leaf-inst ^js hist-inst ^js dummy pack scratch mode progress depth
   active-slot]
  (when leaf-inst
    (let [n (:n-obs pack)
          p (m/clamp (double progress) 0.0 1.0)
          counts (:counts scratch)]
      (j/assoc! leaf-inst :count n)
      (if (= mode :leaf-towers)
        (dotimes [i n]
          (apply-leaf-obs! leaf-inst dummy pack i p depth active-slot))
        (do
          (.fill counts 0 0 (* (:n-slots pack) (:n-bins pack)))
          (dotimes [i n]
            (apply-fill-obs! leaf-inst dummy pack counts i p depth))
          (sync-filled-hist! hist-inst dummy pack counts depth active-slot)))
      (r3f/mark-instances-dirty! leaf-inst))))
