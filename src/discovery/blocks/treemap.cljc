(ns discovery.blocks.treemap
  "Clean-room pure .cljc Squarify Treemap IR block with parent containment,
   exact area conservation, clipped labels, and optional 3D extrusion."
  (:require [discovery.ir :as ir]
            [discovery.layouts.treemap :as layout]))

(def default-data
  "Built-in sample hierarchy for the treemap studio view."
  {:id "root" :label "Platform"
   :children
   [{:id "graphics" :label "Graphics"
     :children [{:id "webgl" :label "WebGL" :value 34}
                {:id "svg" :label "SVG" :value 18}
                {:id "shaders" :label "Shaders" :value 14}]}
    {:id "layouts" :label "Layouts"
     :children [{:id "sankey" :label "Sankey" :value 16}
                {:id "treemap" :label "Treemap" :value 15}
                {:id "tree" :label "Tree" :value 12}
                {:id "pack" :label "Pack" :value 11}]}
    {:id "data" :label "Data Core"
     :children [{:id "ir" :label "Plot IR" :value 22}
                {:id "scales" :label "Scales" :value 14}
                {:id "color" :label "Color" :value 9}]}]})

(defn- node->rect
  [node max-d]
  (let [leaf? (:leaf? node)
        d (double (:depth node))
        z (if (pos? max-d) (* 0.05 d) 0.0)
        ext (if leaf? (+ 0.08 (* 0.06 d)) 0.03)]
    {:mark/id (str (if leaf? "leaf-" "grp-") (:id node))
     :mark/kind :rect
     :mark/x (:x node) :mark/y (:y node)
     :mark/w (:w node) :mark/h (:h node)
     :mark/z z :mark/depth ext
     :mark/fill (if leaf? (:color node) "#0f172a")
     :mark/stroke (if leaf? "#0b1120" "#334155")
     :mark/stroke-width (if leaf? 1.2 1.8)
     :mark/opacity (if leaf? 0.92 0.28)
     :mark/meta {:node/id (:id node)
                 :node/parent-id (:parent-id node)
                 :node/depth (:depth node)
                 :node/leaf? leaf?
                 :node/value (:value node)}}))

(defn- leaf->label
  [node max-d]
  (when (and (:leaf? node) (>= (:w node) 0.09) (>= (:h node) 0.07))
    (let [max-chars (max 3 (int (/ (:w node) 0.016)))
          raw (:label node)
          txt (if (> (count raw) max-chars)
                (str (subs raw 0 (dec max-chars)) "…")
                raw)
          d (double (:depth node))
          z (+ 0.09 (* 0.11 d) (if (pos? max-d) 0.01 0.0))]
      {:mark/id (str "lbl-" (:id node))
       :mark/kind :label
       :mark/x (+ (:x node) (* 0.5 (:w node)))
       :mark/y (+ (:y node) (* 0.5 (:h node)))
       :mark/z z
       :mark/text txt
       :mark/font-size 11.0
       :mark/fill "#f8fafc"
       :mark/anchor "middle"})))

(defn build-ir
  "Builds canonical Plot IR for the Squarify Treemap block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [{:layout/keys [nodes leaves bounds total-value overflow?]}
         (layout/compute-treemap (or data default-data) opts)
         max-d (reduce max 0 (map :depth nodes))
         lbls (when (not= false (:show-labels? opts))
                (vec (keep #(leaf->label % max-d) leaves)))]
     (ir/make-ir (or (:ir/id opts) "treemap")
                 :treemap
                 (concat (mapv #(node->rect % max-d) nodes) lbls)
                 {:depth 0.45
                  :meta {:treemap/bounds bounds
                         :treemap/node-count (count nodes)
                         :treemap/leaf-count (count leaves)
                         :treemap/total-value total-value
                         :treemap/overflow? overflow?}}))))
