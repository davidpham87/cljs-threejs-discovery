(ns discovery.blocks.elk-adapter
  "Optional caller-injected elkjs layout seam with automatic pure .cljc
   Sugiyama fallback. Zero elkjs npm dependency."
  (:require [discovery.layouts.sugiyama :as sugiyama]
            [discovery.platform :as p]))

(defn- dir->elk
  [dir]
  (case dir
    :lr "RIGHT"
    :rl "LEFT"
    :bt "UP"
    "DOWN"))

(defn- elk->dir
  [elk-dir]
  (case elk-dir
    "RIGHT" :lr
    "LEFT" :rl
    "UP" :bt
    "DOWN" :td
    nil))

(defn- elk-node-entry
  [{:keys [id label w h]}]
  {:id (str id) :width (double (or w 120.0)) :height (double (or h 48.0))
   :labels [{:text (str (or label id))}]})

(defn- elk-edge-entry
  [{:keys [id from to label]}]
  {:id (str id) :sources [(str from)] :targets [(str to)]
   :labels (if (seq (str label)) [{:text (str label)}] [])})

(defn graph->elk-spec
  "Converts a normalized flowchart/DAG graph map into an ELK JSON-compatible
   plain Clojure map."
  [graph]
  {:id "root"
   :layoutOptions {"elk.algorithm" "layered"
                   "elk.direction" (dir->elk (:direction graph))}
   :children (mapv elk-node-entry (or (:nodes graph) []))
   :edges (mapv elk-edge-entry (or (:edges graph) []))})

(defn- norm-coord
  [v span]
  (if (and (number? v) (number? span) (pos? (double span)))
    (max 0.0 (min 1.0 (/ (double v) (double span))))
    0.5))

(defn- norm-elk-nodes
  [children orig-nodes max-x max-y]
  (let [by-id (into {} (map (fn [nd] [(str (:id nd)) nd])) orig-nodes)]
    (mapv (fn [ch]
            (let [sid (str (:id ch))
                  orig (get by-id sid {})
                  oid (if (contains? orig :id) (:id orig) (:id ch))
                  w (max 0.04 (norm-coord (or (:width ch) 120.0) max-x))
                  h (max 0.04 (norm-coord (or (:height ch) 48.0) max-y))
                  x (min (- 1.0 w) (norm-coord (:x ch) max-x))
                  y (min (- 1.0 h) (norm-coord (:y ch) max-y))]
              (merge orig
                     {:id oid :x x :y y :w w :h h
                      :cx (+ x (* 0.5 w)) :cy (+ y (* 0.5 h))})))
          children)))

(defn- norm-elk-edges
  [orig-edges nodes]
  (let [n-map (into {} (map (fn [nd] [(str (:id nd)) nd])) nodes)]
    (vec (keep (fn [e]
                 (let [a (get n-map (str (:from e)))
                       b (get n-map (str (:to e)))]
                   (when (and a b)
                     (assoc e :points [[(:cx a) (:cy a)]
                                       [(:cx b) (:cy b)]]))))
               orig-edges))))

(defn- valid-elk-dim?
  [v]
  (or (nil? v) (and (p/finite? v) (pos? (double v)))))

(defn- valid-elk-extent?
  [pos dim default-dim]
  (and (p/finite? pos)
       (valid-elk-dim? dim)
       (p/finite? (+ (double pos) (double (or dim default-dim))))))

(defn- valid-elk-child?
  [ch]
  (and (map? ch) (some? (:id ch))
       (valid-elk-extent? (:x ch) (:width ch) 120.0)
       (valid-elk-extent? (:y ch) (:height ch) 48.0)))

(defn- finite-elk-bounds?
  [cs]
  (if (empty? cs)
    true
    (let [xs (map #(double (:x %)) cs)
          ys (map #(double (:y %)) cs)
          x2s (map #(+ (double (:x %)) (double (or (:width %) 120.0))) cs)
          y2s (map #(+ (double (:y %)) (double (or (:height %) 48.0))) cs)
          min-x (reduce min xs) max-x (reduce max x2s)
          min-y (reduce min ys) max-y (reduce max y2s)]
      (and (p/finite? min-x) (p/finite? max-x)
           (p/finite? min-y) (p/finite? max-y)
           (p/finite? (- max-x min-x))
           (p/finite? (- max-y min-y))))))

(defn- valid-elk-result?
  [res graph]
  (let [cs (when (map? res) (:children res))
        in-ids (set (map (comp str :id) (or (:nodes graph) [])))]
    (and (sequential? cs)
         (or (empty? in-ids) (seq cs))
         (every? valid-elk-child? cs)
         (let [out-ids (map (comp str :id) cs)]
           (and (= (count (distinct out-ids)) (count cs))
                (finite-elk-bounds? cs)
                (every? (set out-ids) in-ids))))))

(defn elk-spec->layout
  "Converts a laid-out ELK result map back into normalized [0..1]^2 layout
   geometry matching discovery.layouts.sugiyama/layout-dag."
  [elk-res orig-graph]
  (let [children (vec (or (:children elk-res) []))
        max-x (reduce max 1.0 (map #(+ (double (or (:x %) 0.0))
                                       (double (or (:width %) 120.0)))
                                   children))
        max-y (reduce max 1.0 (map #(+ (double (or (:y %) 0.0))
                                       (double (or (:height %) 48.0)))
                                   children))
        nodes (norm-elk-nodes children (or (:nodes orig-graph) []) max-x max-y)
        opts (:layoutOptions elk-res)
        elk-dir (when (map? opts) (elk->dir (get opts "elk.direction")))]
    {:direction (or elk-dir (:direction orig-graph) :td)
     :nodes nodes
     :edges (norm-elk-edges (or (:edges orig-graph) []) nodes)
     :subgraphs (vec (or (:subgraphs orig-graph) []))
     :layout-engine :elk-injected}))

(defn layout-with-elk-or-sugiyama
  "Invokes a synchronous caller-injected elk-layout-fn accepting and returning
   plain Clojure ELK maps ({:children [{:id :x :y :width :height}]}).
   Promise/JS-object, throwing, partial, or non-finite results automatically
   fall back to pure .cljc Sugiyama layout."
  ([graph] (layout-with-elk-or-sugiyama graph {}))
  ([graph {:keys [elk-layout-fn] :as opts}]
   (if (fn? elk-layout-fn)
     (let [spec (graph->elk-spec graph)
           res (try (elk-layout-fn spec)
                    (catch :default _ nil))]
       (if (valid-elk-result? res graph)
         (elk-spec->layout res graph)
         (assoc (sugiyama/layout-dag graph opts)
                :layout-engine :sugiyama-fallback)))
     (assoc (sugiyama/layout-dag graph opts)
            :layout-engine :sugiyama-fallback))))
