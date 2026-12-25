(ns discovery.layouts.graph-layout
  "Pure cross-platform (.cljc) 2D graph positioning: force layout (reusing
   discovery.graph), validated pin overrides, concentric BFS hop rings, and
   grouped cluster layouts normalized into [0..1]^2."
  (:require [discovery.graph :as dgraph]
            [discovery.layouts.graph-core :as gc]
            [discovery.platform :as p]))

(defn valid-pin-coord?
  "Returns true when v is a sequential [x y] pair of finite numbers."
  [v]
  (and (sequential? v)
       (>= (count v) 2)
       (p/finite? (nth v 0))
       (p/finite? (nth v 1))))

(defn- clamp-unit-pad
  [v pad]
  (let [pv (if (p/finite? pad) (max 0.0 (min 0.45 (double pad))) 0.06)]
    (if (p/finite? v)
      (max pv (min (- 1.0 pv) (double v)))
      0.5)))

(defn clamp-pin
  "Clamps a valid [x y] coordinate pair into [pad, 1-pad]^2 (default 0.06,
   matching max supernode radius 0.055 so pinned supernodes stay in [0..1])."
  ([pt] (clamp-pin pt 0.06))
  ([pt pad]
   (let [x (when (and (sequential? pt) (>= (count pt) 1)) (nth pt 0))
         y (when (and (sequential? pt) (>= (count pt) 2)) (nth pt 1))]
     [(clamp-unit-pad x pad)
      (clamp-unit-pad y pad)])))

(defn- pin-key-rank
  [k]
  (cond
    (string? k) 0
    (keyword? k) 1
    (number? k) 2
    :else 3))

(defn apply-pins
  "Applies {:id [x y]} position pin overrides clamped into [pad, 1-pad]^2.
   Sorts colliding canonical keys deterministically before applying."
  ([pos-map pinned] (apply-pins pos-map pinned 0.06))
  ([pos-map pinned pad]
   (if-not (map? pinned)
     pos-map
     (let [entries (->> pinned
                        (keep (fn [[k v]]
                                (let [id (gc/canon-id k)]
                                  (when (and id (valid-pin-coord? v))
                                    [id (pin-key-rank k) v]))))
                        (sort-by (fn [[id rank _]] [id rank])))]
       (reduce (fn [acc [id _ v]]
                 (if (contains? acc id)
                   (assoc acc id (clamp-pin v pad))
                   acc))
               pos-map entries)))))

(defn- init-circle-3d
  [n]
  (if (<= n 1)
    [[0.0 0.0 0.0]]
    (mapv (fn [i]
            (let [a (* p/two-pi (/ (double i) (double n)))
                  r (if (even? i) 2.2 1.5)]
              [(* r (p/cos a)) (* r (p/sin a)) 0.0]))
          (range n))))

(defn- normalize-2d-to-unit
  [coords pad]
  (if (empty? coords)
    []
    (let [xs (map first coords)
          ys (map second coords)
          min-x (apply min xs) max-x (apply max xs)
          min-y (apply min ys) max-y (apply max ys)
          sx (- max-x min-x) sy (- max-y min-y)
          span (- 1.0 (* 2.0 pad))]
      (mapv (fn [[x y]]
              [(if (> sx 1e-8) (+ pad (* span (/ (- x min-x) sx))) 0.5)
               (if (> sy 1e-8) (+ pad (* span (/ (- y min-y) sy))) 0.5)])
            coords))))

(defn- indexed-force-edges
  [edges idx-of]
  (vec (keep (fn [{:keys [source target weight]}]
               (let [u (get idx-of source)
                     v (get idx-of target)
                     w (if (p/finite? weight) (double weight) 1.0)]
                 (when (and (integer? u) (integer? v) (not= u v))
                   [u v (min 1.0 (max 0.1 w))])))
             edges)))

(defn- safe-steps
  [steps]
  (if (and (number? steps) (p/finite? steps))
    (int (max 0.0 (min 500.0 (double steps))))
    40))

(defn- safe-pad
  [pad]
  (if (and (number? pad) (p/finite? pad))
    (max 0.0 (min 0.45 (double pad)))
    0.06))

(defn layout-force-2d
  "Computes deterministic 2D force layout via discovery.graph, normalized
   into [pad, 1-pad]^2 with optional :pinned overrides."
  ([g] (layout-force-2d g {}))
  ([g {:keys [steps pad pinned] :or {steps 40 pad 0.10}}]
   (let [ids (:node-ids g []) n (count ids)
         st (safe-steps steps)
         pd (safe-pad pad)
         edges (indexed-force-edges (:edges g [])
                                    (into {} (map-indexed #(vector %2 %1) ids)))
         raw (if (<= n 1)
               (init-circle-3d n)
               (dgraph/run-force-layout
                (init-circle-3d n) edges st
                {:attract 0.25 :repulse 0.45 :gravity 0.05 :step 0.18
                 :limit 3.0}))
         base (into {} (map vector ids (normalize-2d-to-unit raw pd)))]
     (apply-pins base pinned 0.06))))

(defn- safe-radius
  [v fallback]
  (if (and (number? v) (p/finite? v))
    (max 0.0 (min 0.44 (double v)))
    fallback))

(defn- clean-ring-ids
  [ids]
  (if (and (coll? ids) (not (map? ids)))
    (vec (filter some? ids))
    []))

(defn- place-ring
  [ids radius phase]
  (let [clean (clean-ring-ids ids)
        n (count clean)]
    (if (zero? n)
      {}
      (into {}
            (map-indexed
             (fn [i id]
               (let [a (+ phase (* p/two-pi (/ (double i) (double n))))]
                 [id [(clamp-unit-pad (+ 0.5 (* radius (p/cos a))) 0.06)
                      (clamp-unit-pad (+ 0.5 (* radius (p/sin a))) 0.06)]]))
             clean)))))

(defn- place-radial-ring
  [step acc h ids]
  (let [clean (clean-ring-ids ids)]
    (cond
      (empty? clean) acc
      (and (number? h) (zero? h)) (assoc acc (first clean) [0.5 0.5])
      (p/finite? h) (merge acc (place-ring clean (* step (double h))
                                           (* 0.35 (double h))))
      :else acc)))

(defn- place-unreachable
  [placed focus unreachable orr]
  (let [clean (vec (remove #{focus} (clean-ring-ids unreachable)))
        out (if (seq clean)
              (merge placed (place-ring clean orr 0.25))
              placed)]
    (if (some? focus) (assoc out focus [0.5 0.5]) out)))

(defn layout-radial-hops
  "Places focus at [0.5 0.5], hop rings concentrically up to max-r, and
   unreachable nodes on a distinct outer ring. Safe for empty hop-info."
  ([hop-info] (layout-radial-hops hop-info {}))
  ([{:keys [focus rings unreachable max-hop]}
    {:keys [max-r outer-r]}]
   (let [mr (safe-radius max-r 0.36)
         orr (safe-radius outer-r 0.43)
         mh (if (and (number? max-hop) (p/finite? max-hop))
              (max 0.0 (double max-hop)) 0.0)
         step (if (pos? mh) (/ mr mh) 0.0)
         init (if (some? focus) {focus [0.5 0.5]} {})
         placed (reduce-kv (partial place-radial-ring step)
                           init (if (map? rings) rings {}))]
     (place-unreachable placed focus unreachable orr))))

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

(defn- group-anchor
  [idx n]
  (if (<= n 1)
    [0.5 0.5]
    (let [a (+ (* -0.5 p/pi) (* p/two-pi (/ (double idx) (double n))))]
      [(+ 0.5 (* 0.28 (p/cos a)))
       (+ 0.5 (* 0.28 (p/sin a)))])))

(defn- place-group-members
  [acc members ax ay]
  (let [sorted (sort-by :id safe-cmp members) nm (count sorted)
        r (if (= nm 1) 0.0 (min 0.13 (+ 0.05 (* 0.015 nm))))]
    (reduce (fn [m [mi {:keys [id]}]]
              (let [ang (* p/two-pi (/ (double mi) (max 1 nm)))
                    x (clamp-unit-pad (+ ax (* r (p/cos ang))) 0.06)
                    y (clamp-unit-pad (+ ay (* r (p/sin ang))) 0.06)]
                (assoc m id [x y])))
            acc (map-indexed vector sorted))))

(defn layout-grouped-2d
  "Positions nodes grouped into clusters arranged on a circle of anchors."
  ([nodes] (layout-grouped-2d nodes {}))
  ([nodes {:keys [pinned] :or {pinned {}}}]
   (if-not (and (coll? nodes) (not (map? nodes)))
     {}
     (let [by-grp (group-by :group (filter map? nodes))
           gids (vec (sort safe-cmp (keys by-grp))) ng (count gids)
           placed (reduce (fn [acc [gi gid]]
                            (let [[ax ay] (group-anchor gi ng)]
                              (place-group-members acc (get by-grp gid) ax ay)))
                          {} (map-indexed vector gids))]
       (apply-pins placed pinned 0.06)))))
