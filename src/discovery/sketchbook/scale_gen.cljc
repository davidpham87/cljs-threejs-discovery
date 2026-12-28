(ns discovery.sketchbook.scale-gen
  "Unified pure .cljc dispatcher producing test.check-seeded 5k and 100k
   datasets for ALL 20 Plot IR blocks following each block's selected
   Dataset Structure preset."
  (:require [discovery.blocks.catalog :as bcat]
            [discovery.sketchbook.catalog :as skcat]
            [discovery.sketchbook.scale-agg :as sagg]
            [discovery.sketchbook.scale-gpu-clouds :as sclouds]
            [discovery.sketchbook.scale-gpu-fields :as sfields]
            [discovery.sketchbook.scale-gpu-trees :as strees]))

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
  {:scatter :gpu-cloud :particles :gpu-cloud :movingbubbles :gpu-cloud
   :circlepacking :gpu-cloud :treemap :gpu-cloud :maps :gpu-cloud
   :heatmap :gpu-matrix :matrix :gpu-matrix :timeseries :gpu-lines
   :d3graph :gpu-graph :elasticgraph :gpu-graph :radialgraph :gpu-graph
   :tree :gpu-graph :sequence :gpu-graph :flowgraph :gpu-graph
   :imageslider :gpu-texture
   :violin :ir-agg :chord :ir-agg :sankey :ir-agg :erd :ir-agg})

(defn gpu-mode?
  "True when block-id uses a 1-2 draw call WebGL buffer at 5k/100k scale."
  [block-id]
  (not= :ir-agg (get mode-by-block block-id :gpu-cloud)))

(defn- resolve-preset-id
  [block-id preset-id]
  (or (:preset/id (skcat/find-preset block-id preset-id)) :default))

(defn- build-agg-packet
  [block-id pid scale-id n seed opts]
  (let [agg (sagg/generate-agg block-id pid n seed)
        plot-ir (bcat/build-block block-id (:data agg) (or opts {}))]
    {:scale/id scale-id :scale/block-id block-id
     :scale/preset-id pid :scale/seed (long seed)
     :scale/raw-count (:raw-count agg) :scale/render-mode :ir-agg
     :scale/complexity (:complexity agg)
     :scale/complexity-label (:complexity-label agg)
     :scale/gen-ms (:gen-ms agg) :scale/summary (:detail agg)
     :scale/gpu-bytes 0 :scale/data (:data agg) :scale/ir plot-ir}))

(defn- dispatch-gpu-buf
  [block-id pid mode n seed]
  (case block-id
    :tree (strees/gen-tree-buf pid n seed)
    :sequence (strees/gen-sequence-buf pid n seed)
    :flowgraph (strees/gen-flow-buf pid n seed)
    (case mode
      :gpu-matrix (sfields/gen-matrix-buf block-id pid n seed)
      :gpu-lines (sfields/gen-lines-buf block-id pid n seed)
      :gpu-graph (sfields/gen-graph-buf block-id pid n seed)
      :gpu-texture (sfields/gen-texture-buf block-id pid n seed)
      (sclouds/gen-cloud-buf block-id pid n seed))))

(defn- build-gpu-packet
  [block-id pid scale-id mode n seed]
  (let [buf (dispatch-gpu-buf block-id pid mode n seed)]
    {:scale/id scale-id :scale/block-id block-id
     :scale/preset-id pid :scale/seed (long seed)
     :scale/raw-count (:count buf) :scale/render-mode mode
     :scale/node-count (:node-count buf) :scale/edge-count (:edge-count buf)
     :scale/layers (:layers buf) :scale/decision-count (:decision-count buf)
     :scale/complexity (:complexity buf)
     :scale/complexity-label (:complexity-label buf)
     :scale/gen-ms (:gen-ms buf) :scale/gpu-bytes (:gpu-bytes buf)
     :scale/summary (str (:count buf) " " (name block-id) " · "
                         (or (:preset-tag buf) (name pid))
                         " (test.check seed " seed ")")
     :scale/buf buf}))

(defn generate-scaled
  "Generates a 5k or 100k test.check-seeded scale packet matching preset-id."
  [block-id preset-id scale-id seed opts]
  (let [n (or (count-for scale-id) 5000)
        pid (resolve-preset-id block-id preset-id)
        mode (get mode-by-block block-id :gpu-cloud)]
    (if (= mode :ir-agg)
      (build-agg-packet block-id pid scale-id n seed opts)
      (build-gpu-packet block-id pid scale-id mode n seed))))
