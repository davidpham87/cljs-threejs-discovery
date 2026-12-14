(ns discovery.lessons.data.stat-distributions
  "Pure ClojureScript datasets, defaults, clickable exercise presets, and
   compiled 3D distribution specs for Lesson 12. Zero host imports."
  (:require [discovery.distributions :as dist]
            [discovery.math :as m]))

(def ^:private group-palette
  ["#38bdf8" "#34d399" "#f59e0b" "#f472b6" "#a78bfa"])

(defn- group-map
  [id label idx samples]
  {:group/id id
   :group/label label
   :group/color (nth group-palette idx)
   :group/samples samples})

(defn- latency-groups
  [[dmin dmax]]
  [(group-map :edge-quant "Edge Quant" 0
              (into (dist/sample-normal 101 158 14.0 3.6 dmin dmax)
                    [42.5 58.0]))
   (group-map :gpu-fp16 "GPU FP16" 1
              (dist/sample-normal 202 160 28.0 5.5 dmin dmax))
   (group-map :bimodal-cache "Bimodal Cache" 2
              (dist/sample-bimodal 303 160 0.52 22.0 4.2 58.0 5.8 dmin dmax))
   (group-map :batch-queue "Batch Queue" 3
              (into (dist/sample-skew-right 404 157 26.0 10.5 0.85 dmin dmax)
                    [88.0 93.0 96.5]))
   (group-map :cpu-fallback "CPU Fallback" 4
              (dist/sample-normal 505 160 66.0 11.5 dmin dmax))])

(defn- climate-groups
  [[dmin dmax]]
  [(group-map :glacier "Glacier 3000m" 0
              (into (dist/sample-normal 601 158 -4.0 2.4 dmin dmax)
                    [10.5 14.0]))
   (group-map :timberline "Timberline" 1
              (dist/sample-normal 602 160 5.5 3.4 dmin dmax))
   (group-map :valley "Valley Floor" 2
              (dist/sample-bimodal 603 160 0.48 4.0 2.8 19.5 3.0 dmin dmax))
   (group-map :foehn "Foehn Basin" 3
              (into (dist/sample-skew-right 604 157 8.0 4.5 0.8 dmin dmax)
                    [31.0 32.5 34.0]))
   (group-map :urban "Urban Heat" 4
              (dist/sample-skew-left 605 160 33.0 4.8 0.78 dmin dmax))])

(defn- checkout-groups
  [[dmin dmax]]
  [(group-map :control "Control" 0
              (into (dist/sample-normal 701 158 26.0 5.0 dmin dmax)
                    [68.0 82.0]))
   (group-map :fast-pay "Fast Pay" 1
              (dist/sample-normal 702 160 42.0 6.8 dmin dmax))
   (group-map :bundle "Bundle Upsell" 2
              (dist/sample-bimodal 703 160 0.55 34.0 5.5 78.0 6.5 dmin dmax))
   (group-map :vip "VIP Tier" 3
              (into (dist/sample-skew-right 704 157 44.0 12.5 0.85 dmin dmax)
                    [110.0 114.0 118.0]))
   (group-map :minimal "Minimal UI" 4
              (dist/sample-normal 705 160 68.0 13.0 dmin dmax))])

(def datasets
  "Catalog of 3 synthetic multi-distribution datasets."
  {:api-latency
   {:dataset/id :api-latency
    :dataset/title "ML Inference Latency (ms)"
    :dataset/domain [0.0 100.0]
    :dataset/unit "ms"
    :dataset/groups (latency-groups [0.0 100.0])}
   :climate-temps
   {:dataset/id :climate-temps
    :dataset/title "Alpine Elevation Temps (°C)"
    :dataset/domain [-15.0 35.0]
    :dataset/unit "°C"
    :dataset/groups (climate-groups [-15.0 35.0])}
   :ab-conversion
   {:dataset/id :ab-conversion
    :dataset/title "Checkout Session Value ($)"
    :dataset/domain [0.0 120.0]
    :dataset/unit "$"
    :dataset/groups (checkout-groups [0.0 120.0])}})

(def defaults
  "Initial Lesson 12 parameter map."
  {:stat/plot-type :density
   :stat/dataset :api-latency
   :stat/group-count 5
   :stat/bandwidth-scale 1.0
   :stat/bin-count 20
   :stat/layout-mode :ridgeline
   :stat/show-rug? true
   :stat/show-markers? true})

(def solution-overrides
  "Clickable exercise preset overrides keyed by :solution/id."
  {:stat-ex1-bimodal-kde
   {:stat/plot-type :density
    :stat/dataset :api-latency
    :stat/group-count 5
    :stat/bandwidth-scale 0.75
    :stat/layout-mode :ridgeline
    :stat/show-rug? true
    :stat/show-markers? true}
   :stat-ex2-grouped-histograms
   {:stat/plot-type :histogram
    :stat/dataset :climate-temps
    :stat/group-count 5
    :stat/bin-count 24
    :stat/layout-mode :ridgeline
    :stat/show-rug? false
    :stat/show-markers? true}
   :stat-ex3-tukey-boxplots
   {:stat/plot-type :boxplot
    :stat/dataset :ab-conversion
    :stat/group-count 5
    :stat/layout-mode :ridgeline
    :stat/show-rug? true
    :stat/show-markers? true}
   :stat-ex4-raincloud-composite
   {:stat/plot-type :raincloud
    :stat/dataset :api-latency
    :stat/group-count 5
    :stat/bandwidth-scale 0.85
    :stat/layout-mode :ridgeline
    :stat/show-rug? true
    :stat/show-markers? true}})

(defn- sanitize-params
  [merged]
  (let [pt (or (:stat/plot-type merged) :density)
        ds (or (:stat/dataset merged) :api-latency)
        lay (or (:stat/layout-mode merged) :ridgeline)]
    (assoc merged
           :stat/plot-type (if (#{:density :histogram :boxplot :raincloud} pt)
                             pt :density)
           :stat/dataset (if (contains? datasets ds) ds :api-latency)
           :stat/layout-mode (if (#{:ridgeline :overlaid} lay) lay :ridgeline)
           :stat/group-count (m/clamp (int (or (:stat/group-count merged) 5)) 2 5)
           :stat/bandwidth-scale
           (m/clamp (double (or (:stat/bandwidth-scale merged) 1.0)) 0.4 2.0)
           :stat/bin-count (m/clamp (int (or (:stat/bin-count merged) 20)) 8 32)
           :stat/show-rug? (boolean (:stat/show-rug? merged))
           :stat/show-markers? (boolean (:stat/show-markers? merged)))))

(defn scene-spec
  "Pure value transformation turning Lesson 12 params into a compiled 3D
   statistical distribution specification with invariant checks."
  [params]
  (let [ovr (when-let [s (:lesson/solution params)] (get solution-overrides s))
        clean (sanitize-params (merge defaults params ovr))
        ds (get datasets (:stat/dataset clean))
        groups (vec (take (:stat/group-count clean) (:dataset/groups ds)))
        compiled (dist/compile-distributions
                  {:groups groups
                   :domain (:dataset/domain ds)
                   :plot-type (:stat/plot-type clean)
                   :layout-mode (:stat/layout-mode clean)
                   :bandwidth-scale (:stat/bandwidth-scale clean)
                   :bin-count (:stat/bin-count clean)})]
    (merge clean
           compiled
           {:stat/dataset-title (:dataset/title ds)
            :stat/unit (:dataset/unit ds)
            :stat/invariant-check (:dist/invariant-check compiled)})))
