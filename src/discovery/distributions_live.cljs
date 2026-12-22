(ns discovery.distributions-live
  "Pure ClojureScript online statistical engine for universal live animation:
   coordinate-compressed Fenwick tree (BIT) for O(log N) exact ranks,
   order statistics, Hyndman-Fan type-7 quantiles, and Tukey whiskers;
   Pebay/Welford O(1) central moments (mean, Bessel SD, Fisher skewness);
   local-support additive Gaussian KDE; and strict invariant checks.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.math :as m]))

(defn compile-rank-index
  "Assigns every sample index [0..n-1] a unique sorted rank [0..n-1]
   with stable tie-breaking. Returns {:rank/sorted vals :rank/of-idx ranks}."
  [samples]
  (let [n (count samples)
        pairs (sort-by (fn [[i v]] [(double v) i])
                       (map-indexed vector samples))
        sorted-vals (mapv (comp double second) pairs)
        ranks (reduce-kv (fn [acc r [orig-i _]] (assoc acc orig-i r))
                         (vec (repeat n 0))
                         (vec pairs))]
    {:rank/sorted sorted-vals
     :rank/of-idx ranks}))

(defn- bit-lsb [i]
  (bit-and i (- i)))

(defn bit-empty
  "Creates a 1-indexed Fenwick tree (BIT) of capacity n filled with zeros."
  [n]
  (vec (repeat (inc (max 0 (int n))) 0)))

(defn bit-add
  "Adds delta at 0-based rank in O(log N) time."
  [bit rank delta]
  (let [limit (dec (count bit))]
    (loop [i (inc (int rank)) b bit]
      (if (> i limit)
        b
        (recur (+ i (bit-lsb i)) (assoc b i (+ (nth b i) delta)))))))

(defn bit-sum
  "Returns prefix sum of counts for 0-based ranks [0..rank] in O(log N)."
  [bit rank]
  (let [r (min (dec (dec (count bit))) (int rank))]
    (loop [i (inc r) acc 0]
      (if (<= i 0)
        acc
        (recur (- i (bit-lsb i)) (+ acc (nth bit i)))))))

(defn- highest-pow2 [n]
  (loop [p 1]
    (if (> (* 2 p) n) p (recur (* 2 p)))))

(defn bit-select
  "Binary lifting on BIT returning smallest 0-based rank with prefix > k
   (0-based order statistic) in O(log N) time."
  [bit k]
  (let [limit (dec (count bit))]
    (if (<= limit 0)
      0
      (loop [step (highest-pow2 limit) pos 0 rem-k (int k)]
        (if (zero? step)
          (min (dec limit) pos)
          (let [cand (+ pos step)]
            (if (and (<= cand limit) (<= (nth bit cand) rem-k))
              (recur (bit-shift-right step 1) cand (- rem-k (nth bit cand)))
              (recur (bit-shift-right step 1) pos rem-k))))))))

(defn bit-quantile
  "Exact Hyndman-Fan type-7 quantile over BIT in O(log N) time."
  [bit sorted-vals n p]
  (cond
    (<= n 0) 0.0
    (= n 1) (double (nth sorted-vals (bit-select bit 0)))
    :else
    (let [idx (* (m/clamp (double p) 0.0 1.0) (dec n))
          lo (int (js/Math.floor idx))
          hi (min (dec n) (inc lo))
          vlo (nth sorted-vals (bit-select bit lo))
          vhi (if (= lo hi) vlo (nth sorted-vals (bit-select bit hi)))]
      (m/lerp vlo vhi (- idx lo)))))

(defn lower-bound
  "First index i in sorted-vals with (nth sorted-vals i) >= x, else count."
  [sorted-vals x]
  (let [target (double x)]
    (loop [lo 0 hi (count sorted-vals)]
      (if (>= lo hi)
        lo
        (let [mid (bit-shift-right (+ lo hi) 1)]
          (if (< (double (nth sorted-vals mid)) target)
            (recur (inc mid) hi)
            (recur lo mid)))))))

(defn upper-bound
  "First index i in sorted-vals with (nth sorted-vals i) > x, else count."
  [sorted-vals x]
  (let [target (double x)]
    (loop [lo 0 hi (count sorted-vals)]
      (if (>= lo hi)
        lo
        (let [mid (bit-shift-right (+ lo hi) 1)]
          (if (<= (double (nth sorted-vals mid)) target)
            (recur (inc mid) hi)
            (recur lo mid)))))))

(def empty-moments
  "Zeroed Pebay/Welford central moment accumulator."
  {:m/n 0 :m/mean 0.0 :m/m2 0.0 :m/m3 0.0})

(defn push-moment
  "O(1) numerically stable Pebay (2008) central moment update."
  [{:m/keys [n mean m2 m3]} x]
  (let [n1 (inc n)
        d (- (double x) mean)
        dn (/ d (double n1))
        t1 (* d dn (double n))
        nm3 (+ m3 (* t1 dn (double (- n1 2))) (* -3.0 dn m2))]
    {:m/n n1 :m/mean (+ mean dn) :m/m2 (+ m2 t1) :m/m3 nm3}))

(defn moments->stats
  "Converts Pebay central moments into exact mean, Bessel SD, Fisher skew."
  [{:m/keys [n mean m2 m3]}]
  (let [sd (if (<= n 1) 0.0 (js/Math.sqrt (/ (max 0.0 m2) (double (dec n)))))
        sk (if (or (< n 3) (<= sd 1e-9))
             0.0
             (/ m3 (* (double n) (js/Math.pow sd 3))))]
    {:stat/n n :stat/mean mean :stat/sd sd :stat/skew sk}))

(defn- kde-grid-xs [[dmin dmax] n-grid]
  (let [m (max 8 (int n-grid))
        span (max 1e-6 (- (double dmax) (double dmin)))]
    (mapv #(+ (double dmin) (* span (/ (double %) (dec m)))) (range m))))

(defn empty-live-state
  "Creates an empty online state tracker for a group's streaming observations."
  [sorted-vals domain bw n-bins n-grid]
  (let [n (count sorted-vals)
        bw-pos (max 1e-6 (double bw))
        inv (/ 1.0 (* (double (max 1 n)) bw-pos (js/Math.sqrt m/two-pi)))]
    {:live/bit (bit-empty n)
     :live/sorted sorted-vals
     :live/moments empty-moments
     :live/bins (vec (repeat (max 1 (int n-bins)) 0))
     :live/kde-xs (kde-grid-xs domain n-grid)
     :live/kde-sums (vec (repeat (max 8 (int n-grid)) 0.0))
     :live/kde-inv inv
     :live/bw bw-pos
     :live/n-full n
     :live/domain domain}))

(defn- add-local-kernel
  [sums xs x bw]
  (let [inv-bw (/ 1.0 bw)
        cutoff (* 4.5 bw)
        xi (double x)]
    (reduce-kv (fn [acc k xk]
                 (let [dx (- (double xk) xi)]
                   (if (> (js/Math.abs dx) cutoff)
                     acc
                     (let [z (* dx inv-bw)]
                       (assoc acc k (+ (nth acc k)
                                       (js/Math.exp (* -0.5 z z))))))))
               sums xs)))

(defn push-observation
  "Incrementally integrates one observation in O(log N + local KDE support)."
  [st x rank bin-idx]
  (-> st
      (update :live/bit bit-add rank 1)
      (update :live/moments push-moment x)
      (update :live/bins update bin-idx inc)
      (update :live/kde-sums add-local-kernel
              (:live/kde-xs st) x (:live/bw st))))

(defn- extract-outliers
  [bit sv cnt-below cnt-up n]
  (let [lo (mapv #(nth sv (bit-select bit %)) (range cnt-below))
        hi (mapv #(nth sv (bit-select bit %)) (range cnt-up n))]
    (into lo hi)))

(defn- empty-summary []
  {:stat/n 0 :stat/min 0.0 :stat/q1 0.0 :stat/median 0.0 :stat/q3 0.0
   :stat/max 0.0 :stat/iqr 0.0 :stat/mean 0.0 :stat/sd 0.0 :stat/skew 0.0
   :stat/lower-fence 0.0 :stat/upper-fence 0.0 :stat/whisker-low 0.0
   :stat/whisker-high 0.0 :stat/outliers []})

(defn- fences-and-whiskers
  [bit sv n q1 med q3]
  (let [iqr (- q3 q1)
        lf (- q1 (* 1.5 iqr))
        uf (+ q3 (* 1.5 iqr))
        cnt-below (bit-sum bit (dec (lower-bound sv lf)))
        cnt-up (bit-sum bit (dec (upper-bound sv uf)))
        in-cnt (- cnt-up cnt-below)
        wlo (if (pos? in-cnt) (nth sv (bit-select bit cnt-below)) med)
        whi (if (pos? in-cnt) (nth sv (bit-select bit (dec cnt-up))) med)]
    {:stat/iqr iqr :stat/lower-fence lf :stat/upper-fence uf
     :stat/whisker-low wlo :stat/whisker-high whi
     :stat/outliers (extract-outliers bit sv cnt-below cnt-up n)}))

(defn live-summary
  "Computes exact live Tukey summary + moments in O(log N + #outliers)."
  [{:live/keys [bit sorted moments]}]
  (let [n (:m/n moments)]
    (if (zero? n)
      (empty-summary)
      (let [q1 (bit-quantile bit sorted n 0.25)
            med (bit-quantile bit sorted n 0.50)
            q3 (bit-quantile bit sorted n 0.75)
            mn (double (nth sorted (bit-select bit 0)))
            mx (double (nth sorted (bit-select bit (dec n))))
            fw (fences-and-whiskers bit sorted n q1 med q3)]
        (merge (moments->stats moments) fw
               {:stat/min mn :stat/q1 q1 :stat/median med
                :stat/q3 q3 :stat/max mx})))))

(defn live-kde-curve
  "Returns additive fixed-n Gaussian KDE points [{:kde/x :kde/density}]."
  [{:live/keys [kde-xs kde-sums kde-inv]}]
  (mapv (fn [x s] {:kde/x x :kde/density (* kde-inv s)}) kde-xs kde-sums))

(defn approx-eq?
  "Tolerance helper for floating-point parity assertions."
  [a b tol]
  (<= (js/Math.abs (- (double a) (double b))) tol))

(defn summaries-match?
  "Checks exact parity between live BIT/Pebay summary and dist/tukey-summary."
  [a b tol]
  (let [keys-num [:stat/min :stat/whisker-low :stat/q1 :stat/median :stat/q3
                  :stat/whisker-high :stat/max :stat/iqr :stat/mean :stat/sd
                  :stat/skew :stat/lower-fence :stat/upper-fence]
        nums-ok? (every? #(approx-eq? (get a %) (get b %) tol) keys-num)
        outs-ok? (and (= (count (:stat/outliers a)) (count (:stat/outliers b)))
                      (every? true? (map #(approx-eq? %1 %2 tol)
                                         (:stat/outliers a)
                                         (:stat/outliers b))))]
    (and (= (:stat/n a) (:stat/n b)) nums-ok? outs-ok?)))
