(ns discovery.blocks.timeseries
  "Pure cross-platform (.cljc) multi-series timeseries block using :time scale
   and bisect-left nearest-timestamp lookup. Emits axes, area polygon, thick
   polylines, crosshair focus marker, and legend labels in [0..1] IR space."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.scales :as scales]))

(def default-data
  "Clean-room synthetic multi-series epoch-ms timeseries dataset."
  {:series
   [{:id "demand" :label "Demand" :color "#38bdf8"
     :points [[0 32] [10 44] [20 39] [30 58] [40 72] [50 66]
              [60 81] [70 77] [80 90] [90 84] [100 94]]}
    {:id "supply" :label "Supply" :color "#34d399"
     :points [[0 28] [10 34] [20 42] [30 49] [40 57] [50 61]
              [60 68] [70 74] [80 79] [90 85] [100 88]]}
    {:id "baseline" :label "Baseline" :color "#a78bfa"
     :points [[0 40] [10 41] [20 44] [30 46] [40 48] [50 50]
              [60 52] [70 55] [80 57] [90 59] [100 62]]}]})

(defn- clamp01
  [x]
  (if-not (p/finite? x) 0.0 (max 0.0 (min 1.0 (double x)))))

(defn- clean-points
  [raw]
  (if-not (sequential? raw)
    []
    (->> raw
         (keep (fn [pt]
                 (cond
                   (and (map? pt) (p/finite? (:t pt)) (p/finite? (:v pt)))
                   [(double (:t pt)) (double (:v pt))]
                   (and (sequential? pt) (>= (count pt) 2)
                        (p/finite? (nth pt 0)) (p/finite? (nth pt 1)))
                   [(double (nth pt 0)) (double (nth pt 1))]
                   :else nil)))
         (sort-by first)
         vec)))

(defn lookup-nearest
  "Finds the nearest [t v] sample to target-t via scales/bisect-left."
  [points target-t]
  (let [pts (clean-points points)
        n (count pts)]
    (cond
      (zero? n) nil
      (not (p/finite? target-t)) (first pts)
      :else
      (let [ts (mapv first pts)
            idx (scales/bisect-left ts target-t)]
        (cond
          (zero? idx) (first pts)
          (>= idx n) (peek pts)
          :else
          (let [prev (nth pts (dec idx))
                curr (nth pts idx)
                dp (p/abs (- (double target-t) (first prev)))
                dc (p/abs (- (first curr) (double target-t)))]
            (if (<= dp dc) prev curr)))))))

(defn- unique-id
  [base seen]
  (if-not (contains? seen base)
    base
    (loop [k 1]
      (let [cand (str base "-" k)]
        (if (contains? seen cand) (recur (inc k)) cand)))))

(defn- sanitize-series
  [data]
  (let [raw (if (map? data) (:series data) nil)]
    (if-not (sequential? raw)
      []
      (first
       (reduce
        (fn [[acc seen] [idx s]]
          (let [pts (when (map? s) (clean-points (:points s)))]
            (if (seq pts)
              (let [sid (unique-id (str (or (:id s) (str "s-" idx))) seen)]
                [(conj acc {:id sid
                            :label (str (or (:label s) (:id s)
                                            (str "Series " idx)))
                            :color (or (:color s) (color/category-color idx))
                            :points pts})
                 (conj seen sid)])
              [acc seen])))
        [[] #{}]
        (map-indexed vector raw))))))

(defn- compute-domains
  [series]
  (let [all-pts (mapcat :points series)
        ts (map first all-pts)
        vs (map second all-pts)
        t0 (reduce min ts)
        t1 (reduce max ts)
        v0 (min 0.0 (reduce min vs))
        v1 (reduce max vs)
        td (if (< (- t1 t0) 1e-6) [(- t0 1.0) (+ t1 1.0)] [t0 t1])
        vd (if (< (- v1 v0) 1e-6) [(- v0 1.0) (+ v1 1.0)] [v0 v1])]
    [td vd]))

(defn- series-marks
  [series sx sy pad-y z-step]
  (vec
   (mapcat
    (fn [[idx {:keys [id color points]}]]
      (let [z (* idx z-step)
            u-pts (mapv (fn [[t v]] [(clamp01 (sx t)) (clamp01 (sy v))]) points)
            line-m (ir/make-mark :line (str "line-" id)
                                 {:mark/points u-pts :mark/stroke color
                                  :mark/stroke-width 2.4 :mark/z z
                                  :mark/opacity 0.96})]
        (if (and (zero? idx) (>= (count u-pts) 2))
          (let [base-pts (into u-pts [[(first (peek u-pts)) pad-y]
                                      [(ffirst u-pts) pad-y]])]
            [(ir/make-mark :poly (str "area-" id)
                           {:mark/points base-pts :mark/fill color
                            :mark/opacity 0.16 :mark/z 0.0})
             line-m])
          [line-m])))
    (map-indexed vector series))))

(defn- clamp-range
  [x lo hi]
  (if-not (p/finite? x) lo (max (double lo) (min (double hi) (double x)))))

(defn- focus-x
  [sx focus-t px rx]
  (let [raw (sx focus-t)]
    (if (p/finite? raw)
      (clamp-range raw px rx)
      (if (pos? (double focus-t)) rx px))))

(defn- focus-marks
  [series sx sy focus-t px rx pad-y top-y]
  (if-not (and (seq series) (p/finite? focus-t))
    []
    (let [fx (focus-x sx focus-t px rx)
          cross (ir/make-mark :line "crosshair"
                              {:mark/x fx :mark/y pad-y
                               :mark/x2 fx :mark/y2 top-y
                               :mark/stroke "#cbd5e1" :mark/stroke-width 1.1
                               :mark/opacity 0.55})
          dots (keep (fn [{:keys [id color points]}]
                       (when-let [[_ v] (lookup-nearest points focus-t)]
                         (ir/make-mark :point (str "focus-" id)
                                       {:mark/x fx
                                        :mark/y (clamp-range (sy v) pad-y top-y)
                                        :mark/r 0.015 :mark/fill color
                                        :mark/opacity 1.0})))
                     series)]
      (into [cross] dots))))

(defn- axes-marks
  [td vd pad-x pad-y right-x top-y]
  (let [xt (scales/axis-ticks
            {:type :time :domain td :range [pad-x right-x]} 5)
        yt (scales/axis-ticks
            {:type :linear :domain vd :range [pad-y top-y]} 4)]
    [(ir/make-mark :axis "axis-x"
                   {:mark/x pad-x :mark/y pad-y :mark/x2 right-x :mark/y2 pad-y
                    :mark/stroke "#64748b" :mark/ticks xt})
     (ir/make-mark :axis "axis-y"
                   {:mark/x pad-x :mark/y pad-y :mark/x2 pad-x :mark/y2 top-y
                    :mark/stroke "#64748b" :mark/ticks yt})]))

(defn- legend-marks
  [series pad-x]
  (vec (map-indexed
        (fn [idx {:keys [id label color]}]
          (let [lx (clamp01 (+ pad-x (* idx 0.22)))]
            (ir/make-mark :label (str "lbl-" id)
                          {:mark/x lx :mark/y 0.94 :mark/text label
                           :mark/fill color :mark/font-size 11
                           :mark/anchor "start"})))
        series)))

(defn- safe-midpoint
  [t0 t1]
  (let [a (double t0)
        b (double t1)
        span (- b a)]
    (if (p/finite? span)
      (+ a (* 0.5 span))
      (+ (* 0.5 a) (* 0.5 b)))))

(defn- build-ir-body
  [series opts]
  (let [px 0.10 py 0.12 rx 0.94 ty 0.86
        [td vd] (compute-domains series)
        sx (scales/build-scale {:type :time :domain td :range [px rx]})
        sy (scales/build-scale {:type :linear :domain vd :range [py ty]})
        ft (if (p/finite? (:focus-t opts))
             (double (:focus-t opts))
             (safe-midpoint (first td) (second td)))
        marks (concat (axes-marks td vd px py rx ty)
                      (series-marks series sx sy py 0.04)
                      (focus-marks series sx sy ft px rx py ty)
                      (when (not= false (:show-labels? opts))
                        (legend-marks series px)))]
    (ir/make-ir :timeseries :timeseries marks
                {:meta {:title "Timeseries"
                        :timeseries/series-count (count series)
                        :timeseries/focus-t ft
                        :timeseries/domain-x td :timeseries/domain-y vd}})))

(defn build-ir
  "Builds canonical Plot IR for a multi-series timeseries block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [series (sanitize-series data)]
     (if (empty? series)
       (ir/make-ir :timeseries :timeseries []
                   {:meta {:title "Timeseries (empty)"}})
       (build-ir-body series opts)))))
