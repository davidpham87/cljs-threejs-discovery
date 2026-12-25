(ns discovery.layouts.kde2d
  "Pure cross-platform (.cljc) 2D Gaussian Kernel Density Estimation (KDE)
   grid evaluation and marching-squares contour extraction in [0..1] space."
  (:require [discovery.platform :as p]))

(defn- clamp01
  [x]
  (if-not (p/finite? x) 0.0 (max 0.0 (min 1.0 (double x)))))

(defn- sample-std
  [vals]
  (let [n (count vals)]
    (if (< n 2)
      0.0
      (let [mu (/ (reduce + 0.0 vals) (double n))
            ss (reduce (fn [a v] (let [d (- v mu)] (+ a (* d d)))) 0.0 vals)]
        (p/sqrt (/ ss (double (dec n))))))))

(defn- normalize-domain
  [dom fallback]
  (if (and (sequential? dom)
           (= 2 (count dom))
           (p/finite? (first dom))
           (p/finite? (second dom)))
    (let [a (double (first dom))
          b (double (second dom))
          lo (min a b)
          hi (max a b)]
      (if (< (- hi lo) 1e-6)
        [(- lo 0.5) (+ hi 0.5)]
        [lo hi]))
    fallback))

(defn silverman-bw-1d
  "Computes 1D Silverman bandwidth with safe floor for empty/zero-var axes."
  [vals dom]
  (let [[d0 d1] (normalize-domain dom [0.0 1.0])
        fvals (vec (filter p/finite? vals))
        span (max 1e-6 (- (double d1) (double d0)))
        n (max 1 (count fvals))
        sd (sample-std fvals)
        raw (* 1.06 sd (p/pow (double n) -0.2))]
    (if (and (p/finite? raw) (pos? raw))
      (max (* 0.04 span) raw)
      (* 0.12 span))))

(defn- valid-points
  [pts]
  (vec (keep (fn [pt]
               (let [x (if (map? pt) (:x pt) (nth pt 0 nil))
                     y (if (map? pt) (:y pt) (nth pt 1 nil))]
                 (when (and (p/finite? x) (p/finite? y))
                   [(double x) (double y)])))
             pts)))

(defn- domain-pair
  [vals fallback]
  (if (empty? vals)
    fallback
    (let [lo (reduce min vals)
          hi (reduce max vals)]
      (if (< (- hi lo) 1e-6)
        [(- lo 0.5) (+ hi 0.5)]
        [lo hi]))))

(defn- kde-cell-val
  [pts x y inv-bx inv-by norm]
  (if (empty? pts)
    0.0
    (* norm
       (reduce (fn [acc [px py]]
                 (let [dx (* (- x px) inv-bx)
                       dy (* (- y py) inv-by)]
                   (+ acc (p/exp (* -0.5 (+ (* dx dx) (* dy dy)))))))
               0.0
               pts))))

(defn- eval-grid-rows
  [pts nx ny [x0 x1] [y0 y1] bx by]
  (let [inv-bx (/ 1.0 bx)
        inv-by (/ 1.0 by)
        norm (/ 1.0 (* (max 1 (count pts)) p/two-pi bx by))
        sx (/ (- x1 x0) (double (dec nx)))
        sy (/ (- y1 y0) (double (dec ny)))]
    (mapv (fn [iy]
            (let [y (+ y0 (* iy sy))]
              (mapv (fn [ix]
                      (kde-cell-val pts (+ x0 (* ix sx)) y inv-bx inv-by norm))
                    (range nx))))
          (range ny))))

(defn- safe-grid-dim
  [v]
  (if (p/finite? v) (int (max 4.0 (min 256.0 (double v)))) 24))

(defn- safe-bw-scale
  [v]
  (if (p/finite? v) (max 0.25 (min 4.0 (double v))) 1.0))

(defn compute-grid
  "Computes a 2D Gaussian KDE density grid map over pts.
   opts: {:nx 24 :ny 24 :domain-x [min max] :domain-y [min max] :bw-scale 1.0}"
  ([pts] (compute-grid pts {}))
  ([pts {:keys [nx ny domain-x domain-y bw-scale]}]
   (let [vpts (valid-points pts)
         gx (safe-grid-dim nx)
         gy (safe-grid-dim ny)
         dx (normalize-domain domain-x
                              (domain-pair (map first vpts) [0.0 1.0]))
         dy (normalize-domain domain-y
                              (domain-pair (map second vpts) [0.0 1.0]))
         sc (safe-bw-scale bw-scale)
         bx (* sc (silverman-bw-1d (map first vpts) dx))
         by (* sc (silverman-bw-1d (map second vpts) dy))
         rows (eval-grid-rows vpts gx gy dx dy bx by)
         max-d (reduce max 0.0 (map #(reduce max 0.0 %) rows))]
     {:grid/nx gx :grid/ny gy :grid/domain-x dx :grid/domain-y dy
      :grid/bw-x bx :grid/bw-y by :grid/values rows
      :grid/max-density max-d :grid/point-count (count vpts)})))

(defn- interp-edge
  [x0 y0 v0 x1 y1 v1 thr]
  (let [dv (- v1 v0)
        t (if (< (p/abs dv) 1e-12) 0.5 (clamp01 (/ (- thr v0) dv)))]
    [(+ x0 (* t (- x1 x0))) (+ y0 (* t (- y1 y0)))]))

(defn- cell-edge-pts
  [ix iy nx ny vbl vbr vtr vtl thr]
  (let [dnx (double (dec nx))
        dny (double (dec ny))
        x0 (/ (double ix) dnx) x1 (/ (double (inc ix)) dnx)
        y0 (/ (double iy) dny) y1 (/ (double (inc iy)) dny)]
    {:bottom (interp-edge x0 y0 vbl x1 y0 vbr thr)
     :right (interp-edge x1 y0 vbr x1 y1 vtr thr)
     :top (interp-edge x0 y1 vtl x1 y1 vtr thr)
     :left (interp-edge x0 y0 vbl x0 y1 vtl thr)}))

(def ^:private ms-edge-table
  {1 [[:left :bottom]]
   2 [[:bottom :right]]
   3 [[:left :right]]
   4 [[:right :top]]
   5 [[:left :top] [:bottom :right]]
   6 [[:bottom :top]]
   7 [[:left :top]]
   8 [[:left :top]]
   9 [[:bottom :top]]
   10 [[:left :bottom] [:right :top]]
   11 [[:right :top]]
   12 [[:left :right]]
   13 [[:bottom :right]]
   14 [[:left :bottom]]})

(defn- cell-segments
  [rows nx ny ix iy thr]
  (let [r0 (nth rows iy)
        r1 (nth rows (inc iy))
        vbl (nth r0 ix) vbr (nth r0 (inc ix))
        vtr (nth r1 (inc ix)) vtl (nth r1 ix)
        mask (+ (if (>= vbl thr) 1 0) (if (>= vbr thr) 2 0)
                (if (>= vtr thr) 4 0) (if (>= vtl thr) 8 0))]
    (when-let [pairs (get ms-edge-table mask)]
      (let [pts (cell-edge-pts ix iy nx ny vbl vbr vtr vtl thr)]
        (mapv (fn [[a b]] [(get pts a) (get pts b)]) pairs)))))

(defn- pt-key
  [[x y]]
  [(p/round (* x 1e5)) (p/round (* y 1e5))])

(defn- match-seg
  [head-k tail-k idx [a b]]
  (let [ak (pt-key a)
        bk (pt-key b)]
    (cond
      (= tail-k ak) [:tail idx b]
      (= tail-k bk) [:tail idx a]
      (= head-k ak) [:head idx b]
      (= head-k bk) [:head idx a]
      :else nil)))

(defn- extend-chain
  [chain remaining]
  (let [head-k (pt-key (first chain))
        tail-k (pt-key (peek chain))
        hit (some (fn [[idx seg]] (match-seg head-k tail-k idx seg))
                  (map-indexed vector remaining))]
    (when hit
      (let [[side idx next-pt] hit
            rest-segs (into (subvec remaining 0 idx)
                            (subvec remaining (inc idx)))]
        [(if (= side :tail)
           (conj chain next-pt)
           (into [next-pt] chain))
         rest-segs]))))

(defn- chain-segments
  [segs]
  (loop [rem-segs (vec segs)
         chains []]
    (if (empty? rem-segs)
      chains
      (let [[p0 p1] (first rem-segs)
            tail (subvec rem-segs 1)
            [ch rem*] (loop [c [p0 p1] r tail]
                        (if-let [[c2 r2] (extend-chain c r)]
                          (recur c2 r2)
                          [c r]))]
        (recur rem* (conj chains ch))))))

(defn- level-contour
  [values nx ny max-density lvl]
  (when (and (p/finite? lvl) (< 0.0 (double lvl) 1.0))
    (let [f (double lvl)
          thr (* f max-density)
          segs (vec (for [iy (range (dec ny))
                          ix (range (dec nx))
                          s (or (cell-segments values nx ny ix iy thr) [])]
                      s))]
      (when (seq segs)
        {:contour/level f
         :contour/threshold thr
         :contour/segments segs
         :contour/polylines (chain-segments segs)}))))

(defn extract-contours
  "Extracts normalized [0..1] marching-squares contour polylines at relative
   density fractions in levels (e.g. [0.2 0.45 0.7])."
  [grid levels]
  (let [{:grid/keys [nx ny values max-density]} grid]
    (if (or (not (p/finite? max-density))
            (<= (double max-density) 1e-12))
      []
      (vec (keep #(level-contour values nx ny (double max-density) %)
                 levels)))))
