(ns discovery.layouts.sankey
  "Pure cross-platform (.cljc) iterative relaxation Sankey flow layout solver.
   Normalizes node rects and link bands strictly inside [0.0..1.0]. Guards
   malformed inputs, negative/non-finite weights, self-loops, and cycles."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(defn- clamp01
  [x]
  (if-not (p/finite? x) 0.0 (max 0.0 (min 1.0 (double x)))))

(defn- canon-id
  [id]
  (cond
    (nil? id) nil
    (keyword? id) (if-let [ns-s (namespace id)]
                    (str ns-s "/" (name id))
                    (name id))
    :else (str id)))

(defn- sanitize-nodes
  [raw-nodes]
  (if-not (sequential? raw-nodes)
    []
    (first
     (reduce
      (fn [[acc seen] [idx n]]
        (let [cid (when (map? n) (canon-id (or (:id n) (:node/id n))))]
          (if (and cid (not (contains? seen cid)))
            [(conj acc {:id cid
                        :raw-id (or (:id n) (:node/id n) cid)
                        :label (str (or (:label n) (:name n) cid))
                        :color (or (:color n) (color/category-color idx))
                        :order idx})
             (conj seen cid)]
            [acc seen])))
      [[] #{}]
      (map-indexed vector raw-nodes)))))

(defn- sanitize-links
  [raw-links node-ids]
  (if-not (sequential? raw-links)
    []
    (vec
     (keep-indexed
      (fn [idx lk]
        (when (map? lk)
          (let [s (canon-id (:source lk))
                t (canon-id (:target lk))
                v (:value lk)]
            (when (and (contains? node-ids s)
                       (contains? node-ids t)
                       (not= s t)
                       (p/finite? v)
                       (pos? (double v)))
              {:index idx :source s :target t
               :value (double v) :color (:color lk)}))))
      raw-links))))

(defn- build-adj
  [node-ids links]
  (let [empty-m (into {} (map (fn [id] [id []]) node-ids))]
    {:out (reduce (fn [m lk] (update m (:source lk) conj lk)) empty-m links)
     :in (reduce (fn [m lk] (update m (:target lk) conj lk)) empty-m links)}))

(defn- kahn-step
  [queue depth in-deg out-adj]
  (let [u (first queue)
        rest-q (subvec queue 1)
        du (get depth u 0)]
    (reduce (fn [[q d ind] lk]
              (let [v (:target lk)
                    nd (max (get d v 0) (inc du))
                    ni (dec (get ind v 1))]
                [(if (zero? ni) (conj q v) q)
                 (assoc d v nd)
                 (assoc ind v ni)]))
            [rest-q depth in-deg]
            (get out-adj u))))

(defn- assign-depths-dag
  [node-ids out-adj in-adj]
  (let [init-in (into {} (map (fn [id] [id (count (get in-adj id))]) node-ids))
        init-q (vec (sort (filter #(zero? (get init-in %)) node-ids)))]
    (loop [q init-q
           depth (into {} (map (fn [id] [id 0]) node-ids))
           in-deg init-in
           visited #{}]
      (if (empty? q)
        [depth visited]
        (let [sq (vec (sort q))
              [q* d* ind*] (kahn-step sq depth in-deg out-adj)]
          (recur q* d* ind* (conj visited (first sq))))))))

(defn- relax-cycle-node
  [visited out-adj cap acc id]
  (let [du (get acc id 0)]
    (reduce (fn [a lk]
              (let [v (:target lk)]
                (if (visited v)
                  a
                  (update a v #(max % (min cap (inc du)))))))
            acc
            (get out-adj id))))

(defn- assign-cycle-depths
  [node-ids depth visited out-adj]
  (let [rem-ids (vec (sort (remove visited node-ids)))]
    (if (empty? rem-ids)
      [depth false]
      (let [base (inc (reduce max -1 (map #(get depth % 0) visited)))
            nrem (max 1 (count rem-ids))
            d* (reduce (fn [m [i id]] (assoc m id (+ base (mod i nrem))))
                       depth (map-indexed vector rem-ids))
            cap (+ base 8)]
        [(reduce #(relax-cycle-node visited out-adj cap %1 %2) d* rem-ids)
         true]))))

(defn- align-sinks
  [depth out-adj max-col]
  (into {}
        (map (fn [[id d]]
               [id (if (empty? (get out-adj id)) max-col d)]))
        depth))

(defn- compact-columns
  [depth]
  (let [used (vec (sort (distinct (vals depth))))
        remap (into {} (map-indexed (fn [i c] [c i]) used))]
    [(into {} (map (fn [[id d]] [id (get remap d 0)])) depth)
     (max 1 (count used))]))

(defn- normalize-link-weights
  [links]
  (let [max-v (reduce max 0.0 (map :value links))]
    (if (and (p/finite? max-v) (pos? max-v))
      [max-v (mapv #(assoc % :weight (/ (:value %) max-v)) links)]
      [1.0 (mapv #(assoc % :weight 0.0) links)])))

(defn- raw-or-norm-sum
  [links max-v norm-sum]
  (let [raw-sum (reduce + 0.0 (map :value links))]
    (if (p/finite? raw-sum)
      [raw-sum false]
      (let [scaled (* norm-sum max-v)]
        [(if (p/finite? scaled) scaled norm-sum) true]))))

(defn- node-values
  [nodes in-adj out-adj max-v]
  (reduce
   (fn [[acc ov?] {:keys [id]}]
     (let [ins (get in-adj id)
           outs (get out-adj id)
           nw-in (reduce + 0.0 (map :weight ins))
           nw-out (reduce + 0.0 (map :weight outs))
           [rv-in ov-in?] (raw-or-norm-sum ins max-v nw-in)
           [rv-out ov-out?] (raw-or-norm-sum outs max-v nw-out)]
       [(assoc acc id {:in nw-in :out nw-out :val (max nw-in nw-out)
                       :raw-in rv-in :raw-out rv-out
                       :raw-val (max rv-in rv-out)})
        (or ov? ov-in? ov-out?)]))
   [{} false]
   nodes))

(defn- effective-pad
  [cols pad-y req-pad]
  (let [usable (max 0.1 (- 1.0 (* 2.0 pad-y)))
        max-n (reduce max 1 (map count (vals cols)))]
    (if (<= max-n 1)
      0.0
      (min req-pad (/ (* 0.45 usable) (double (dec max-n)))))))

(defn- compute-ky
  [cols vals-m pad-y eff-pad]
  (let [usable (max 0.05 (- 1.0 (* 2.0 pad-y)))
        kys (keep (fn [ids]
                    (let [sv (reduce + 0.0
                                     (map #(get-in vals-m [% :val] 0.0) ids))
                          pd (* eff-pad (max 0 (dec (count ids))))
                          avail (max 0.01 (- usable pd))]
                      (when (pos? sv) (/ avail sv))))
                  (vals cols))]
    (if (seq kys) (reduce min kys) 0.0)))

(defn- push-col-pass
  [items hs eff-pad start step-fn]
  (first (reduce (fn [[acc edge] [id y]]
                   (let [h (get hs id 0.0)
                         [ny ne] (step-fn y h edge eff-pad)]
                     [(conj acc [id ny]) ne]))
                 [[] start] items)))

(defn- resolve-col-overlaps
  [ordered hs pad-y eff-pad]
  (let [top (- 1.0 pad-y)
        fwd (push-col-pass ordered hs eff-pad pad-y
                           (fn [y h e p] (let [ny (max y e)] [ny (+ ny h p)])))
        bwd (push-col-pass (rseq fwd) hs eff-pad top
                           (fn [y h e p]
                             (let [ny (min y (- e h))] [ny (- ny p)])))]
    (into {} (map (fn [[id y]]
                    [id (max pad-y (min (- top (get hs id 0.0)) y))]))
          bwd)))

(defn- init-column-ys
  [cols hs pad-y eff-pad]
  (let [usable (- 1.0 (* 2.0 pad-y))]
    (reduce-kv
     (fn [acc _ ids]
       (let [sorted (vec (sort ids))
             tot-h (+ (reduce + 0.0 (map #(get hs % 0.0) sorted))
                      (* eff-pad (max 0 (dec (count sorted)))))
             start (+ pad-y (* 0.5 (max 0.0 (- usable tot-h))))]
         (merge acc
                (first (reduce (fn [[m y] id]
                                 (let [h (get hs id 0.0)]
                                   [(assoc m id y) (+ y h eff-pad)]))
                               [{} start]
                               sorted)))))
     {}
     cols)))

(defn- barycenter-target
  [id links-in links-out ys hs fallback]
  (let [pairs (concat (map (fn [lk] [(:source lk) (:weight lk)]) links-in)
                      (map (fn [lk] [(:target lk) (:weight lk)]) links-out))
        tot-w (reduce + 0.0 (map second pairs))]
    (if (pos? tot-w)
      (/ (reduce + 0.0
                 (map (fn [[nbr w]]
                        (* w (+ (get ys nbr 0.5) (* 0.5 (get hs nbr 0.0)))))
                      pairs))
         tot-w)
      fallback)))

(defn- relax-pass
  [col-ids ys hs in-adj out-adj pad-y eff-pad]
  (let [scored (mapv (fn [id]
                       (let [h (get hs id 0.0)
                             cy (+ (get ys id 0.5) (* 0.5 h))
                             t (barycenter-target
                                id (get in-adj id) (get out-adj id) ys hs cy)]
                         [(- t (* 0.5 h)) id]))
                     col-ids)
        ordered (mapv (fn [[ty id]] [id ty])
                      (sort-by (fn [[ty id]] [ty id]) scored))]
    (resolve-col-overlaps ordered hs pad-y eff-pad)))

(defn- run-relaxation
  [cols n-cols ys hs in-adj out-adj pad-y eff-pad iters]
  (let [order-fwd (vec (range n-cols))
        order-bwd (vec (rseq order-fwd))]
    (loop [k 0
           cur ys]
      (if (>= k iters)
        cur
        (let [seq-c (if (even? k) order-fwd order-bwd)
            next-y (reduce (fn [y-acc c]
                             (merge y-acc
                                    (relax-pass (get cols c []) y-acc hs
                                                in-adj out-adj pad-y eff-pad)))
                           cur
                           seq-c)]
          (recur (inc k) next-y))))))

(defn- pack-nodes
  [nodes depth vals-m ys hs n-cols pad-x node-w]
  (let [span (max 0.0 (- 1.0 (* 2.0 pad-x) node-w))
        step (if (<= n-cols 1) 0.0 (/ span (double (dec n-cols))))]
    (mapv (fn [{:keys [id] :as n}]
            (let [c (get depth id 0)
                  x (clamp01 (+ pad-x (* c step)))
                  y (clamp01 (get ys id 0.0))
                  h (max 0.0 (min (- 1.0 y) (get hs id 0.0)))
                  v (get vals-m id {:in 0.0 :out 0.0 :val 0.0
                                    :raw-in 0.0 :raw-out 0.0 :raw-val 0.0})]
              (assoc n :col c :depth c :x x :y y :w node-w :h h
                     :value (:raw-val v) :in-value (:raw-in v)
                     :out-value (:raw-out v) :norm-value (:val v)
                     :weight (:val v) :norm-in (:in v) :norm-out (:out v))))
          nodes)))

(defn- offset-map-for
  [node-by-id adj-m ky key-fn]
  (reduce-kv
   (fn [acc id lks]
     (let [base-y (get-in node-by-id [id :y] 0.0)
           sorted (sort-by (fn [lk]
                             [(get-in node-by-id [(key-fn lk) :y] 0.0)
                              (key-fn lk) (- (:weight lk))
                              (:source lk) (:target lk)
                              (str (or (:color lk) "")) (:index lk)])
                           lks)]
       (merge acc
              (first (reduce (fn [[m y] lk]
                               (let [lw (* (:weight lk) ky)]
                                 [(assoc m (:index lk) [y (+ y lw) lw])
                                  (+ y lw)]))
                             [{} base-y]
                             sorted)))))
   {}
   adj-m))

(defn- pack-link-entry
  [node-by-id src-off dst-off
   {:keys [index source target value weight] :as lk}]
  (let [sn (get node-by-id source)
        tn (get node-by-id target)
        [sy0 sy1 lw] (get src-off index [0.0 0.0 0.0])
        [ty0 ty1 _] (get dst-off index [0.0 0.0 0.0])
        sy0* (clamp01 sy0) sy1* (clamp01 sy1)
        ty0* (clamp01 ty0) ty1* (clamp01 ty1)]
    {:index index :source source :target target :value value :weight weight
     :w (max 0.0 lw)
     :source-x (clamp01 (+ (:x sn) (:w sn)))
     :source-y0 sy0* :source-y1 sy1* :source-yc (* 0.5 (+ sy0* sy1*))
     :target-x (clamp01 (:x tn))
     :target-y0 ty0* :target-y1 ty1* :target-yc (* 0.5 (+ ty0* ty1*))
     :color (or (:color lk) (:color sn) "#38bdf8")}))

(defn- pack-links
  [links node-by-id in-adj out-adj ky]
  (let [src-off (offset-map-for node-by-id out-adj ky :target)
        dst-off (offset-map-for node-by-id in-adj ky :source)
        ordered (sort-by (fn [lk]
                           [(get-in node-by-id [(:source lk) :col] 0)
                            (first (get src-off (:index lk) [0.0]))
                            (:source lk) (:target lk) (- (:weight lk))
                            (str (or (:color lk) "")) (:index lk)])
                         links)]
    (mapv #(pack-link-entry node-by-id src-off dst-off %) ordered)))

(defn- safe-opt
  [v fallback lo hi]
  (if (p/finite? v) (max lo (min hi (double v))) fallback))

(defn- layout-columns
  [node-ids out in opts]
  (let [[d0 visited] (assign-depths-dag node-ids out in)
        [d1 cyclic?] (assign-cycle-depths node-ids d0 visited out)
        max-d (reduce max 0 (vals d1))
        d2 (if (or cyclic? (false? (:align-sinks? opts)))
             d1 (align-sinks d1 out max-d))
        [depth n-cols] (compact-columns d2)]
    [depth n-cols cyclic? (group-by #(get depth % 0) (sort node-ids))]))

(defn- sankey-opts
  [opts]
  {:pad-x (safe-opt (:pad-x opts) 0.05 0.0 0.25)
   :pad-y (safe-opt (:pad-y opts) 0.06 0.0 0.25)
   :node-w (safe-opt (:node-width opts) 0.035 0.008 0.15)
   :req-pad (safe-opt (:node-pad opts) 0.03 0.0 0.15)
   :iters (int (safe-opt (:iterations opts) 12.0 0.0 40.0))})

(defn- compute-sankey-body
  [nodes node-ids raw-links opts]
  (let [{:keys [pad-x pad-y node-w req-pad iters]} (sankey-opts opts)
        [max-v links] (normalize-link-weights raw-links)
        {:keys [out in]} (build-adj node-ids links)
        [depth n-cols cyclic? cols] (layout-columns node-ids out in opts)
        [vals-m overflow?] (node-values nodes in out max-v)
        eff-pad (effective-pad cols pad-y req-pad)
        ky (compute-ky cols vals-m pad-y eff-pad)
        hs (into {} (map (fn [{:keys [id]}]
                           [id (* (get-in vals-m [id :val] 0.0) ky)])) nodes)
        ys0 (init-column-ys cols hs pad-y eff-pad)
        ys (run-relaxation cols n-cols ys0 hs in out pad-y eff-pad iters)
        pnodes (pack-nodes nodes depth vals-m ys hs n-cols pad-x node-w)
        n-by-id (into {} (map (juxt :id identity)) pnodes)]
    {:layout/nodes pnodes :layout/links (pack-links links n-by-id in out ky)
     :layout/columns n-cols :layout/scale ky :layout/scale-base max-v
     :layout/cyclic? cyclic? :layout/overflow? (boolean overflow?)}))

(defn compute-sankey
  "Computes normalized [0..1] Sankey node rects and flow link bands.
   data: {:nodes [{:id :label :color}] :links [{:source :target :value}]}"
  ([data] (compute-sankey data {}))
  ([data opts]
   (let [nodes (sanitize-nodes (:nodes data))
         node-ids (set (map :id nodes))
         links (sanitize-links (:links data) node-ids)]
     (if (empty? nodes)
       {:layout/nodes [] :layout/links [] :layout/columns 0
        :layout/scale 0.0 :layout/cyclic? false :layout/overflow? false}
       (compute-sankey-body nodes node-ids links opts)))))
