(ns discovery.vegalite3d
  "Pure ClojureScript Vega-Lite-to-3D Grammar compiler.
   Maps declarative EDN specs into bounded 3D marks, ticks, and invariants.
   Zero Three.js, React, or DOM imports."
  (:require [clojure.string :as str]
            [discovery.math :as m]))

(def ^:private log-floor 1e-6)
(defn- lerp-range [t r0 r1]
  (+ (double r0) (* (double t) (- (double r1) (double r0)))))
(defn- safe-norm [v a b clamp?]
  (let [span (- (double b) (double a))
        raw (if (zero? span) 0.5 (/ (- (double v) (double a)) span))]
    (if clamp? (m/clamp raw 0.0 1.0) raw)))
(defn- safe-log10 [x] (js/Math.log10 (max log-floor (double x))))
(defn- signed-sqrt [x]
  (let [v (double x)] (if (neg? v) (- (js/Math.sqrt (- v))) (js/Math.sqrt v))))
(defn- cont-scale-fn [xf [d0 d1] [r0 r1] clamp?]
  (let [a (xf d0) b (xf d1)]
    (fn [x] (lerp-range (safe-norm (xf x) a b clamp?) r0 r1))))

(defn scale-linear
  "Maps continuous domain [d0 d1] linearly to [r0 r1]."
  ([domain range] (cont-scale-fn double domain range false))
  ([domain range x] ((scale-linear domain range) x)))

(defn scale-log
  "Maps positive domain [d0 d1] (floor 1e-6) via base-10 log to [r0 r1]."
  ([domain range] (cont-scale-fn safe-log10 domain range false))
  ([domain range x] ((scale-log domain range) x)))

(defn scale-sqrt
  "Maps continuous domain [d0 d1] via signed square-root to [r0 r1]."
  ([domain range] (cont-scale-fn signed-sqrt domain range false))
  ([domain range x] ((scale-sqrt domain range) x)))

(defn scale-cbrt
  "Maps domain [d0 d1] via cube-root so sphere volume stays proportional."
  ([domain range] (cont-scale-fn #(js/Math.cbrt (double %)) domain range false))
  ([domain range x] ((scale-cbrt domain range) x)))

(defn- nominal-lookup [domain range x]
  (cond
    (map? range) (get range x (first (vals range)))
    (empty? range) nil
    :else
    (let [dom (vec domain)
          idx (or (first (keep-indexed #(when (= %2 x) %1) dom)) 0)]
      (if (and (= 2 (count range)) (> (count dom) 2) (every? number? range))
        (lerp-range (/ idx (dec (count dom))) (first range) (second range))
        (nth range (mod idx (count range)))))))

(defn scale-nominal
  "Maps categorical domain values onto discrete range values or map."
  ([domain range] (fn [x] (nominal-lookup domain range x)))
  ([domain range x] (nominal-lookup domain range x)))

(defn- cscale [xf {:keys [domain range clamp?]}]
  (cont-scale-fn xf domain range clamp?))

(defmulti build-scale
  "Open multimethod building a scale function from a scale config map."
  (fn [cfg] (or (:type cfg) :linear)))

(defmethod build-scale :linear [c] (cscale double c))
(defmethod build-scale :log [c] (cscale safe-log10 c))
(defmethod build-scale :sqrt [c] (cscale signed-sqrt c))
(defmethod build-scale :cbrt [c] (cscale #(js/Math.cbrt (double %)) c))
(defmethod build-scale :nominal [c] (scale-nominal (:domain c) (:range c)))
(defmethod build-scale :default [c] (cscale double c))

(defn- extract-scale-cfg [ch]
  (let [s (:scale ch)]
    (cond (map? s) s
          (keyword? s) (assoc ch :type s)
          (= :nominal (:type ch)) (assoc ch :type :nominal)
          :else (assoc ch :type :linear))))

(defn- channel-range [ch]
  (if (contains? ch :value)
    [(:value ch) (:value ch)]
    (:range (extract-scale-cfg ch))))

(defn encode-channel
  "Maps a raw datum value through a Vega-Lite-3D channel specification."
  [channel-spec raw-val]
  (if (contains? channel-spec :value)
    (:value channel-spec)
    ((build-scale (extract-scale-cfg channel-spec)) raw-val)))

(defn- format-num-short [v]
  (let [av (js/Math.abs (double v))]
    (cond
      (>= av 1e6) (str (/ (js/Math.round (/ v 1e5)) 10.0) "M")
      (>= av 1000.0) (let [k (/ v 1000.0)]
                       (if (< (js/Math.abs (- k (js/Math.round k))) 1e-6)
                         (str (js/Math.round k) "k") (str (.toFixed k 1) "k")))
      (< (js/Math.abs (- v (js/Math.round v))) 1e-6) (str (js/Math.round v))
      :else (.toFixed (double v) 1))))

(defn- log-tick-values [[d0 d1] n]
  (let [lo (max log-floor (double d0)) hi (max lo (double d1))
        p0 (long (js/Math.floor (js/Math.log10 lo)))
        p1 (long (js/Math.ceil (js/Math.log10 hi)))
        mults (for [p (range p0 (inc p1)) m [1.0 5.0]] (* m (js/Math.pow 10 p)))
        inside (vec (filter #(<= lo % hi) mults))]
    (if (<= 2 (count inside) (+ n 3))
      inside
      (mapv #(js/Math.pow 10 (m/lerp (js/Math.log10 lo) (js/Math.log10 hi)
                                    (/ % (max 1 (dec n)))))
            (range (max 2 n))))))

(defn- make-tick-item [sc labels prefix d]
  {:tick/value d :tick/coord (sc d)
   :tick/label (or (get labels d)
                   (str prefix (if (keyword? d)
                                 (str/capitalize (name d))
                                 (format-num-short d))))})

(defn axis-ticks
  "Returns labeled 3D coordinate ticks [{:tick/value :tick/coord :tick/label}]."
  [channel-spec n]
  (if (contains? channel-spec :value)
    [{:tick/value (:value channel-spec) :tick/coord (:value channel-spec)
      :tick/label (str (:value channel-spec))}]
    (let [cfg (extract-scale-cfg channel-spec) sc (build-scale cfg)
          cnt (max 2 (long (or n 5))) [d0 d1] (:domain cfg)
          vals (case (:type cfg)
                 :nominal (:domain cfg)
                 :log (log-tick-values [d0 d1] cnt)
                 (mapv #(m/lerp d0 d1 (/ % (dec cnt))) (range cnt)))]
      (mapv #(make-tick-item sc (:tick/labels channel-spec)
                             (or (:tick/prefix channel-spec) "") %) vals))))

(defn- channel-encoder [ch fallback]
  (cond (nil? ch) (constantly fallback)
        (contains? ch :value) (constantly (:value ch))
        :else (build-scale (extract-scale-cfg ch))))

(defn- build-axis-spec [ch]
  (when ch
    {:axis/title (or (:title ch) (some-> (:field ch) name))
     :axis/range (channel-range ch) :axis/ticks (axis-ticks ch 5)}))

(defn- compile-row [mark-kind encs idx row]
  (let [ev (fn [k] (let [[f s] (get encs k)] (s (get row f))))
        x (double (ev :x)) y (double (ev :y)) z (double (ev :z))]
    {:mark/id (or (:country/id row) (:id row) (keyword (str "m-" idx)))
     :mark/kind mark-kind :mark/x x :mark/y y :mark/z z :mark/position [x y z]
     :mark/size (double (ev :size)) :mark/color (ev :color) :mark/datum row}))

(defn- check-marks-invariants [marks {bx :x by :y bz :z}]
  (let [fin? #(and (number? %) (js/Number.isFinite (double %)))
        in? (fn [v [a b]]
              (<= (- (double a) 1e-6) (double v) (+ (double b) 1e-6)))]
    {:all-in-bounds?
     (every? #(and (in? (:mark/x %) bx) (in? (:mark/y %) by)
                   (in? (:mark/z %) bz)) marks)
     :finite-coords?
     (every? #(every? fin? [(:mark/x %) (:mark/y %)
                            (:mark/z %) (:mark/size %)]) marks)
     :positive-sizes? (every? #(pos? (:mark/size %)) marks)
     :mark-count (count marks)}))

(defn compile-spec
  "Compiles a Vega-Lite-3D EDN spec and rows into 3D marks, axes, and checks."
  [vl-spec rows]
  (let [enc (:vl/encoding vl-spec) kind (or (:vl/mark vl-spec) :sphere)
        fb {:x 0.0 :y 0.0 :z 0.0 :size 0.14 :color "#38bdf8"}
        encs (into {} (for [[k v] fb :let [ch (get enc k)]]
                        [k [(:field ch) (channel-encoder ch v)]]))
        marks (vec (map-indexed #(compile-row kind encs %1 %2) rows))
        bounds (into {} (for [k [:x :y :z]]
                          [k (or (get-in vl-spec [:vl/bounds k])
                                 (channel-range (get enc k)) [-1e6 1e6])]))]
    {:vl/mark kind :vl/marks marks
     :vl/axes {:x (build-axis-spec (:x enc)) :y (build-axis-spec (:y enc))
               :z (build-axis-spec (:z enc))}
     :vl/invariant-check (check-marks-invariants marks bounds)}))
