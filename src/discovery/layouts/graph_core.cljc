(ns discovery.layouts.graph-core
  "Pure cross-platform (.cljc) graph canonicalization, BFS hop rings, and
   connected components. Handles empty, singleton, disconnected, self-loops,
   parallel edges, cycles, nil/keyword/string IDs, and bad weights safely."
  (:require [discovery.platform :as p]))

(defn canon-id
  "Normalizes a node or group ID to a canonical non-empty string, preserving
   namespace. Rejects nil, booleans, and empty strings."
  [id]
  (cond
    (nil? id) nil
    (boolean? id) nil
    (keyword? id) (let [s (if-let [ns-s (namespace id)]
                            (str ns-s "/" (name id))
                            (name id))]
                    (when (seq s) s))
    (string? id) (when (seq id) id)
    :else (let [s (str id)]
            (when (seq s) s))))

(def max-safe-weight
  "Maximum finite double weight used to saturate overflowed sums."
  #?(:clj Double/MAX_VALUE :cljs js/Number.MAX_VALUE))

(defn safe-add-weight
  "Adds two edge weights deterministically, saturating finite overflow."
  [a b]
  (let [s (+ (double a) (double b))]
    (if (p/finite? s) s max-safe-weight)))

(defn- safe-weight
  [raw]
  (cond
    (nil? raw) 1.0
    (not (p/finite? raw)) 0.0
    :else (let [w (double raw)]
            (if (pos? w) w 0.0))))

(defn- coll-seq
  [xs]
  (if (and (coll? xs) (not (map? xs))) xs []))

(defn- id-type-rank
  [raw-id]
  (cond
    (string? raw-id) 0
    (keyword? raw-id) 1
    (number? raw-id) 2
    :else 3))

(defn- normalize-node
  [raw idx]
  (cond
    (map? raw)
    (let [raw-id (or (:id raw) (:node/id raw) (:name raw))]
      (when-let [id (canon-id raw-id)]
        (let [grp (canon-id (or (:group raw) (:node/group raw) "default"))]
          {:rank (id-type-rank raw-id)
           :node (assoc raw
                        :id id
                        :group (or grp "default")
                        :label (str (or (:label raw) (:name raw) id))
                        :order idx)})))
    (some? raw)
    (when-let [id (canon-id raw)]
      {:rank (id-type-rank raw)
       :node {:id id :group "default" :label id :order idx}})
    :else nil))

(defn- normalize-edge
  [raw]
  (cond
    (map? raw)
    (let [u (canon-id (or (:source raw) (:from raw) (:u raw)))
          v (canon-id (or (:target raw) (:to raw) (:v raw)))
          w (safe-weight (:weight raw))]
      (when (and u v (pos? w))
        {:source u :target v :weight w}))
    (and (sequential? raw) (>= (count raw) 2))
    (let [u (canon-id (nth raw 0))
          v (canon-id (nth raw 1))
          w (safe-weight (nth raw 2 nil))]
      (when (and u v (pos? w))
        {:source u :target v :weight w}))
    :else nil))

(defn- merge-node-map
  [raw-nodes edges]
  (let [cands (->> (coll-seq raw-nodes)
                   (map-indexed (fn [idx raw] (normalize-node raw idx)))
                   (keep identity)
                   (sort-by (fn [{:keys [rank node]}]
                              [(:id node) rank (:group node) (:label node)])))
        from-nodes (reduce (fn [acc {:keys [node]}]
                             (let [id (:id node)]
                               (if (contains? acc id) acc (assoc acc id node))))
                           {} cands)
        edge-ids (mapcat (fn [{:keys [source target]}] [source target]) edges)
        merged (reduce (fn [acc id]
                         (if (contains? acc id)
                           acc
                           (assoc acc id {:id id :group "default" :label id})))
                       from-nodes edge-ids)]
    (into {} (map-indexed (fn [i id] [id (assoc (get merged id) :order i)])
                          (sort (keys merged))))))

(defn- aggregate-edges
  [raw-edges]
  (let [norm (keep normalize-edge (coll-seq raw-edges))
        grouped (reduce (fn [acc {:keys [source target weight]}]
                          (update acc [source target]
                                  (fn [cur]
                                    (if cur (safe-add-weight cur weight)
                                        weight))))
                        {} norm)]
    (->> grouped
         (sort-by key)
         (mapv (fn [[[u v] w]] {:source u :target v :weight w})))))

(defn- add-edge-adj
  [acc u v both?]
  (cond-> (update acc u conj v)
    both? (update v conj u)))

(defn- sort-adj-map
  [m]
  (into {} (map (fn [[k s]] [k (vec (sort s))])) m))

(defn- build-adj-maps
  [node-ids edges directed?]
  (let [base (into {} (map (fn [id] [id #{}]) node-ids))
        undir? (not directed?)
        step (fn [acc k {:keys [source target]}]
               (if (= source target)
                 acc
                 (add-edge-adj acc source target k)))]
    {:out-adj (sort-adj-map (reduce #(step %1 undir? %2) base edges))
     :in-adj (sort-adj-map
              (reduce (fn [acc {:keys [source target]}]
                        (if (= source target) acc
                            (add-edge-adj acc target source undir?)))
                      base edges))
     :undirected-adj (sort-adj-map
                      (reduce #(step %1 true %2) base edges))}))

(defn canonicalize-graph
  "Canonicalizes {:nodes ... :edges ...} into deterministic sorted structures.
   Dedups nodes, aggregates parallel edges, drops nil IDs and non-positive
   or non-finite weights. Set :directed? false to treat edges bidirectionally."
  ([graph] (canonicalize-graph graph {}))
  ([graph {:keys [directed?] :or {directed? true}}]
   (let [raw-nodes (when (map? graph) (:nodes graph))
         raw-edges (when (map? graph) (:edges graph))
         edges (aggregate-edges raw-edges)
         node-map (merge-node-map raw-nodes edges)
         node-ids (vec (sort (keys node-map)))
         nodes (mapv #(get node-map %) node-ids)
         adj (build-adj-maps node-ids edges (boolean directed?))]
     (merge {:nodes nodes
             :node-ids node-ids
             :node-by-id node-map
             :edges edges
             :directed? (boolean directed?)}
            adj))))

(defn bfs-distances
  "Computes shortest-path hop distances from start-id over adjacency map adj.
   Returns {node-id hop-int} for all reachable nodes."
  [adj start-id]
  (let [sid (canon-id start-id)]
    (if-not (contains? adj sid)
      {}
      (loop [q (conj #?(:clj clojure.lang.PersistentQueue/EMPTY
                        :cljs #queue [])
                     sid)
             dist {sid 0}]
        (if (empty? q)
          dist
          (let [u (peek q)
                d (inc (get dist u))
                nbrs (filterv #(not (contains? dist %)) (get adj u []))]
            (recur (into (pop q) nbrs)
                   (reduce #(assoc %1 %2 d) dist nbrs))))))))

(defn- group-rings
  [node-ids dist]
  (let [reachable (filter #(contains? dist %) node-ids)
        rings (reduce (fn [acc id]
                        (update acc (get dist id) (fnil conj []) id))
                      {} reachable)
        unreachable (filterv #(not (contains? dist %)) node-ids)]
    {:rings (into (sorted-map)
                  (map (fn [[k v]] [k (vec (sort v))])) rings)
     :unreachable (vec (sort unreachable))
     :max-hop (if (seq rings) (apply max (keys rings)) 0)}))

(defn bfs-hop-rings
  "Computes concentric BFS hop rings around focus-id on canonical graph g.
   Unreachable nodes sit in :unreachable and map to nil in :hops."
  ([g focus-id] (bfs-hop-rings g focus-id :undirected-adj))
  ([g focus-id adj-key]
   (let [node-ids (:node-ids g [])
         adj (get g adj-key (:undirected-adj g {}))
         fid (let [c (canon-id focus-id)]
               (if (contains? adj c) c (first node-ids)))
         dist (if fid (bfs-distances adj fid) {})
         hops (into {} (map (fn [id] [id (get dist id)])) node-ids)
         {:keys [rings unreachable max-hop]} (group-rings node-ids dist)]
     {:focus fid
      :hops hops
      :rings rings
      :unreachable unreachable
      :max-hop max-hop})))

(defn connected-components
  "Computes undirected connected components sorted by descending size then ID."
  [g]
  (let [node-ids (:node-ids g [])
        adj (:undirected-adj g {})]
    (loop [remaining (vec node-ids)
           visited #{}
           comps []]
      (if (empty? remaining)
        (vec (sort-by (fn [c] [(- (count c)) (first c)]) comps))
        (let [id (first remaining)]
          (if (contains? visited id)
            (recur (subvec remaining 1) visited comps)
            (let [reached (vec (sort (keys (bfs-distances adj id))))]
              (recur (subvec remaining 1)
                     (into visited reached)
                     (conj comps reached)))))))))
