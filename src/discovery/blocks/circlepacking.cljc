(ns discovery.blocks.circlepacking
  "Clean-room pure .cljc Circle Packing IR block backed by deterministic
   tangent-pair packing. Marks opt into custom GLSL SDF disc/ring shading."
  (:require [discovery.ir :as ir]
            [discovery.layouts.circlepack :as layout]))

(def default-data
  "Built-in sample hierarchy for the circle packing studio view."
  {:id "world" :label "Atlas"
   :children
   [{:id "europe" :label "Europe"
     :children [{:id "fr" :label "FR" :value 22}
                {:id "de" :label "DE" :value 28}
                {:id "be" :label "BE" :value 12}
                {:id "nl" :label "NL" :value 14}]}
    {:id "asia" :label "Asia"
     :children [{:id "jp" :label "JP" :value 26}
                {:id "vn" :label "VN" :value 20}
                {:id "kr" :label "KR" :value 16}]}
    {:id "americas" :label "Americas"
     :children [{:id "us" :label "US" :value 36}
                {:id "ca" :label "CA" :value 15}
                {:id "br" :label "BR" :value 21}]}]})

(defn- node->mark
  [node]
  (let [leaf? (:leaf? node)
        z (* 0.06 (double (:depth node)))]
    {:mark/id (str (if leaf? "leaf-" "grp-") (:id node))
     :mark/kind :point :mark/x (:x node) :mark/y (:y node) :mark/z z
     :mark/r (:r node) :mark/depth (if leaf? 0.03 0.01)
     :mark/fill (if leaf? (:color node) "#1e293b")
     :mark/stroke (if leaf? "#f8fafc" (:color node))
     :mark/stroke-width (if leaf? 1.0 1.8)
     :mark/opacity (if leaf? 0.90 0.30)
     :mark/point-shape (if leaf? :sdf-disc :sdf-ring)
     :mark/meta {:sdf-circle? true :role (if leaf? :leaf :container)
                 :node/id (:id node) :node/parent-id (:parent-id node)
                 :node/depth (:depth node) :node/leaf? leaf?
                 :node/value (:value node)}}))

(defn- node->label
  [node]
  (when (and (:leaf? node) (>= (:r node) 0.05))
    {:mark/id (str "lbl-" (:id node))
     :mark/kind :label
     :mark/x (:x node) :mark/y (:y node)
     :mark/z (+ 0.02 (* 0.06 (double (:depth node))))
     :mark/text (:label node)
     :mark/font-size 11.0
     :mark/fill "#f8fafc"
     :mark/anchor "middle"}))

(defn build-ir
  "Builds canonical Plot IR for the Circle Packing block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [res (layout/compute-circlepack (or data default-data) opts)
         {:layout/keys [nodes root total-value overflow?]} res
         show-lbls? (not= false (:show-labels? opts))
         sorted (vec (sort-by :depth nodes))
         circle-marks (mapv node->mark sorted)
         lbl-marks (when show-lbls? (vec (keep node->label sorted)))]
     (assoc (ir/make-ir (or (:ir/id opts) "circlepacking")
                        :circlepacking
                        (concat circle-marks lbl-marks)
                        {:depth 0.4
                         :meta {:circlepack/node-count (count nodes)
                                :circlepack/root-id (:id root)
                                :circlepack/total-value total-value
                                :circlepack/overflow? overflow?}})
            :ir/aspect :square))))
