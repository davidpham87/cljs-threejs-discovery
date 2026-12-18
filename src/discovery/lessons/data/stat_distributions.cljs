(ns discovery.lessons.data.stat-distributions
  "Pure ClojureScript datasets, defaults, clickable exercise presets, and
   compiled 3D distribution specs for Lesson 12. Zero host imports."
  (:require [discovery.distributions :as dist]
            [discovery.distributions-draw :as draw]
            [discovery.distributions-facet :as facet]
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
   :stat/facet-mode :none
   :stat/draw-mode :off
   :stat/draw-seed 42
   :stat/animate-transition? false
   :stat/epoch 0.0
   :stat/transition-speed 1.0
   :stat/group-count 5
   :stat/bandwidth-scale 1.0
   :stat/bin-count 20
   :stat/layout-mode :ridgeline
   :stat/show-rug? true
   :stat/show-markers? true})

(def solution-overrides
  "Clickable exercise preset overrides keyed by :solution/id."
  {:stat-ex1-bimodal-kde
   {:stat/plot-type :density :stat/dataset :api-latency :stat/facet-mode :none
    :stat/draw-mode :off :stat/animate-transition? false :stat/epoch 0.0
    :stat/group-count 5 :stat/bandwidth-scale 0.75 :stat/layout-mode :ridgeline
    :stat/show-rug? true :stat/show-markers? true}
   :stat-ex2-grouped-histograms
   {:stat/plot-type :histogram :stat/dataset :climate-temps
    :stat/facet-mode :none :stat/draw-mode :off :stat/animate-transition? false
    :stat/epoch 0.0 :stat/group-count 5 :stat/bin-count 24
    :stat/layout-mode :ridgeline :stat/show-rug? false :stat/show-markers? true}
   :stat-ex3-tukey-boxplots
   {:stat/plot-type :boxplot :stat/dataset :ab-conversion :stat/facet-mode :none
    :stat/draw-mode :off :stat/animate-transition? false :stat/epoch 0.0
    :stat/group-count 5 :stat/layout-mode :ridgeline :stat/show-rug? true
    :stat/show-markers? true}
   :stat-ex4-raincloud-composite
   {:stat/plot-type :raincloud :stat/dataset :api-latency :stat/facet-mode :none
    :stat/draw-mode :off :stat/animate-transition? false :stat/epoch 0.0
    :stat/group-count 5 :stat/bandwidth-scale 0.85 :stat/layout-mode :ridgeline
    :stat/show-rug? true :stat/show-markers? true}
   :stat-ex5-faceted-grid
   {:stat/plot-type :density :stat/dataset :api-latency :stat/facet-mode :grid
    :stat/draw-mode :off :stat/animate-transition? false :stat/epoch 0.0
    :stat/group-count 5 :stat/bandwidth-scale 0.85 :stat/layout-mode :ridgeline
    :stat/show-rug? true :stat/show-markers? true}
   :stat-ex6-animated-transitions
   {:stat/plot-type :raincloud :stat/dataset :climate-temps
    :stat/facet-mode :cols :stat/draw-mode :off :stat/animate-transition? true
    :stat/epoch 0.0 :stat/transition-speed 1.2 :stat/group-count 4
    :stat/bandwidth-scale 0.90 :stat/layout-mode :ridgeline
    :stat/show-rug? true :stat/show-markers? true}
   :stat-ex7-random-draw-towers
   {:stat/plot-type :histogram :stat/dataset :api-latency
    :stat/facet-mode :none :stat/draw-mode :leaf-towers
    :stat/animate-transition? false :stat/epoch 0.0 :stat/transition-speed 1.0
    :stat/group-count 5 :stat/bin-count 20 :stat/layout-mode :ridgeline
    :stat/show-rug? false :stat/show-markers? true}})

(defn- valid-or [allowed v fallback]
  (if (contains? allowed v) v fallback))

(defn- sanitize-nums
  [m]
  (let [ep (double (or (:stat/epoch m) 0.0))
        sp (double (or (:stat/transition-speed m) 1.0))
        bw (double (or (:stat/bandwidth-scale m) 1.0))]
    (assoc m
           :stat/epoch (m/clamp ep 0.0 1.0)
           :stat/transition-speed (m/clamp sp 0.2 2.5)
           :stat/draw-seed (int (or (:stat/draw-seed m) 42))
           :stat/group-count (m/clamp (int (or (:stat/group-count m) 5)) 2 5)
           :stat/bandwidth-scale (m/clamp bw 0.4 2.0)
           :stat/bin-count
           (m/clamp (int (or (:stat/bin-count m) 20)) 8 32))))

(defn- sanitize-params
  [merged]
  (let [pt (valid-or #{:density :histogram :boxplot :raincloud}
                     (:stat/plot-type merged) :density)
        ds (if (contains? datasets (:stat/dataset merged))
             (:stat/dataset merged) :api-latency)
        lay (valid-or #{:ridgeline :overlaid}
                      (:stat/layout-mode merged) :ridgeline)
        fm (valid-or #{:none :cols :grid} (:stat/facet-mode merged) :none)
        dm (valid-or #{:off :histogram-fill :leaf-towers}
                     (:stat/draw-mode merged) :off)]
    (-> (sanitize-nums merged)
        (assoc :stat/plot-type pt :stat/dataset ds :stat/draw-mode dm
               :stat/layout-mode lay :stat/facet-mode fm
               :stat/animate-transition?
               (boolean (:stat/animate-transition? merged))
               :stat/show-rug? (boolean (:stat/show-rug? merged))
               :stat/show-markers?
               (boolean (:stat/show-markers? merged))))))

(defn- attach-draw-invariants
  [spec c res]
  (if (= :off (:stat/draw-mode c))
    spec
    (let [draws (draw/compile-all-draws (:dist/groups res) (:dist/domain res)
                                        (:dist/max-density res)
                                        (:stat/draw-seed c))]
      (assoc spec :stat/draw-invariants
             (draw/check-draw-invariants (:dist/groups res) draws
                                         (:dist/max-density res))))))

(defn scene-spec
  "Compiles Lesson 12 params into a faceted & transition-ready spec."
  [params]
  (let [ovr (when-let [s (:lesson/solution params)] (get solution-overrides s))
        c (sanitize-params (merge defaults params ovr))
        ds (get datasets (:stat/dataset c))
        groups (vec (take (:stat/group-count c) (:dataset/groups ds)))
        res (facet/compile-faceted-spec
             {:groups groups :domain (:dataset/domain ds)
              :dataset-id (:stat/dataset c) :facet-mode (:stat/facet-mode c)
              :epoch (:stat/epoch c) :plot-type (:stat/plot-type c)
              :layout-mode (:stat/layout-mode c) :bin-count (:stat/bin-count c)
              :bandwidth-scale (:stat/bandwidth-scale c)})]
    (attach-draw-invariants
     (merge c res {:stat/dataset-title (:dataset/title ds)
                   :stat/unit (:dataset/unit ds)
                   :stat/invariant-check (:dist/invariant-check res)})
     c res)))
