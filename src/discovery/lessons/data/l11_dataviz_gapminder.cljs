(ns discovery.lessons.data.l11-dataviz-gapminder
  "Pure ClojureScript Gapminder historical dataset, log/linear interpolation,
   Vega-Lite-3D grammar builder, and Lesson 11 open scene specs.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.math :as m]
            [discovery.vegalite3d :as vl]))

(def floor-y -1.8)
(def keyframe-years [1952 1965 1980 1995 2010 2024])
(def region-order [:europe :americas :asia :africa :oceania])

(def region-palette
  {:europe   "#38bdf8"
   :americas "#f472b6"
   :asia     "#f59e0b"
   :africa   "#34d399"
   :oceania  "#a78bfa"})

(def defaults
  {:viz/year 1988
   :viz/auto-play? true
   :viz/play-speed 1.0
   :viz/mark :sphere
   :viz/z-encoding :fertility
   :viz/show-trails? true
   :viz/show-stems? true
   :viz/region-filter :all})

(defn- mk-country [id cname region frames]
  {:country/id id :country/name cname :country/region region
   :country/frames frames})

(def gapminder-countries
  [(mk-country :switzerland "Switzerland" :europe
    {1952 [14734 69.6 2.38 4.8]  1965 [22400 72.1 2.52 5.9]
     1980 [29400 75.8 1.55 6.3]  1995 [36200 78.6 1.48 7.0]
     2010 [54500 82.4 1.52 7.8]  2024 [78500 84.3 1.38 8.9]})
   (mk-country :sweden "Sweden" :europe
    {1952 [10700 71.9 2.22 7.1]  1965 [17200 73.9 2.42 7.7]
     1980 [22800 75.9 1.68 8.3]  1995 [28400 78.7 1.73 8.8]
     2010 [44800 81.5 1.98 9.4]  2024 [61200 83.4 1.52 10.6]})
   (mk-country :germany "Germany" :europe
    {1952 [7140 67.5 2.16 70.1]  1965 [14400 70.6 2.50 75.8]
     1980 [22800 73.1 1.56 78.3] 1995 [31500 76.6 1.25 81.7]
     2010 [42400 80.1 1.39 81.8] 2024 [58500 81.4 1.46 84.5]})
   (mk-country :uk "UK" :europe
    {1952 [9980 69.2 2.18 50.6]  1965 [14200 71.4 2.86 54.4]
     1980 [19400 73.7 1.89 56.3] 1995 [27900 76.7 1.71 58.0]
     2010 [39200 80.4 1.92 62.8] 2024 [52400 81.8 1.56 68.0]})
   (mk-country :norway "Norway" :europe
    {1952 [10100 72.7 2.58 3.3]  1965 [16100 73.8 2.93 3.7]
     1980 [27800 75.7 1.72 4.1]  1995 [41200 77.9 1.87 4.4]
     2010 [64800 81.1 1.95 4.9]  2024 [82600 83.5 1.44 5.5]})
   (mk-country :usa "USA" :americas
    {1952 [15900 68.4 3.31 157.6] 1965 [22800 70.2 2.91 194.3]
     1980 [31800 73.7 1.84 227.2] 1995 [42100 75.8 1.98 266.3]
     2010 [54600 78.6 1.93 309.3] 2024 [76300 78.4 1.66 336.0]})
   (mk-country :canada "Canada" :americas
    {1952 [11400 68.8 3.64 14.4] 1965 [17600 71.8 3.15 19.7]
     1980 [26500 75.1 1.74 24.5] 1995 [33400 78.1 1.64 29.3]
     2010 [43900 81.2 1.63 34.0] 2024 [55800 82.6 1.33 40.5]})
   (mk-country :brazil "Brazil" :americas
    {1952 [2600 50.9 6.15 56.6]  1965 [4200 56.8 5.66 83.5]
     1980 [8800 62.7 4.07 121.6] 1995 [10400 68.2 2.51 162.4]
     2010 [15200 73.8 1.81 195.7] 2024 [18900 75.8 1.62 216.4]})
   (mk-country :mexico "Mexico" :americas
    {1952 [3480 50.8 6.75 30.1]  1965 [5900 59.3 6.72 44.3]
     1980 [11200 66.6 4.71 69.3] 1995 [12600 72.5 2.94 92.6]
     2010 [17100 75.1 2.34 114.1] 2024 [22400 75.4 1.80 129.4]})
   (mk-country :china "China" :asia
    {1952 [540 44.0 6.11 572.0]   1965 [780 51.0 6.06 724.0]
     1980 [1150 66.8 2.61 987.0]  1995 [2950 69.9 1.66 1211.0]
     2010 [9800 75.0 1.63 1341.0] 2024 [22100 78.6 1.05 1410.0]})
   (mk-country :india "India" :asia
    {1952 [580 37.4 5.90 376.0]  1965 [790 45.0 5.82 499.0]
     1980 [1120 53.6 4.83 697.0] 1995 [1950 60.5 3.65 964.0]
     2010 [4500 66.5 2.58 1234.0] 2024 [9400 71.8 1.98 1441.0]})
   (mk-country :japan "Japan" :asia
    {1952 [3450 63.0 2.98 86.5]  1965 [9200 70.2 2.14 98.9]
     1980 [19600 76.1 1.75 116.8] 1995 [30400 79.6 1.42 125.4]
     2010 [36800 82.9 1.39 128.1] 2024 [47200 84.8 1.21 123.5]})
   (mk-country :south-korea "South Korea" :asia
    {1952 [1030 47.5 5.45 20.8]  1965 [1650 56.6 5.10 28.7]
     1980 [5100 66.1 2.82 38.1]  1995 [16900 73.8 1.63 45.1]
     2010 [32100 80.2 1.23 49.5] 2024 [50400 84.1 0.80 51.7]})
   (mk-country :vietnam "Vietnam" :asia
    {1952 [620 40.4 5.40 27.4]   1965 [740 46.8 6.45 38.1]
     1980 [890 62.6 5.05 53.7]   1995 [1980 71.4 2.67 74.0]
     2010 [4950 73.7 1.94 87.9]  2024 [13600 75.6 1.92 100.3]})
   (mk-country :indonesia "Indonesia" :asia
    {1952 [840 37.5 5.49 72.6]   1965 [1040 45.2 5.62 100.3]
     1980 [2280 57.6 4.43 147.5] 1995 [4920 65.0 2.72 197.4]
     2010 [8400 69.2 2.48 242.5] 2024 [15200 72.1 2.13 279.8]})
   (mk-country :singapore "Singapore" :asia
    {1952 [2450 60.4 6.61 1.1]   1965 [4600 67.2 4.66 1.9]
     1980 [15100 71.9 1.82 2.4]  1995 [37500 76.5 1.67 3.5]
     2010 [72400 81.7 1.15 5.1]  2024 [112000 84.2 0.98 6.0]})
   (mk-country :nigeria "Nigeria" :africa
    {1952 [1180 36.3 6.35 39.2]  1965 [1420 40.2 6.35 50.1]
     1980 [2450 45.5 6.78 73.5]  1995 [2120 46.1 6.26 108.0]
     2010 [4680 51.3 5.84 159.4] 2024 [5800 54.4 5.02 228.0]})
   (mk-country :kenya "Kenya" :africa
    {1952 [950 42.3 7.48 6.4]    1965 [1180 49.6 8.00 9.5]
     1980 [1620 58.1 7.45 16.3]  1995 [1780 55.2 5.34 27.3]
     2010 [2650 60.9 4.52 41.4]  2024 [5600 63.8 3.24 56.2]})
   (mk-country :south-africa "South Africa" :africa
    {1952 [4950 45.0 6.36 14.3]  1965 [7400 50.9 5.87 19.7]
     1980 [9600 57.1 4.78 29.1]  1995 [8850 61.2 3.12 41.4]
     2010 [12600 57.7 2.48 51.6] 2024 [14900 66.2 2.28 61.0]})
   (mk-country :egypt "Egypt" :africa
    {1952 [1520 41.9 6.62 21.8]  1965 [2150 49.4 6.55 30.3]
     1980 [3850 57.9 5.32 43.3]  1995 [5950 66.8 3.69 62.3]
     2010 [10200 70.3 2.98 84.1] 2024 [16100 72.5 2.78 113.5]})
   (mk-country :ethiopia "Ethiopia" :africa
    {1952 [440 34.1 7.17 19.1]   1965 [520 40.9 6.95 25.1]
     1980 [590 43.8 7.31 35.1]   1995 [580 49.2 6.89 56.6]
     2010 [1180 61.6 4.88 87.7]  2024 [2950 67.4 3.92 128.7]})
   (mk-country :rwanda "Rwanda" :africa
    {1952 [520 40.0 7.72 2.3]    1965 [610 43.5 7.92 3.2]
     1980 [880 48.2 7.86 5.1]    1995 [540 32.5 6.21 5.9]
     2010 [1450 63.3 4.35 10.2]  2024 [3100 67.8 3.62 14.3]})
   (mk-country :australia "Australia" :oceania
    {1952 [11200 69.1 3.18 8.6]  1965 [16500 70.9 2.98 11.4]
     1980 [22900 74.5 1.89 14.7] 1995 [31800 78.1 1.82 18.1]
     2010 [45200 81.8 1.95 22.0] 2024 [61400 83.9 1.63 26.8]})
   (mk-country :new-zealand "New Zealand" :oceania
    {1952 [11800 69.4 3.53 2.0]  1965 [16200 71.1 3.66 2.6]
     1980 [19400 73.1 2.03 3.1]  1995 [24800 76.8 2.00 3.7]
     2010 [34200 80.7 2.15 4.4]  2024 [49200 82.8 1.65 5.3]})])

(defn- year-bracket [y]
  (cond (<= y 1965.0) [1952 1965]
        (<= y 1980.0) [1965 1980]
        (<= y 1995.0) [1980 1995]
        (<= y 2010.0) [1995 2010]
        :else [2010 2024]))

(defn- log-lerp [a b t]
  (cond (zero? t) (double a)
        (== t 1.0) (double b)
        :else (js/Math.exp (m/lerp (js/Math.log (double a))
                                   (js/Math.log (double b)) t))))

(defn interpolate-country
  "Interpolates a country map at continuous year in [1952.0, 2024.0]."
  [country year]
  (let [y (m/clamp (double year) 1952.0 2024.0)
        [y0 y1] (year-bracket y)
        t (/ (- y y0) (- y1 y0))
        frames (:country/frames country)
        [g0 l0 f0 p0] (get frames y0)
        [g1 l1 f1 p1] (get frames y1)]
    {:country/id (:country/id country)
     :country/name (:country/name country)
     :country/region (:country/region country)
     :year y :gdp-per-cap (log-lerp g0 g1 t)
     :life-exp (m/lerp l0 l1 t) :fertility (m/lerp f0 f1 t)
     :pop-m (m/lerp p0 p1 t)}))

(defn filter-countries
  "Returns countries matching region-filter (or all 24 when :all / unknown)."
  [region-filter]
  (if (contains? region-palette region-filter)
    (filterv #(= (:country/region %) region-filter) gapminder-countries)
    gapminder-countries))

(defn rows-for-year
  "Returns interpolated Gapminder country rows for year and region-filter."
  ([year] (rows-for-year year :all))
  ([year region-filter]
   (mapv #(interpolate-country % year) (filter-countries region-filter))))

(defn- quant-ch [field title stype domain range]
  {:field field :type :quantitative :title title
   :scale {:type stype :domain domain :range range :clamp? true}})

(defn- z-encoding-spec [z-enc]
  (case z-enc
    :region {:field :country/region :type :nominal :title "World Region"
             :scale {:type :nominal :domain region-order
                     :range [-1.8 -0.9 0.0 0.9 1.8]}}
    :flat-2d {:value 0.0 :title "Flat 2D (Z = 0)"}
    (quant-ch :fertility "Fertility (children)" :linear [0.8 8.0] [-2.2 2.2])))

(defn vega-lite-3d-spec
  "Builds an open Vega-Lite-3D EDN grammar map for Gapminder 3D."
  [opts]
  {:vl/mark (if (contains? #{:sphere :bar :pin} (:viz/mark opts))
              (:viz/mark opts) :sphere)
   :vl/bounds {:x [-2.8 2.8] :y [-1.75 1.95] :z [-2.2 2.2]}
   :vl/encoding
   {:x (assoc (quant-ch :gdp-per-cap "GDP / Capita (log)"
                        :log [400 130000] [-2.8 2.8]) :tick/prefix "$")
    :y (quant-ch :life-exp "Life Expectancy (yrs)"
                 :linear [25 88] [-1.75 1.95])
    :z (z-encoding-spec (:viz/z-encoding opts))
    :size (quant-ch :pop-m "Population (M)" :cbrt [0 1500] [0.06 0.34])
    :color {:field :country/region :type :nominal :title "Region"
            :scale {:type :nominal :domain region-order
                    :range region-palette}}}})

(defn- append-trail-step [acc sy marks]
  (reduce (fn [m mk]
            (let [id (:mark/id mk) d (:mark/datum mk)
                  pt {:year sy :position (:mark/position mk)}]
              (if (contains? m id)
                (update-in m [id :trail/points] conj pt)
                (assoc m id {:trail/id id :trail/name (:country/name d)
                             :trail/region (:country/region d)
                             :trail/color (:mark/color mk)
                             :trail/points [pt]}))))
          acc marks))

(defn compute-trails
  "Computes 3D trajectory polylines from 1952 up to up-to-year."
  ([opts up-to-year] (compute-trails opts rows-for-year up-to-year))
  ([opts rows-fn up-to-year]
   (let [y (m/clamp (double up-to-year) 1952.0 2024.0)
         vl-spec (vega-lite-3d-spec opts)
         rf (or (:viz/region-filter opts) :all)
         yrs (if (<= y 1952.0) [1952.0]
                 (conj (filterv #(< % y) keyframe-years) y))
         by-id (reduce (fn [acc sy]
                         (append-trail-step
                          acc sy (:vl/marks (vl/compile-spec
                                             vl-spec (rows-fn sy rf)))))
                       {} yrs)]
     (mapv #(get by-id (:country/id %)) (filter-countries rf)))))

(defn- apply-solution-overrides [opts sol-id]
  (case sol-id
    :l11-ex1-2024-3d-trails
    (assoc opts :viz/year 2024 :viz/auto-play? false :viz/mark :sphere
           :viz/z-encoding :fertility :viz/show-trails? true
           :viz/show-stems? true :viz/region-filter :all)
    :l11-ex2-asia-bar-surge
    (assoc opts :viz/year 2024 :viz/auto-play? false :viz/mark :bar
           :viz/z-encoding :region :viz/show-trails? true
           :viz/show-stems? true :viz/region-filter :asia)
    opts))

(defn- safe-num [x fb]
  (if (and (number? x) (js/Number.isFinite (double x))) (double x) fb))

(defn- normalize-viz-opts [params sol-id]
  (let [mrg (apply-solution-overrides (merge defaults params) sol-id)
        mark (if (#{:sphere :bar :pin} (:viz/mark mrg)) (:viz/mark mrg) :sphere)
        zenc (if (#{:fertility :region :flat-2d} (:viz/z-encoding mrg))
               (:viz/z-encoding mrg) :fertility)
        rf (if (contains? region-palette (:viz/region-filter mrg))
             (:viz/region-filter mrg) :all)]
    (assoc mrg
           :viz/year (m/clamp (safe-num (:viz/year mrg) 1988.0) 1952.0 2024.0)
           :viz/play-speed (m/clamp (safe-num (:viz/play-speed mrg) 1.0)
                                    0.2 3.0)
           :viz/auto-play? (boolean (:viz/auto-play? mrg))
           :viz/show-trails? (boolean (:viz/show-trails? mrg))
           :viz/show-stems? (boolean (:viz/show-stems? mrg))
           :viz/mark mark :viz/z-encoding zenc :viz/region-filter rf)))

(defn scene-spec
  "Pure function transforming Lesson 11 params into an open EDN scene spec."
  [params]
  (let [sol-id (:lesson/solution params)
        opts (normalize-viz-opts params sol-id)
        rows (rows-for-year (:viz/year opts) (:viz/region-filter opts))
        vl-spec (vega-lite-3d-spec opts)
        compiled (vl/compile-spec vl-spec rows)
        trails (if (:viz/show-trails? opts)
                 (compute-trails opts rows-for-year (:viz/year opts)) [])]
    (merge opts
           {:viz/grammar vl-spec :viz/marks (:vl/marks compiled)
            :viz/axes (:vl/axes compiled) :viz/trails trails
            :viz/floor-y floor-y :viz/solution sol-id
            :viz/invariant-check
            (assoc (:vl/invariant-check compiled)
                   :year (:viz/year opts) :mark (:viz/mark opts))})))
