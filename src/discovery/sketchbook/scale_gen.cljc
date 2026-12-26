(ns discovery.sketchbook.scale-gen
  "Unified pure .cljc dispatcher producing test.check-seeded 5k and 100k
   datasets for ALL 20 Plot IR blocks across GPU fast paths and aggregated IR."
  (:require [discovery.blocks.catalog :as bcat]
            [discovery.sketchbook.scale-agg :as sagg]
            [discovery.sketchbook.scale-gpu :as sgpu]))

(def scales
  "Supported Sketchbook dataset scales."
  [{:scale/id :std :scale/label "Std" :scale/count nil}
   {:scale/id :5k :scale/label "5k" :scale/count 5000}
   {:scale/id :100k :scale/label "100k" :scale/count 100000}])

(defn count-for
  "Returns numeric raw count for :5k / :100k (nil for :std)."
  [scale-id]
  (case scale-id :5k 5000 :100k 100000 nil))

(def mode-by-block
  "Maps every block-id to its 5k/100k rendering path."
  {:scatter :gpu-cloud
   :particles :gpu-cloud
   :movingbubbles :gpu-cloud
   :circlepacking :gpu-cloud
   :treemap :gpu-cloud
   :maps :gpu-cloud
   :heatmap :gpu-matrix
   :matrix :gpu-matrix
   :timeseries :gpu-lines
   :d3graph :gpu-graph
   :elasticgraph :gpu-graph
   :radialgraph :gpu-graph
   :imageslider :gpu-texture
   :violin :ir-agg
   :chord :ir-agg
   :sankey :ir-agg
   :tree :ir-agg
   :sequence :ir-agg
   :erd :ir-agg
   :flowgraph :ir-agg})

(defn gpu-mode?
  "True when block-id uses a 1-2 draw call WebGL buffer at 5k/100k scale."
  [block-id]
  (not= :ir-agg (get mode-by-block block-id :gpu-cloud)))

(defn- build-agg-packet
  [block-id preset-id scale-id n seed opts]
  (let [agg (sagg/generate-agg block-id n seed)
        plot-ir (bcat/build-block block-id (:data agg) (or opts {}))]
    {:scale/id scale-id :scale/block-id block-id
     :scale/preset-id preset-id :scale/seed (long seed)
     :scale/raw-count (:raw-count agg) :scale/render-mode :ir-agg
     :scale/gen-ms (:gen-ms agg) :scale/summary (:detail agg)
     :scale/gpu-bytes 0 :scale/data (:data agg) :scale/ir plot-ir}))

(defn- build-gpu-packet
  [block-id preset-id scale-id mode n seed]
  (let [buf (case mode
              :gpu-matrix (sgpu/gen-matrix-buf block-id preset-id n seed)
              :gpu-lines (sgpu/gen-lines-buf block-id preset-id n seed)
              :gpu-graph (sgpu/gen-graph-buf block-id preset-id n seed)
              :gpu-texture (sgpu/gen-texture-buf block-id preset-id n seed)
              (sgpu/gen-cloud-buf block-id preset-id n seed))]
    {:scale/id scale-id :scale/block-id block-id
     :scale/preset-id preset-id :scale/seed (long seed)
     :scale/raw-count (:count buf) :scale/render-mode mode
     :scale/gen-ms (:gen-ms buf) :scale/gpu-bytes (:gpu-bytes buf)
     :scale/summary (str "Generated " (:count buf) " " (name block-id)
                         " items via test.check seed " seed ".")
     :scale/buf buf}))

(defn generate-scaled
  "Generates a 5k or 100k test.check-seeded scale packet for block-id."
  [block-id preset-id scale-id seed opts]
  (let [n (or (count-for scale-id) 5000)
        mode (get mode-by-block block-id :gpu-cloud)]
    (if (= mode :ir-agg)
      (build-agg-packet block-id preset-id scale-id n seed opts)
      (build-gpu-packet block-id preset-id scale-id mode n seed))))
