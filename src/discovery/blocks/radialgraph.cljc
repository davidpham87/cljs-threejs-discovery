(ns discovery.blocks.radialgraph
  "Clean-room pure .cljc Radial BFS Hop-Ring Network IR block.
   Re-rootable via :focus; sizes and colors nodes by chosen centrality or
   PageRank/HITS :metric. Unreachable nodes sit on a distinct outer ring."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.layouts.graph-centrality :as cent]
            [discovery.layouts.graph-core :as gc]
            [discovery.layouts.graph-layout :as gl]
            [discovery.platform :as p]))

(def default-data
  "Built-in 14-node network with a 2-node disconnected island to show outer
   unreachable ring separation cleanly."
  {:nodes [{:id "hub" :label "Core"}
           {:id "n1" :label "Auth"}
           {:id "n2" :label "API"}
           {:id "n3" :label "Cache"}
           {:id "n4" :label "Queue"}
           {:id "n5" :label "Worker"}
           {:id "n6" :label "DB"}
           {:id "n7" :label "Replica"}
           {:id "n8" :label "Search"}
           {:id "n9" :label "Metrics"}
           {:id "n10" :label "Logs"}
           {:id "n11" :label "Alerts"}
           {:id "iso1" :label "Legacy A"}
           {:id "iso2" :label "Legacy B"}]
   :edges [{:source "hub" :target "n1"}
           {:source "hub" :target "n2"}
           {:source "hub" :target "n3"}
           {:source "n2" :target "n4"}
           {:source "n2" :target "n6"}
           {:source "n3" :target "n6"}
           {:source "n4" :target "n5"}
           {:source "n6" :target "n7"}
           {:source "n6" :target "n8"}
           {:source "n5" :target "n9"}
           {:source "n9" :target "n10"}
           {:source "n9" :target "n11"}
           {:source "n10" :target "n11"}
           {:source "iso1" :target "iso2"}]})

(defn- ring-arc-mark
  [id radius stroke opacity]
  {:mark/id id
   :mark/kind :arc
   :mark/x 0.5 :mark/y 0.5 :mark/z 0.0 :mark/depth 0.0
   :mark/r (min 0.45 (+ radius 0.002))
   :mark/r-inner (max 0.0 (- radius 0.002))
   :mark/start-angle 0.0
   :mark/end-angle p/two-pi
   :mark/fill stroke
   :mark/opacity opacity})

(defn- guide-ring-marks
  [{:keys [max-hop unreachable]}]
  (let [step (if (pos? max-hop) (/ 0.36 (double max-hop)) 0.0)
        hop-rings (mapv (fn [h]
                          (ring-arc-mark (str "ring-" h) (* step h)
                                         "#334155" 0.45))
                        (range 1 (inc max-hop)))]
    (cond-> hop-rings
      (seq unreachable)
      (conj (ring-arc-mark "ring-unreachable" 0.43 "#ef4444" 0.35)))))

(defn- edge->mark
  [idx {:keys [source target weight]} pos-map]
  (let [[x1 y1] (get pos-map source [0.5 0.5])
        [x2 y2] (get pos-map target [0.5 0.5])]
    {:mark/id (str "e-" idx "-" source "-" target)
     :mark/kind :line
     :mark/x x1 :mark/y y1 :mark/x2 x2 :mark/y2 y2
     :mark/z 0.01 :mark/z2 0.01
     :mark/stroke "#64748b"
     :mark/stroke-width 1.4
     :mark/opacity 0.55
     :mark/meta {:edge/source source :edge/target target :edge/weight weight}}))

(defn- radial-node-fill
  [foc? reach? sc]
  (cond
    foc? "#fde047"
    (not reach?) "#ef4444"
    :else (color/rgb->hex (color/sample-ramp :viridis sc))))

(defn- node->mark
  [nd pos-map scores hops focus]
  (let [id (:id nd) [x y] (get pos-map id [0.5 0.5])
        sc (get scores id 0.0) hop (get hops id)
        foc? (= id focus) reach? (some? hop)
        z (cond foc? 0.14
                reach? (* 0.08 (- 1.0 (/ (double hop) 6.0)))
                :else 0.0)]
    {:mark/id (str "n-" id) :mark/kind :point
     :mark/x x :mark/y y :mark/z (max 0.0 z)
     :mark/r (if foc? 0.032 (+ 0.014 (* 0.018 sc)))
     :mark/fill (radial-node-fill foc? reach? sc)
     :mark/stroke "#0f172a" :mark/stroke-width (if foc? 2.2 1.1)
     :mark/point-shape (if foc? :diamond :circle) :mark/opacity 0.96
     :mark/meta {:node/id id :node/hop hop :node/reachable? reach?
                 :node/focus? foc? :node/score sc}}))

(defn- node->label
  [nd pos-map focus]
  (let [id (:id nd)
        [x y] (get pos-map id [0.5 0.5])
        dy (if (= id focus) -0.052 0.034)]
    {:mark/id (str "lbl-" id)
     :mark/kind :label
     :mark/x x :mark/y (max 0.02 (min 0.98 (+ y dy)))
     :mark/z 0.15
     :mark/text (:label nd)
     :mark/font-size (if (= id focus) 11.5 9.5)
     :mark/fill (if (= id focus) "#fef08a" "#e2e8f0")
     :mark/anchor "middle"}))

(defn- radial-meta
  [g hop-info metric]
  {:radial/focus (:focus hop-info) :radial/metric metric
   :radial/max-hop (:max-hop hop-info) :radial/hops (:hops hop-info)
   :radial/unreachable (:unreachable hop-info)
   :radial/node-ids (:node-ids g)})

(defn build-ir
  "Builds canonical Plot IR for the Radial BFS Hop-Ring block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [g (gc/canonicalize-graph (or data default-data) {:directed? false})
         hop-info (gc/bfs-hop-rings g (or (:focus opts) (first (:node-ids g))))
         focus (:focus hop-info) metric (or (:metric opts) :pagerank)
         scores (cent/metric-scores (cent/compute-all-metrics
                                     g {:directed? false}) metric)
         pos-map (gl/layout-radial-hops hop-info)
         marks (concat (guide-ring-marks hop-info)
                       (map-indexed #(edge->mark %1 %2 pos-map) (:edges g))
                       (mapv #(node->mark % pos-map scores
                                          (:hops hop-info) focus) (:nodes g))
                       (when (not= false (:show-labels? opts))
                         (mapv #(node->label % pos-map focus) (:nodes g))))]
     (-> (ir/make-ir (or (:ir/id opts) "radialgraph") :radialgraph marks
                     {:depth 0.25 :meta (radial-meta g hop-info metric)})
         (assoc :ir/aspect :square)))))
