(ns discovery.ir
  "Canonical open Plot IR (.cljc) contract shared across 2D SVG, 2D Ortho
   WebGL, and 3D WebGL renderers. Uses normalized unit coordinates [0..1]
   with optional :mark/z and :mark/depth. Zero external dependencies."
  (:require [discovery.platform :as p]))

(def valid-mark-kinds
  "Set of all supported canonical :mark/kind keywords."
  #{:point :rect :arc :ribbon :line :bezier :poly :axis :label :image :group})

(defn make-mark
  "Constructs an open Plot IR mark map with default z/depth of 0.0."
  ([kind id] (make-mark kind id {}))
  ([kind id attrs]
   (merge {:mark/id id
           :mark/kind kind
           :mark/z 0.0
           :mark/depth 0.0}
          attrs)))

(defn make-ir
  "Constructs a canonical open Plot IR envelope map."
  ([id kind marks] (make-ir id kind marks {}))
  ([id kind marks {:keys [width height depth axes meta aspect]
                   :or {width 1.0 height 1.0 depth 0.0}}]
   (cond-> {:ir/id id
            :ir/kind kind
            :ir/width (double width)
            :ir/height (double height)
            :ir/depth (double depth)
            :ir/marks (vec marks)}
     aspect (assoc :ir/aspect aspect)
     axes (assoc :ir/axes axes)
     meta (assoc :ir/meta meta))))

(defn flatten-marks
  "Iteratively flattens :mark/children into a pre-order vector of all marks."
  [marks]
  (if-not (sequential? marks)
    []
    (loop [stack (vec (reverse marks))
           acc []]
      (if (empty? stack)
        acc
        (let [m (peek stack)
              rest-s (pop stack)]
          (if-not (map? m)
            (recur rest-s acc)
            (let [ch (:mark/children m)
                  next-s (if (and (sequential? ch) (seq ch))
                           (into rest-s (reverse ch))
                           rest-s)]
              (recur next-s (conj acc m)))))))))

(defn canonical-id
  "Normalizes a mark or IR id to a canonical string, preserving namespace."
  [id]
  (cond
    (nil? id) nil
    (keyword? id) (if-let [ns-s (namespace id)]
                    (str ns-s "/" (name id))
                    (name id))
    :else (str id)))

(defn ir-mark-ids
  "Returns the set of all :mark/id values across the IR (recursive)."
  [ir]
  (into #{} (map :mark/id) (flatten-marks (:ir/marks ir))))

(defn ir-mark-count
  "Returns the total recursive mark count in the IR."
  [ir]
  (count (flatten-marks (:ir/marks ir))))

(defn point-coords
  "Extracts [x y z] doubles from a sequential or map {:x :y :z} point."
  [pt]
  (cond
    (sequential? pt)
    (let [x (nth pt 0 0.0)
          y (nth pt 1 0.0)
          z (nth pt 2 0.0)]
      (when (and (number? x) (number? y) (number? z))
        [(double x) (double y) (double z)]))
    (map? pt)
    (let [x (get pt :x 0.0)
          y (get pt :y 0.0)
          z (get pt :z 0.0)]
      (when (and (number? x) (number? y) (number? z))
        [(double x) (double y) (double z)]))
    :else nil))

(defn- seq-endpoint-pairs
  [v]
  (let [x0 (nth v 0 nil)
        y0 (nth v 1 nil)
        p1 (when (and (number? x0) (number? y0)) [(double x0) (double y0) 0.0])
        x1 (when (>= (count v) 4) (nth v 2 nil))
        y1 (when (>= (count v) 4) (nth v 3 nil))
        p2 (when (and (number? x1) (number? y1)) [(double x1) (double y1) 0.0])]
    (cond-> []
      p1 (conj p1)
      p2 (conj p2))))

(defn- ribbon-source-points
  [v]
  (cond
    (map? v) (when-let [pt (point-coords v)] [pt])
    (sequential? v) (seq-endpoint-pairs v)
    :else nil))

(defn- ribbon-endpoints
  [ribbon]
  (when (map? ribbon)
    (into (vec (ribbon-source-points (:source ribbon)))
          (ribbon-source-points (:target ribbon)))))

(defn- mark-extent-points
  [m x y z]
  (let [d (if (number? (:mark/depth m)) (double (:mark/depth m)) 0.0)
        z2 (if (number? (:mark/z2 m)) (double (:mark/z2 m)) z)
        w (:mark/w m)
        h (:mark/h m)
        r (:mark/r m)]
    (cond-> [[(double x) (double y) z]]
      (pos? d) (conj [(double x) (double y) (+ z d)])
      (and (number? w) (number? h))
      (conj [(+ (double x) (double w)) (+ (double y) (double h)) z])
      (number? r)
      (into [[(- (double x) (double r)) (- (double y) (double r)) z]
             [(+ (double x) (double r)) (+ (double y) (double r)) z]])
      (and (number? (:mark/x2 m)) (number? (:mark/y2 m)))
      (conj [(double (:mark/x2 m)) (double (:mark/y2 m)) z2]))))

(defn- mark-sample-points
  [m]
  (let [x (:mark/x m)
        y (:mark/y m)
        z (if (number? (:mark/z m)) (double (:mark/z m)) 0.0)
        pts (when (sequential? (:mark/points m)) (:mark/points m))
        crv (when (sequential? (:mark/curve m)) (:mark/curve m))
        base (if (and (number? x) (number? y))
               (mark-extent-points m x y z)
               [])]
    (-> base
        (into (keep point-coords pts))
        (into (keep point-coords crv))
        (into (ribbon-endpoints (:mark/ribbon m))))))

(defn ir-bounds
  "Computes {:min-x :max-x :min-y :max-y :min-z :max-z} across all IR marks."
  [ir]
  (let [pts (mapcat mark-sample-points (flatten-marks (:ir/marks ir)))]
    (if (empty? pts)
      {:min-x 0.0 :max-x 0.0 :min-y 0.0 :max-y 0.0 :min-z 0.0 :max-z 0.0}
      (reduce (fn [{:keys [min-x max-x min-y max-y min-z max-z]} [x y z]]
                {:min-x (min min-x x) :max-x (max max-x x)
                 :min-y (min min-y y) :max-y (max max-y y)
                 :min-z (min min-z z) :max-z (max max-z z)})
              {:min-x ##Inf :max-x ##-Inf
               :min-y ##Inf :max-y ##-Inf
               :min-z ##Inf :max-z ##-Inf}
              pts))))

(defn- point-raw-values
  [pt]
  (cond
    (sequential? pt) pt
    (map? pt) (map #(get pt %) (filter #(contains? pt %) [:x :y :z]))
    :else [pt]))

(defn- points-raw-values
  [coll]
  (cond
    (nil? coll) nil
    (sequential? coll) (mapcat point-raw-values coll)
    :else [nil]))

(defn- ribbon-raw-values
  [rib]
  (cond
    (nil? rib) nil
    (not (map? rib)) [nil]
    :else
    (concat (when (contains? rib :source) (point-raw-values (:source rib)))
            (when (contains? rib :target) (point-raw-values (:target rib)))
            (when (contains? rib :width) [(:width rib)]))))

(defn- ticks-raw-values
  [ticks]
  (cond
    (nil? ticks) nil
    (not (sequential? ticks)) [nil]
    :else (map (fn [tk]
                 (if (map? tk)
                   (if (contains? tk :tick/coord) (:tick/coord tk) 0.0)
                   nil))
               ticks)))

(defn- mark-numeric-coords
  [m]
  (let [keys-list [:mark/x :mark/y :mark/z :mark/x2 :mark/y2 :mark/z2
                   :mark/w :mark/h :mark/r :mark/r-inner :mark/rx
                   :mark/depth :mark/start-angle :mark/end-angle
                   :mark/stroke-width :mark/font-size :mark/clip-x
                   :mark/opacity]
        scalars (filter some? (map #(get m %) keys-list))
        pts (concat (points-raw-values (:mark/points m))
                    (points-raw-values (:mark/curve m))
                    (ribbon-raw-values (:mark/ribbon m))
                    (when (contains? m :mark/from)
                      (point-raw-values (:mark/from m)))
                    (when (contains? m :mark/to)
                      (point-raw-values (:mark/to m)))
                    (ticks-raw-values (:mark/ticks m)))]
    (concat scalars pts)))

(defn- mark-in-unit-bounds?
  [m eps]
  (let [pts (mark-sample-points m)]
    (every? (fn [[x y _]]
              (and (p/finite? x) (p/finite? y)
                   (<= (- 0.0 eps) x (+ 1.0 eps))
                   (<= (- 0.0 eps) y (+ 1.0 eps))))
            pts)))

(defn- mark-sizes-non-neg?
  [m]
  (let [sizes (filter some? [(:mark/w m) (:mark/h m) (:mark/r m)
                             (:mark/r-inner m) (:mark/rx m) (:mark/depth m)
                             (:mark/stroke-width m) (:mark/font-size m)
                             (get-in m [:mark/ribbon :width])])
        op (:mark/opacity m)
        op-ok? (or (nil? op) (and (p/finite? op) (<= 0.0 (double op) 1.0)))]
    (and op-ok? (every? #(and (p/finite? %) (>= (double %) 0.0)) sizes))))

(def ^:private positional-mark-kinds #{:point :rect :label :image})

(defn- mark-has-required-pos?
  [m]
  (if (contains? positional-mark-kinds (:mark/kind m))
    (and (number? (:mark/x m)) (number? (:mark/y m)))
    true))

(defn- valid-optional-depth?
  [ir]
  (let [d (:ir/depth ir)]
    (or (nil? d) (and (p/finite? d) (>= (double d) 0.0)))))

(defn- mark-seq-fields-ok?
  [m]
  (every? (fn [k]
            (let [v (get m k)]
              (or (nil? v) (sequential? v))))
          [:mark/children :mark/points :mark/curve :mark/ticks]))

(defn- structure-valid?
  [ir]
  (let [root (:ir/marks ir)]
    (cond
      (nil? root) true
      (not (sequential? root)) false
      :else
      (loop [stack (vec root)]
        (if (empty? stack)
          true
          (let [m (peek stack)
                rest-s (pop stack)]
            (if-not (and (map? m) (mark-seq-fields-ok? m))
              false
              (let [ch (:mark/children m)]
                (recur (if (seq ch) (into rest-s ch) rest-s))))))))))

(defn- collect-ir-errors
  [flags ir]
  (cond-> []
    (not (map? ir)) (conj "IR must be a map")
    (not (and (p/finite? (:ir/width ir)) (pos? (double (:ir/width ir 0)))))
    (conj ":ir/width must be positive and finite")
    (not (and (p/finite? (:ir/height ir)) (pos? (double (:ir/height ir 0)))))
    (conj ":ir/height must be positive and finite")
    (not (valid-optional-depth? ir)) (conj ":ir/depth must be >= 0 and finite")
    (not (:valid-structure? flags)) (conj "Malformed marks collection or entry")
    (not (:known-kinds? flags)) (conj "Unknown :mark/kind value present")
    (not (:unique-ids? flags)) (conj "Duplicate or missing :mark/id present")
    (not (:finite-coords? flags)) (conj "Non-finite coordinate or attribute")
    (not (:in-unit-bounds? flags)) (conj "Mark coordinates outside [0..1]")
    (not (:non-negative-sizes? flags)) (conj "Invalid mark size or opacity")
    (not (:required-pos? flags)) (conj "Missing :mark/x or :mark/y")))

(defn- ir-validation-flags
  [ir all-marks]
  (let [cids (mapv #(canonical-id (:mark/id %)) all-marks)]
    {:valid-structure? (if (map? ir) (structure-valid? ir) false)
     :finite-coords? (every? #(every? p/finite? (mark-numeric-coords %))
                             all-marks)
     :in-unit-bounds? (every? #(mark-in-unit-bounds? % 1e-6) all-marks)
     :non-negative-sizes? (every? mark-sizes-non-neg? all-marks)
     :unique-ids? (and (every? some? cids)
                       (= (count cids) (count (distinct cids))))
     :known-kinds? (every? #(contains? valid-mark-kinds (:mark/kind %))
                           all-marks)
     :required-pos? (every? mark-has-required-pos? all-marks)}))

(defn validate-ir
  "Validates a canonical Plot IR map, returning a structured invariant report."
  [ir]
  (let [all-marks (flatten-marks (:ir/marks ir))
        flags (ir-validation-flags ir all-marks)
        errors (collect-ir-errors flags ir)]
    (assoc flags
           :valid? (empty? errors)
           :mark-count (count all-marks)
           :errors errors)))
