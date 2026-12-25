(ns discovery.blocks.d3graph
  "Clean-room pure .cljc Force/Positioned Network IR block.
   Supports :pinned {id [x y]} drag-pin overrides, centrality-driven sizing,
   and :cosmos-gl backend metadata hint."
  (:require [discovery.color :as color]
            [discovery.cosmograph-spec :as cosmos]
            [discovery.ir :as ir]
            [discovery.layouts.graph-centrality :as cent]
            [discovery.layouts.graph-core :as gc]
            [discovery.layouts.graph-layout :as gl]))

(def default-data
  "Built-in 14-node, 3-community sample network with bridges and hub."
  {:nodes [{:id "api" :label "API" :group "infra"}
           {:id "auth" :label "Auth" :group "infra"}
           {:id "cache" :label "Cache" :group "infra"}
           {:id "db" :label "DB" :group "infra"}
           {:id "queue" :label "Queue" :group "infra"}
           {:id "etl" :label "ETL" :group "data"}
           {:id "lake" :label "Lake" :group "data"}
           {:id "feat" :label "Features" :group "data"}
           {:id "train" :label "Train" :group "data"}
           {:id "eval" :label "Eval" :group "data"}
           {:id "ui" :label "UI" :group "app"}
           {:id "ir" :label "Plot IR" :group "app"}
           {:id "webgl" :label "WebGL" :group "app"}
           {:id "svg" :label "SVG" :group "app"}]
   :edges [{:source "api" :target "auth" :weight 2.0}
           {:source "api" :target "cache" :weight 1.5}
           {:source "api" :target "db" :weight 3.0}
           {:source "api" :target "queue" :weight 1.5}
           {:source "queue" :target "etl" :weight 2.5}
           {:source "db" :target "etl" :weight 2.0}
           {:source "etl" :target "lake" :weight 3.0}
           {:source "lake" :target "feat" :weight 2.5}
           {:source "feat" :target "train" :weight 2.0}
           {:source "train" :target "eval" :weight 2.0}
           {:source "eval" :target "api" :weight 1.5}
           {:source "api" :target "ui" :weight 2.5}
           {:source "ui" :target "ir" :weight 3.0}
           {:source "ir" :target "webgl" :weight 2.5}
           {:source "ir" :target "svg" :weight 2.0}
           {:source "cache" :target "ui" :weight 1.0}]})

(defn- group-color-map
  [nodes]
  (let [gids (vec (sort (distinct (map :group nodes))))]
    (into {} (map-indexed (fn [i g] [g (color/category-color i)]) gids))))

(defn- edge->mark
  [idx edge pos-map]
  (let [{:keys [source target weight]} edge
        [x1 y1] (get pos-map source [0.5 0.5])
        [x2 y2] (get pos-map target [0.5 0.5])
        sw (min 3.8 (+ 1.0 (* 0.55 (double weight))))]
    {:mark/id (str "edge-" idx "-" source "-" target)
     :mark/kind :line
     :mark/x x1 :mark/y y1 :mark/x2 x2 :mark/y2 y2
     :mark/z 0.0 :mark/z2 0.0
     :mark/stroke "#64748b"
     :mark/stroke-width sw
     :mark/opacity 0.68
     :mark/meta {:edge/source source :edge/target target :edge/weight weight}}))

(defn- node->mark
  [nd pos-map scores gcolors pinned-ids]
  (let [id (:id nd)
        [x y] (get pos-map id [0.5 0.5])
        sc (get scores id 0.0)
        pin? (contains? pinned-ids id)
        r (+ 0.016 (* 0.020 sc))
        z (+ 0.02 (* 0.08 sc) (if pin? 0.04 0.0))
        fill (or (:color nd) (get gcolors (:group nd) "#38bdf8"))]
    {:mark/id (str "node-" id)
     :mark/kind :point
     :mark/x x :mark/y y :mark/z z :mark/r r
     :mark/fill fill
     :mark/stroke (if pin? "#fde047" "#0f172a")
     :mark/stroke-width (if pin? 2.2 1.2)
     :mark/point-shape (if pin? :diamond :circle)
     :mark/opacity 0.96
     :mark/meta {:node/id id :node/group (:group nd)
                 :node/pinned? pin? :node/score sc}}))

(defn- node->label
  [nd pos-map scores]
  (let [id (:id nd)
        [x y] (get pos-map id [0.5 0.5])
        sc (get scores id 0.0)
        dy (+ 0.036 (* 0.012 sc))]
    {:mark/id (str "lbl-" id)
     :mark/kind :label
     :mark/x x :mark/y (max 0.02 (min 0.98 (+ y dy)))
     :mark/z (+ 0.05 (* 0.08 sc))
     :mark/text (:label nd)
     :mark/font-size 10.5
     :mark/fill "#e2e8f0"
     :mark/anchor "middle"}))

(defn- pinned-id-set
  [pinned node-set]
  (if-not (map? pinned)
    #{}
    (into #{} (keep (fn [[k v]]
                      (let [id (gc/canon-id k)]
                        (when (and id (contains? node-set id)
                                   (gl/valid-pin-coord? v))
                          id))))
          pinned)))

(defn- d3graph-meta
  [g metric pin-ids pos-map]
  {:backend-hint :cosmos-gl
   :d3graph/metric metric
   :d3graph/node-count (count (:nodes g))
   :d3graph/edge-count (count (:edges g))
   :d3graph/pinned-ids (vec (sort pin-ids))
   :d3graph/positions pos-map
   :d3graph/cosmos-config (cosmos/compile-graph-config
                           {:cosmos/space-mode :2d
                            :cosmos/sim-running? false})})

(defn- d3graph-marks
  [g pos-map scores gcolors pin-ids opts]
  (concat (map-indexed #(edge->mark %1 %2 pos-map) (:edges g))
          (mapv #(node->mark % pos-map scores gcolors pin-ids) (:nodes g))
          (when (not= false (:show-labels? opts))
            (mapv #(node->label % pos-map scores) (:nodes g)))))

(defn build-ir
  "Builds canonical Plot IR for the d3graph network block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [dir? (boolean (:directed? opts))
         g (gc/canonicalize-graph (or data default-data) {:directed? dir?})
         metric (or (:metric opts) :pagerank)
         scores (cent/metric-scores
                 (cent/compute-all-metrics g {:directed? dir?}) metric)
         pos-map (gl/layout-force-2d g {:steps (or (:steps opts) 45)
                                        :pinned (:pinned opts)})
         pin-ids (pinned-id-set (:pinned opts) (set (:node-ids g)))
         marks (d3graph-marks g pos-map scores (group-color-map (:nodes g))
                              pin-ids opts)]
     (ir/make-ir (or (:ir/id opts) "d3graph") :d3graph marks
                 {:depth 0.30 :meta (d3graph-meta g metric pin-ids pos-map)}))))
