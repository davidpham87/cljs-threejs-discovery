(ns discovery.layouts.graph-centrality
  "Pure cross-platform (.cljc) graph centrality and link-analysis metrics:
   degree, harmonic closeness, Brandes betweenness, PageRank, and HITS.
   All outputs are finite, deterministic, and safely bounded on edge cases."
  (:require [discovery.layouts.graph-core :as gc]
            [discovery.platform :as p]))

(defn- clamp01
  [x]
  (if-not (p/finite? x)
    0.0
    (max 0.0 (min 1.0 (double x)))))

(defn degree-centrality
  "Computes normalized :in, :out, and :total (undirected) degree centrality
   in [0..1]. Returns empty maps for empty graph and 0.0 for singleton."
  [g]
  (let [ids (:node-ids g [])
        n (count ids)
        denom (if (> n 1) (double (dec n)) 1.0)
        norm-m (fn [adj]
                 (into {} (map (fn [id]
                                 [id (clamp01 (/ (double (count (get adj id)))
                                                 denom))]))
                       ids))]
    {:in (norm-m (:in-adj g {}))
     :out (norm-m (:out-adj g {}))
     :total (norm-m (:undirected-adj g {}))}))

(defn- node-harmonic-closeness
  [adj id denom]
  (let [dist (gc/bfs-distances adj id)
        s (reduce-kv (fn [acc nbr d]
                       (if (and (not= nbr id) (pos? d))
                         (+ acc (/ 1.0 (double d)))
                         acc))
                     0.0 dist)]
    (clamp01 (/ s denom))))

(defn closeness-centrality
  "Computes normalized harmonic closeness centrality in [0..1].
   Safe for disconnected graphs, singletons, and empty graphs."
  ([g] (closeness-centrality g :undirected-adj))
  ([g adj-key]
   (let [ids (:node-ids g [])
         n (count ids)
         adj (get g adj-key (:undirected-adj g {}))]
     (cond
       (zero? n) {}
       (= n 1) {(first ids) 0.0}
       :else (let [denom (double (dec n))]
               (into {} (map (fn [id]
                               [id (node-harmonic-closeness adj id denom)]))
                     ids))))))

(defn- log-add
  [a b]
  (let [hi (max (double a) (double b))
        diff (- (min (double a) (double b)) hi)]
    (if (< diff -50.0)
      hi
      (+ hi (p/log (+ 1.0 (p/exp diff)))))))

(defn- brandes-relax
  [st v dv lsv w]
  (let [dw (get (:dist st) w)]
    (cond
      (nil? dw) (-> st
                    (update :q conj w)
                    (assoc-in [:dist w] (inc dv))
                    (assoc-in [:log-sigma w] lsv)
                    (update-in [:preds w] (fnil conj []) v))
      (= dw (inc dv)) (-> st
                          (update-in [:log-sigma w] log-add lsv)
                          (update-in [:preds w] (fnil conj []) v))
      :else st)))

(defn- brandes-bfs
  [adj s]
  (loop [q (conj #?(:clj clojure.lang.PersistentQueue/EMPTY :cljs #queue []) s)
         stack [] dist {s 0} log-sigma {s 0.0} preds {}]
    (if (empty? q)
      {:stack stack :log-sigma log-sigma :preds preds}
      (let [v (peek q)
            init {:q (pop q) :dist dist :log-sigma log-sigma :preds preds}
            st (reduce #(brandes-relax %1 v (get dist v)
                                       (get log-sigma v 0.0) %2)
                       init (get adj v []))]
        (recur (:q st) (conj stack v) (:dist st)
               (:log-sigma st) (:preds st))))))

(defn- accumulate-dep
  [s {:keys [stack log-sigma preds]} cb]
  (loop [st stack
         delta {}
         acc cb]
    (if (empty? st)
      acc
      (let [w (peek st)
            dw (get delta w 0.0)
            lsw (get log-sigma w 0.0)
            next-delta (reduce (fn [d v]
                                 (let [lsv (get log-sigma v 0.0)
                                       ratio (clamp01 (p/exp (- lsv lsw)))
                                       contrib (* ratio (+ 1.0 dw))]
                                   (update d v (fnil + 0.0) contrib)))
                               delta
                               (get preds w []))
            next-acc (if (not= w s) (update acc w + dw) acc)]
        (recur (pop st) next-delta next-acc)))))

(defn betweenness-centrality
  "Computes normalized Brandes betweenness centrality in [0..1].
   Safe for cycles, deep diamond chains, disconnected, singleton, and empty."
  ([g] (betweenness-centrality g {}))
  ([g {:keys [directed?] :or {directed? false}}]
   (let [ids (:node-ids g [])
         n (count ids)
         adj (if directed? (:out-adj g {}) (:undirected-adj g {}))]
     (cond
       (zero? n) {}
       (< n 3) (into {} (map (fn [id] [id 0.0])) ids)
       :else
       (let [init-cb (into {} (map (fn [id] [id 0.0])) ids)
             raw-cb (reduce (fn [cb s]
                              (accumulate-dep s (brandes-bfs adj s) cb))
                            init-cb ids)
             ;; Undirected visits each unordered pair twice, canceling /2.
             scale (/ 1.0 (double (* (dec n) (- n 2))))]
         (into {} (map (fn [[k v]] [k (clamp01 (* v scale))])) raw-cb))))))

(defn- pagerank-step
  [ids out-adj in-adj scores damping n]
  (let [base (/ (- 1.0 damping) (double n))
        dangling (reduce (fn [acc id]
                           (if (empty? (get out-adj id []))
                             (+ acc (get scores id 0.0))
                             acc))
                         0.0 ids)
        d-share (* damping (/ dangling (double n)))]
    (into {}
          (map (fn [id]
                 (let [contrib (reduce (fn [acc u]
                                         (let [deg (count (get out-adj u))]
                                           (if (pos? deg)
                                             (+ acc (/ (get scores u 0.0)
                                                       (double deg)))
                                             acc)))
                                       0.0 (get in-adj id []))]
                   [id (+ base d-share (* damping contrib))])))
          ids)))

(defn- max-abs-diff
  [m1 m2]
  (reduce-kv (fn [acc k v]
               (max acc (p/abs (- (double v) (double (get m2 k 0.0))))))
             0.0 m1))

(defn- safe-max-iter
  [max-iter]
  (if (and (number? max-iter) (p/finite? max-iter))
    (int (max 0.0 (min 10000.0 (double max-iter))))
    100))

(defn- safe-tol
  [tol]
  (if (and (number? tol) (p/finite? tol) (not (neg? (double tol))))
    (double tol)
    1e-9))

(defn- pagerank-loop
  [ids out-a in-a d max-iter tol]
  (let [n (count ids)
        iters (safe-max-iter max-iter)
        eps (safe-tol tol)
        init (into {} (map (fn [id] [id (/ 1.0 (double n))])) ids)]
    (loop [i 0 scores init]
      (if (>= i iters)
        scores
        (let [nxt (pagerank-step ids out-a in-a scores d n)]
          (if (< (max-abs-diff scores nxt) eps)
            nxt
            (recur (inc i) nxt)))))))

(defn pagerank
  "Computes PageRank scores summing to 1.0 (within 1e-6) with dangling-node
   redistribution. Empty returns {}; singleton returns {id 1.0}."
  ([g] (pagerank g {}))
  ([g {:keys [damping max-iter tol]
       :or {damping 0.85 max-iter 100 tol 1e-9}}]
   (let [ids (:node-ids g []) n (count ids)
         d (if (and (number? damping) (p/finite? damping))
             (max 0.01 (min 0.99 (double damping)))
             0.85)]
     (cond
       (zero? n) {}
       (= n 1) {(first ids) 1.0}
       :else (pagerank-loop ids (:out-adj g {}) (:in-adj g {})
                            d max-iter tol)))))

(defn- l2-normalize
  [scores ids]
  (let [n (count ids)
        sq-sum (reduce (fn [acc id]
                         (let [v (double (get scores id 0.0))]
                           (+ acc (* v v))))
                       0.0 ids)
        norm (p/sqrt sq-sum)]
    (if (> norm 1e-12)
      (into {} (map (fn [id]
                      [id (max 0.0 (/ (double (get scores id 0.0)) norm))]))
            ids)
      (let [u (if (pos? n) (/ 1.0 (p/sqrt (double n))) 0.0)]
        (into {} (map (fn [id] [id u])) ids)))))

(defn- hits-sum-from
  [ids adj-m scores]
  (into {}
        (map (fn [id]
               [id (reduce (fn [acc nbr]
                             (+ acc (double (get scores nbr 0.0))))
                           0.0 (get adj-m id []))]))
        ids))

(defn- hits-loop
  [ids out-a in-a max-iter tol]
  (let [iters (safe-max-iter max-iter)
        eps (safe-tol tol)
        init (l2-normalize (into {} (map (fn [id] [id 1.0])) ids) ids)]
    (loop [i 0 hubs init auths init]
      (if (>= i iters)
        {:hubs hubs :authorities auths}
        (let [n-auth (l2-normalize (hits-sum-from ids in-a hubs) ids)
              n-hub (l2-normalize (hits-sum-from ids out-a n-auth) ids)]
          (if (and (< (max-abs-diff auths n-auth) eps)
                   (< (max-abs-diff hubs n-hub) eps))
            {:hubs n-hub :authorities n-auth}
            (recur (inc i) n-hub n-auth)))))))

(defn hits
  "Computes L2-normalized HITS {:hubs {...} :authorities {...}} scores.
   Finite, non-negative, deterministic; empty yields empty maps."
  ([g] (hits g {}))
  ([g {:keys [max-iter tol] :or {max-iter 100 tol 1e-9}}]
   (let [ids (:node-ids g []) out-a (:out-adj g {})]
     (cond
       (empty? ids) {:hubs {} :authorities {}}
       (not (some seq (vals out-a)))
       (let [u (l2-normalize {} ids)] {:hubs u :authorities u})
       :else (hits-loop ids out-a (:in-adj g {}) max-iter tol)))))

(defn compute-all-metrics
  "Computes degree, closeness, betweenness, PageRank, HITS, and components."
  ([g] (compute-all-metrics g {}))
  ([g {:keys [directed?] :or {directed? false} :as opts}]
   (let [adj-key (if directed? :out-adj :undirected-adj)]
     {:degree (degree-centrality g)
      :closeness (closeness-centrality g adj-key)
      :betweenness (betweenness-centrality g opts)
      :pagerank (pagerank g opts)
      :hits (hits g opts)
      :components (gc/connected-components g)})))

(defn metric-scores
  "Extracts a {node-id score} map normalized to [0..1] for the chosen metric."
  [metrics metric-key]
  (let [raw (case metric-key
              :degree (get-in metrics [:degree :total])
              :in-degree (get-in metrics [:degree :in])
              :out-degree (get-in metrics [:degree :out])
              :closeness (:closeness metrics)
              :betweenness (:betweenness metrics)
              :hub (get-in metrics [:hits :hubs])
              :authority (get-in metrics [:hits :authorities])
              (:pagerank metrics))
        mx (if (seq raw) (apply max (vals raw)) 0.0)]
    (if (pos? mx)
      (into {} (map (fn [[k v]] [k (clamp01 (/ (double v) mx))])) raw)
      (into {} (map (fn [[k _]] [k 0.0])) raw))))
