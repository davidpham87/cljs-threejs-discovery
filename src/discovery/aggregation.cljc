(ns discovery.aggregation
  "Pure cross-platform (.cljc) unit aggregation facade.
   Re-exports layout and invariant helpers from aggregation_layout and
   aggregation_check. Zero Three.js, React, or DOM imports."
  (:require [discovery.aggregation-check :as agg-check]
            [discovery.aggregation-layout :as agg-layout]
            [discovery.math :as m]
            [discovery.platform :as p]))

(def shape-specs
  "Physical geometry descriptors for unit tokens with matched ~0.23 u^2 area."
  {:disc {:shape/id :disc :shape/label "Disc" :shape/radius 0.27
          :shape/sides 28 :shape/yaw 0.0
          :shape/footprint-area (* m/pi 0.27 0.27) :shape/diameter 0.54}
   :square {:shape/id :square :shape/label "Square" :shape/width 0.48
            :shape/sides 4 :shape/yaw 0.0
            :shape/footprint-area (* 0.48 0.48) :shape/diameter 0.679}
   :octagon {:shape/id :octagon :shape/label "Octagon" :shape/radius 0.285
             :shape/sides 8 :shape/yaw (/ m/pi 8.0)
             :shape/footprint-area (* 2.0 p/sqrt2 0.285 0.285)
             :shape/diameter 0.57}})

(def default-radial-threshold agg-layout/default-radial-threshold)
(def default-radial-cell-threshold agg-layout/default-radial-cell-threshold)
(def stack-mode-spec agg-layout/stack-mode-spec)
(def sub-cluster-radius agg-layout/sub-cluster-radius)
(def resolve-layout-mode agg-layout/resolve-layout-mode)
(def place-grid-cells agg-layout/place-grid-cells)
(def place-radial-cells agg-layout/place-radial-cells)
(def check-invariants agg-check/check-invariants)

(def ^:private pad-top-y 0.08)
(def ^:private base-unit-h 0.14)
(def ^:private base-gap 0.030)
(def ^:private max-world-h 3.8)

(defn obs-weight
  "Returns 1.0 in :count mode or positive weighted contribution in :sum mode."
  [obs metric weight-field]
  (if (= metric :count)
    1.0
    (max 0.1 (double (or (get obs weight-field) 1.0)))))

(defn- axis-value
  [obs dim]
  (if (or (nil? dim) (= dim :none)) :all (get obs dim)))

(defn- cell-keyword
  [col-val row-val]
  (keyword (str (name col-val) "--" (name row-val))))

(defn- build-cell
  [c-val r-val c-idx r-idx cell-obs metric weight-field]
  (let [ws (mapv #(obs-weight % metric weight-field) cell-obs)]
    {:cell/id (cell-keyword c-val r-val)
     :cell/col c-val :cell/row r-val
     :cell/col-idx c-idx :cell/row-idx r-idx
     :cell/obs (vec cell-obs) :cell/weights ws
     :cell/count (count cell-obs) :cell/total (reduce + 0.0 ws)}))

(defn group-observations
  "Groups observations across column and row dimensions into ordered cells."
  [observations {:keys [col-dim row-dim col-order row-order
                        metric weight-field]}]
  (let [cols (agg-layout/effective-axis-order col-dim col-order)
        rows (agg-layout/effective-axis-order row-dim row-order)
        grouped (group-by (fn [o]
                            [(axis-value o col-dim) (axis-value o row-dim)])
                          observations)]
    (vec
     (for [[r-idx r-val] (map-indexed vector rows)
           [c-idx c-val] (map-indexed vector cols)]
       (build-cell c-val r-val c-idx r-idx
                   (get grouped [c-val r-val] []) metric weight-field)))))

(defn- scaled-token-h
  [weight scale]
  (max 0.012 (* base-unit-h (double weight) (double scale))))

(defn- scaled-gap
  [scale]
  (max 0.004 (* base-gap (double scale))))

(defn- weights-stack-height
  [ws scale]
  (let [n (count ws)]
    (if (zero? n)
      0.0
      (+ (* (dec n) (scaled-gap scale))
         (reduce + 0.0 (map #(scaled-token-h % scale) ws))))))

(defn- color-sub-groups
  [cell {:keys [color-dim color-order]}]
  (let [rank-map (zipmap color-order (range))
        entries (mapv (fn [o w] {:obs o :weight w})
                      (:cell/obs cell) (:cell/weights cell))
        by-c (group-by #(get (:obs %) color-dim) entries)]
    (vec
     (sort-by (fn [{:keys [total cnt cval]}]
                [(- total) (- cnt) (get rank-map cval 999)])
              (mapv (fn [[cval es]]
                      (let [ord (vec (sort-by #(get-in % [:obs :obs/id]) es))]
                        {:cval cval :entries ord :cnt (count ord)
                         :total (reduce + 0.0 (map :weight ord))}))
                    by-c)))))

(defn- stack-weight-lists
  [cells opts]
  (if (= (:stack-mode opts) :radial-cluster)
    (vec (for [c cells :when (pos? (:cell/count c))
               g (color-sub-groups c opts)]
           (mapv :weight (:entries g))))
    (mapv :cell/weights (filterv #(pos? (:cell/count %)) cells))))

(defn compute-height-scale
  "Computes uniform vertical scale <= 1.0 keeping tallest stack <= 3.8u."
  [cells & [opts]]
  (let [w-lists (stack-weight-lists cells opts)
        tallest (fn [s] (reduce max 0.0 (map #(weights-stack-height % s) w-lists)))]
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
  [cell sub {:keys [obs weight]} i n y-cur h opts]
  (let [cval (get obs (:color-dim opts))]
    {:token/id (:obs/id obs) :token/cell-id (:cell/id cell)
     :token/stack-key (:stack-key sub) :token/sub-rank (:sub-rank sub)
     :token/sub-total (:sub-total sub) :token/footprint-scale (:fp-scale sub)
     :token/stack-idx i :token/stack-count n :token/cell-total (:cell/total cell)
     :token/x (:x sub) :token/y (+ y-cur (* 0.5 h)) :token/z (:z sub)
     :token/y-min y-cur :token/y-max (+ y-cur h)
     :token/height h :token/weight weight :token/color-val cval
     :token/color (get (:color-palette opts) cval "#38bdf8")
     :token/datum obs}))

(defn- stack-entry-group
  [cell sub height-scale opts]
  (let [entries (:entries sub)
        n (count entries)
        gap (scaled-gap height-scale)]
    (loop [i 0 y-cur pad-top-y out []]
      (if (>= i n)
        out
        (let [entry (nth entries i)
              h (scaled-token-h (:weight entry) height-scale)
              tok (build-token cell sub entry i n y-cur h opts)]
          (recur (inc i) (+ (:token/y-max tok) gap) (conj out tok)))))))

(defn- sub-stack-coords
  [cell idx k d-eff]
  (let [cx (:cell/x cell)
        cz (:cell/z cell)]
    (if (zero? idx)
      [cx cz]
      (let [r (sub-cluster-radius k d-eff)
            ang (+ (/ m/pi 3.0) (* m/two-pi (/ (double (dec idx)) (dec k))))]
        [(+ cx (* r (p/cos ang))) (+ cz (* r (p/sin ang)))]))))

(defn stack-cell-tokens
  "Stacks a single cell's sorted observations (or unstacked radial color
   sub-stacks when :stack-mode is :radial-cluster) bottom-to-top along +Y."
  [cell opts height-scale]
  (if (not= (:stack-mode opts) :radial-cluster)
    (let [sub {:stack-key (:cell/id cell) :sub-rank 0 :fp-scale 1.0
               :sub-total (:cell/total cell) :x (:cell/x cell) :z (:cell/z cell)
               :entries (sort-cell-obs cell opts)}]
      (stack-entry-group cell sub height-scale opts))
    (let [groups (color-sub-groups cell opts)
          k (count groups)
          d-eff (* 0.5 (get-in opts [:shape-spec :shape/diameter] 0.54))]
      (vec
       (mapcat (fn [idx g]
                 (let [[sx sz] (sub-stack-coords cell idx k d-eff)
                       sub {:stack-key [(:cell/id cell) (:cval g)]
                            :sub-rank idx :sub-total (:total g)
                            :x sx :z sz :fp-scale 0.50 :entries (:entries g)}]
                   (stack-entry-group cell sub height-scale opts)))
               (range k) groups)))))

(defn- format-agg-result
  [opts shape-id shape-spec resolved grand-total occ-count h-scale
   placed tokens inv]
  {:agg/layout-mode (or (:layout-mode opts) :auto)
   :agg/resolved-layout resolved
   :agg/stack-mode (or (:stack-mode opts) :stacked)
   :agg/radial-threshold (or (:radial-threshold opts) default-radial-threshold)
   :agg/shape shape-id :agg/shape-spec shape-spec
   :agg/metric (or (:metric opts) :sum)
   :agg/grand-total grand-total :agg/cell-count occ-count
   :agg/height-scale h-scale
   :agg/cells (:cells placed) :agg/tokens tokens
   :agg/col-headers (:col-headers placed) :agg/row-headers (:row-headers placed)
   :agg/radial-rings (:radial-rings placed) :agg/invariant-check inv})

(defn- compile-pipeline
  [observations opts*]
  (let [cells (group-observations observations opts*)
        grand-total (reduce + 0.0 (map :cell/total cells))
        occ-count (count (filter #(pos? (:cell/count %)) cells))
        resolved (resolve-layout-mode (:layout-mode opts*) grand-total
                                      occ-count opts*)
        placed (agg-layout/resolve-placed-layout resolved cells opts*)
        h-scale (compute-height-scale (:cells placed) opts*)
        tokens (vec (sort-by :token/id
                             (mapcat #(stack-cell-tokens % opts* h-scale)
                                     (:cells placed))))]
    {:grand-total grand-total :occ-count occ-count :resolved resolved
     :placed placed :h-scale h-scale :tokens tokens}))

(defn compile-aggregation
  "Compiles discrete observations + faceting spec into pure stacked 3D tokens,
   cell pedestals, axis/ring descriptors, and verified invariants."
  [observations opts]
  (let [shape-id (or (:shape opts) :disc)
        shape-spec (get shape-specs shape-id (:disc shape-specs))
        stack-mode (or (:stack-mode opts) :stacked)
        opts* (assoc opts :shape-spec shape-spec :stack-mode stack-mode)
        {:keys [grand-total occ-count resolved placed h-scale tokens]}
        (compile-pipeline observations opts*)
        inv (check-invariants observations (:cells placed) tokens
                              resolved shape-spec stack-mode)]
    (format-agg-result opts* shape-id shape-spec resolved grand-total
                       occ-count h-scale placed tokens inv)))
