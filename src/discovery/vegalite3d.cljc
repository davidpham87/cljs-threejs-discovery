(ns discovery.vegalite3d
  "Pure cross-platform (.cljc) Vega-Lite-to-3D Grammar compiler facade.
   Delegates scale construction and tick generation to discovery.scales.
   Zero Three.js, React, or DOM imports."
  (:require [clojure.string :as str]
            [discovery.platform :as p]
            [discovery.scales :as scales]))

(def build-scale
  "Shared open multimethod delegated from discovery.scales."
  scales/build-scale)

(defn scale-linear
  "Maps continuous domain [d0 d1] linearly to [r0 r1]."
  ([domain range] (scales/scale-linear domain range))
  ([domain range x] (scales/scale-linear domain range x)))

(defn scale-log
  "Maps positive domain [d0 d1] (floor 1e-6) via base-10 log to [r0 r1]."
  ([domain range] (scales/scale-log domain range))
  ([domain range x] (scales/scale-log domain range x)))

(defn scale-sqrt
  "Maps continuous domain [d0 d1] via signed square-root to [r0 r1]."
  ([domain range] (scales/scale-sqrt domain range))
  ([domain range x] (scales/scale-sqrt domain range x)))

(defn scale-cbrt
  "Maps domain [d0 d1] via cube-root so sphere volume stays proportional."
  ([domain range] (scales/scale-cbrt domain range))
  ([domain range x] (scales/scale-cbrt domain range x)))

(defn scale-nominal
  "Maps categorical domain values onto discrete range values or map."
  ([domain range] (scales/scale-nominal domain range))
  ([domain range x] (scales/scale-nominal domain range x)))

(defn- extract-scale-cfg
  [ch]
  (let [s (:scale ch)]
    (cond (map? s) s
          (keyword? s) (assoc ch :type s)
          (= :nominal (:type ch)) (assoc ch :type :nominal)
          :else (assoc ch :type :linear))))

(defn- channel-range
  [ch]
  (if (contains? ch :value)
    [(:value ch) (:value ch)]
    (:range (extract-scale-cfg ch))))

(defn encode-channel
  "Maps a raw datum value through a Vega-Lite-3D channel specification."
  [channel-spec raw-val]
  (if (contains? channel-spec :value)
    (:value channel-spec)
    ((build-scale (extract-scale-cfg channel-spec)) raw-val)))

(defn- decorate-tick-label
  [labels prefix {:tick/keys [value coord]}]
  {:tick/value value
   :tick/coord coord
   :tick/label (or (get labels value)
                   (if (keyword? value)
                     (str prefix (str/capitalize (name value)))
                     (scales/format-tick-label value {:prefix prefix
                                                      :decimals 1})))})

(defn axis-ticks
  "Returns labeled 3D coordinate ticks [{:tick/value :tick/coord :tick/label}]."
  [channel-spec n]
  (if (contains? channel-spec :value)
    [{:tick/value (:value channel-spec) :tick/coord (:value channel-spec)
      :tick/label (str (:value channel-spec))}]
    (let [cfg (extract-scale-cfg channel-spec)
          raw (scales/axis-ticks cfg n)
          labels (:tick/labels channel-spec)
          prefix (or (:tick/prefix channel-spec) "")]
      (mapv #(decorate-tick-label labels prefix %) raw))))

(defn- channel-encoder
  [ch fallback]
  (cond (nil? ch) (constantly fallback)
        (contains? ch :value) (constantly (:value ch))
        :else (build-scale (extract-scale-cfg ch))))

(defn- build-axis-spec
  [ch]
  (when ch
    {:axis/title (or (:title ch) (some-> (:field ch) name))
     :axis/range (channel-range ch)
     :axis/ticks (axis-ticks ch 5)}))

(defn- compile-row
  [mark-kind encs idx row]
  (let [ev (fn [k] (let [[f s] (get encs k)] (s (get row f))))
        x (double (ev :x))
        y (double (ev :y))
        z (double (ev :z))]
    {:mark/id (or (:country/id row) (:id row) (keyword (str "m-" idx)))
     :mark/kind mark-kind :mark/x x :mark/y y :mark/z z :mark/position [x y z]
     :mark/size (double (ev :size)) :mark/color (ev :color) :mark/datum row}))

(defn- in-range?
  [v [a b]]
  (<= (- (double a) 1e-6) (double v) (+ (double b) 1e-6)))

(defn- check-marks-invariants
  [marks {bx :x by :y bz :z}]
  {:all-in-bounds? (every? #(and (in-range? (:mark/x %) bx)
                                 (in-range? (:mark/y %) by)
                                 (in-range? (:mark/z %) bz))
                           marks)
   :finite-coords? (every? #(every? p/finite? [(:mark/x %) (:mark/y %)
                                               (:mark/z %) (:mark/size %)])
                           marks)
   :positive-sizes? (every? #(pos? (:mark/size %)) marks)
   :mark-count (count marks)})

(defn compile-spec
  "Compiles a Vega-Lite-3D EDN spec and rows into 3D marks, axes, and checks."
  [vl-spec rows]
  (let [enc (:vl/encoding vl-spec)
        kind (or (:vl/mark vl-spec) :sphere)
        fb {:x 0.0 :y 0.0 :z 0.0 :size 0.14 :color "#38bdf8"}
        encs (into {} (for [[k v] fb :let [ch (get enc k)]]
                        [k [(:field ch) (channel-encoder ch v)]]))
        marks (vec (map-indexed #(compile-row kind encs %1 %2) rows))
        bounds (into {} (for [k [:x :y :z]]
                          [k (or (get-in vl-spec [:vl/bounds k])
                                 (channel-range (get enc k)) [-1e6 1e6])]))]
    {:vl/mark kind :vl/marks marks
     :vl/axes {:x (build-axis-spec (:x enc))
               :y (build-axis-spec (:y enc))
               :z (build-axis-spec (:z enc))}
     :vl/invariant-check (check-marks-invariants marks bounds)}))
