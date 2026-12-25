(ns discovery.render.webgl-geom
  "Thin Three.js BufferGeometry builders for Wave 2 IR marks:
   thick polylines, cubic/quadratic Bezier ribbons (2D/3D), ear-clipped
   polygons (flat or extruded), and annular arc sectors (flat or extruded).
   Zero SVGLoader, zero DOM scraping, zero external deps (no earcut)."
  (:require ["three" :as THREE]
            [discovery.layouts.geo-mercator :as geo]
            [discovery.platform :as p]))

(defn- safe-num
  [v fallback]
  (if (and (number? v) (js/Number.isFinite (double v)))
    (double v)
    (double fallback)))

(defn- safe-pt3
  [pt]
  (if (sequential? pt)
    [(safe-num (nth pt 0 0.0) 0.0)
     (safe-num (nth pt 1 0.0) 0.0)
     (safe-num (nth pt 2 0.0) 0.0)]
    [0.0 0.0 0.0]))

(defn- set3!
  [arr base a b c]
  (aset arr base a)
  (aset arr (+ base 1) b)
  (aset arr (+ base 2) c))

(defn- make-buffer-geom
  [positions indices normals]
  (let [geom (THREE/BufferGeometry.)]
    (.setAttribute geom "position" (THREE/BufferAttribute. positions 3))
    (when normals
      (.setAttribute geom "normal" (THREE/BufferAttribute. normals 3)))
    (when indices
      (.setIndex geom (THREE/BufferAttribute. indices 1)))
    (when-not normals
      (.computeVertexNormals geom))
    geom))

(defn- dedup-line-pts
  [pts]
  (reduce (fn [acc pt]
            (let [[x y z] (safe-pt3 pt)]
              (if (empty? acc)
                [[x y z]]
                (let [[px py pz] (peek acc)
                      d (js/Math.hypot (- x px) (- y py) (- z pz))]
                  (if (> d 1e-7) (conj acc [x y z]) acc)))))
          []
          (if (sequential? pts) pts [])))

(defn- seg-perp-2d
  [[ax ay] [bx by]]
  (let [dx (- (safe-num bx 0.0) (safe-num ax 0.0))
        dy (- (safe-num by 0.0) (safe-num ay 0.0))
        len (js/Math.hypot dx dy)]
    (if (and (js/Number.isFinite len) (> len 1e-8))
      [(/ (- dy) len) (/ dx len)]
      [0.0 1.0])))

(defn- miter-normal
  [pts i]
  (let [n (count pts)
        [px py] (if (pos? i)
                  (seg-perp-2d (nth pts (dec i)) (nth pts i)) [0.0 0.0])
        [nx ny] (if (< i (dec n))
                  (seg-perp-2d (nth pts i) (nth pts (inc i))) [0.0 0.0])
        sx (cond (zero? i) nx (= i (dec n)) px :else (+ px nx))
        sy (cond (zero? i) ny (= i (dec n)) py :else (+ py ny))
        len (js/Math.hypot sx sy)]
    (if (and (js/Number.isFinite len) (> len 1e-6))
      (let [mx (/ sx len) my (/ sy len)
            rx (if (< i (dec n)) nx px) ry (if (< i (dec n)) ny py)
            sc (min 2.0 (/ 1.0 (max 0.5 (+ (* mx rx) (* my ry)))))]
        [(* mx sc) (* my sc)])
      (if (< i (dec n)) [nx ny] [px py]))))

(defn- write-polyline-buffers!
  [clean pos nrm idx hw]
  (let [n (count clean)]
    (dotimes [i n]
      (let [[x y z] (nth clean i)
            [mx my] (miter-normal clean i)
            b (* i 6)]
        (set3! pos b (- x (* mx hw)) (- y (* my hw)) z)
        (set3! pos (+ b 3) (+ x (* mx hw)) (+ y (* my hw)) z)
        (aset nrm (+ b 2) 1.0)
        (aset nrm (+ b 5) 1.0)))
    (dotimes [i (dec n)]
      (let [v (* i 2)
            o (* i 6)]
        (set3! idx o v (+ v 2) (+ v 1))
        (set3! idx (+ o 3) (+ v 1) (+ v 2) (+ v 3))))))

(defn build-thick-polyline-geom
  "Builds a flat triangle-strip thick polyline BufferGeometry."
  ([pts width] (build-thick-polyline-geom pts width {}))
  ([pts width _opts]
   (let [clean (dedup-line-pts pts)
         n (count clean)
         hw (* 0.5 (max 0.001 (safe-num width 0.02)))]
     (when (>= n 2)
       (let [pos (js/Float32Array. (* n 6))
             nrm (js/Float32Array. (* n 6))
             idx (js/Uint32Array. (* (dec n) 6))]
         (write-polyline-buffers! clean pos nrm idx hw)
         (make-buffer-geom pos idx nrm))))))

(defn- eval-cubic-3d
  [[x0 y0 z0] [x1 y1 z1] [x2 y2 z2] [x3 y3 z3] t]
  (let [u (- 1.0 t)
        a (* u u u)
        b (* 3.0 u u t)
        c (* 3.0 u t t)
        d (* t t t)]
    [(+ (* a x0) (* b x1) (* c x2) (* d x3))
     (+ (* a y0) (* b y1) (* c y2) (* d y3))
     (+ (* a z0) (* b z1) (* c z2) (* d z3))]))

(defn- ribbon-sample-pair
  [s0 s1 t0 t1 mode center segs]
  (let [p0 (safe-pt3 s0) p1 (safe-pt3 s1)
        q0 (safe-pt3 t0) q1 (safe-pt3 t1)
        ctr (safe-pt3 center)
        [sx0 sy0 sz0] p0 [sx1 sy1 sz1] p1
        [tx0 ty0 tz0] q0 [tx1 ty1 tz1] q1
        mx (+ (* 0.5 sx0) (* 0.5 tx0))
        mx1 (+ (* 0.5 sx1) (* 0.5 tx1))
        [c1 c2 d1 d2] (if (= mode :chord)
                        [ctr ctr ctr ctr]
                        [[mx sy0 sz0] [mx ty0 tz0]
                         [mx1 sy1 sz1] [mx1 ty1 tz1]])]
    (mapv (fn [i]
            (let [t (/ (double i) (double segs))]
              [(eval-cubic-3d p0 c1 c2 q0 t)
               (eval-cubic-3d p1 d1 d2 q1 t)]))
          (range (inc segs)))))

(defn- write-ribbon-ring-verts!
  [pos pairs n z-off]
  (dotimes [i n]
    (let [[[x0 y0 z0] [x1 y1 z1]] (nth pairs i)
          b (* i 6)]
      (set3! pos b x0 y0 (+ z0 z-off))
      (set3! pos (+ b 3) x1 y1 (+ z1 z-off)))))

(defn- write-ribbon-top-idx!
  [idx base segs offset flip?]
  (dotimes [i segs]
    (let [v (+ offset (* i 2))
          o (+ base (* i 6))]
      (if flip?
        (do (set3! idx o v (+ v 2) (+ v 1))
            (set3! idx (+ o 3) (+ v 1) (+ v 2) (+ v 3)))
        (do (set3! idx o v (+ v 1) (+ v 2))
            (set3! idx (+ o 3) (+ v 1) (+ v 3) (+ v 2)))))))

(defn- write-ribbon-side-idx!
  [idx base segs n2]
  (dotimes [i segs]
    (let [t0 (* i 2) t1 (+ t0 2)
          b0 (+ n2 t0) b1 (+ n2 t1)
          o0 (+ base (* i 12)) o1 (+ o0 6)
          te0 (inc t0) te1 (inc t1)
          be0 (+ n2 te0) be1 (+ n2 te1)]
      (set3! idx o0 t0 b0 t1)
      (set3! idx (+ o0 3) b0 b1 t1)
      (set3! idx o1 te0 te1 be0)
      (set3! idx (+ o1 3) te1 be1 be0))))

(defn- build-ribbon-from-pairs
  [pairs segs d]
  (let [extrude? (> d 0.002)
        n (count pairs) n2 (* n 2)
        pos (js/Float32Array. (* (if extrude? 2 1) n 6))
        idx (js/Uint32Array. (* segs (if extrude? 24 6)))]
    (write-ribbon-ring-verts! pos pairs n (if extrude? d 0.0))
    (write-ribbon-top-idx! idx 0 segs 0 true)
    (when extrude?
      (write-ribbon-ring-verts! (.subarray pos (* n 6)) pairs n 0.0)
      (write-ribbon-top-idx! idx (* segs 6) segs n2 false)
      (write-ribbon-side-idx! idx (* segs 12) segs n2))
    (make-buffer-geom pos idx nil)))

(defn build-bezier-ribbon-geom
  "Builds a cubic/chord Bezier ribbon strip BufferGeometry (optional depth)."
  ([s0 s1 t0 t1] (build-bezier-ribbon-geom s0 s1 t0 t1 {}))
  ([s0 s1 t0 t1 {:keys [mode center segments depth]
                 :or {mode :sankey center [0.0 0.0 0.0]
                      segments 20 depth 0.0}}]
   (let [segs (max 4 (int (safe-num segments 20)))
         d (max 0.0 (safe-num depth 0.0))]
     (build-ribbon-from-pairs
      (ribbon-sample-pair s0 s1 t0 t1 mode center segs) segs d))))

(defn- write-poly-top!
  [pos pts z]
  (dotimes [i (count pts)]
    (let [[x y] (nth pts i)
          b (* i 3)]
      (set3! pos b x y z))))

(defn- write-poly-tris!
  [idx tris base offset flip?]
  (dotimes [i (count tris)]
    (let [[a b c] (nth tris i)
          o (+ base (* i 3))]
      (set3! idx o (+ offset a) (+ offset (if flip? c b))
             (+ offset (if flip? b c))))))

(defn- write-poly-sides!
  [pos idx pts z depth v-off i-off]
  (let [n (count pts)]
    (dotimes [i n]
      (let [[x0 y0] (nth pts i)
            [x1 y1] (nth pts (mod (inc i) n))
            vb (* (+ v-off (* i 4)) 3)
            ib (+ i-off (* i 6))
            v (+ v-off (* i 4))]
        (set3! pos vb x0 y0 z)
        (set3! pos (+ vb 3) x1 y1 z)
        (set3! pos (+ vb 6) x1 y1 (+ z depth))
        (set3! pos (+ vb 9) x0 y0 (+ z depth))
        (set3! idx ib v (+ v 1) (+ v 2))
        (set3! idx (+ ib 3) v (+ v 2) (+ v 3))))))

(defn- build-poly-buffers
  [points indices zv dv]
  (let [n (count points) nt (count indices)
        extrude? (> dv 0.002)
        v-cnt (if extrude? (+ (* 2 n) (* 4 n)) n)
        i-cnt (if extrude? (+ (* 6 nt) (* 6 n)) (* 3 nt))
        pos (js/Float32Array. (* 3 v-cnt))
        idx (js/Uint32Array. i-cnt)]
    (write-poly-top! pos points (if extrude? (+ zv dv) zv))
    (write-poly-tris! idx indices 0 0 false)
    (when extrude?
      (write-poly-top! (.subarray pos (* 3 n)) points zv)
      (write-poly-tris! idx indices (* 3 nt) n true)
      (write-poly-sides! pos idx points zv dv (* 2 n) (* 6 nt)))
    (make-buffer-geom pos idx nil)))

(defn build-polygon-geom
  "Builds an ear-clipped polygon BufferGeometry via pure geo-mercator solver.
   Supports optional 3D extrusion depth with separate side quads."
  ([pts] (build-polygon-geom pts {}))
  ([pts {:keys [z depth] :or {z 0.0 depth 0.0}}]
   (let [raw (if (sequential? pts) pts [])
         ring2d (vec (keep (fn [pt]
                             (when (sequential? pt)
                               [(safe-num (nth pt 0 0.0) 0.0)
                                (safe-num (nth pt 1 0.0) 0.0)]))
                           raw))
         {:keys [points indices]} (geo/triangulate-ring-indexed ring2d)]
     (when (seq indices)
       (build-poly-buffers points indices (safe-num z 0.0)
                           (max 0.0 (safe-num depth 0.0)))))))

(defn- arc-strip-pairs
  [ri ro lo span segs]
  (mapv (fn [i]
          (let [a (+ lo (* (/ (double i) (double segs)) span))
                ca (js/Math.cos a)
                sa (js/Math.sin a)]
            [[(* ro ca) (* ro sa) 0.0]
             [(* ri ca) (* ri sa) 0.0]]))
        (range (inc segs))))

(defn- write-arc-end-caps!
  [idx base n2]
  (let [t0 0 t1 1 b0 n2 b1 (inc n2)
        tn (- n2 2) tn1 (dec n2) bn (+ n2 tn) bn1 (+ n2 tn1)]
    (set3! idx base t1 b1 t0)
    (set3! idx (+ base 3) b1 b0 t0)
    (set3! idx (+ base 6) tn bn tn1)
    (set3! idx (+ base 9) bn bn1 tn1)))

(defn- build-arc-from-pairs
  [pairs segs d full?]
  (let [extrude? (> d 0.002)
        n (count pairs) n2 (* n 2)
        cap-i (if (and extrude? (not full?)) 12 0)
        pos (js/Float32Array. (* (if extrude? 2 1) n 6))
        idx (js/Uint32Array. (+ (* segs (if extrude? 24 6)) cap-i))]
    (write-ribbon-ring-verts! pos pairs n (if extrude? d 0.0))
    (write-ribbon-top-idx! idx 0 segs 0 true)
    (when extrude?
      (write-ribbon-ring-verts! (.subarray pos (* n 6)) pairs n 0.0)
      (write-ribbon-top-idx! idx (* segs 6) segs n2 false)
      (write-ribbon-side-idx! idx (* segs 12) segs n2)
      (when-not full?
        (write-arc-end-caps! idx (* segs 24) n2)))
    (make-buffer-geom pos idx nil)))

(defn- arc-sweep
  [a0 a1]
  (let [s0 (safe-num a0 0.0)
        s1 (safe-num a1 0.0)
        raw-d (- s1 s0)
        abs-d (if (js/Number.isFinite raw-d) (js/Math.abs raw-d) p/two-pi)
        span (min p/two-pi abs-d)
        full? (>= span (- p/two-pi 1e-6))
        lo (cond full? 0.0 (>= s1 s0) s0 :else (- s0 span))]
    [lo span full?]))

(defn build-arc-geom
  "Builds an annular sector or pie wedge BufferGeometry via O(n) quad strip.
   Clamps sweep to [0, 2*pi] so full-circle arcs have zero keyhole seam."
  ([r-inner r-outer a0 a1] (build-arc-geom r-inner r-outer a0 a1 {}))
  ([r-inner r-outer a0 a1 {:keys [segments depth]
                           :or {segments 24 depth 0.0}}]
   (let [ro (max 0.0 (safe-num r-outer 0.25))
         ri (max 0.0 (min ro (safe-num r-inner 0.0)))
         [lo span full?] (arc-sweep a0 a1)
         segs (max 4 (int (safe-num segments 24)))
         d (max 0.0 (safe-num depth 0.0))]
     (when (and (pos? ro) (> span 1e-6))
       (build-arc-from-pairs
        (arc-strip-pairs ri ro lo span segs)
        segs d full?)))))
