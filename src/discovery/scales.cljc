(ns discovery.scales
  "Pure cross-platform (.cljc) scale transforms, binary search, and numeric
   axis ticks. Keeps display formatting separate from scale math."
  (:require [discovery.platform :as p]))

(def ^:private log-floor 1e-6)

(defn- clamp-val
  [x lo hi]
  (if (p/nan? x) lo (max lo (min hi x))))

(defn- lerp-range
  [t r0 r1]
  (+ (double r0) (* (double t) (- (double r1) (double r0)))))

(defn- safe-norm
  [v a b clamp?]
  (let [span (- (double b) (double a))
        raw (cond
              (zero? span) 0.5
              (not (p/finite? span))
              (/ (- (* 0.5 (double v)) (* 0.5 (double a)))
                 (- (* 0.5 (double b)) (* 0.5 (double a))))
              :else (/ (- (double v) (double a)) span))]
    (if clamp? (clamp-val raw 0.0 1.0) raw)))

(defn- safe-log10
  [x]
  (p/log10 (max log-floor (double x))))

(defn- signed-sqrt
  [x]
  (let [v (double x)]
    (if (neg? v) (- (p/sqrt (- v))) (p/sqrt v))))

(defn- cont-scale-fn
  [xf [d0 d1] [r0 r1] clamp?]
  (if (or (nil? d0) (nil? d1) (nil? r0) (nil? r1))
    (fn [_] (double (or r0 0.0)))
    (let [a (xf d0)
          b (xf d1)]
      (fn [x]
        (if (nil? x)
          (double r0)
          (lerp-range (safe-norm (xf x) a b clamp?) r0 r1))))))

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
  "Maps domain [d0 d1] via cube-root so 3D volume stays proportional."
  ([domain range] (cont-scale-fn #(p/cbrt (double %)) domain range false))
  ([domain range x] ((scale-cbrt domain range) x)))

(defn- nominal-lookup
  [domain range x]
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

(defn scale-ordinal
  "Maps ordered discrete domain items onto range items (cycling on wrap)."
  ([domain range]
   (let [idx-map (zipmap (vec domain) (clojure.core/range))]
     (fn [x]
       (cond
         (empty? range) nil
         (map? range) (get range x (first (vals range)))
         :else (nth range (mod (get idx-map x 0) (count range)))))))
  ([domain range x] ((scale-ordinal domain range) x)))

(defn bisect-left
  "Binary search returning first index i in sorted-xs with xs[i] >= target."
  [sorted-xs target]
  (let [t (double target)]
    (loop [lo 0
           hi (count sorted-xs)]
      (if (>= lo hi)
        lo
        (let [mid (quot (+ lo hi) 2)]
          (if (< (double (nth sorted-xs mid)) t)
            (recur (inc mid) hi)
            (recur lo mid)))))))

(defn- quantile-thresholds
  [sorted-xs k]
  (let [n (count sorted-xs)]
    (if (or (zero? n) (<= k 1))
      []
      (mapv (fn [i]
              (let [p (/ (double i) (double k))
                    idx (* p (dec n))
                    lo (int (p/floor idx))
                    hi (min (dec n) (inc lo))]
                (lerp-range (- idx lo)
                            (nth sorted-xs lo)
                            (nth sorted-xs hi))))
            (range 1 k)))))

(defn scale-quantile
  "Maps numeric samples into discrete buckets in range by sample quantiles."
  ([values range]
   (let [sorted-xs (vec (sort (map double (filter p/finite? values))))
         rng (vec range)
         k (count rng)
         cuts (quantile-thresholds sorted-xs k)]
     (fn [x]
       (when (pos? k)
         (if (p/finite? x)
           (nth rng (min (dec k) (bisect-left cuts x)))
           (first rng))))))
  ([values range x] ((scale-quantile values range) x)))

(defn scale-time
  "Maps numeric epoch-millisecond domain [t0 t1] linearly to [r0 r1]."
  ([domain range] (cont-scale-fn double domain range false))
  ([domain range x] ((scale-time domain range) x)))

(defn- band-metrics
  [n [r0 r1] pad-in pad-out]
  (let [span (- (double r1) (double r0))
        denom (max 1e-6 (+ (double n) (- (double pad-in)) (* 2.0 pad-out)))
        step (if (zero? n) 0.0 (/ span denom))
        bw (* step (- 1.0 (double pad-in)))]
    {:step step :bandwidth bw :offset (* step (double pad-out))}))

(defn- band-range-fns
  [dom r0 step bandwidth offset]
  (let [idx-map (zipmap dom (range))
        start-fn (fn [d]
                   (when-let [i (get idx-map d)]
                     (+ (double r0) offset (* (double i) step))))
        center-fn (fn [d]
                    (when-let [s (start-fn d)]
                      (+ s (* 0.5 bandwidth))))]
    [start-fn center-fn]))

(defn scale-band
  "Builds a band scale descriptor map with :scale/bandwidth and :scale/step."
  ([domain range] (scale-band domain range {}))
  ([domain [r0 r1] opts]
   (let [dom (vec domain)
         pad (clamp-val (double (or (:padding opts) 0.0)) 0.0 0.99)
         pi (clamp-val (double (or (:padding-inner opts) pad)) 0.0 0.99)
         po (clamp-val (double (or (:padding-outer opts) pad)) 0.0 1.0)
         {:keys [step bandwidth offset]} (band-metrics
                                           (count dom) [r0 r1] pi po)
         [start-fn center-fn] (band-range-fns dom r0 step bandwidth offset)]
     {:scale/type :band :scale/domain dom :scale/range [r0 r1]
      :scale/bandwidth bandwidth :scale/step step
      :scale/padding pad :scale/padding-inner pi :scale/padding-outer po
      :scale/start-fn start-fn :scale/center-fn center-fn})))

(defn band-start
  "Returns leading edge coordinate of datum d in a scale-band map."
  [bs d]
  ((:scale/start-fn bs) d))

(defn band-center
  "Returns midpoint coordinate of datum d in a scale-band map."
  [bs d]
  ((:scale/center-fn bs) d))

(defn- cscale
  [xf {:keys [domain range clamp?]}]
  (cont-scale-fn xf domain range clamp?))

(defmulti build-scale
  "Open multimethod building a callable scale fn from a scale config map."
  (fn [cfg] (or (:type cfg) :linear)))

(defmethod build-scale :linear [c] (cscale double c))
(defmethod build-scale :log [c] (cscale safe-log10 c))
(defmethod build-scale :sqrt [c] (cscale signed-sqrt c))
(defmethod build-scale :cbrt [c] (cscale #(p/cbrt (double %)) c))
(defmethod build-scale :time [c] (cscale double c))
(defmethod build-scale :nominal [c] (scale-nominal (:domain c) (:range c)))
(defmethod build-scale :ordinal [c] (scale-ordinal (:domain c) (:range c)))
(defmethod build-scale :quantile [c] (scale-quantile (:domain c) (:range c)))
(defmethod build-scale :band [c]
  (let [bs (scale-band (:domain c) (:range c) c)]
    (if (= :start (:align c)) (:scale/start-fn bs) (:scale/center-fn bs))))
(defmethod build-scale :default [c] (cscale double c))

(defn nice-step
  "Computes a Heckbert-style human-friendly step (1, 2, 5, 10 * 10^k)."
  [span target-count]
  (let [s (p/abs (double span))]
    (if-not (p/finite? s)
      ##NaN
      (let [raw (/ (max 1e-300 s) (max 1.0 (double (or target-count 5))))
            mag (p/pow 10.0 (p/floor (p/log10 raw)))
            err (/ raw mag)]
        (cond
          (>= err 7.5) (* 10.0 mag)
          (>= err 3.5) (* 5.0 mag)
          (>= err 1.5) (* 2.0 mag)
          :else mag)))))

(defn- safe-lerp-endpoints
  [a b cnt]
  (let [denom (max 1 (dec cnt))]
    (mapv (fn [i]
            (let [t (/ (double i) (double denom))]
              (+ (* (- 1.0 t) a) (* t b))))
          (range cnt))))

(defn- log-tick-candidates
  [lo hi n]
  (let [p0 (long (p/floor (p/log10 lo)))
        p1 (long (p/ceil (p/log10 hi)))
        mults (for [pw (range p0 (inc p1)) m [1.0 5.0]]
                (* m (p/pow 10.0 pw)))
        inside (vec (filter #(<= lo % hi) mults))]
    (if (<= 2 (count inside) (+ n 3))
      inside
      (mapv #(p/pow 10.0 (lerp-range (/ % (max 1 (dec n)))
                                     (p/log10 lo) (p/log10 hi)))
            (range (max 2 n))))))

(defn- log-tick-values
  [[d0 d1] n]
  (let [a (double (or d0 log-floor))
        b (double (or d1 log-floor))
        lo (max log-floor (min a b))
        hi (max log-floor (max a b))]
    (if (or (not (p/finite? lo)) (not (p/finite? hi)) (<= hi lo))
      [lo]
      (let [ticks (log-tick-candidates lo hi n)]
        (if (> a b) (vec (rseq ticks)) ticks)))))

(defn- linear-tick-values
  [[d0 d1] cnt]
  (let [a (double (or d0 0.0))
        b (double (or d1 0.0))
        span (- b a)
        step (nice-step span (max 1 (dec cnt)))
        lo (min a b)
        hi (max a b)]
    (cond
      (zero? span) [a]
      (or (not (p/finite? span)) (not (p/finite? step)) (<= step 0.0))
      (safe-lerp-endpoints a b cnt)
      :else (let [tol (* 1e-9 step)
                  start (* (p/ceil (/ (- lo tol) step)) step)]
              (loop [v start out []]
                (if (or (> v (+ hi tol)) (>= (count out) (+ cnt 4)))
                  (if (>= (count out) 2) out (safe-lerp-endpoints a b cnt))
                  (recur (+ v step) (conj out v))))))))

(defn axis-ticks
  "Returns tick maps [{:tick/value :tick/coord}] for numeric or categorical."
  ([scale-cfg] (axis-ticks scale-cfg 5))
  ([scale-cfg n]
   (let [sc (build-scale scale-cfg)
         cnt (max 2 (long (or n 5)))
         stype (or (:type scale-cfg) :linear)
         vals (case stype
                (:nominal :ordinal :band) (:domain scale-cfg)
                :log (log-tick-values (:domain scale-cfg) cnt)
                :quantile (quantile-thresholds
                           (sort (map double
                                      (filter p/finite? (:domain scale-cfg))))
                           (max 2 (count (:range scale-cfg))))
                (linear-tick-values (:domain scale-cfg) cnt))]
     (mapv (fn [v] {:tick/value v :tick/coord (sc v)}) vals))))

(defn- format-sci
  [fv decimals]
  (let [sign (if (neg? fv) "-" "")
        av (p/abs fv)
        raw-e (int (p/floor (p/log10 av)))
        raw-m (/ av (p/pow 10.0 raw-e))
        [m e] (cond
                (>= raw-m 10.0) [(/ raw-m 10.0) (inc raw-e)]
                (< raw-m 1.0) [(* raw-m 10.0) (dec raw-e)]
                :else [raw-m raw-e])
        ms (p/format-num m decimals)
        carry? (and (>= (count ms) 2) (= \1 (first ms)) (= \0 (second ms)))
        m2 (if carry? (p/format-num (/ m 10.0) decimals) ms)
        e2 (if carry? (inc e) e)]
    (str sign m2 "e+" e2)))

(defn- format-finite-tick
  [fv prefix decimals]
  (let [av (p/abs fv)]
    (str prefix
         (cond
           (>= av 1e15) (format-sci fv decimals)
           (>= av 1e6) (str (/ (p/round (/ fv 1e5)) 10.0) "M")
           (>= av 1000.0)
           (let [k (/ fv 1000.0)]
             (if (< (p/abs (- k (p/round k))) 1e-6)
               (str (p/round k) "k")
               (str (p/format-num k decimals) "k")))
           (< (p/abs (- fv (p/round fv))) 1e-6) (str (p/round fv))
           :else (p/format-num fv decimals)))))

(defn format-tick-label
  "Formats a numeric, keyword, or string tick value for display."
  ([v] (format-tick-label v {}))
  ([v {:keys [prefix decimals] :or {prefix "" decimals 1}}]
   (cond
     (nil? v) ""
     (keyword? v) (str prefix (name v))
     (not (number? v)) (str prefix v)
     (not (p/finite? v)) (str prefix (p/format-num v decimals))
     :else (format-finite-tick (double v) prefix decimals))))
