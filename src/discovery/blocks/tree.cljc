(ns discovery.blocks.tree
  "Clean-room pure .cljc Tidy Tree IR block backed by Reingold-Tilford layout.
   Supports :vertical, :horizontal, and :radial orientations + collapse state."
  (:require [discovery.ir :as ir]
            [discovery.layouts.tree :as layout]))

(def default-data
  "Built-in sample hierarchy for the tidy tree studio view."
  {:id "root" :label "Discovery" :color "#38bdf8"
   :children
   [{:id "core" :label "Pure Core" :color "#22d3ee"
     :children [{:id "platform" :label "platform"}
                {:id "scales" :label "scales"}
                {:id "color" :label "color"}
                {:id "ir" :label "ir"}]}
    {:id "layouts" :label "Layouts" :color "#a78bfa"
     :children [{:id "flow" :label "Flows"
                 :children [{:id "sankey" :label "sankey"}
                            {:id "chord" :label "chord"}]}
                {:id "hier" :label "Hierarchies"
                 :children [{:id "tree" :label "tree"}
                            {:id "treemap" :label "treemap"}
                            {:id "circlepack" :label "circlepack"}]}]}
    {:id "render" :label "Renderers" :color "#34d399"
     :children [{:id "svg" :label "SVG"}
                {:id "r3f2d" :label "Ortho 2D"}
                {:id "r3f3d" :label "Persp 3D"}]}]})

(defn- edge-curve-pts
  [edge orient]
  (let [{:keys [x1 y1 x2 y2]} edge]
    (case orient
      :horizontal (let [mx (* 0.5 (+ x1 x2))]
                    [[x1 y1] [mx y1] [mx y2] [x2 y2]])
      :radial (let [mx (+ 0.5 (* 0.45 (+ (- x1 0.5) (- x2 0.5))))
                    my (+ 0.5 (* 0.45 (+ (- y1 0.5) (- y2 0.5))))]
                [[x1 y1] [mx my] [x2 y2]])
      (let [my (* 0.5 (+ y1 y2))]
        [[x1 y1] [x1 my] [x2 my] [x2 y2]]))))

(defn- edge->mark
  [edge orient max-d]
  (let [z (if (pos? max-d) (* 0.08 (- 1.0 (/ (:depth edge) (double max-d))))
              0.0)]
    {:mark/id (str "link-" (:id edge))
     :mark/kind :bezier
     :mark/curve (mapv (fn [[x y]] [x y z]) (edge-curve-pts edge orient))
     :mark/stroke "#64748b"
     :mark/stroke-width 1.6
     :mark/opacity 0.78
     :mark/z z}))

(defn- node->mark
  [node max-d]
  (let [z (if (pos? max-d)
            (* 0.14 (- 1.0 (/ (double (:depth node)) (double max-d))))
            0.0)
        r (cond (:collapsed? node) 0.02
                (:leaf? node) 0.014
                :else 0.018)]
    {:mark/id (str "node-" (:id node))
     :mark/kind :point
     :mark/x (:x node) :mark/y (:y node) :mark/z z
     :mark/r r
     :mark/fill (if (:collapsed? node) "#f59e0b" (:color node))
     :mark/stroke "#0f172a" :mark/stroke-width 1.4
     :mark/point-shape (if (:collapsed? node) :diamond :circle)
     :mark/opacity 0.96
     :mark/meta {:node/id (:id node)
                 :node/collapsed? (:collapsed? node)
                 :node/hidden-count (:hidden-count node)}}))

(defn- node->label
  [node orient max-d]
  (let [z (if (pos? max-d)
            (+ 0.02 (* 0.14 (- 1.0 (/ (double (:depth node)) (double max-d)))))
            0.02)
        dy (if (= orient :vertical) (if (:leaf? node) -0.042 0.04) 0.036)
        txt (if (:collapsed? node)
              (str (:label node) " (+" (:hidden-count node) ")")
              (:label node))]
    {:mark/id (str "lbl-" (:id node))
     :mark/kind :label
     :mark/x (:x node)
     :mark/y (max 0.02 (min 0.98 (+ (:y node) dy)))
     :mark/z z
     :mark/text txt
     :mark/font-size 11.0
     :mark/fill "#e2e8f0"
     :mark/anchor "middle"}))

(defn build-ir
  "Builds canonical Plot IR for the Tidy Tree block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [{:layout/keys [nodes edges orientation max-depth collapsed]}
         (layout/compute-tree (or data default-data) opts)
         lbls (when (not= false (:show-labels? opts))
                (mapv #(node->label % orientation max-depth) nodes))
         marks (concat (mapv #(edge->mark % orientation max-depth) edges)
                       (mapv #(node->mark % max-depth) nodes)
                       lbls)
         meta-m {:tree/orientation orientation :tree/node-count (count nodes)
                 :tree/edge-count (count edges) :tree/max-depth max-depth
                 :tree/collapsed collapsed}
         ir (ir/make-ir (or (:ir/id opts) "tree") :tree marks
                        {:depth 0.35 :meta meta-m})]
     (cond-> ir (= orientation :radial) (assoc :ir/aspect :square)))))
