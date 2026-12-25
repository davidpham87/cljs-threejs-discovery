(ns discovery.blocks.maps
  "Pure cross-platform (.cljc) choropleth maps block built on clean-room
   TopoJSON decoding, Web Mercator fit-bounds, ear-clipped polygon marks,
   and color ramps with optional 3D extrusion depth."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.layouts.geo-mercator :as merc]
            [discovery.platform :as p]
            [discovery.topojson :as topo]))

(def default-topology
  "Clean-room synthetic archipelago TopoJSON with concave & convex regions."
  {:type "Topology"
   :transform {:scale [1.0 1.0] :translate [0.0 0.0]}
   :arcs [[[ -70  25] [ 32   0] [  8  14] [-12  14] [-20  -6] [ -8 -22]]
          [[ -38  25] [ 26   0] [  6  20] [-10   8] [-14 -14] [ -8 -14]]
          [[ -10  32] [ 28  -4] [ 10  16] [-14  12] [-18  -6] [ -6 -18]]
          [[  22  20] [ 36   4] [ -4  22] [-16  -8] [ -8  12] [-12 -14]
           [   4 -16]]
          [[ -55  -8] [ 34   0] [  6  22] [-18   6] [-16 -10] [ -6 -18]]
          [[  10 -12] [ 40   6] [ -8  24] [-20  -4] [ -8 -12] [ -4 -14]]]
   :objects
   {:countries
    {:type "GeometryCollection"
     :geometries
     [{:type "Polygon" :id "westia" :properties {:name "Westia" :value 78}
       :arcs [[0]]}
      {:type "Polygon" :id "centerland" :properties {:name "Midland" :value 52}
       :arcs [[1]]}
      {:type "Polygon" :id "nordic" :properties {:name "Nordic" :value 94}
       :arcs [[2]]}
      {:type "Polygon" :id "cove" :properties {:name "Cove" :value 31}
       :arcs [[3]]}
      {:type "Polygon" :id "austral" :properties {:name "Austral" :value 64}
       :arcs [[4]]}
      {:type "Polygon" :id "orient" :properties {:name "Orient" :value 43}
       :arcs [[5]]}]}}})

(def default-data
  "Default synthetic choropleth topology and values map."
  {:topology default-topology
   :values {"westia" 78 "centerland" 52 "nordic" 94
            "cove" 31 "austral" 64 "orient" 43}})

(defn- centroid
  [pts]
  (let [n (count pts)]
    (if (zero? n)
      [0.5 0.5]
      [(/ (reduce + 0.0 (map first pts)) (double n))
       (/ (reduce + 0.0 (map second pts)) (double n))])))

(defn- extract-feature-values
  [features values-map]
  (let [vals-m (if (map? values-map) values-map {})]
    (mapv (fn [idx {:keys [id props]}]
            (let [raw (or (get vals-m id) (:value props) (* 10.0 (inc idx)))]
              (if (p/finite? raw) (double raw) 0.0)))
          (range)
          features)))

(defn- valid-coord?
  [pt]
  (and (sequential? pt)
       (>= (count pt) 2)
       (p/finite? (nth pt 0))
       (p/finite? (nth pt 1))))

(defn- clean-feature-rings
  [f]
  (vec (keep (fn [r]
               (when (sequential? r)
                 (let [pts (vec (filter valid-coord? r))]
                   (when (seq pts) pts))))
             (:rings f))))

(defn- fit-feature-rings
  [features]
  (let [clean-f (mapv clean-feature-rings features)
        counts (mapv count clean-f)
        flat-rings (vec (mapcat identity clean-f))
        fitted (if (empty? flat-rings)
                 []
                 (:rings (merc/fit-bounds flat-rings
                                          {:pad 0.08 :project? true})))]
    (if (< (count fitted) (count flat-rings))
      (mapv (constantly []) features)
      (first
       (reduce (fn [[acc off] cnt]
                 [(conj acc (subvec fitted off (+ off cnt)))
                  (+ off cnt)])
               [[] 0]
               counts)))))

(defn- normalize-value
  [v lo hi]
  (let [span (- hi lo)]
    (cond
      (not (and (p/finite? v) (p/finite? lo) (p/finite? hi))) 0.0
      (p/finite? span)
      (if (< span 1e-9) 0.5 (color/clamp01 (/ (- v lo) span)))
      :else
      (let [half-span (- (* 0.5 hi) (* 0.5 lo))]
        (if (and (p/finite? half-span) (pos? half-span))
          (color/clamp01 (/ (- (* 0.5 v) (* 0.5 lo)) half-span))
          0.5)))))

(defn- dedup-mark-ids
  [marks]
  (first
   (reduce (fn [[acc seen] m]
             (let [base (str (:mark/id m))
                   uid (if-not (contains? seen base)
                         base
                         (loop [k 1]
                           (let [cand (str base "-" k)]
                             (if (contains? seen cand)
                               (recur (inc k))
                               cand))))]
               [(conj acc (assoc m :mark/id uid)) (conj seen uid)]))
           [[] #{}]
           marks)))

(defn- ring-poly-mark
  [feat ridx ring fill z-depth val]
  (when (>= (count ring) 3)
    (ir/make-mark :poly (str "poly-" (:id feat) "-" ridx)
                  {:mark/points ring :mark/fill fill
                   :mark/stroke "#0f172a" :mark/stroke-width 0.9
                   :mark/depth z-depth :mark/opacity 0.92
                   :mark/meta {:region (:name feat) :value val}})))

(defn- feature-marks
  [feat rings val norm-v ramp depth show-labels?]
  (let [fill (color/rgb->hex (color/sample-ramp ramp norm-v))
        z-depth (* (max 0.0 depth) (+ 0.15 (* 0.85 norm-v)))
        polys (keep-indexed
               #(ring-poly-mark feat %1 %2 fill z-depth val) rings)
        lbl (when (and show-labels? (seq rings) (>= (count (first rings)) 3))
              (let [[cx cy] (centroid (first rings))]
                [(ir/make-mark :label (str "lbl-" (:id feat))
                               {:mark/x cx :mark/y cy :mark/z (+ z-depth 0.02)
                                :mark/text (str (:name feat))
                                :mark/fill "#f8fafc" :mark/font-size 10
                                :mark/anchor "middle"})]))]
    (concat polys lbl)))

(defn- build-maps-body
  [feats values-m ramp depth show-lbls?]
  (let [vals (extract-feature-values feats values-m)
        lo (reduce min vals)
        hi (reduce max vals)
        f-rings (fit-feature-rings feats)
        raw-marks (mapcat (fn [idx feat]
                            (let [v (nth vals idx)
                                  nv (normalize-value v lo hi)]
                              (feature-marks feat (nth f-rings idx)
                                             v nv ramp depth show-lbls?)))
                          (range (count feats)) feats)
        marks (dedup-mark-ids raw-marks)]
    (ir/make-ir :maps :maps marks
                {:depth depth
                 :meta {:title "Choropleth Map"
                        :maps/region-count (count feats)
                        :maps/ramp ramp :maps/value-range [lo hi]}})))

(defn build-ir
  "Builds canonical Plot IR for a Mercator choropleth map."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [topology (or (when (map? data) (:topology data)) default-topology)
         values-m (when (map? data) (:values data))
         ramp (or (:ramp opts) :viridis)
         obj-key (or (:object-key opts) :countries)
         depth (if (p/finite? (:depth opts))
                 (max 0.0 (double (:depth opts)))
                 0.18)
         show-lbls? (not= false (:show-labels? opts))
         feats (topo/topology->features topology obj-key)]
     (if (empty? feats)
       (ir/make-ir :maps :maps [] {:meta {:title "Maps (empty)"}})
       (build-maps-body feats values-m ramp depth show-lbls?)))))
