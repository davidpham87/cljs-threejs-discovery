(ns discovery.layouts.circlepack
  "Pure cross-platform (.cljc) deterministic tangent-pair circle packing layout
   with squared-distance pruning and best-first overlap rejection. Guarantees
   strict parent containment, non-overlapping siblings, and safe scaling."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(def ^:private default-max-depth 32)
(def ^:private rel-sep-eps 1e-6)
(def ^:private min-rel-r 1e-12)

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

(defn- safe-pos
  [v]
  (if (and (p/finite? v) (pos? (double v))) (double v) 0.0))

(defn- max-leaf-value
  [node depth ancestors max-depth]
  (if (or (not (map? node)) (> depth max-depth))
    0.0
    (let [rid (raw-node-id node)]
      (if (and rid (contains? ancestors rid))
        0.0
        (let [next-anc (if rid (conj ancestors rid) ancestors)
              ch (when (sequential? (:children node))
                   (filter map? (:children node)))]
          (if (seq ch)
            (reduce (fn [acc c]
                      (max acc (max-leaf-value c (inc depth)
                                               next-anc max-depth)))
                    0.0 ch)
            (safe-pos (:value node))))))))

(defn- dist
  [x1 y1 x2 y2]
  (let [dx (- x2 x1) dy (- y2 y1)]
    (p/sqrt (+ (* dx dx) (* dy dy)))))

(defn- tangent-pos
  [a b r side-sign]
  (let [dx (- (:x b) (:x a))
        dy (- (:y b) (:y a))
        d2 (+ (* dx dx) (* dy dy))
        r1 (+ (:r a) r)
        r2 (+ (:r b) r)]
    (when (pos? d2)
      (let [d (p/sqrt d2)
            tol (* 1e-12 (max 1.0 r1 r2 d))]
        (when (and (<= d (+ r1 r2 tol))
                   (>= d (- (p/abs (- r1 r2)) tol)))
          (let [a-proj (/ (+ (- (* r1 r1) (* r2 r2)) d2) (* 2.0 d))
                raw-h2 (- (* r1 r1) (* a-proj a-proj))]
            (when (>= raw-h2 (* -1e-12 (max 1.0 (* r1 r1))))
              (let [h (* side-sign (p/sqrt (max 0.0 raw-h2)))
                    ux (/ dx d) uy (/ dy d)]
                [(+ (:x a) (* a-proj ux) (- (* h uy)))
                 (+ (:y a) (* a-proj uy) (* h ux))]))))))))

(defn- overlaps-circle?
  [c x y r]
  (let [cr (:r c)
        min-d (- (+ r cr) (* rel-sep-eps (min r cr)))
        dx (- x (:x c))
        dy (- y (:y c))]
    (and (< (p/abs dx) min-d)
         (< (p/abs dy) min-d)
         (< (+ (* dx dx) (* dy dy)) (* min-d min-d)))))

(defn- overlaps-any?
  [placed x y r]
  (boolean (some #(overlaps-circle? % x y r) placed)))

(defn- try-tangent-sign
  [placed a b r sgn best]
  (if-let [[px py] (tangent-pos a b r sgn)]
    (if (and (p/finite? px) (p/finite? py))
      (let [d2 (+ (* px px) (* py py))]
        (if (and (< d2 (nth best 0))
                 (not (overlaps-any? placed px py r)))
          [d2 px py]
          best))
      best)
    best))

(defn- pair-reachable?
  [a b r]
  (let [dx (- (:x b) (:x a))
        dy (- (:y b) (:y a))
        max-d (+ (:r a) (:r b) (* 2.0 r))]
    (<= (+ (* dx dx) (* dy dy)) (* max-d max-d 1.000001))))

(defn- best-pair-for
  [placed a i r init-best]
  (let [n (count placed)]
    (loop [j (inc i) best init-best]
      (if (>= j n)
        best
        (let [b (nth placed j)]
          (if-not (pair-reachable? a b r)
            (recur (inc j) best)
            (let [b1 (try-tangent-sign placed a b r 1.0 best)
                  b2 (try-tangent-sign placed a b r -1.0 b1)]
              (recur (inc j) b2))))))))

(defn- best-tangent-pos
  [placed r]
  (let [n (count placed)
        res (loop [i 0 best [##Inf 0.0 0.0]]
              (if (>= i n)
                best
                (recur (inc i)
                       (best-pair-for placed (nth placed i) i r best))))]
    (when (p/finite? (nth res 0))
      [(nth res 1) (nth res 2)])))

(defn- fallback-outer-pos
  [placed r]
  (let [max-ext (reduce (fn [m c] (max m (+ (dist 0.0 0.0 (:x c) (:y c))
                                            (:r c))))
                        0.0 placed)]
    [(+ max-ext r (* 1e-4 (max r 1e-9))) 0.0]))

(defn- place-next-circle
  [placed item]
  (let [r (:r item)
        [px py] (or (best-tangent-pos placed r)
                    (fallback-outer-pos placed r))]
    (assoc item :x px :y py)))

(defn- pack-siblings
  [items]
  (let [sorted (vec (sort-by (fn [c] [(- (:r c)) (:id c)]) items))
        n (count sorted)]
    (cond
      (zero? n) []
      (= 1 n) [(assoc (nth sorted 0) :x 0.0 :y 0.0)]
      (= 2 n) (let [c0 (nth sorted 0) c1 (nth sorted 1)]
                [(assoc c0 :x (- (:r c0)) :y 0.0)
                 (assoc c1 :x (:r c1) :y 0.0)])
      :else (let [c0 (assoc (nth sorted 0) :x (- (:r (nth sorted 0))) :y 0.0)
                  c1 (assoc (nth sorted 1) :x (:r (nth sorted 1)) :y 0.0)]
              (reduce (fn [placed item]
                        (conj placed (place-next-circle placed item)))
                      [c0 c1]
                      (subvec sorted 2))))))

(defn- enclosing-radius
  [cx cy circles]
  (reduce (fn [m c] (max m (+ (dist cx cy (:x c) (:y c)) (:r c))))
          0.0 circles))

(defn- refine-center
  [cx cy circles step]
  (let [farthest (apply max-key #(+ (dist cx cy (:x %) (:y %)) (:r %))
                        circles)
        dx (- (:x farthest) cx)
        dy (- (:y farthest) cy)
        d (dist 0.0 0.0 dx dy)]
    (if (<= d 1e-12)
      [cx cy]
      [(+ cx (* step (/ dx d)))
       (+ cy (* step (/ dy d)))])))

(defn- shrink-enclosing-loop
  [circles cx0 cy0 r0]
  (loop [k 0 cx cx0 cy cy0 best-r r0 step (* 0.25 r0)]
    (if (or (>= k 24) (<= step 1e-10))
      {:cx cx :cy cy :r (+ best-r 1e-12)}
      (let [[nx ny] (refine-center cx cy circles step)
            nr (enclosing-radius nx ny circles)]
        (if (< nr best-r)
          (recur (inc k) nx ny nr (* step 0.85))
          (recur (inc k) cx cy best-r (* step 0.5)))))))

(defn- enclose-circles
  [circles]
  (cond
    (empty? circles) {:cx 0.0 :cy 0.0 :r 0.0}
    (= 1 (count circles)) (let [c (first circles)]
                            {:cx (:x c) :cy (:y c) :r (:r c)})
    :else (let [cx0 (* 0.5 (+ (reduce min (map #(- (:x %) (:r %)) circles))
                              (reduce max (map #(+ (:x %) (:r %)) circles))))
                cy0 (* 0.5 (+ (reduce min (map #(- (:y %) (:r %)) circles))
                              (reduce max (map #(+ (:y %) (:r %)) circles))))]
            (shrink-enclosing-loop circles cx0 cy0
                                   (enclosing-radius cx0 cy0 circles)))))

(declare pack-node)

(defn- pack-branch-kids
  [raw-ch depth ancestors used max-depth scale inner-pad]
  (reduce
   (fn [[acc u] [i c]]
     (let [[node u*] (pack-node c (inc depth) ancestors u
                                max-depth scale inner-pad i)]
       (if node [(conj acc node) u*] [acc u*])))
   [[] used]
   (map-indexed vector raw-ch)))

(defn- pack-branch
  [base raw-ch depth ancestors u1 max-depth scale inner-pad]
  (let [[kids u2] (pack-branch-kids raw-ch depth ancestors u1
                                    max-depth scale inner-pad)]
    (if (empty? kids)
      [nil u2]
      (let [packed (pack-siblings kids)
            {:keys [cx cy r]} (enclose-circles packed)
            centered (mapv #(-> % (update :x - cx) (update :y - cy)) packed)
            raw-sum (reduce + 0.0 (map :raw-value kids))
            norm-sum (reduce + 0.0 (map :norm-value kids))
            ov? (or (boolean (some :overflow? kids))
                    (not (p/finite? raw-sum)))
            rv (if (p/finite? raw-sum) raw-sum norm-sum)]
        [(assoc base :r (* r (+ 1.0 inner-pad)) :x 0.0 :y 0.0 :leaf? false
                :raw-value rv :norm-value norm-sum :overflow? ov?
                :children centered)
         u2]))))

(defn- pack-leaf
  [base raw scale u1]
  (let [rv (safe-pos (:value raw))
        nv (if (pos? scale) (/ rv scale) 0.0)
        r (if (pos? nv) (p/sqrt nv) 0.0)]
    (if (< r min-rel-r)
      [nil u1]
      [(assoc base :r r :x 0.0 :y 0.0 :leaf? true
              :raw-value rv :norm-value nv :overflow? false :children [])
       u1])))

(defn- pack-node
  [raw depth ancestors used max-depth scale inner-pad idx]
  (if-not (and (map? raw) (<= depth max-depth))
    [nil used]
    (let [rid (raw-node-id raw)]
      (if (and rid (contains? ancestors rid))
        [nil used]
        (let [base-id (or rid (str "cp-" depth "-" idx))
              [id u1] (unique-id base-id used)
              next-anc (if rid (conj ancestors rid) ancestors)
              raw-ch (when (sequential? (:children raw))
                       (vec (filter map? (:children raw))))
              base {:id id :label (str (or (:label raw) (:name raw) id))
                    :depth depth :color (:color raw)}]
          (if (seq raw-ch)
            (pack-branch base raw-ch depth next-anc u1
                         max-depth scale inner-pad)
            (pack-leaf base raw scale u1)))))))

(defn- place-world
  [node parent-id px py sc inherited-col ov?]
  (let [wx (+ px (* (:x node) sc))
        wy (+ py (* (:y node) sc))
        wr (* (:r node) sc)
        col (or (:color node) inherited-col (color/category-color 0))
        val (if ov? (:norm-value node) (:raw-value node))
        self {:id (:id node) :parent-id parent-id :label (:label node)
              :depth (:depth node) :leaf? (:leaf? node)
              :x wx :y wy :r wr :value val :color col}
        kids (:children node)]
    (into [self]
          (mapcat (fn [[i ch]]
                    (let [cc (if (zero? (:depth node))
                               (or (:color ch) (color/category-color i))
                               (or (:color ch) col))]
                      (place-world ch (:id node) wx wy sc cc ov?)))
                  (map-indexed vector kids)))))

(defn- parse-cp-opts
  [opts]
  {:max-d (int (if (p/finite? (:max-depth opts))
                 (max 1.0 (min 64.0 (double (:max-depth opts))))
                 default-max-depth))
   :pad (if (p/finite? (:padding opts))
          (max 0.02 (min 0.2 (double (:padding opts)))) 0.05)
   :inner-pad (if (p/finite? (:inner-pad opts))
                (max 0.0 (min 0.2 (double (:inner-pad opts)))) 0.04)})

(defn- build-cp-result
  [packed max-v pad]
  (let [ov? (or (boolean (:overflow? packed))
                (not (p/finite? (:raw-value packed))))
        target-r (max 0.05 (- 0.5 pad))
        sc (if (pos? (:r packed)) (/ target-r (:r packed)) 0.0)
        nodes (place-world packed nil 0.5 0.5 sc nil ov?)
        tot (if ov? (:norm-value packed) (:raw-value packed))]
    {:layout/nodes nodes :layout/root (first nodes)
     :layout/scale-base max-v :layout/total-value tot
     :layout/overflow? ov?}))

(defn compute-circlepack
  "Computes normalized [0..1] deterministic tangent-pair circle packing layout
   with squared-distance pruning.
   opts: {:padding 0.05 :inner-pad 0.04 :max-depth 32}"
  ([root] (compute-circlepack root {}))
  ([root opts]
   (let [{:keys [max-d pad inner-pad]} (parse-cp-opts opts)
         max-v (max-leaf-value root 0 #{} max-d)
         [packed _] (if (pos? max-v)
                      (pack-node root 0 #{} #{} max-d max-v inner-pad 0)
                      [nil #{}])]
     (if-not packed
       {:layout/nodes [] :layout/root nil :layout/total-value 0.0
        :layout/overflow? false}
       (build-cp-result packed max-v pad)))))
