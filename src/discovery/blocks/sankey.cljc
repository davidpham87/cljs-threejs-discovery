(ns discovery.blocks.sankey
  "Pure cross-platform (.cljc) Sankey flow diagram block.
   Uses discovery.layouts.sankey to emit :rect nodes, cubic :ribbon bands,
   and :label marks strictly inside [0..1] IR space."
  (:require [discovery.ir :as ir]
            [discovery.layouts.sankey :as sankey-layout]
            [discovery.platform :as p]))

(def default-data
  "Clean-room synthetic energy/pipeline flow DAG with balanced interior nodes."
  {:nodes [{:id "solar" :label "Solar" :color "#f59e0b"}
           {:id "wind" :label "Wind" :color "#38bdf8"}
           {:id "hydro" :label "Hydro" :color "#34d399"}
           {:id "grid" :label "Grid" :color "#818cf8"}
           {:id "battery" :label "Storage" :color "#a78bfa"}
           {:id "homes" :label "Homes" :color "#fb7185"}
           {:id "industry" :label "Industry" :color "#22d3ee"}
           {:id "transit" :label "Transit" :color "#4ade80"}]
   :links [{:source "solar" :target "grid" :value 32}
           {:source "solar" :target "battery" :value 18}
           {:source "wind" :target "grid" :value 42}
           {:source "wind" :target "battery" :value 12}
           {:source "hydro" :target "grid" :value 26}
           {:source "battery" :target "grid" :value 18}
           {:source "battery" :target "transit" :value 12}
           {:source "grid" :target "homes" :value 46}
           {:source "grid" :target "industry" :value 52}
           {:source "grid" :target "transit" :value 20}]})

(defn- node-rect-marks
  [nodes depth]
  (mapv (fn [{:keys [id x y w h color label value]}]
          (ir/make-mark :rect (str "node-" id)
                        {:mark/x x :mark/y y :mark/w w :mark/h h
                         :mark/fill color :mark/depth depth
                         :mark/opacity 0.96
                         :mark/meta {:label label :value value}}))
        nodes))

(defn- link-ribbon-marks
  [links depth]
  (mapv (fn [{:keys [index source target value w color
                     source-x source-y0 source-y1
                     target-x target-y0 target-y1]}]
          (ir/make-mark :ribbon (str "link-" index "-" source "-" target)
                        {:mark/ribbon {:source [source-x source-y0
                                                source-x source-y1]
                                       :target [target-x target-y0
                                                target-x target-y1]
                                       :mode :sankey
                                       :width w}
                         :mark/fill color
                         :mark/depth (* 0.45 depth)
                         :mark/opacity 0.56
                         :mark/meta {:source source :target target
                                     :value value}}))
        links))

(defn- node-label-marks
  [nodes n-cols]
  (mapv (fn [{:keys [id x y w h col label]}]
          (let [right-side? (< col (dec n-cols))
                lx (if right-side?
                     (min 0.98 (+ x w 0.012))
                     (max 0.02 (- x 0.012)))
                anchor (if right-side? "start" "end")]
            (ir/make-mark :label (str "lbl-" id)
                          {:mark/x lx :mark/y (+ y (* 0.5 h))
                           :mark/text label :mark/fill "#e2e8f0"
                           :mark/font-size 11 :mark/anchor anchor})))
        nodes))

(defn- sankey-ir-marks
  [nodes links n-cols depth opts]
  (concat (link-ribbon-marks links depth)
          (node-rect-marks nodes depth)
          (when (not= false (:show-labels? opts))
            (node-label-marks nodes n-cols))))

(defn- safe-depth
  [v]
  (if (p/finite? v) (max 0.0 (double v)) 0.07))

(defn build-ir
  "Builds canonical Plot IR for a Sankey flow diagram."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [lay (sankey-layout/compute-sankey
              data (select-keys opts [:pad-x :pad-y :node-width :node-pad
                                      :iterations :align-sinks?]))
         nodes (:layout/nodes lay)
         links (:layout/links lay)
         n-cols (:layout/columns lay)
         depth (safe-depth (:depth opts))]
     (ir/make-ir :sankey :sankey (sankey-ir-marks nodes links n-cols depth opts)
                 {:depth depth
                  :meta {:title "Sankey Flow"
                         :sankey/node-count (count nodes)
                         :sankey/link-count (count links)
                         :sankey/columns n-cols
                         :sankey/cyclic? (:layout/cyclic? lay)}}))))
