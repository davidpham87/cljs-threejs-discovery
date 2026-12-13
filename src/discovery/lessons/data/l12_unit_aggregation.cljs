(ns discovery.lessons.data.l12-unit-aggregation
  "Pure ClojureScript dataset, dimension palettes, solution overrides, and
   scene-spec builder for Lesson 12: Unit Aggregation & Adaptive Facets."
  (:require [discovery.aggregation :as agg]
            [discovery.aggregation-scale :as agg-scale]
            [discovery.math :as m]))

(def dimensions
  "Available categorical dimensions with ordering, labels, and sRGB palettes."
  {:region {:dim/label "Region"
            :dim/order [:europe :americas :asia :africa]
            :dim/labels {:europe "Europe" :americas "Americas"
                         :asia "Asia" :africa "Africa"}
            :dim/palette {:europe "#38bdf8" :americas "#a78bfa"
                          :asia "#f59e0b" :africa "#34d399"}}
   :sector {:dim/label "Sector"
            :dim/order [:solar :wind :storage :grid]
            :dim/labels {:solar "Solar" :wind "Wind"
                         :storage "Storage" :grid "Grid"}
            :dim/palette {:solar "#fbbf24" :wind "#38bdf8"
                          :storage "#34d399" :grid "#f472b6"}}
   :quarter {:dim/label "Quarter"
             :dim/order [:q1 :q2 :q3 :q4]
             :dim/labels {:q1 "Q1" :q2 "Q2" :q3 "Q3" :q4 "Q4"}
             :dim/palette {:q1 "#60a5fa" :q2 "#2dd4bf"
                           :q3 "#fbbf24" :q4 "#f87171"}}
   :tier {:dim/label "Tier"
          :dim/order [:core :pro :enterprise]
          :dim/labels {:core "Core" :pro "Pro" :enterprise "Enterprise"}
          :dim/palette {:core "#94a3b8" :pro "#38bdf8"
                        :enterprise "#f472b6"}}
   :none {:dim/label "None (All)"
          :dim/order [:all]
          :dim/labels {:all "All"}
          :dim/palette {:all "#38bdf8"}}})

(def dim-labels
  "Merged display labels across all categorical values."
  (reduce merge {} (map :dim/labels (vals dimensions))))

(def max-observations 180)

(def ^:private skewed-regions
  [:asia :asia :asia :asia :asia :europe :europe :europe :europe
   :americas :americas :americas :americas :africa :africa :africa])

(def ^:private skewed-sectors
  [:solar :solar :solar :solar :solar :wind :wind :wind :wind
   :storage :storage :storage :grid :grid :grid])

(def ^:private skewed-quarters
  [:q4 :q4 :q4 :q4 :q3 :q3 :q3 :q3 :q2 :q2 :q2 :q1 :q1])

(def ^:private skewed-tiers
  [:core :core :core :core :pro :pro :pro :pro
   :enterprise :enterprise :enterprise])

(def ^:private region-bonus
  {:asia 0.28 :europe 0.20 :americas 0.14 :africa 0.04})

(def ^:private sector-bonus
  {:solar 0.22 :wind 0.14 :storage 0.10 :grid 0.02})

(defn- round-2
  [x]
  (/ (js/Math.round (* 100.0 x)) 100.0))

(defn- make-observation
  [i]
  (let [reg (nth skewed-regions (mod (* i 7) (count skewed-regions)))
        sec (nth skewed-sectors (mod (* i 11) (count skewed-sectors)))
        qtr (nth skewed-quarters (mod (* i 5) (count skewed-quarters)))
        tier (nth skewed-tiers (mod (* i 3) (count skewed-tiers)))
        jitter (* 0.36 (/ (mod (+ (* i 17) 5) 11) 10.0))
        units (round-2 (m/clamp (+ 0.68 (get region-bonus reg 0.0)
                                   (get sector-bonus sec 0.0) jitter)
                                0.65 2.25))]
    {:obs/id i
     :obs/label (str "MG-" (inc i) " · " (get dim-labels reg)
                     " " (get dim-labels sec))
     :region reg
     :sector sec
     :quarter qtr
     :tier tier
     :obs/units units}))

(def all-observations
  "Deterministic vector of 180 multi-dimensional energy unit observations."
  (mapv make-observation (range max-observations)))

(def defaults
  "Initial Lesson 12 control parameters."
  {:agg/shape :disc
   :agg/stack-mode :stacked
   :agg/scale-tier :unit-180
   :agg/facet-col :region
   :agg/facet-row :quarter
   :agg/color-dim :sector
   :agg/metric :sum
   :agg/layout-mode :auto
   :agg/sample-size 84
   :agg/sort-by-color? true})

(def solution-overrides
  "Clickable exercise preset overrides mapped by :solution/id."
  {:l12-ex1-octagon-grid-sum
   {:agg/shape :octagon :agg/stack-mode :stacked :agg/scale-tier :unit-180
    :agg/facet-col :region :agg/facet-row :sector :agg/color-dim :tier
    :agg/metric :sum :agg/layout-mode :grid :agg/sample-size 96
    :agg/sort-by-color? true}
   :l12-ex2-auto-radial-scale
   {:agg/shape :square :agg/stack-mode :stacked :agg/scale-tier :unit-180
    :agg/facet-col :region :agg/facet-row :sector :agg/color-dim :quarter
    :agg/metric :sum :agg/layout-mode :auto :agg/sample-size 168
    :agg/sort-by-color? true}
   :l12-ex3-marginal-collapse
   {:agg/shape :disc :agg/stack-mode :stacked :agg/scale-tier :unit-180
    :agg/facet-col :sector :agg/facet-row :none :agg/color-dim :region
    :agg/metric :count :agg/layout-mode :radial :agg/sample-size 120
    :agg/sort-by-color? true}
   :l12-ex4-radial-color-cluster
   {:agg/shape :disc :agg/stack-mode :radial-cluster :agg/scale-tier :unit-180
    :agg/facet-col :region :agg/facet-row :quarter :agg/color-dim :sector
    :agg/metric :sum :agg/layout-mode :grid :agg/sample-size 144
    :agg/sort-by-color? true}
   :l12-ex5-dense-4k-radial
   {:agg/shape :octagon :agg/stack-mode :radial-cluster :agg/scale-tier :dense-4k
    :agg/facet-col :region :agg/facet-row :sector :agg/color-dim :quarter
    :agg/metric :sum :agg/layout-mode :radial :agg/sort-by-color? true}
   :l12-ex6-mega-1m-webgl
   {:agg/shape :disc :agg/stack-mode :radial-cluster :agg/scale-tier :mega-1m
    :agg/facet-col :region :agg/facet-row :quarter :agg/color-dim :sector
    :agg/metric :sum :agg/layout-mode :auto :agg/sort-by-color? true}})

(defn color-legend
  "Returns ordered {:key :label :color} legend entries for color-dim."
  [color-dim]
  (let [{:dim/keys [order labels palette]} (get dimensions color-dim)]
    (mapv (fn [k]
            {:key k
             :label (get labels k (name k))
             :color (get palette k "#38bdf8")})
          order)))

(defn- build-compile-opts
  [merged]
  (let [c-dim (:agg/facet-col merged)
        r-dim (:agg/facet-row merged)
        k-dim (:agg/color-dim merged)]
    {:shape (:agg/shape merged)
     :stack-mode (or (:agg/stack-mode merged) :stacked)
     :col-dim c-dim
     :row-dim r-dim
     :col-order (get-in dimensions [c-dim :dim/order] [:all])
     :row-order (get-in dimensions [r-dim :dim/order] [:all])
     :color-dim k-dim
     :color-order (get-in dimensions [k-dim :dim/order] [:all])
     :color-palette (get-in dimensions [k-dim :dim/palette] {})
     :dim-labels dim-labels
     :metric (:agg/metric merged)
     :weight-field :obs/units
     :layout-mode (:agg/layout-mode merged)
     :sort-by-color? (boolean (:agg/sort-by-color? merged))}))

(defn- attach-dim-meta
  [compiled merged point-count render-mode tier sample-n]
  (let [c-dim (:agg/facet-col merged)
        r-dim (:agg/facet-row merged)
        k-dim (:agg/color-dim merged)]
    (assoc compiled
           :agg/render-mode render-mode
           :agg/scale-tier tier
           :agg/point-count point-count
           :agg/facet-col c-dim
           :agg/facet-row r-dim
           :agg/col-label (get-in dimensions [c-dim :dim/label] "Col")
           :agg/row-label (get-in dimensions [r-dim :dim/label] "Row")
           :agg/color-dim k-dim
           :agg/color-label (get-in dimensions [k-dim :dim/label] "Color")
           :agg/color-legend (color-legend k-dim)
           :agg/sample-size sample-n
           :agg/sort-by-color? (boolean (:agg/sort-by-color? merged)))))

(defn scene-spec
  "Pure value transformation turning Lesson 12 params into a full stacked
   or radially clustered aggregation & facet scene specification."
  [params]
  (let [ovr (when-let [s (:lesson/solution params)]
              (get solution-overrides s))
        merged (merge defaults params ovr)
        tier (or (:agg/scale-tier merged) :unit-180)
        opts (build-compile-opts merged)
        sample-n (long (m/clamp (or (:agg/sample-size merged) 84)
                                12 max-observations))]
    (if (= tier :unit-180)
      (-> (agg/compile-aggregation (subvec all-observations 0 sample-n) opts)
          (attach-dim-meta merged sample-n :instanced-coins tier sample-n))
      (let [pt-n (if (= tier :mega-1m) 1000000 4000)]
        (-> (agg-scale/compile-scale-aggregation pt-n opts)
            (attach-dim-meta merged pt-n :gpu-points tier sample-n))))))
