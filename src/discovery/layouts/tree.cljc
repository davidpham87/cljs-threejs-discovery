(ns discovery.layouts.tree
  "Pure cross-platform (.cljc) Reingold-Tilford / Buchheim tidy tree layout.
   Supports :vertical, :horizontal, and :radial orientations, collapse/expand
   state, cycle safety, and bounded depth inside normalized [0.0..1.0] coords."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(def ^:private default-max-depth 32)
(def ^:private default-sep 1.0)

(defn- clamp01
  [x]
  (if-not (p/finite? x) 0.0 (max 0.0 (min 1.0 (double x)))))

(defn- safe-opt
  [v fallback lo hi]
  (if (p/finite? v) (max lo (min hi (double v))) fallback))

(defn- canon-id
  [id fallback]
  (cond
    (some? id) (if (keyword? id)
                 (if-let [ns-s (namespace id)]
                   (str ns-s "/" (name id))
                   (name id))
                 (str id))
    (some? fallback) (str fallback)
    :else nil))

(defn- raw-node-id
  [node]
  (let [v (or (:id node) (:name node))]
    (when (some? v)
      (let [s (canon-id v nil)]
        (when (seq s) s)))))

(defn- unique-id
  [base used]
  (if-not (contains? used base)
    [base (conj used base)]
    (loop [k 2]
      (let [cand (str base "#" k)]
        (if (contains? used cand)
          (recur (inc k))
          [cand (conj used cand)])))))

(defn- safe-collapsed-set
  [collapsed]
  (if (coll? collapsed)
    (into #{} (map #(canon-id % "")) collapsed)
    #{}))

(defn toggle-collapsed
  "Returns a new collapsed ID set with id toggled."
  [collapsed id]
  (let [s (safe-collapsed-set collapsed)
        cid (canon-id id "")]
    (if (contains? s cid) (disj s cid) (conj s cid))))

(defn- count-descendants
  [node ancestors depth max-depth]
  (let [raw-ch (when (and (< depth max-depth) (sequential? (:children node)))
                 (:children node))]
    (reduce
     (fn [acc ch]
       (if-not (map? ch)
         acc
         (let [cid (raw-node-id ch)]
           (if (and cid (contains? ancestors cid))
             acc
             (let [next-anc (if cid (conj ancestors cid) ancestors)]
               (+ acc 1 (count-descendants ch next-anc
                                           (inc depth) max-depth)))))))
     0
     raw-ch)))

(declare sanitize-node)

(defn- sanitize-children
  [raw-ch parent-id depth ancestors used collapsed max-depth]
  (if (or (empty? raw-ch) (>= depth max-depth))
    [[] used]
    (reduce
     (fn [[acc u] [i ch]]
       (let [[node u*] (sanitize-node ch parent-id (inc depth)
                                      ancestors u collapsed max-depth i)]
         (if node [(conj acc node) u*] [acc u*])))
     [[] used]
     (map-indexed vector raw-ch))))

(defn- build-clean-node
  [raw id parent-id depth next-anc u1 collapsed max-depth]
  (let [raw-ch (when (sequential? (:children raw))
                 (vec (filter map? (:children raw))))
        coll-req? (and (seq raw-ch) (contains? collapsed id))
        hidden (if coll-req?
                 (count-descendants raw next-anc depth max-depth)
                 0)
        coll? (and coll-req? (pos? hidden))
        [kids u2] (if coll?
                    [[] u1]
                    (sanitize-children raw-ch id depth next-anc
                                       u1 collapsed max-depth))
        has-ch? (boolean (or (pos? hidden) (seq kids)))]
    [{:id id :parent-id parent-id :depth depth
      :label (str (or (:label raw) (:name raw) id))
      :color (or (:color raw) (color/category-color depth))
      :has-children? has-ch? :collapsed? coll?
      :hidden-count hidden :children kids}
     u2]))

(defn- sanitize-node
  [raw parent-id depth ancestors used collapsed max-depth idx]
  (if-not (and (map? raw) (<= depth max-depth))
    [nil used]
    (let [rid (raw-node-id raw)]
      (if (and rid (contains? ancestors rid))
        [nil used]
        (let [base-id (or rid (str "n" depth "-" idx))
              [id u1] (unique-id base-id used)
              next-anc (if rid (conj ancestors rid) ancestors)]
          (build-clean-node raw id parent-id depth next-anc
                            u1 collapsed max-depth))))))

(defn- shift-contour
  [contour dx]
  (reduce-kv (fn [m d x] (assoc m d (+ x dx))) {} contour))

(defn- merge-contour
  [c1 c2 pick-fn]
  (reduce-kv (fn [m d x]
               (if (contains? m d)
                 (update m d pick-fn x)
                 (assoc m d x)))
             c1 c2))

(defn- required-shift
  [left-r right-l sep]
  (reduce-kv (fn [shift d lx]
               (if-let [rx (get left-r d)]
                 (max shift (- (+ rx sep) lx))
                 shift))
             0.0 right-l))

(defn- place-children
  [kids sep]
  (reduce
   (fn [{:keys [placed l-cont r-cont]} child]
     (let [sh (if (empty? placed)
                0.0
                (required-shift r-cont (:left-c child) sep))
           c* (assoc child :shift sh)
           lc (shift-contour (:left-c child) sh)
           rc (shift-contour (:right-c child) sh)]
       {:placed (conj placed c*)
        :l-cont (merge-contour l-cont lc min)
        :r-cont (merge-contour r-cont rc max)}))
   {:placed [] :l-cont {} :r-cont {}}
   kids))

(defn- tidy-pass
  [node sep]
  (let [kids (:children node)]
    (if (empty? kids)
      (assoc node :rx 0.0 :shift 0.0
             :left-c {(:depth node) 0.0}
             :right-c {(:depth node) 0.0})
      (let [tkids (mapv #(tidy-pass % sep) kids)
            {:keys [placed l-cont r-cont]} (place-children tkids sep)
            mid (* 0.5 (+ (:shift (first placed)) (:shift (peek placed))))
            shift-k (fn [k] (update k :shift - mid))]
        (assoc node :rx 0.0 :shift 0.0
               :children (mapv shift-k placed)
               :left-c (assoc (shift-contour l-cont (- mid)) (:depth node) 0.0)
               :right-c (assoc (shift-contour r-cont (- mid))
                               (:depth node) 0.0))))))

(defn- assign-abs-coords
  [node acc-x]
  (let [x (+ acc-x (:shift node))
        kids (mapv #(assign-abs-coords % x) (:children node))
        base (dissoc node :rx :shift :left-c :right-c)]
    (assoc base :raw-x x :raw-y (double (:depth node)) :children kids)))

(defn- flatten-nodes
  [root]
  (loop [stack [root] out []]
    (if (empty? stack)
      out
      (let [n (peek stack)
            kids (:children n)
            rest-s (pop stack)]
        (recur (into rest-s (rseq kids))
               (conj out (dissoc n :children)))))))

(defn- norm-ratio
  [v lo hi]
  (let [span (- hi lo)]
    (if (<= span 1e-12) 0.5 (/ (- v lo) span))))

(defn- map-radial
  [nx ny depth max-d pad]
  (if (zero? depth)
    [0.5 0.5 0.0 0.0]
    (let [ang (* nx p/two-pi 0.92)
          rad (* (/ (double depth) (double (max 1 max-d))) (- 0.5 pad))]
      [(clamp01 (+ 0.5 (* rad (p/cos ang))))
       (clamp01 (+ 0.5 (* rad (p/sin ang))))
       ang rad])))

(defn- map-coord
  [node x-lo x-hi max-d orient pad]
  (let [nx (norm-ratio (:raw-x node) x-lo x-hi)
        ny (if (zero? max-d) 0.5 (/ (double (:depth node)) (double max-d)))
        span (max 0.0 (- 1.0 (* 2.0 pad)))]
    (case orient
      :horizontal [(clamp01 (+ pad (* ny span)))
                   (clamp01 (+ pad (* (- 1.0 nx) span)))
                   0.0 0.0]
      :radial (map-radial nx ny (:depth node) max-d pad)
      [(clamp01 (+ pad (* nx span)))
       (clamp01 (+ pad (* (- 1.0 ny) span)))
       0.0 0.0])))

(defn- finalize-nodes
  [flat orient pad]
  (let [xs (map :raw-x flat)
        x-lo (reduce min xs)
        x-hi (reduce max xs)
        max-d (reduce max 0 (map :depth flat))]
    [(mapv (fn [n]
             (let [[x y ang rad] (map-coord n x-lo x-hi max-d orient pad)]
               (-> n
                   (dissoc :raw-x :raw-y)
                   (assoc :x x :y y :angle ang :radius rad
                          :leaf? (not (:has-children? n))))))
           flat)
     max-d]))

(defn- build-edges
  [nodes]
  (let [by-id (into {} (map (juxt :id identity)) nodes)]
    (first
     (reduce (fn [[acc used] n]
               (if-let [par (get by-id (:parent-id n))]
                 (let [base (str (:id par) "->" (:id n))
                       [eid used*] (unique-id base used)]
                   [(conj acc {:id eid
                               :source (:id par) :target (:id n)
                               :x1 (:x par) :y1 (:y par)
                               :x2 (:x n) :y2 (:y n)
                               :depth (:depth n)
                               :color (:color n)})
                    used*])
                 [acc used]))
             [[] #{}] nodes))))

(defn- parse-orientation
  [orient]
  (if (#{:vertical :horizontal :radial} orient) orient :vertical))

(defn compute-tree
  "Computes normalized [0..1] Reingold-Tilford tidy tree layout.
   opts: {:orientation :vertical|:horizontal|:radial :collapsed #{ids}
          :padding 0.08 :sibling-sep 1.0 :max-depth 32}"
  ([root] (compute-tree root {}))
  ([root opts]
   (let [orient (parse-orientation (:orientation opts))
         pad (safe-opt (:padding opts) 0.08 0.025 0.25)
         sep (safe-opt (:sibling-sep opts) default-sep 0.2 8.0)
         max-d (int (safe-opt (:max-depth opts) default-max-depth 1.0 64.0))
         coll (safe-collapsed-set (:collapsed opts))
         [clean _] (sanitize-node root nil 0 #{} #{} coll max-d 0)]
     (if-not clean
       {:layout/nodes [] :layout/edges [] :layout/orientation orient
        :layout/max-depth 0 :layout/collapsed coll}
       (let [abs-root (assign-abs-coords (tidy-pass clean sep) 0.0)
             [nodes md] (finalize-nodes (flatten-nodes abs-root) orient pad)]
         {:layout/nodes nodes :layout/edges (build-edges nodes)
          :layout/orientation orient :layout/max-depth md
          :layout/collapsed coll})))))
