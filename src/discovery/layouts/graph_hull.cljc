(ns discovery.layouts.graph-hull
  "Pure cross-platform (.cljc) scale-invariant 2D convex hull (Andrew's
   monotone chain), overflow-safe hull containment/padding helpers, and
   collision-free group supernode collapse/expand with weight conservation."
  (:require [discovery.layouts.graph-core :as gc]
            [discovery.platform :as p]))

(defn- cross-2d
  [[ox oy] [ax ay] [bx by]]
  (- (* (- ax ox) (- by oy))
     (* (- ay oy) (- bx ox))))

(defn- point-2d?
  [pt]
  (and (sequential? pt)
       (>= (count pt) 2)
       (p/finite? (nth pt 0))
       (p/finite? (nth pt 1))))

(defn- sanitize-points-2d
  [pts]
  (->> (if (and (coll? pts) (not (map? pts))) pts [])
       (keep (fn [pt]
               (when (point-2d? pt)
                 [(double (nth pt 0)) (double (nth pt 1))])))
       distinct
       (sort-by (fn [[x y]] [x y]))
       vec))

(defn- make-frame
  [pts]
  (let [xs (map first pts)
        ys (map second pts)
        min-x (reduce min xs) max-x (reduce max xs)
        min-y (reduce min ys) max-y (reduce max ys)
        huge? (some #(> (p/abs %) 1e150) [min-x max-x min-y max-y])
        k (if huge? 0.25 1.0)
        x0 (* k min-x) x1 (* k max-x)
        y0 (* k min-y) y1 (* k max-y)
        cx (* 0.5 (+ x0 x1))
        cy (* 0.5 (+ y0 y1))
        span (max (- x1 x0) (- y1 y0))]
    {:k k :cx cx :cy cy :span span}))

(defn- norm-pt
  [{:keys [k cx cy span]} [x y]]
  (if (pos? span)
    [(/ (- (* k x) cx) span) (/ (- (* k y) cy) span)]
    [0.0 0.0]))

(defn- scaled-dir
  [[ox oy] [px py]]
  (let [big? (some #(> (p/abs %) 1e150) [ox oy px py])
        k (if big? 0.25 1.0)
        dx (- (* k px) (* k ox))
        dy (- (* k py) (* k oy))
        m (max (p/abs dx) (p/abs dy))]
    (if (zero? m)
      [0.0 0.0]
      [(/ dx m) (/ dy m)])))

(defn- turn-cross-2d
  [o a b]
  (let [[ax ay] (scaled-dir o a)
        [bx by] (scaled-dir o b)]
    (- (* ax by) (* ay bx))))

(defn- build-half-hull
  [pts]
  (reduce (fn [h pt]
            (loop [st h]
              (if (and (>= (count st) 2)
                       (<= (turn-cross-2d (nth st (- (count st) 2))
                                          (peek st)
                                          pt)
                           0.0))
                (recur (pop st))
                (conj st pt))))
          [] pts))

(defn convex-hull
  "Computes CCW 2D convex hull using scale-invariant Andrew's monotone chain.
   Handles 0, 1, 2, duplicate, collinear, tiny (1e-300), and huge (1e308) pts."
  [pts]
  (let [sorted (sanitize-points-2d pts)]
    (if (<= (count sorted) 2)
      sorted
      (let [lower (build-half-hull sorted)
            upper (build-half-hull (rseq sorted))
            hull (into (pop lower) (pop upper))]
        (if (empty? hull)
          [(first sorted) (peek sorted)]
          hull)))))

(defn- point-on-segment?
  [[px py] [ax ay] [bx by] n-eps]
  (let [cross (p/abs (cross-2d [ax ay] [bx by] [px py]))
        dx (- bx ax) dy (- by ay)
        len (p/sqrt (+ (* dx dx) (* dy dy)))
        tol (* n-eps (max 1.0 len))]
    (and (<= cross tol)
         (<= (- (min ax bx) n-eps) px (+ (max ax bx) n-eps))
         (<= (- (min ay by) n-eps) py (+ (max ay by) n-eps)))))

(defn- point-in-single?
  [[px py] [hx hy] eps]
  (and (<= (p/abs (- px hx)) eps)
       (<= (p/abs (- py hy)) eps)))

(defn- extreme-endpoints
  [nhull]
  (let [xs (map first nhull)
        ys (map second nhull)
        sx (- (reduce max xs) (reduce min xs))
        sy (- (reduce max ys) (reduce min ys))
        axis (if (>= sx sy) first second)]
    [(apply min-key axis nhull) (apply max-key axis nhull)]))

(defn- edge-signed-dists
  [npt nhull]
  (let [n (count nhull)]
    (keep (fn [i]
            (let [[ax ay :as a] (nth nhull i)
                  [bx by :as b] (nth nhull (mod (inc i) n))
                  dx (- bx ax)
                  dy (- by ay)
                  len (p/sqrt (+ (* dx dx) (* dy dy)))]
              (when (> len 1e-15)
                (/ (cross-2d a b npt) len))))
          (range n))))

(defn- hull-cross-contains?
  [npt nhull n-eps]
  (let [dists (edge-signed-dists npt nhull)]
    (boolean (and (seq dists)
                  (or (every? #(>= % (- n-eps)) dists)
                      (every? #(<= % n-eps) dists))))))

(defn- norm-point-in-hull?
  [[px py :as npt] nhull n-eps]
  (if-not (and (p/finite? px) (p/finite? py))
    false
    (let [n (count nhull)
          [e0 e1] (extreme-endpoints nhull)
          max-w (reduce max 0.0 (map #(p/abs (cross-2d e0 e1 %)) nhull))]
      (if (or (= n 2) (<= max-w 1e-12))
        (point-on-segment? npt e0 e1 n-eps)
        (hull-cross-contains? npt nhull n-eps)))))

(defn- clean-hull-points
  [hull]
  (vec (keep #(when (point-2d? %)
                [(double (nth % 0)) (double (nth % 1))])
             hull)))

(defn point-in-hull?
  "Returns true when 2D point pt lies inside or on the boundary of hull.
   Returns false safely for nil or non-numeric coordinates."
  ([pt hull] (point-in-hull? pt hull 1e-8))
  ([pt hull eps]
   (if-not (and (point-2d? pt) (sequential? hull))
     false
     (let [clean-h (clean-hull-points hull)
           n (count clean-h)
           e (if (p/finite? eps) (max 0.0 (double eps)) 1e-8)
           dpt [(double (nth pt 0)) (double (nth pt 1))]]
       (cond
         (zero? n) false
         (= n 1) (point-in-single? dpt (first clean-h) e)
         :else (let [frame (make-frame clean-h)]
                 (if-not (pos? (:span frame))
                   (point-in-single? dpt (first clean-h) e)
                   (norm-point-in-hull? (norm-pt frame dpt)
                                        (mapv #(norm-pt frame %) clean-h)
                                        (min 1e-3 (max 1e-12 e))))))))))

(defn- safe-unit-vec
  [dx dy]
  (let [ax (p/abs dx) ay (p/abs dy)
        m (max ax ay)]
    (if (zero? m)
      [1.0 0.0]
      (let [sx (/ dx m) sy (/ dy m)
            len (p/sqrt (+ (* sx sx) (* sy sy)))]
        (if (pos? len) [(/ sx len) (/ sy len)] [1.0 0.0])))))

(defn- safe-clamp-add
  [base delta lo hi]
  (let [v (+ (double base) (double delta))]
    (if (p/finite? v)
      (max lo (min hi v))
      (if (pos? (double base)) hi lo))))

(defn- safe-diff-scaled
  [a b]
  (let [huge? (or (> (p/abs a) 1e150) (> (p/abs b) 1e150))
        k (if huge? 0.25 1.0)]
    (- (* k a) (* k b))))

(defn- safe-centroid
  [hull]
  (let [n (double (count hull))]
    [(reduce (fn [acc [x _]] (+ acc (/ x n))) 0.0 hull)
     (reduce (fn [acc [_ y]] (+ acc (/ y n))) 0.0 hull)]))

(defn- octagon-ring
  [cx cy pad lo hi]
  (mapv (fn [k]
          (let [a (* p/two-pi (/ (double k) 8.0))]
            [(safe-clamp-add cx (* pad (p/cos a)) lo hi)
             (safe-clamp-add cy (* pad (p/sin a)) lo hi)]))
        (range 8)))

(defn- segment-capsule-rect
  [[x0 y0] [x1 y1] pad lo hi]
  (let [[ux uy] (safe-unit-vec (safe-diff-scaled x1 x0)
                               (safe-diff-scaled y1 y0))
        nx (- uy) ny ux
        c (fn [bx by su sn]
            [(safe-clamp-add bx (+ (* su ux pad) (* sn nx pad)) lo hi)
             (safe-clamp-add by (+ (* su uy pad) (* sn ny pad)) lo hi)])]
    [(c x0 y0 -1.0 -1.0)
     (c x1 y1 1.0 -1.0)
     (c x1 y1 1.0 1.0)
     (c x0 y0 -1.0 1.0)]))

(defn- expand-ring
  [hull cx cy pad lo hi]
  (let [n (count hull)]
    (cond
      (= n 1) (octagon-ring cx cy pad lo hi)
      (and (= n 2) (zero? pad))
      (vec (distinct (map (fn [[x y]]
                            [(safe-clamp-add x 0.0 lo hi)
                             (safe-clamp-add y 0.0 lo hi)])
                          hull)))
      (= n 2) (segment-capsule-rect (nth hull 0) (nth hull 1) pad lo hi)
      :else (mapv (fn [[x y]]
                    (let [[ux uy] (safe-unit-vec (safe-diff-scaled x cx)
                                                 (safe-diff-scaled y cy))]
                      [(safe-clamp-add x (* ux pad) lo hi)
                       (safe-clamp-add y (* uy pad) lo hi)]))
                  hull))))

(defn pad-hull
  "Expands a hull outward by pad and clamps to [lo..hi]. Uses an oriented
   padded rectangle for 2-point/collinear hulls so all members stay enclosed."
  ([pts pad] (pad-hull pts pad 0.02 0.98))
  ([pts pad lo hi]
   (let [hull (convex-hull pts)
         n (count hull)]
     (when (pos? n)
       (let [p-v (if (p/finite? pad) (max 0.0 (double pad)) 0.0)
             l-v (if (p/finite? lo) (double lo) 0.02)
             h-v (if (p/finite? hi) (max l-v (double hi)) (max l-v 0.98))
             [cx cy] (safe-centroid hull)]
         (expand-ring hull cx cy p-v l-v h-v))))))

(defn supernode-id
  "Canonical supernode ID prefix for a collapsed group ID."
  [group-id]
  (str "group:" (gc/canon-id group-id)))

(defn- type-rank
  [x]
  (cond
    (nil? x) 0
    (number? x) 1
    (string? x) 2
    (keyword? x) 3
    :else 4))

(defn- safe-cmp
  [a b]
  (let [ra (type-rank a) rb (type-rank b)]
    (cond
      (not= ra rb) (compare ra rb)
      (nil? a) 0
      :else (try (compare a b)
                 (catch #?(:clj ClassCastException :cljs :default) _
                   (compare (str a) (str b)))))))

(defn- disambiguate-supernode-ids
  [collapsed uncollapsed-ids]
  (first
   (reduce (fn [[gmap used] gid]
             (let [base (supernode-id gid)
                   sid (if-not (contains? used base)
                         base
                         (loop [i 2]
                           (let [cand (str base "#" i)]
                             (if (contains? used cand) (recur (inc i)) cand))))]
               [(assoc gmap gid sid) (conj used sid)]))
           [{} uncollapsed-ids]
           (sort safe-cmp collapsed))))

(defn- group-summary
  [gid sid members]
  (let [cnt (count members)
        first-m (first (sort-by :id safe-cmp members))]
    {:id sid
     :group gid
     :label (str gid " (" cnt ")")
     :color (:color first-m)
     :supernode? true
     :member-count cnt
     :member-ids (vec (sort safe-cmp (map :id members)))}))

(defn- build-collapsed-nodes
  [nodes collapsed group->sid]
  (let [by-grp (group-by #(gc/canon-id (:group %)) nodes)
        kept (->> nodes
                  (remove #(contains? collapsed (gc/canon-id (:group %))))
                  (sort-by :id safe-cmp)
                  (map-indexed (fn [i nd] (assoc nd :order i)))
                  vec)
        supers (->> (sort safe-cmp (keys by-grp))
                    (filter #(contains? collapsed %))
                    (mapv #(group-summary % (get group->sid %)
                                          (get by-grp %))))]
    (into kept supers)))

(defn- remap-edges
  [edges node->target]
  (reduce (fn [acc {:keys [source target weight]}]
            (let [u (get node->target source source)
                  v (get node->target target target)
                  w (double weight)
                  acc* (update acc :total gc/safe-add-weight w)]
              (if (= u v)
                (update acc* :intra gc/safe-add-weight w)
                (-> acc*
                    (update :inter gc/safe-add-weight w)
                    (update-in [:agg [u v]]
                               (fn [cur]
                                 (if cur (gc/safe-add-weight cur w) w)))))))
          {:total 0.0 :inter 0.0 :intra 0.0 :agg {}}
          edges))

(defn- node-target-map
  [nodes collapsed group->sid]
  (into {}
        (map (fn [{:keys [id group]}]
               (let [cg (gc/canon-id group)]
                 [id (if (contains? collapsed cg)
                       (get group->sid cg)
                       id)])))
        nodes))

(defn- normalize-collapsed-set
  [collapsed-groups all-groups]
  (let [raw (if (and (coll? collapsed-groups) (not (map? collapsed-groups)))
              collapsed-groups
              #{})]
    (into (sorted-set-by safe-cmp)
          (comp (keep gc/canon-id)
                (filter #(contains? all-groups %)))
          raw)))

(defn- safe-pair-cmp
  [[a1 a2] [b1 b2]]
  (let [c (safe-cmp a1 b1)]
    (if (zero? c) (safe-cmp a2 b2) c)))

(defn- collapse-target-lookup
  [nodes collapsed]
  (let [keep-ids (into #{}
                       (comp (remove #(contains? collapsed
                                                 (gc/canon-id (:group %))))
                             (map :id))
                       nodes)
        group->sid (disambiguate-supernode-ids collapsed keep-ids)]
    [group->sid (node-target-map nodes collapsed group->sid)]))

(defn collapse-groups
  "Collapses nodes belonging to collapsed-groups into collision-free
   supernodes, aggregating inter-group edge weights safely."
  [g collapsed-groups]
  (let [nodes (:nodes g [])
        all-groups (into #{} (keep (comp gc/canon-id :group)) nodes)
        collapsed (normalize-collapsed-set collapsed-groups all-groups)
        [group->sid node->tgt] (collapse-target-lookup nodes collapsed)
        {:keys [total inter intra agg]} (remap-edges (:edges g []) node->tgt)
        out-edges (->> (sort-by key safe-pair-cmp agg)
                       (mapv (fn [[[u v] w]] {:source u :target v :weight w})))]
    {:nodes (build-collapsed-nodes nodes collapsed group->sid)
     :edges out-edges
     :collapsed-groups collapsed
     :expanded-groups (into (sorted-set-by safe-cmp)
                            (remove collapsed all-groups))
     :total-weight total :inter-weight inter :intra-weight intra
     :node->target node->tgt}))
