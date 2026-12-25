(ns discovery.layouts.geo-mercator
  "Pure cross-platform (.cljc) Web Mercator projection, inverse, aspect-safe
   fit-bounds, signed polygon area, ear-clipping triangulation, and Andrew's
   monotone chain convex hull. Zero external deps (no earcut, no DOM)."
  (:require [discovery.platform :as p]))

(def max-mercator-lat
  "Web Mercator latitude clamp in degrees (~85.05112878)."
  85.05112878)

(defn- clamp-val
  [x lo hi]
  (max (double lo) (min (double hi) (double x))))

(defn- valid-pair?
  [pt]
  (and (sequential? pt)
       (>= (count pt) 2)
       (p/finite? (nth pt 0))
       (p/finite? (nth pt 1))))

(defn project
  "Projects [lon lat] degrees into Web Mercator unit coords [x y] (~[0..1]).
   Y increases northward so WebGL Y-up and SVG :y-flip? align naturally."
  [lon-lat]
  (if-not (valid-pair? lon-lat)
    [0.5 0.5]
    (let [lon (double (nth lon-lat 0))
          lat (clamp-val (nth lon-lat 1) (- max-mercator-lat) max-mercator-lat)
          x (+ 0.5 (/ lon 360.0))
          rad (* lat (/ p/pi 180.0))
          s (max 1e-12 (p/tan (+ p/quarter-pi (* 0.5 rad))))
          y (+ 0.5 (/ (p/log s) p/two-pi))]
      [x y])))

(defn unproject
  "Inverse Web Mercator mapping unit [x y] back to [lon lat] degrees."
  [xy]
  (if-not (valid-pair? xy)
    [0.0 0.0]
    (let [x (double (nth xy 0))
          y (double (nth xy 1))
          lon (clamp-val (* (- x 0.5) 360.0) -180.0 180.0)
          exp-arg (clamp-val (* (- y 0.5) p/two-pi) -100.0 100.0)
          rad (- (* 2.0 (p/atan2 (p/exp exp-arg) 1.0)) p/half-pi)
          lat (clamp-val (* rad (/ 180.0 p/pi))
                         (- max-mercator-lat) max-mercator-lat)]
      [lon lat])))

(defn- pts-equal?
  [[x0 y0] [x1 y1]]
  (and (<= (p/abs (- x0 x1)) 1e-12)
       (<= (p/abs (- y0 y1)) 1e-12)))

(defn clean-ring
  "Strips invalid entries, consecutive duplicates, and closing duplicate."
  [ring]
  (if-not (sequential? ring)
    []
    (let [pts (reduce (fn [acc pt]
                        (if (valid-pair? pt)
                          (let [p2 [(double (nth pt 0)) (double (nth pt 1))]]
                            (if (and (seq acc) (pts-equal? (peek acc) p2))
                              acc
                              (conj acc p2)))
                          acc))
                      []
                      ring)]
      (if (and (>= (count pts) 2) (pts-equal? (first pts) (peek pts)))
        (pop pts)
        pts))))

(defn- ring-norm-pts
  [pts]
  (let [min-x (reduce min (map first pts))
        max-x (reduce max (map first pts))
        min-y (reduce min (map second pts))
        max-y (reduce max (map second pts))
        cx (+ (* 0.5 min-x) (* 0.5 max-x))
        cy (+ (* 0.5 min-y) (* 0.5 max-y))
        m (reduce (fn [a [x y]]
                    (max a (p/abs (- x cx)) (p/abs (- y cy))))
                  0.0 pts)]
    (if (and (p/finite? m) (pos? m))
      [m (mapv (fn [[x y]] [(/ (- x cx) m) (/ (- y cy) m)]) pts)]
      [0.0 pts])))

(defn- raw-shoelace
  [pts]
  (let [n (count pts)]
    (if (< n 3)
      0.0
      (* 0.5
         (reduce (fn [acc i]
                   (let [[x0 y0] (nth pts i)
                         [x1 y1] (nth pts (mod (inc i) n))]
                     (+ acc (- (* x0 y1) (* x1 y0)))))
                 0.0
                 (range n))))))

(defn polygon-area
  "Computes signed shoelace area (+ for CCW, - for CW)."
  [ring]
  (let [pts (clean-ring ring)]
    (if (< (count pts) 3)
      0.0
      (let [[m norm-pts] (ring-norm-pts pts)]
        (if (zero? m) 0.0 (* (raw-shoelace norm-pts) m m))))))

(defn- ensure-ccw-pair
  [pts norm-pts]
  (if (neg? (raw-shoelace norm-pts))
    [(vec (rseq pts)) (vec (rseq norm-pts))]
    [pts norm-pts]))

(defn- cross2d
  [[ax ay] [bx by] [cx cy]]
  (- (* (- bx ax) (- cy ay))
     (* (- by ay) (- cx ax))))

(defn- point-in-tri?
  [p a b c]
  (let [c1 (cross2d a b p)
        c2 (cross2d b c p)
        c3 (cross2d c a p)
        eps -1e-12]
    (and (>= c1 eps) (>= c2 eps) (>= c3 eps))))

(defn- ear-at?
  [pts idxs pos strict?]
  (let [m (count idxs)
        ia (nth idxs (mod (+ pos m -1) m))
        ib (nth idxs pos)
        ic (nth idxs (mod (inc pos) m))
        a (nth pts ia)
        b (nth pts ib)
        c (nth pts ic)
        cr (cross2d a b c)]
    (if (if strict? (<= cr 1e-12) (< cr -1e-12))
      false
      (not-any? (fn [k]
                  (let [ik (nth idxs k)]
                    (and (not= ik ia) (not= ik ib) (not= ik ic)
                         (point-in-tri? (nth pts ik) a b c))))
                (range m)))))

(defn- find-ear-pos
  [pts idxs strict?]
  (first (filter #(ear-at? pts idxs % strict?) (range (count idxs)))))

(defn- remove-idx-at
  [v pos]
  (into (subvec v 0 pos) (subvec v (inc pos))))

(defn- clip-step
  [pts idxs tris]
  (let [m (count idxs)
        pos (or (find-ear-pos pts idxs true)
                (find-ear-pos pts idxs false))]
    (when pos
      (let [ia (nth idxs (mod (+ pos m -1) m))
            ib (nth idxs pos)
            ic (nth idxs (mod (inc pos) m))
            cr (cross2d (nth pts ia) (nth pts ib) (nth pts ic))]
        [(remove-idx-at idxs pos)
         (if (> (p/abs cr) 1e-12) (conj tris [ia ib ic]) tris)]))))

(defn- clip-loop
  [pts]
  (let [n (count pts)
        max-iters (max 16 (* 4 n n))]
    (loop [idxs (vec (range n))
           tris []
           iters 0]
      (let [m (count idxs)]
        (cond
          (or (< m 3) (>= iters max-iters)) tris
          (= m 3) (let [[a b c] (mapv #(nth pts %) idxs)]
                    (if (> (p/abs (cross2d a b c)) 1e-12)
                      (conj tris idxs) tris))
          :else (if-let [[idxs* tris*] (clip-step pts idxs tris)]
                  (recur idxs* tris* (inc iters))
                  tris))))))

(defn triangulate-ring-indexed
  "Ear-clips a simple 2D ring (CW or CCW) into {:points CCW :indices [[i j k]]}.
   Returns empty vectors for degenerate (< 3 pts or zero area) rings."
  [ring]
  (let [cleaned (clean-ring ring)]
    (if (< (count cleaned) 3)
      {:points [] :indices []}
      (let [[m norm-pts] (ring-norm-pts cleaned)]
        (if (or (zero? m) (< (p/abs (raw-shoelace norm-pts)) 1e-12))
          {:points [] :indices []}
          (let [[ccw norm-ccw] (ensure-ccw-pair cleaned norm-pts)]
            {:points ccw :indices (clip-loop norm-ccw)}))))))

(defn triangulate-ring
  "Ear-clips a simple 2D ring into triangle triples."
  [ring]
  (let [{:keys [points indices]} (triangulate-ring-indexed ring)]
    (mapv (fn [[a b c]] [(nth points a) (nth points b) (nth points c)])
          indices)))

(defn- ring-bounds
  [rings]
  (let [pts (mapcat identity rings)]
    (if (empty? pts)
      nil
      (reduce (fn [{:keys [min-x max-x min-y max-y]} [x y]]
                {:min-x (min min-x x) :max-x (max max-x x)
                 :min-y (min min-y y) :max-y (max max-y y)})
              {:min-x ##Inf :max-x ##-Inf :min-y ##Inf :max-y ##-Inf}
              pts))))

(defn- safe-pad
  [raw]
  (if (p/finite? raw) (clamp-val raw 0.0 0.4) 0.06))

(defn- project-rings
  [rings proj?]
  (mapv (fn [r]
          (let [pts (if (sequential? r) (filter valid-pair? r) [])]
            (mapv #(if proj?
                     (project %)
                     [(double (nth % 0)) (double (nth % 1))])
                  pts)))
        (if (sequential? rings) rings [])))

(defn- fit-axis-scale
  [sx sy inner]
  (cond
    (and (<= sx 1e-12) (<= sy 1e-12)) 0.0
    (<= sx 1e-12) (/ inner sy)
    (<= sy 1e-12) (/ inner sx)
    :else (min (/ inner sx) (/ inner sy))))

(defn- apply-fit-bounds
  [src-rings b pad]
  (let [inner (- 1.0 (* 2.0 pad))
        max-abs (reduce max 1.0 [(p/abs (:min-x b)) (p/abs (:max-x b))
                                 (p/abs (:min-y b)) (p/abs (:max-y b))])
        inv (if (and (p/finite? max-abs) (pos? max-abs)) (/ 1.0 max-abs) 1.0)
        nx0 (* (:min-x b) inv) nx1 (* (:max-x b) inv)
        ny0 (* (:min-y b) inv) ny1 (* (:max-y b) inv)
        n-scale (fit-axis-scale (- nx1 nx0) (- ny1 ny0) inner)
        ox (- 0.5 (* 0.5 (+ nx0 nx1) n-scale))
        oy (- 0.5 (* 0.5 (+ ny0 ny1) n-scale))
        xform (fn [[x y]] [(+ ox (* (* x inv) n-scale))
                           (+ oy (* (* y inv) n-scale))])]
    {:rings (mapv #(mapv xform %) src-rings)
     :scale (* n-scale inv) :offset [ox oy] :bounds b}))

(defn fit-bounds
  "Projects (when :project? true, default) and aspect-fits rings into
   [pad .. 1-pad]. Handles empty, singleton, and zero-span rings safely."
  ([rings] (fit-bounds rings {}))
  ([rings opts]
   (let [pad (safe-pad (or (:pad opts) 0.06))
         src-rings (project-rings rings (not (false? (:project? opts))))
         b (ring-bounds src-rings)]
     (if-not b
       {:rings [] :scale 1.0 :offset [0.5 0.5]
        :bounds {:min-x 0.0 :max-x 0.0 :min-y 0.0 :max-y 0.0}}
       (apply-fit-bounds src-rings b pad)))))

(defn- hull-chain
  [pts]
  (reduce (fn [st pt]
            (loop [s st]
              (if (and (>= (count s) 2)
                       (<= (cross2d (nth s (- (count s) 2)) (peek s) pt) 0.0))
                (recur (pop s))
                (conj s pt))))
          []
          pts))

(defn convex-hull
  "Computes CCW convex hull via Andrew's monotone chain (pure .cljc)."
  [pts]
  (let [raw (if (sequential? pts) (filter valid-pair? pts) [])
        valid (distinct (map (fn [pt] [(double (nth pt 0))
                                       (double (nth pt 1))]) raw))
        sorted (vec (sort valid))]
    (if (<= (count sorted) 2)
      sorted
      (let [lower (hull-chain sorted)
            upper (hull-chain (rseq sorted))]
        (into (pop lower) (pop upper))))))
