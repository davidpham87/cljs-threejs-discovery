(ns discovery.layouts.sugiyama
  "Pure cross-platform (.cljc) layered Sugiyama DAG layout with iterative
   DFS cycle-breaking, longest-path layering, barycenter crossing reduction,
   TD/LR/BT/RL orientation, swimlane frame bounding boxes, and ERD table
   card + crow's-foot marker geometry. Normalized to [0..1]^2."
  (:require [discovery.platform :as p]
            [discovery.text-metrics :as tm]))

(def ^:private valid-dirs #{:td :lr :bt :rl})

(defn- clamp01
  [v]
  (if (p/finite? v)
    (max 0.0 (min 1.0 (double v)))
    0.0))

(defn- norm-dir
  [d]
  (if (contains? valid-dirs d) d :td))

(defn- dedup-by-id
  [items]
  (loop [xs (seq items) seen #{} out []]
    (if-not xs
      out
      (let [x (first xs)
            id (when (map? x) (:id x))]
        (if (or (nil? id) (contains? seen id))
          (recur (next xs) seen out)
          (recur (next xs) (conj seen id) (conj out x)))))))

(defn- build-adj
  [node-ids edges]
  (reduce (fn [adj {:keys [from to]}]
            (if (and (contains? adj from) (contains? adj to))
              (update adj from conj to)
              adj))
          (into {} (map (fn [id] [id []])) node-ids)
          edges))

(defn- dfs-expand-node
  [rest-s u adj vis active back]
  (let [nbrs (get adj u [])
        new-back (reduce #(if (contains? active %2) (conj %1 [u %2]) %1)
                         back nbrs)
        push-n (keep #(when-not (contains? vis %) [% :enter]) (reverse nbrs))]
    [(into (conj rest-s [u :exit]) push-n)
     (conj vis u) (conj active u) new-back]))

(defn- dfs-visit-back-edges
  [start adj visited]
  (loop [stack [[start :enter]] vis visited active #{} back #{}]
    (if (empty? stack)
      [vis back]
      (let [[u phase] (peek stack) rest-s (pop stack)]
        (cond
          (= phase :exit) (recur rest-s vis (disj active u) back)
          (contains? vis u) (recur rest-s vis active back)
          :else (let [[ns* v* a* b*] (dfs-expand-node
                                      rest-s u adj vis active back)]
                  (recur ns* v* a* b*)))))))

(defn- collect-back-edges
  [node-ids adj]
  (second
   (reduce (fn [[vis bk] u]
             (if (contains? vis u)
               [vis bk]
               (let [[v* b*] (dfs-visit-back-edges u adj vis)]
                 [v* (into bk b*)])))
           [#{} #{}]
           node-ids)))

(defn break-cycles
  "Returns {:dag-edges :reversed-pairs :self-loops} using iterative DFS.
   Safe on arbitrary cycles and self-loops with zero recursion overflow."
  [node-ids edges]
  (let [self-loops (filterv #(= (:from %) (:to %)) edges)
        non-self (filterv #(not= (:from %) (:to %)) edges)
        back (collect-back-edges node-ids (build-adj node-ids non-self))
        dag-edges (mapv (fn [{:keys [from to] :as e}]
                          (if (contains? back [from to])
                            (assoc e :from to :to from :reversed? true)
                            e))
                        non-self)]
    {:dag-edges dag-edges :reversed-pairs back :self-loops self-loops}))

(defn- relax-indeg
  [q deg nbrs]
  (reduce (fn [[qq dd] v]
            (let [d* (dec (get dd v 1))]
              [(if (zero? d*) (conj qq v) qq) (assoc dd v d*)]))
          [q deg] nbrs))

(defn- topo-order
  [node-ids dag-edges]
  (let [adj (build-adj node-ids dag-edges)
        indeg (reduce (fn [m {:keys [to]}]
                        (if (contains? m to) (update m to inc) m))
                      (into {} (map (fn [id] [id 0])) node-ids)
                      dag-edges)]
    (loop [q (vec (filter #(zero? (get indeg % 0)) node-ids))
           deg indeg order []]
      (if (empty? q)
        (into order (remove (set order) node-ids))
        (let [u (first q)
              [q2 deg2] (relax-indeg (subvec q 1) deg (get adj u []))]
          (recur q2 deg2 (conj order u)))))))

(defn assign-layers
  "Assigns longest-path rank integers {node-id rank} for a DAG."
  [node-ids dag-edges]
  (let [order (topo-order node-ids dag-edges)
        adj (build-adj node-ids dag-edges)
        init (into {} (map (fn [id] [id 0])) node-ids)]
    (reduce (fn [ranks u]
              (let [ru (get ranks u 0)]
                (reduce (fn [r v]
                          (if (contains? r v)
                            (update r v max (inc ru))
                            r))
                        ranks
                        (get adj u []))))
            init
            order)))

(defn- avg-neighbor-pos
  [u nbrs prev-pos fallback]
  (let [ps (keep #(get prev-pos %) nbrs)]
    (if (seq ps)
      (/ (reduce + 0.0 ps) (double (count ps)))
      (double fallback))))

(defn- sort-layer-barycenter
  [layer nbr-map prev-pos]
  (let [idx-map (into {} (map-indexed (fn [i u] [u i])) layer)]
    (->> layer
         (sort-by (fn [u]
                    [(avg-neighbor-pos u (get nbr-map u [])
                                       prev-pos (get idx-map u 0))
                     (get idx-map u 0)]))
         vec)))

(defn- build-undir-adj
  [node-ids edges]
  (reduce (fn [m {:keys [from to]}]
            (cond-> m
              (and (contains? m from) (contains? m to))
              (-> (update from conj to) (update to conj from))))
          (into {} (map (fn [id] [id []])) node-ids)
          edges))

(defn- sweep-layers
  [layers r-indices adj]
  (reduce (fn [ls ri]
            (let [prev (get ls (dec ri) [])
                  nxt (get ls (inc ri) [])
                  ref-pos (merge (into {} (map-indexed #(vector %2 %1) nxt))
                                 (into {} (map-indexed #(vector %2 %1) prev)))
                  sorted (sort-layer-barycenter (get ls ri) adj ref-pos)]
              (assoc ls ri sorted)))
          layers
          r-indices))

(defn order-layers
  "Reduces edge crossings across layers via forward/backward barycenter."
  [node-ids edges ranks passes]
  (let [by-r (group-by #(get ranks % 0) node-ids)
        max-r (if (seq ranks) (reduce max 0 (vals ranks)) 0)
        init (mapv #(vec (get by-r % [])) (range (inc max-r)))
        adj (build-undir-adj node-ids edges)
        n (count init)]
    (if (<= n 1)
      init
      (reduce (fn [ls _]
                (-> ls
                    (sweep-layers (range 1 n) adj)
                    (sweep-layers (reverse (range 0 (dec n))) adj)))
              init
              (range (max 1 passes))))))

(defn- axis-coord
  [idx cnt lo hi]
  (if (<= cnt 1)
    (* 0.5 (+ lo hi))
    (+ lo (* (- hi lo) (/ (double idx) (double (dec cnt)))))))

(defn- layer-member-coords
  [acc ri r-t n-layers layer dir lo hi]
  (let [m (count layer)]
    (reduce (fn [a [ci nid]]
              (let [c-t (axis-coord ci m lo hi)
                    [x y] (case dir
                            :td [c-t (- 1.0 r-t)]
                            :bt [c-t r-t]
                            :lr [r-t (- 1.0 c-t)]
                            :rl [(- 1.0 r-t) (- 1.0 c-t)]
                            [c-t (- 1.0 r-t)])]
                (assoc a nid [x y])))
            acc (map-indexed vector layer))))

(defn- layer-positions
  [ordered dir pad]
  (let [n-layers (count ordered) lo pad hi (- 1.0 pad)]
    (reduce (fn [acc [ri layer]]
              (let [r-t (axis-coord ri n-layers lo hi)]
                (layer-member-coords acc ri r-t n-layers layer dir lo hi)))
            {} (map-indexed vector ordered))))

(defn- node-box-size
  [nd max-layer-w n-layers]
  (let [[tw th] (tm/unit-text-size (or (:label nd) (:id nd) "")
                                   {:font-size 10.5 :pad-x 10.0 :pad-y 6.0})
        mw (min 0.24 (/ 0.72 (double (max 1 max-layer-w))))
        mh (min 0.12 (/ 0.68 (double (max 1 n-layers))))]
    [(max 0.085 (min mw tw))
     (max 0.055 (min mh th))]))

(defn- children-by-parent
  [subgraphs]
  (reduce (fn [m sg]
            (if-let [par (:parent sg)]
              (update m par (fnil conj []) (:id sg))
              m))
          {}
          subgraphs))

(defn- sg-descendants
  [start ch-map]
  (loop [stack [start] seen #{start}]
    (if (empty? stack)
      seen
      (let [cur (peek stack)
            kids (remove seen (get ch-map cur []))]
        (recur (into (pop stack) kids) (into seen kids))))))

(defn- swimlane-box
  [sg members pad]
  (when (seq members)
    (let [x0 (reduce min (map :x members))
          y0 (reduce min (map :y members))
          x1 (reduce max (map #(+ (:x %) (:w %)) members))
          y1 (reduce max (map #(+ (:y %) (:h %)) members))
          lx (clamp01 (- x0 pad))
          ly (clamp01 (- y0 pad))
          rx (clamp01 (+ x1 pad))
          ry (clamp01 (+ y1 (+ pad 0.026)))]
      (assoc sg :x lx :y ly
             :w (max 0.06 (- rx lx))
             :h (max 0.05 (- ry ly))))))

(defn- compute-swimlanes
  [subgraphs nodes-pos]
  (let [sgs (dedup-by-id (or subgraphs []))
        by-sg (group-by :subgraph nodes-pos)
        ch-map (children-by-parent sgs)
        pad 0.028]
    (vec (keep (fn [sg]
                 (let [desc (sg-descendants (:id sg) ch-map)
                       members (mapcat #(get by-sg % []) desc)]
                   (swimlane-box sg members pad)))
               sgs))))

(defn- edge-polyline
  [from-nd to-nd self? dir]
  (let [fx (:cx from-nd) fy (:cy from-nd)
        tx (:cx to-nd) ty (:cy to-nd)]
    (if self?
      (let [off (max 0.045 (* 0.75 (:w from-nd)))]
        [[fx fy]
         [(clamp01 (+ fx off)) fy]
         [(clamp01 (+ fx off)) (clamp01 (+ fy 0.05))]
         [fx (clamp01 (+ fy 0.05))]])
      (if (or (= dir :lr) (= dir :rl))
        (let [mx (* 0.5 (+ fx tx))]
          [[fx fy] [mx fy] [mx ty] [tx ty]])
        (let [my (* 0.5 (+ fy ty))]
          [[fx fy] [fx my] [tx my] [tx ty]])))))

(defn- position-dag-nodes
  [nodes pos-map ranks max-lw n-lay]
  (mapv (fn [nd]
          (let [[cx cy] (get pos-map (:id nd) [0.5 0.5])
                [w h] (node-box-size nd max-lw n-lay)
                x (clamp01 (- cx (* 0.5 w)))
                y (clamp01 (- cy (* 0.5 h)))]
            (assoc nd :cx cx :cy cy :rank (get ranks (:id nd) 0)
                   :x (min x (- 0.98 w)) :y (min y (- 0.96 h)) :w w :h h)))
        nodes))

(defn- route-dag-edges
  [edges n-by-id dir]
  (vec (keep (fn [e]
               (let [a (get n-by-id (:from e)) b (get n-by-id (:to e))]
                 (when (and a b)
                   (assoc e :points
                          (edge-polyline a b (= (:from e) (:to e)) dir)))))
             edges)))

(defn layout-dag
  "Runs pure Sugiyama layered DAG layout on {:nodes :edges :subgraphs
   :direction} returning positioned nodes, edges, and swimlane boxes."
  ([graph] (layout-dag graph {}))
  ([graph opts]
   (let [nodes (dedup-by-id (or (:nodes graph) []))
         edges (vec (or (:edges graph) []))
         dir (norm-dir (or (:direction opts) (:direction graph) :td))
         ids (mapv :id nodes)
         ranks (assign-layers ids (:dag-edges (break-cycles ids edges)))
         ordered (order-layers ids edges ranks 3)
         pos-map (layer-positions ordered dir 0.14)
         n-items (position-dag-nodes nodes pos-map ranks
                                     (reduce max 1 (map count ordered))
                                     (max 1 (count ordered)))]
     {:direction dir :nodes n-items
      :edges (route-dag-edges edges (into {} (map (juxt :id identity)) n-items)
                              dir)
      :subgraphs (compute-swimlanes (:subgraphs graph) n-items)
      :ranks ranks :layers ordered})))

(defn- crow-tick
  [[bx by] [nx ny] sz]
  [[(clamp01 (+ bx (* nx (* 0.65 sz)))) (clamp01 (+ by (* ny (* 0.65 sz))))]
   [(clamp01 (- bx (* nx (* 0.65 sz)))) (clamp01 (- by (* ny (* 0.65 sz))))]])

(defn- crow-fan
  [tip [p1x p1y] [nx ny] sz]
  [[[(clamp01 (+ p1x (* nx (* 0.75 sz))))
     (clamp01 (+ p1y (* ny (* 0.75 sz))))]
    tip
    [(clamp01 (- p1x (* nx (* 0.75 sz))))
     (clamp01 (- p1y (* ny (* 0.75 sz))))]]])

(defn- crow-circle
  [[cx cy] sz]
  (let [r (* 0.42 sz)]
    (mapv (fn [k]
            (let [a (* p/two-pi (/ (double (mod k 8)) 8.0))]
              [(clamp01 (+ cx (* r (p/cos a))))
               (clamp01 (+ cy (* r (p/sin a))))]))
          (range 9))))

(defn- valid-marker-args?
  [pos dir sz]
  (and (sequential? pos) (>= (count pos) 2)
       (sequential? dir) (>= (count dir) 2)
       (p/finite? (nth pos 0)) (p/finite? (nth pos 1))
       (p/finite? (nth dir 0)) (p/finite? (nth dir 1))
       (p/finite? sz) (pos? (double sz))))

(defn- marker-segments
  [kind px py dx dy s]
  (let [n [(- dy) dx]
        p1 [(clamp01 (+ px (* dx s))) (clamp01 (+ py (* dy s)))]
        p2 [(clamp01 (+ px (* dx (* 1.9 s))))
            (clamp01 (+ py (* dy (* 1.9 s))))]
        fan (crow-fan [px py] p1 n s)]
    (case kind
      :one [(crow-tick p1 n s) (crow-tick p2 n s)]
      :zero-or-one [(crow-tick p1 n s) (crow-circle p2 s)]
      :many fan
      :one-or-many (into fan [(crow-tick p2 n s)])
      :zero-or-many (into fan [(crow-circle p2 s)])
      [(crow-tick p1 n s)])))

(defn crow-foot-markers
  "Returns polyline segments for an ERD cardinality marker at [px py]
   pointing along unit direction [dx dy]. Returns [] on invalid input."
  [kind pos dir sz]
  (if-not (valid-marker-args? pos dir sz)
    []
    (marker-segments kind (double (nth pos 0)) (double (nth pos 1))
                     (double (nth dir 0)) (double (nth dir 1))
                     (double sz))))

(defn- card-dimensions
  [ent]
  (let [title-w (tm/measure-width (:id ent) 11.0)
        attr-ws (map #(tm/measure-width (str (:type %) " " (:name %) " PK") 9.0)
                     (:attributes ent))
        max-w (reduce max title-w attr-ws)
        w (max 0.14 (min 0.28 (/ (+ max-w 20.0) 900.0)))
        rows (max 1 (count (:attributes ent)))
        h (max 0.085 (min 0.26 (+ 0.042 (* rows 0.028))))]
    [w h]))

(defn- place-erd-card
  [pos-by-id ent]
  (let [nd (get pos-by-id (:id ent))
        [w h] (card-dimensions ent)
        cx (or (:cx nd) 0.5) cy (or (:cy nd) 0.5)
        x (clamp01 (- cx (* 0.5 w))) y (clamp01 (- cy (* 0.5 h)))]
    (assoc ent :cx cx :cy cy :x (min x (- 0.98 w))
           :y (min y (- 0.96 h)) :w w :h h)))

(defn- route-erd-rels
  [rels c-by-id]
  (vec (keep (fn [rel]
               (let [a (get c-by-id (:from rel)) b (get c-by-id (:to rel))]
                 (when (and a b)
                   (assoc rel
                          :points (edge-polyline a b (= (:from rel) (:to rel))
                                                 :lr)
                          :from-pt [(:cx a) (:cy a)]
                          :to-pt [(:cx b) (:cy b)]))))
             rels)))

(defn layout-erd
  "Layouts ERD entity table cards using Sugiyama ranks + crow's-foot markers."
  [ast]
  (let [ents (dedup-by-id (or (:entities ast) []))
        rels (vec (or (:relations ast) []))
        dag (layout-dag {:nodes (mapv #(hash-map :id (:id %) :label (:id %))
                                      ents)
                         :edges (mapv #(select-keys % [:id :from :to]) rels)
                         :direction :lr})
        pos-by-id (into {} (map (juxt :id identity)) (:nodes dag))
        cards (mapv #(place-erd-card pos-by-id %) ents)]
    {:entities cards
     :relations (route-erd-rels rels (into {} (map (juxt :id identity))
                                           cards))}))
