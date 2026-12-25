(ns discovery.blocks.elasticgraph
  "Clean-room pure .cljc Elastic Graph IR block with expandable/collapsible
   group supernodes and translucent convex hull :poly marks around expanded
   communities."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.layouts.graph-core :as gc]
            [discovery.layouts.graph-hull :as gh]
            [discovery.layouts.graph-layout :as gl]))

(def default-data
  "Built-in 15-node, 3-community sample graph for elastic supernode folding."
  {:nodes [{:id "c1" :label "Ingest" :group "data"}
           {:id "c2" :label "Clean" :group "data"}
           {:id "c3" :label "Store" :group "data"}
           {:id "c4" :label "Index" :group "data"}
           {:id "c5" :label "Batch" :group "data"}
           {:id "m1" :label "Embed" :group "model"}
           {:id "m2" :label "Rank" :group "model"}
           {:id "m3" :label "Eval" :group "model"}
           {:id "m4" :label "Tune" :group "model"}
           {:id "m5" :label "Serve" :group "model"}
           {:id "v1" :label "IR" :group "view"}
           {:id "v2" :label "SVG" :group "view"}
           {:id "v3" :label "R3F 2D" :group "view"}
           {:id "v4" :label "R3F 3D" :group "view"}
           {:id "v5" :label "Cosmos" :group "view"}]
   :edges [{:source "c1" :target "c2" :weight 2.0}
           {:source "c2" :target "c3" :weight 2.5}
           {:source "c3" :target "c4" :weight 2.0}
           {:source "c4" :target "c5" :weight 1.5}
           {:source "c3" :target "m1" :weight 3.0}
           {:source "c4" :target "m2" :weight 2.0}
           {:source "m1" :target "m2" :weight 2.5}
           {:source "m2" :target "m3" :weight 2.0}
           {:source "m3" :target "m4" :weight 1.5}
           {:source "m4" :target "m5" :weight 2.0}
           {:source "m1" :target "m5" :weight 1.5}
           {:source "m5" :target "v1" :weight 3.0}
           {:source "v1" :target "v2" :weight 2.0}
           {:source "v1" :target "v3" :weight 2.0}
           {:source "v1" :target "v4" :weight 2.5}
           {:source "v1" :target "v5" :weight 2.0}
           {:source "c5" :target "v1" :weight 1.0}]})

(defn- group-color-map
  [nodes]
  (let [gids (vec (sort (distinct (map :group nodes))))]
    (into {} (map-indexed (fn [i g] [g (color/category-color i)]) gids))))

(defn- hull-marks
  [nodes pos-map expanded-groups gcolors]
  (vec
   (keep (fn [gid]
           (let [pts (keep #(get pos-map (:id %))
                           (filter #(= gid (:group %)) nodes))
                 ring (gh/pad-hull pts 0.048 0.02 0.98)
                 col (get gcolors gid "#38bdf8")]
             (when (>= (count ring) 3)
               {:mark/id (str "hull-" gid)
                :mark/kind :poly
                :mark/points ring
                :mark/z 0.0 :mark/depth 0.0
                :mark/fill col
                :mark/stroke col
                :mark/stroke-width 1.4
                :mark/opacity 0.16
                :mark/meta {:hull/group gid}})))
         (sort expanded-groups))))

(defn- edge->mark
  [idx {:keys [source target weight]} pos-map]
  (let [[x1 y1] (get pos-map source [0.5 0.5])
        [x2 y2] (get pos-map target [0.5 0.5])
        sw (min 4.8 (+ 0.9 (* 0.5 (double weight))))]
    {:mark/id (str "e-" idx "-" source "-" target)
     :mark/kind :line
     :mark/x x1 :mark/y y1 :mark/x2 x2 :mark/y2 y2
     :mark/z 0.01 :mark/z2 0.01
     :mark/stroke "#94a3b8"
     :mark/stroke-width sw
     :mark/opacity 0.65
     :mark/meta {:edge/source source :edge/target target :edge/weight weight}}))

(defn- node->mark
  [nd pos-map gcolors]
  (let [id (:id nd)
        [x y] (get pos-map id [0.5 0.5])
        sup? (boolean (:supernode? nd))
        cnt (or (:member-count nd) 1)
        r (if sup? (min 0.055 (+ 0.028 (* 0.005 cnt))) 0.019)
        fill (or (:color nd) (get gcolors (:group nd) "#38bdf8"))]
    {:mark/id (str "n-" id)
     :mark/kind :point
     :mark/x x :mark/y y :mark/z (if sup? 0.08 0.04) :mark/r r
     :mark/fill fill
     :mark/stroke (if sup? "#f8fafc" "#0f172a")
     :mark/stroke-width (if sup? 2.2 1.2)
     :mark/point-shape (if sup? :square :circle)
     :mark/opacity 0.96
     :mark/meta {:node/id id :node/group (:group nd)
                 :node/supernode? sup? :node/member-count cnt}}))

(defn- node->label
  [nd pos-map]
  (let [id (:id nd)
        [x y] (get pos-map id [0.5 0.5])
        sup? (boolean (:supernode? nd))
        dy (if sup? 0.068 0.036)]
    {:mark/id (str "lbl-" id)
     :mark/kind :label
     :mark/x x :mark/y (max 0.02 (min 0.98 (+ y dy)))
     :mark/z (if sup? 0.11 0.07)
     :mark/text (:label nd)
     :mark/font-size (if sup? 12.0 10.0)
     :mark/fill "#f1f5f9"
     :mark/anchor "middle"}))

(defn- elastic-meta
  [g collapsed-res]
  {:elastic/groups (vec (sort (distinct (map :group (:nodes g)))))
   :elastic/collapsed-groups (:collapsed-groups collapsed-res)
   :elastic/expanded-groups (:expanded-groups collapsed-res)
   :elastic/total-weight (:total-weight collapsed-res)
   :elastic/inter-weight (:inter-weight collapsed-res)
   :elastic/intra-weight (:intra-weight collapsed-res)
   :elastic/node-count (count (:nodes collapsed-res))
   :elastic/edge-count (count (:edges collapsed-res))})

(defn build-ir
  "Builds canonical Plot IR for the Elastic Graph block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [g (gc/canonicalize-graph (or data default-data) {:directed? false})
         gcolors (group-color-map (:nodes g))
         res (gh/collapse-groups g (:collapsed-groups opts))
         {:keys [nodes edges expanded-groups]} res
         pos-map (gl/layout-grouped-2d nodes {:pinned (:pinned opts)})
         marks (concat (when (not= false (:show-hulls? opts))
                         (hull-marks nodes pos-map expanded-groups gcolors))
                       (map-indexed #(edge->mark %1 %2 pos-map) edges)
                       (mapv #(node->mark % pos-map gcolors) nodes)
                       (when (not= false (:show-labels? opts))
                         (mapv #(node->label % pos-map) nodes)))]
     (-> (ir/make-ir (or (:ir/id opts) "elasticgraph") :elasticgraph marks
                     {:depth 0.25 :meta (elastic-meta g res)})
         (assoc :ir/aspect :square)))))
