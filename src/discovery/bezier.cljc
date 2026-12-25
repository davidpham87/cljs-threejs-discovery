(ns discovery.bezier
  "Pure cross-platform (.cljc) 3D Bézier curve evaluators, orthonormal edge
   frames, pure cluster centroids, and invariant checks. Zero React/Three/DOM."
  (:require [discovery.math :as m]
            [discovery.platform :as p]))

(defn vadd
  "Vector addition [ax+bx ay+by az+bz]."
  [[ax ay az] [bx by bz]]
  [(+ ax bx) (+ ay by) (+ az bz)])

(defn vsub
  "Vector subtraction [ax-bx ay-by az-bz]."
  [[ax ay az] [bx by bz]]
  [(- ax bx) (- ay by) (- az bz)])

(defn vmul
  "Scalar multiplication s * v."
  [[x y z] s]
  [(* s x) (* s y) (* s z)])

(defn vdot
  "Dot product of two 3D vectors."
  [[ax ay az] [bx by bz]]
  (+ (* ax bx) (* ay by) (* az bz)))

(defn vcross
  "Cross product a x b."
  [[ax ay az] [bx by bz]]
  [(- (* ay bz) (* az by))
   (- (* az bx) (* ax bz))
   (- (* ax by) (* ay bx))])

(defn vlen
  "Euclidean length of 3D vector v."
  [v]
  (p/sqrt (vdot v v)))

(defn vnorm
  "Unit vector in direction v, or [0 1 0] when near zero."
  [v]
  (let [l (vlen v)]
    (if (> l 1e-8) (vmul v (/ 1.0 l)) [0.0 1.0 0.0])))

(defn vlerp
  "Linear interpolation between 3D vectors a and b at parameter t."
  [[ax ay az] [bx by bz] t]
  [(m/lerp ax bx t) (m/lerp ay by t) (m/lerp az bz t)])

(defn eval-quadratic
  "Evaluates quadratic Bernstein Bézier B(t) over control points [p0 p1 p2]."
  [p0 p1 p2 t]
  (let [u (- 1.0 (double t))
        a (* u u)
        b (* 2.0 u (double t))
        c (* (double t) (double t))]
    [(+ (* a (nth p0 0)) (* b (nth p1 0)) (* c (nth p2 0)))
     (+ (* a (nth p0 1)) (* b (nth p1 1)) (* c (nth p2 1)))
     (+ (* a (nth p0 2)) (* b (nth p1 2)) (* c (nth p2 2)))]))

(defn eval-rational-quadratic
  "Evaluates rational conic Bézier matching cosmos.gl conicParametricCurve."
  [p0 p1 p2 w t]
  (let [u (- 1.0 (double t))
        ww (max 0.0 (double w))
        a (* u u)
        b (* 2.0 u (double t) ww)
        c (* (double t) (double t))
        inv (/ 1.0 (max 1e-8 (+ a b c)))]
    [(* inv (+ (* a (nth p0 0)) (* b (nth p1 0)) (* c (nth p2 0))))
     (* inv (+ (* a (nth p0 1)) (* b (nth p1 1)) (* c (nth p2 1))))
     (* inv (+ (* a (nth p0 2)) (* b (nth p1 2)) (* c (nth p2 2))))]))

(defn eval-cubic
  "Evaluates cubic Bernstein Bézier B(t) over [p0 p1 p2 p3]."
  [p0 p1 p2 p3 t]
  (let [u (- 1.0 (double t))
        tt (* (double t) (double t))
        uu (* u u)
        a (* uu u)
        b (* 3.0 uu (double t))
        c (* 3.0 u tt)
        d (* tt (double t))]
    [(+ (* a (nth p0 0)) (* b (nth p1 0)) (* c (nth p2 0)) (* d (nth p3 0)))
     (+ (* a (nth p0 1)) (* b (nth p1 1)) (* c (nth p2 1)) (* d (nth p3 1)))
     (+ (* a (nth p0 2)) (* b (nth p1 2)) (* c (nth p2 2)) (* d (nth p3 2)))]))

(defn edge-frame
  "Builds an orthonormal 3D frame {:dir :len :mid :perp1 :n-out} for [p0, p1]."
  [p0 p1]
  (let [dv (vsub p1 p0)
        len (vlen dv)
        dir (vnorm dv)
        mid (vlerp p0 p1 0.5)
        up (if (< (p/abs (nth dir 1)) 0.92) [0.0 1.0 0.0] [1.0 0.0 0.0])
        perp1 (vnorm (vcross dir up))
        rad (vsub mid (vmul dir (vdot mid dir)))
        n-out (if (> (vlen rad) 1e-4) (vnorm rad) perp1)]
    {:dir dir :len len :mid mid :perp1 perp1 :n-out n-out}))

(defn- cubic-s-controls
  [p0 p1 {:keys [len perp1 n-out]} h]
  (let [s1 (vmul perp1 (* len h 0.65))
        lift (vmul n-out (* len h 0.22))
        q1 (vlerp p0 p1 (/ 1.0 3.0))
        q2 (vlerp p0 p1 (/ 2.0 3.0))]
    [p0 (vadd q1 (vadd s1 lift)) (vadd q2 (vsub lift s1)) p1]))

(defn- bundled-controls
  [p0 p1 mid h c-src c-dst]
  (let [beta (m/clamp (* h 1.10) 0.0 0.94)
        q1 (vlerp p0 p1 (/ 1.0 3.0))
        q2 (vlerp p0 p1 (/ 2.0 3.0))]
    [p0 (vlerp q1 (or c-src mid) beta) (vlerp q2 (or c-dst mid) beta) p1]))

(defn edge-control-points
  "Returns Bézier control points for :straight/:quadratic/:cubic/:bundled."
  [mode p0 p1 {:keys [curvature c-src c-dst]}]
  (let [h (max 0.0 (double (or curvature 0.0)))
        fr (edge-frame p0 p1)]
    (case mode
      :straight [p0 p1]
      :quadratic
      [p0 (vadd (:mid fr) (vmul (:n-out fr) (* (:len fr) h 0.65))) p1]
      :cubic (cubic-s-controls p0 p1 fr h)
      :bundled (bundled-controls p0 p1 (:mid fr) h c-src c-dst)
      [p0 p1])))

(defn sample-edge-curve
  "Samples mode Bézier curve into segs+1 3D points (2 points for :straight)."
  [mode p0 p1 {:keys [segments] :as opts}]
  (let [ctrls (edge-control-points mode p0 p1 opts)
        n (count ctrls)]
    (cond
      (= n 2) ctrls
      (= n 3) (let [[a b c] ctrls
                    s (max 1 (int (or segments 12)))]
                (mapv #(eval-quadratic a b c (/ (double %) s)) (range (inc s))))
      :else (let [[a b c d] ctrls
                  s (max 1 (int (or segments 16)))]
              (mapv #(eval-cubic a b c d (/ (double %) s)) (range (inc s)))))))

(defn compute-cluster-centroids
  "Computes mean [x y z] centroid vector per cluster id from pure coords."
  [coords clusters n-clusters]
  (let [nc (max 1 (int n-clusters))
        init (vec (repeat nc [0.0 0.0 0.0 0]))
        acc (reduce (fn [st idx]
                      (let [c (mod (int (nth clusters idx)) nc)
                            [x y z] (nth coords idx)
                            [sx sy sz cnt] (nth st c)]
                        (assoc st c [(+ sx (double x))
                                     (+ sy (double y))
                                     (+ sz (double z))
                                     (inc cnt)])))
                    init
                    (range (count coords)))]
    (mapv (fn [[sx sy sz cnt]]
            (let [d (double (max 1 cnt))]
              [(/ sx d) (/ sy d) (/ sz d)]))
          acc)))

#?(:cljs
   (defn- normalize-centroids-flat!
     [^js out ^js cnts nc]
     (dotimes [c nc]
       (let [n (aget cnts c)
             cb (* 3 c)]
         (when (pos? n)
           (aset out cb (/ (aget out cb) n))
           (aset out (+ cb 1) (/ (aget out (+ cb 1)) n))
           (aset out (+ cb 2) (/ (aget out (+ cb 2)) n)))))))

#?(:cljs
   (defn compute-centroids-flat
     "Computes stride-3 Float32Array cluster centroids from WebGL buffers."
     [^js xyz-f32 ^js clusters-u8 n-nodes n-clusters]
     (let [nc (max 1 (int n-clusters))
           out (js/Float32Array. (* 3 nc))
           cnts (js/Int32Array. nc)]
       (dotimes [i n-nodes]
         (let [c (mod (aget clusters-u8 i) nc)
               b (* 3 i)
               cb (* 3 c)]
           (aset cnts c (inc (aget cnts c)))
           (aset out cb (+ (aget out cb) (aget xyz-f32 b)))
           (aset out (+ cb 1) (+ (aget out (+ cb 1)) (aget xyz-f32 (+ b 1))))
           (aset out (+ cb 2) (+ (aget out (+ cb 2)) (aget xyz-f32 (+ b 2))))))
       (normalize-centroids-flat! out cnts nc)
       out)))

(defn- in-hull-box?
  [pts ctrls]
  (let [xs (mapv #(nth % 0) ctrls)
        ys (mapv #(nth % 1) ctrls)
        zs (mapv #(nth % 2) ctrls)
        lo-x (- (apply min xs) 1e-5)
        hi-x (+ (apply max xs) 1e-5)
        lo-y (- (apply min ys) 1e-5)
        hi-y (+ (apply max ys) 1e-5)
        lo-z (- (apply min zs) 1e-5)
        hi-z (+ (apply max zs) 1e-5)]
    (every? (fn [[x y z]]
              (and (<= lo-x x hi-x) (<= lo-y y hi-y) (<= lo-z z hi-z)))
            pts)))

(defn- polyline-length
  [pts]
  (reduce + 0.0 (map #(vlen (vsub %2 %1)) pts (rest pts))))

(defn- zero-curve-straight?
  [mode p0 p1 opts]
  (let [z0 (sample-edge-curve
            mode p0 p1 (assoc opts :curvature 0.0 :segments 4))
        denom (max 1 (dec (count z0)))]
    (every? true?
            (map-indexed
             (fn [i pt]
               (<= (vlen (vsub pt (vlerp p0 p1 (/ (double i) denom)))) 1e-5))
             z0))))

(defn check-bezier-invariants
  "Verifies endpoints, convex-hull bound, arc>=chord, finiteness & zero-curve."
  [mode p0 p1 opts]
  (let [ctrls (edge-control-points mode p0 p1 opts)
        pts (sample-edge-curve mode p0 p1 opts)
        chord (vlen (vsub p1 p0))
        arc (polyline-length pts)]
    {:endpoints-exact? (and (<= (vlen (vsub (first pts) p0)) 1e-5)
                            (<= (vlen (vsub (peek pts) p1)) 1e-5))
     :in-control-hull? (in-hull-box? pts ctrls)
     :arc-ge-chord? (>= (+ arc 1e-4) chord)
     :coords-finite? (every? #(every? p/finite? %) pts)
     :zero-curvature-straight? (zero-curve-straight? mode p0 p1 opts)}))
