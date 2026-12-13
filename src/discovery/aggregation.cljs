(ns discovery.aggregation
  "Pure ClojureScript unit aggregation and adaptive Grid/Radial facet engine.
   Transforms discrete observations into stacked equal-footprint shape tokens
   and non-overlapping spatial cells. Zero Three.js, React, or DOM imports."
  (:require [discovery.math :as m]))

(def shape-specs
  "Physical geometry descriptors for unit tokens with matched ~0.23 u^2 area."
  {:disc {:shape/id :disc
          :shape/label "Disc"
          :shape/radius 0.27
          :shape/sides 28
          :shape/yaw 0.0
          :shape/footprint-area (* m/pi 0.27 0.27)
          :shape/diameter 0.54}
   :square {:shape/id :square
            :shape/label "Square"
            :shape/width 0.48
            :shape/sides 4
            :shape/yaw 0.0
            :shape/footprint-area (* 0.48 0.48)
            :shape/diameter 0.679}
   :octagon {:shape/id :octagon
             :shape/label "Octagon"
             :shape/radius 0.285
             :shape/sides 8
             :shape/yaw (/ m/pi 8.0)
             :shape/footprint-area (* 2.0 js/Math.SQRT2 0.285 0.285)
             :shape/diameter 0.57}})

(def default-radial-threshold 120.0)
(def default-radial-cell-threshold 17)
(def ^:private grid-step 1.45)
(def ^:private pad-top-y 0.08)
(def ^:private base-unit-h 0.14)
(def ^:private base-gap 0.030)
(def ^:private max-world-h 3.8)
(def ^:private radial-pad 1.15)

(defn resolve-layout-mode
  "Resolves requested layout mode (:auto | :grid | :radial) from aggregate
   total size and active cell count."
  [layout-mode grand-total cell-count & [opts]]
  (let [r-thr (double (or (:radial-threshold opts) default-radial-threshold))
        c-thr (long (or (:radial-cell-threshold opts)
                        default-radial-cell-threshold))]
    (case layout-mode
      :grid :grid
      :radial :radial
      (if (or (> (double grand-total) r-thr)
              (>= (long cell-count) c-thr))
        :radial
        :grid))))

(defn obs-weight
  "Returns 1.0 in :count mode or positive weighted contribution in :sum mode."
  [obs metric weight-field]
  (if (= metric :count)
    1.0
    (max 0.1 (double (or (get obs weight-field) 1.0)))))

(defn- effective-axis-order
  [dim dim-order]
  (if (or (nil? dim) (= dim :none))
    [:all]
    (vec dim-order)))

(defn- axis-value
  [obs dim]
  (if (or (nil? dim) (= dim :none))
    :all
    (get obs dim)))

(defn- cell-keyword
  [col-val row-val]
  (keyword (str (name col-val) "--" (name row-val))))

(defn- build-cell
  [c-val r-val c-idx r-idx cell-obs metric weight-field]
  (let [ws (mapv #(obs-weight % metric weight-field) cell-obs)]
    {:cell/id (cell-keyword c-val r-val)
     :cell/col c-val
     :cell/row r-val
     :cell/col-idx c-idx
     :cell/row-idx r-idx
     :cell/obs (vec cell-obs)
     :cell/weights ws
     :cell/count (count cell-obs)
     :cell/total (reduce + 0.0 ws)}))

(defn group-observations
  "Groups observations across column and row dimensions into ordered cells."
  [observations {:keys [col-dim row-dim col-order row-order
                        metric weight-field]}]
  (let [cols (effective-axis-order col-dim col-order)
        rows (effective-axis-order row-dim row-order)
        grouped (group-by (fn [o]
                            [(axis-value o col-dim) (axis-value o row-dim)])
                          observations)]
    (vec
     (for [[r-idx r-val] (map-indexed vector rows)
           [c-idx c-val] (map-indexed vector cols)]
       (build-cell c-val r-val c-idx r-idx
                   (get grouped [c-val r-val] []) metric weight-field)))))

(defn- grid-axis-headers
  [vals dim-labels axis-key]
  (let [n (count vals)
        half (* 0.5 (dec n))]
    (mapv (fn [idx v]
            {:header/key v
             :header/label (get dim-labels v (name v))
             :header/idx idx
             axis-key (* (- idx half) grid-step)})
          (range n) vals)))

(defn place-grid-cells
  "Computes centered Cartesian (x, z) cell coordinates for a Col x Row grid."
  [cells col-order row-order dim-labels]
  (let [cols (if (seq col-order) (vec col-order) [:all])
        rows (if (seq row-order) (vec row-order) [:all])
        hx (* 0.5 (dec (count cols)))
        hz (* 0.5 (dec (count rows)))
        placed (mapv (fn [c]
                       (assoc c
                              :cell/x (* (- (:cell/col-idx c) hx) grid-step)
                              :cell/z (* (- (:cell/row-idx c) hz) grid-step)
                              :cell/ring 0
                              :cell/radius 0.0
                              :cell/angle 0.0))
                     cells)]
    {:cells placed
     :col-headers (grid-axis-headers cols dim-labels :header/x)
     :row-headers (grid-axis-headers rows dim-labels :header/z)
     :radial-rings []}))

(defn- sort-cells-desc
  [cells]
  (vec
   (sort-by (fn [c] [(- (double (:cell/total c)))
                     (- (long (:cell/count c)))
                     (str (:cell/id c))])
            cells)))

(defn- ring-spans
  [ring-cells]
  (let [max-tot (max 1e-6 (reduce max 0.0 (map :cell/total ring-cells)))
        weights (mapv #(+ 0.55 (* 0.45 (/ (:cell/total %) max-tot)))
                      ring-cells)
        w-sum (reduce + 0.0 weights)]
    (mapv #(* m/two-pi (/ % w-sum)) weights)))

(defn- safe-ring-radius
  [spans min-radius]
  (let [m (count spans)
        steps (map-indexed
               (fn [i sp] (* 0.5 (+ sp (nth spans (mod (inc i) m)))))
               spans)
        min-step (reduce min m/two-pi steps)
        chord (* 2.0 (js/Math.sin (* 0.5 min-step)))]
    (max (double min-radius) (/ (* 1.12 radial-pad) (max 0.12 chord)))))

(defn- assign-ring-angles
  [spans]
  (let [m (count spans)]
    (loop [i 1 ang (- m/half-pi) out [(- m/half-pi)]]
      (if (>= i m)
        out
        (let [step (* 0.5 (+ (nth spans (dec i)) (nth spans i)))
              nxt (+ ang step)]
          (recur (inc i) nxt (conj out nxt)))))))

(defn- layout-radial-ring
  [ring-cells ring-idx min-radius]
  (let [spans (ring-spans ring-cells)
        r (safe-ring-radius spans min-radius)
        angles (assign-ring-angles spans)]
    {:radius r
     :cells (mapv (fn [c ang sp]
                    (assoc c
                           :cell/ring ring-idx
                           :cell/radius r
                           :cell/angle ang
                           :cell/arc-span sp
                           :cell/x (* r (js/Math.cos ang))
                           :cell/z (* r (js/Math.sin ang))))
                  ring-cells angles spans)}))

(defn- place-radial-single
  [sorted-cells]
  (let [c (assoc (first sorted-cells)
                 :cell/ring 0 :cell/radius 0.0 :cell/angle 0.0
                 :cell/arc-span m/two-pi :cell/x 0.0 :cell/z 0.0)]
    {:cells [c]
     :col-headers []
     :row-headers []
     :radial-rings [{:ring/index 0 :ring/radius 0.0 :ring/count 1
                     :ring/label "Center (Grand Sum)"}]}))

(defn- place-radial-dual
  [sorted-cells]
  (let [k (count sorted-cells)
        inner-n (long (min 6 (max 4 (js/Math.ceil (/ k 3.0)))))
        inner-layout (layout-radial-ring (subvec sorted-cells 0 inner-n) 0 1.60)
        r-in (:radius inner-layout)
        outer-layout (layout-radial-ring (subvec sorted-cells inner-n)
                                         1 (+ r-in 1.40))]
    {:cells (into (:cells inner-layout) (:cells outer-layout))
     :col-headers []
     :row-headers []
     :radial-rings [{:ring/index 0 :ring/radius r-in
                     :ring/count inner-n :ring/label "Inner Ring (Top Sums)"}
                    {:ring/index 1 :ring/radius (:radius outer-layout)
                     :ring/count (- k inner-n)
                     :ring/label "Outer Ring (Remaining)"}]}))

(defn place-radial-cells
  "Arranges occupied cells in 1 or 2 size-ranked polar rings centered on stage."
  [cells]
  (let [sorted (sort-cells-desc (filterv #(pos? (:cell/count %)) cells))
        k (count sorted)]
    (cond
      (zero? k) {:cells [] :col-headers [] :row-headers [] :radial-rings []}
      (= 1 k) (place-radial-single sorted)
      (<= k 8) (let [{:keys [radius cells]} (layout-radial-ring sorted 0 1.75)]
                 {:cells cells :col-headers [] :row-headers []
                  :radial-rings [{:ring/index 0 :ring/radius radius
                                  :ring/count k :ring/label "Radial Ring"}]})
      :else (place-radial-dual sorted))))

(defn- scaled-token-h
  [weight scale]
  (max 0.012 (* base-unit-h (double weight) (double scale))))

(defn- scaled-gap
  [scale]
  (max 0.004 (* base-gap (double scale))))

(defn- scaled-cell-height
  [cell scale]
  (let [n (:cell/count cell)]
    (if (zero? n)
      0.0
      (+ (* (dec n) (scaled-gap scale))
         (reduce + 0.0 (map #(scaled-token-h % scale)
                            (:cell/weights cell)))))))

(defn compute-height-scale
  "Computes uniform vertical scale factor <= 1.0 keeping tallest stack <= 3.8u."
  [cells]
  (let [tallest (fn [s] (reduce max 0.0 (map #(scaled-cell-height % s) cells)))]
    (if (<= (tallest 1.0) max-world-h)
      1.0
      (loop [iter 0 lo 0.0 hi 1.0]
        (if (>= iter 16)
          lo
          (let [mid (* 0.5 (+ lo hi))]
            (if (<= (tallest mid) max-world-h)
              (recur (inc iter) mid hi)
              (recur (inc iter) lo mid))))))))

(defn- sort-cell-obs
  [cell {:keys [metric weight-field color-dim color-order sort-by-color?]}]
  (let [rank-map (zipmap color-order (range))]
    (vec
     (sort-by (fn [{:keys [obs]}]
                (let [rk (if sort-by-color?
                           (get rank-map (get obs color-dim) 999)
                           0)]
                  [rk (:obs/id obs)]))
              (mapv (fn [o w] {:obs o :weight w})
                    (:cell/obs cell)
                    (or (:cell/weights cell)
                        (mapv #(obs-weight % metric weight-field)
                              (:cell/obs cell))))))))

(defn- build-token
  [cell {:keys [obs weight]} i n y-cur h opts]
  (let [cval (get obs (:color-dim opts))
        palette (:color-palette opts)]
    {:token/id (:obs/id obs)
     :token/cell-id (:cell/id cell)
     :token/stack-idx i
     :token/stack-count n
     :token/cell-total (:cell/total cell)
     :token/x (:cell/x cell)
     :token/y (+ y-cur (* 0.5 h))
     :token/z (:cell/z cell)
     :token/y-min y-cur
     :token/y-max (+ y-cur h)
     :token/height h
     :token/weight weight
     :token/color-val cval
     :token/color (get palette cval "#38bdf8")
     :token/datum obs}))

(defn stack-cell-tokens
  "Stacks a single cell's sorted observations bottom-to-top along +Y."
  [cell opts height-scale]
  (let [entries (sort-cell-obs cell opts)
        n (count entries)
        gap (scaled-gap height-scale)]
    (loop [i 0 y-cur pad-top-y out []]
      (if (>= i n)
        out
        (let [entry (nth entries i)
              h (scaled-token-h (:weight entry) height-scale)
              tok (build-token cell entry i n y-cur h opts)]
          (recur (inc i) (+ (:token/y-max tok) gap) (conj out tok)))))))

(defn- strictly-stacked-cell?
  [cell-tokens]
  (let [ordered (vec (sort-by :token/stack-idx cell-tokens))]
    (every? (fn [i]
              (let [a (nth ordered i)
                    b (nth ordered (inc i))]
                (< (:token/y-max a) (:token/y-min b))))
            (range (max 0 (dec (count ordered)))))))

(defn- non-overlapping-cells?
  [cells min-dist]
  (let [occ (filterv #(pos? (:cell/count %)) cells)
        n (count occ)
        min-sq (* min-dist min-dist)]
    (every? identity
            (for [i (range n) j (range (inc i) n)]
              (let [a (nth occ i) b (nth occ j)
                    dx (- (:cell/x a) (:cell/x b))
                    dz (- (:cell/z a) (:cell/z b))]
                (>= (+ (* dx dx) (* dz dz)) (- min-sq 1e-9)))))))

(defn- finite-bounded-tokens?
  [tokens]
  (every? (fn [t]
            (and (js/Number.isFinite (:token/x t))
                 (js/Number.isFinite (:token/y t))
                 (js/Number.isFinite (:token/z t))
                 (pos? (:token/height t))
                 (<= (:token/y-max t) 4.3)))
          tokens))

(defn check-invariants
  "Verifies conservation of total sum/count, strict vertical stacking,
   non-overlapping facets, and finite scene bounds."
  [observations cells tokens resolved-layout shape-spec]
  (let [obs-n (count observations)
        tok-n (count tokens)
        cell-sum (reduce + 0.0 (map :cell/total cells))
        tok-sum (reduce + 0.0 (map :token/weight tokens))
        by-cell (vals (group-by :token/cell-id tokens))
        min-sep (* 1.35 (:shape/diameter shape-spec))]
    {:token-count tok-n
     :obs-count obs-n
     :cell-count (count (filter #(pos? (:cell/count %)) cells))
     :resolved-layout resolved-layout
     :grand-total tok-sum
     :sum-conserved? (< (js/Math.abs (- cell-sum tok-sum)) 1e-6)
     :count-conserved? (= obs-n tok-n)
     :strictly-stacked? (every? strictly-stacked-cell? by-cell)
     :non-overlapping-cells? (non-overlapping-cells? cells min-sep)
     :finite-bounded? (finite-bounded-tokens? tokens)}))

(defn- resolve-placed-layout
  [layout cells opts]
  (if (= layout :radial)
    (place-radial-cells cells)
    (place-grid-cells cells
                      (effective-axis-order (:col-dim opts) (:col-order opts))
                      (effective-axis-order (:row-dim opts) (:row-order opts))
                      (:dim-labels opts))))

(defn- format-agg-result
  [opts shape-id shape-spec resolved grand-total occ-count h-scale
   placed tokens inv]
  {:agg/layout-mode (or (:layout-mode opts) :auto)
   :agg/resolved-layout resolved
   :agg/radial-threshold (or (:radial-threshold opts) default-radial-threshold)
   :agg/shape shape-id
   :agg/shape-spec shape-spec
   :agg/metric (or (:metric opts) :sum)
   :agg/grand-total grand-total
   :agg/cell-count occ-count
   :agg/height-scale h-scale
   :agg/cells (:cells placed)
   :agg/tokens tokens
   :agg/col-headers (:col-headers placed)
   :agg/row-headers (:row-headers placed)
   :agg/radial-rings (:radial-rings placed)
   :agg/invariant-check inv})

(defn compile-aggregation
  "Compiles discrete observations + faceting spec into pure stacked 3D tokens,
   cell pedestals, axis/ring descriptors, and verified invariants."
  [observations opts]
  (let [shape-id (or (:shape opts) :disc)
        shape-spec (get shape-specs shape-id (:disc shape-specs))
        cells (group-observations observations opts)
        grand-total (reduce + 0.0 (map :cell/total cells))
        occ-count (count (filter #(pos? (:cell/count %)) cells))
        resolved (resolve-layout-mode (:layout-mode opts) grand-total
                                      occ-count opts)
        placed (resolve-placed-layout resolved cells opts)
        h-scale (compute-height-scale (:cells placed))
        tokens (vec (sort-by :token/id
                             (mapcat #(stack-cell-tokens % opts h-scale)
                                     (:cells placed))))
        inv (check-invariants observations (:cells placed) tokens
                              resolved shape-spec)]
    (format-agg-result opts shape-id shape-spec resolved grand-total
                       occ-count h-scale placed tokens inv)))
