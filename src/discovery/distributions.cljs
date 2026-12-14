(ns discovery.distributions
  "Pure ClojureScript statistical distribution engine: deterministic sampling,
   order statistics & Tukey summaries, Silverman KDE, density-normalized
   histograms, 3D lane coordinates, and mathematical invariant checks.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.math :as m]))

(def default-domain [0.0 100.0])
(def x-span 6.4)
(def floor-y -1.4)
(def max-h 2.6)

(defn next-rng
  "Pure linear congruential generator returning [next-seed unit-float]."
  [seed]
  (let [n (mod (+ (* 1664525 (long seed)) 1013904223) 4294967296)]
    [n (/ n 4294967296.0)]))

(defn gaussian
  "Box-Muller transform returning [next-seed standard-normal]."
  [seed]
  (let [[s1 u1r] (next-rng seed)
        [s2 u2] (next-rng s1)
        u1 (max 1e-9 u1r)
        r (js/Math.sqrt (* -2.0 (js/Math.log u1)))]
    [s2 (* r (js/Math.cos (* m/two-pi u2)))]))

(defn sample-normal
  "Draws n clamped normal values around mu with spread sd."
  [seed n mu sd dmin dmax]
  (loop [s seed i 0 out []]
    (if (>= i n)
      out
      (let [[ns z] (gaussian s)]
        (recur ns (inc i)
               (conj out (m/clamp (+ mu (* sd z)) dmin dmax)))))))

(defn sample-skew-right
  "Draws n right-skewed positive tail values shifted by loc."
  [seed n loc scale shape dmin dmax]
  (loop [s seed i 0 out []]
    (if (>= i n)
      out
      (let [[s1 u] (next-rng s)
            [s2 z] (gaussian s1)
            expo (js/Math.pow (- (js/Math.log (max 1e-9 u))) shape)
            v (+ loc (* scale expo) (* 0.25 scale z))]
        (recur s2 (inc i) (conj out (m/clamp v dmin dmax)))))))

(defn sample-skew-left
  "Draws n left-skewed values mirrored below cap."
  [seed n cap scale shape dmin dmax]
  (let [raw (sample-skew-right seed n 0.0 scale shape 0.0 (- cap dmin))]
    (mapv #(m/clamp (- cap %) dmin dmax) raw)))

(defn sample-bimodal
  "Draws n values from a weighted two-mode Gaussian mixture."
  [seed n w1 mu1 sd1 mu2 sd2 dmin dmax]
  (loop [s seed i 0 out []]
    (if (>= i n)
      out
      (let [[s1 u] (next-rng s)
            [s2 z] (gaussian s1)
            [mu sd] (if (< u w1) [mu1 sd1] [mu2 sd2])]
        (recur s2 (inc i)
               (conj out (m/clamp (+ mu (* sd z)) dmin dmax)))))))

(defn quantile
  "Hyndman-Fan type-7 linear quantile for pre-sorted non-empty vector."
  [sorted-xs p]
  (let [n (count sorted-xs)]
    (if (<= n 1)
      (double (or (first sorted-xs) 0.0))
      (let [idx (* (m/clamp (double p) 0.0 1.0) (dec n))
            lo (int (js/Math.floor idx))
            hi (min (dec n) (inc lo))]
        (m/lerp (nth sorted-xs lo) (nth sorted-xs hi) (- idx lo))))))

(defn mean
  "Arithmetic sample mean."
  [xs]
  (if (empty? xs) 0.0 (/ (reduce + 0.0 xs) (double (count xs)))))

(defn std-dev
  "Bessel-corrected sample standard deviation."
  [xs mu]
  (let [n (count xs)]
    (if (<= n 1)
      0.0
      (let [ss (reduce #(+ %1 (let [d (- %2 mu)] (* d d))) 0.0 xs)]
        (js/Math.sqrt (/ ss (double (dec n))))))))

(defn skewness
  "Sample skewness (Fisher moment coefficient)."
  [xs mu sd]
  (let [n (count xs)]
    (if (or (< n 3) (<= sd 1e-9))
      0.0
      (/ (reduce #(+ %1 (js/Math.pow (/ (- %2 mu) sd) 3)) 0.0 xs)
         (double n)))))

(defn tukey-summary
  "Computes exact 5-number summary, IQR fences, moments, and outliers."
  [xs]
  (let [s (vec (sort xs)) n (count s)]
    (if (zero? n)
      {:stat/n 0 :stat/min 0.0 :stat/q1 0.0 :stat/median 0.0 :stat/q3 0.0
       :stat/max 0.0 :stat/iqr 0.0 :stat/mean 0.0 :stat/sd 0.0 :stat/skew 0.0
       :stat/lower-fence 0.0 :stat/upper-fence 0.0 :stat/whisker-low 0.0
       :stat/whisker-high 0.0 :stat/outliers []}
      (let [q1 (quantile s 0.25) med (quantile s 0.5) q3 (quantile s 0.75)
            iqr (- q3 q1) lf (- q1 (* 1.5 iqr)) uf (+ q3 (* 1.5 iqr))
            inf (let [v (filterv #(<= lf % uf) s)] (if (seq v) v [med]))
            wlo (first inf) whi (peek inf) mu (mean s) sd (std-dev s mu)]
        {:stat/n n :stat/min (first s) :stat/whisker-low wlo
         :stat/q1 q1 :stat/median med :stat/q3 q3 :stat/whisker-high whi
         :stat/max (peek s) :stat/iqr iqr :stat/mean mu :stat/sd sd
         :stat/skew (skewness s mu sd) :stat/lower-fence lf
         :stat/upper-fence uf
         :stat/outliers (filterv #(or (< % wlo) (> % whi)) s)}))))

(defn silverman-bandwidth
  "Silverman's rule-of-thumb Gaussian KDE bandwidth with positive floor."
  [xs summary [dmin dmax]]
  (let [n (max 1 (count xs))
        sd (:stat/sd summary)
        iqr-s (/ (:stat/iqr summary) 1.34)
        spread (cond (and (pos? sd) (pos? iqr-s)) (min sd iqr-s)
                     (pos? sd) sd
                     (pos? iqr-s) iqr-s
                     :else 0.0)
        raw (* 0.9 spread (js/Math.pow (double n) -0.2))
        span (max 1e-6 (- (double dmax) (double dmin)))]
    (max (max 1e-3 (* 0.04 span)) raw)))

(defn- kde-at-x
  [xs bw inv-norm x]
  (let [s (reduce (fn [acc xi]
                    (let [z (/ (- (double x) (double xi)) bw)]
                      (+ acc (js/Math.exp (* -0.5 z z)))))
                  0.0 xs)]
    {:kde/x (double x) :kde/density (* inv-norm s)}))

(defn kde-curve
  "Evaluates Gaussian KDE over n-grid uniform points in [dmin, dmax]."
  ([xs bw domain] (kde-curve xs bw domain 64))
  ([xs bw [dmin dmax] n-grid]
   (let [m (max 8 (int n-grid))
         n (max 1 (count xs))
         inv (/ 1.0 (* (double n) bw (js/Math.sqrt m/two-pi)))
         span (max 1e-6 (- (double dmax) (double dmin)))]
     (mapv (fn [k]
             (kde-at-x xs bw inv (+ dmin (* span (/ (double k) (dec m))))))
           (range m)))))

(defn trapezoid-area
  "Computes trapezoidal integral over a KDE curve."
  [pts]
  (if (< (count pts) 2)
    0.0
    (reduce + 0.0
            (map (fn [a b]
                   (* 0.5 (- (:kde/x b) (:kde/x a))
                      (+ (:kde/density a) (:kde/density b))))
                 pts (rest pts)))))

(defn- bin-counts
  [xs dmin bw k]
  (reduce (fn [arr x]
            (let [idx (m/clamp (int (js/Math.floor (/ (- (double x) dmin) bw)))
                               0 (dec k))]
              (update arr idx inc)))
          (vec (repeat k 0))
          xs))

(defn histogram-bins
  "Bins xs into k equal-width density-normalized histogram buckets."
  [xs [dmin dmax] bin-count]
  (let [k (max 4 (int (or bin-count 20)))
        n (max 1 (count xs))
        span (max 1e-6 (- (double dmax) (double dmin)))
        bw (/ span k)
        cnts (bin-counts xs dmin bw k)]
    (mapv (fn [i]
            (let [x0 (+ dmin (* i bw)) c (nth cnts i)]
              {:bin/index i :bin/x0 x0 :bin/x1 (+ x0 bw)
               :bin/cx (+ x0 (* 0.5 bw)) :bin/width bw
               :bin/count c :bin/density (/ (double c) (* (double n) bw))}))
          (range k))))

(defn domain->wx
  "Maps scalar value inside [dmin, dmax] to Three.js world X [-3.2, +3.2]."
  [v [dmin dmax]]
  (let [span (max 1e-6 (- (double dmax) (double dmin)))
        t (m/clamp (/ (- (double v) dmin) span) 0.0 1.0)]
    (+ (* -0.5 x-span) (* x-span t))))

(defn lane-z-coords
  "Computes symmetric world Z lanes from front (+Z) to back (-Z)."
  [n layout-mode]
  (let [span (if (= layout-mode :overlaid) 1.1 4.4)]
    (if (<= n 1)
      [0.0]
      (mapv #(m/lerp (* 0.5 span) (* -0.5 span) (/ (double %) (dec n)))
            (range n)))))

(defn- box3d-spec
  [summary domain]
  {:box/wlo-wx (domain->wx (:stat/whisker-low summary) domain)
   :box/q1-wx (domain->wx (:stat/q1 summary) domain)
   :box/med-wx (domain->wx (:stat/median summary) domain)
   :box/mean-wx (domain->wx (:stat/mean summary) domain)
   :box/q3-wx (domain->wx (:stat/q3 summary) domain)
   :box/whi-wx (domain->wx (:stat/whisker-high summary) domain)
   :box/outliers-wx (mapv #(domain->wx % domain) (:stat/outliers summary))})

(defn- analyze-group
  [{:group/keys [samples] :as grp} domain bw-scale bin-count]
  (let [summary (tukey-summary samples)
        bw (* (silverman-bandwidth samples summary domain)
              (m/clamp (double (or bw-scale 1.0)) 0.35 2.5))
        kde (kde-curve samples bw domain 64)
        bins (histogram-bins samples domain bin-count)]
    (assoc grp
           :group/summary summary :group/bandwidth bw
           :group/kde-points kde :group/kde-area (trapezoid-area kde)
           :group/bins bins :group/box3d (box3d-spec summary domain)
           :group/rug-wx (mapv #(domain->wx % domain) samples))))

(defn- decorate-world-coords
  [grp z domain max-dens]
  (let [span (max 1e-6 (- (second domain) (first domain)))
        bw (if-let [b (first (:group/bins grp))] (:bin/width b) 1.0)
        world-bw (* (/ bw span) x-span 0.88)
        d->y (fn [d] (* max-h (/ (double d) max-dens)))]
    (assoc grp
           :group/z z
           :group/kde-points
           (mapv #(assoc % :kde/wx (domain->wx (:kde/x %) domain)
                         :kde/wy (+ floor-y (d->y (:kde/density %))))
                 (:group/kde-points grp))
           :group/bins
           (mapv (fn [b]
                   (let [h (max 0.02 (d->y (:bin/density b)))]
                     (assoc b :bin/wx (domain->wx (:bin/cx b) domain)
                            :bin/wy (+ floor-y (* 0.5 h))
                            :bin/h h :bin/w world-bw)))
                 (:group/bins grp)))))

(defn- lanes-ok?
  [groups]
  (let [zs (sort (map :group/z groups))]
    (if (< (count zs) 2)
      true
      (every? #(>= % 0.20) (map - (rest zs) zs)))))

(defn- quartiles-and-outliers-ok?
  [groups]
  (let [q-ok? (every? (fn [{s :group/summary}]
                        (<= (:stat/min s) (:stat/whisker-low s) (:stat/q1 s)
                            (:stat/median s) (:stat/q3 s)
                            (:stat/whisker-high s) (:stat/max s)))
                      groups)
        o-ok? (every? (fn [{s :group/summary}]
                        (every? #(or (< % (:stat/lower-fence s))
                                     (> % (:stat/upper-fence s)))
                                (:stat/outliers s)))
                      groups)]
    {:quartile-order? q-ok? :outliers-outside-fences? o-ok?}))

(defn- hist-and-kde-ok?
  [groups]
  (let [cnt-ok? (every? #(= (:stat/n (:group/summary %))
                            (reduce + 0 (map :bin/count (:group/bins %))))
                        groups)
        area-ok? (every? #(let [a (reduce + 0.0
                                          (map (fn [b] (* (:bin/density b)
                                                          (:bin/width b)))
                                               (:group/bins %)))]
                            (<= (js/Math.abs (- a 1.0)) 1e-4))
                         groups)
        kde-pos? (every? (fn [g] (every? #(>= (:kde/density %) 0.0)
                                         (:group/kde-points g)))
                         groups)]
    {:histogram-conserves-count? cnt-ok?
     :histogram-area-unity? area-ok?
     :kde-non-negative? kde-pos?}))

(defn check-invariants
  "Verifies quartile ordering, conservation, non-negativity, fences, and lanes."
  [groups plot-type layout-mode]
  (merge
   (quartiles-and-outliers-ok? groups)
   (hist-and-kde-ok? groups)
   {:n-groups (count groups)
    :total-samples (reduce + 0 (map #(count (:group/samples %)) groups))
    :plot-type plot-type
    :layout-mode layout-mode
    :kde-integrates-near-unity? (every? #(<= 0.45 (:group/kde-area %) 1.08)
                                        groups)
    :lanes-separated? (lanes-ok? groups)
    :bandwidth-positive? (every? #(pos? (:group/bandwidth %)) groups)}))

(defn compile-distributions
  "Compiles raw named groups into shared world coordinates and invariants."
  [{:keys [groups domain plot-type layout-mode bandwidth-scale bin-count]}]
  (let [dom (or domain default-domain)
        analyzed (mapv #(analyze-group % dom bandwidth-scale bin-count) groups)
        pk (fn [g] (max (apply max 0.0 (map :kde/density (:group/kde-points g)))
                        (apply max 0.0 (map :bin/density (:group/bins g)))))
        max-d (max 1e-6 (apply max 1e-6 (map pk analyzed)))
        zs (lane-z-coords (count analyzed) layout-mode)
        world (mapv #(decorate-world-coords %1 %2 dom max-d) analyzed zs)]
    {:dist/groups world
     :dist/max-density max-d
     :dist/domain dom
     :dist/axes {:x-range dom :y-max max-d :z-count (count world)}
     :dist/invariant-check (check-invariants world plot-type layout-mode)}))
