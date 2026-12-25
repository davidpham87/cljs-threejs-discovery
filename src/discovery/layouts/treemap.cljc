(ns discovery.layouts.treemap
  "Pure cross-platform (.cljc) Squarify treemap layout (Bruls-Huizing-van Wijk).
   Guarantees strict parent containment, zero sibling overlap, exact area
   conservation, safe scaling for 1e-308..1e308, and cycle safety."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(def ^:private default-max-depth 32)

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

(declare sanitize-tree)

(defn- sanitize-kids
  [raw-ch depth ancestors used max-depth scale]
  (reduce
   (fn [[acc u] [i c]]
     (let [[node u*] (sanitize-tree c (inc depth) ancestors u
                                    max-depth scale i)]
       (if node [(conj acc node) u*] [acc u*])))
   [[] used]
   (map-indexed vector raw-ch)))

(defn- make-branch-node
  [raw id depth raw-ch ancestors u1 max-depth scale]
  (let [[kids u2] (sanitize-kids raw-ch depth ancestors u1 max-depth scale)
        pos-kids (vec (filter #(pos? (:norm-value %)) kids))
        raw-sum (reduce + 0.0 (map :raw-value kids))
        norm-v (reduce + 0.0 (map :norm-value pos-kids))
        ov? (or (boolean (some :overflow? kids)) (not (p/finite? raw-sum)))
        raw-v (if (p/finite? raw-sum) raw-sum norm-v)]
    [{:id id :label (str (or (:label raw) (:name raw) id)) :depth depth
      :color (:color raw) :raw-value raw-v :norm-value norm-v
      :overflow? ov? :leaf? false :children pos-kids}
     u2]))

(defn- sanitize-tree
  [raw depth ancestors used max-depth scale idx]
  (if-not (and (map? raw) (<= depth max-depth))
    [nil used]
    (let [rid (raw-node-id raw)]
      (if (and rid (contains? ancestors rid))
        [nil used]
        (let [base-id (or rid (str "tm-" depth "-" idx))
              [id u1] (unique-id base-id used)
              next-anc (if rid (conj ancestors rid) ancestors)
              raw-ch (when (sequential? (:children raw))
                       (vec (filter map? (:children raw))))]
          (if (seq raw-ch)
            (make-branch-node raw id depth raw-ch next-anc u1 max-depth scale)
            (let [rv (safe-pos (:value raw))
                  nv (if (pos? scale) (/ rv scale) 0.0)]
              [{:id id :label (str (or (:label raw) (:name raw) id))
                :depth depth :color (:color raw) :raw-value rv
                :norm-value nv :overflow? false :leaf? true :children []}
               u1])))))))

(defn- sort-children
  [kids]
  (vec (sort-by (fn [c] [(- (:norm-value c)) (:id c)]) kids)))

(defn- worst-aspect
  [areas side]
  (if (or (empty? areas) (<= side 1e-15))
    ##Inf
    (let [s (reduce + 0.0 areas)
          s2 (* s s)
          side2 (* side side)
          max-a (reduce max areas)
          min-a (reduce min areas)
          denom (* side2 min-a)]
      (if (or (<= s2 0.0) (<= denom 0.0)
              (not (p/finite? s2)) (not (p/finite? denom)))
        ##Inf
        (max (/ (* side2 max-a) s2)
             (/ s2 denom))))))

(defn- take-row
  [items side]
  (loop [rem-items items row [] row-areas []]
    (if (empty? rem-items)
      [row []]
      (let [nxt (first rem-items)
            na (:area nxt)
            cand (conj row-areas na)]
        (if (or (empty? row)
                (<= (worst-aspect cand side) (worst-aspect row-areas side)))
          (recur (subvec rem-items 1) (conj row nxt) cand)
          [row rem-items])))))

(defn- step-row-rect
  [{:keys [x y w h]} horiz? strip-d [acc off] item]
  (let [span (if (pos? strip-d) (/ (:area item) strip-d) 0.0)
        rx (if horiz? x (+ x off))
        ry (if horiz? (+ y off) y)
        rw (if horiz? strip-d (max 0.0 (min (- (+ x w) rx) span)))
        rh (if horiz? (max 0.0 (min (- (+ y h) ry) span)) strip-d)]
    [(conj acc (assoc item :x rx :y ry :w rw :h rh)) (+ off span)]))

(defn- layout-row-rects
  [row {:keys [x y w h] :as rect} horiz?]
  (let [row-area (reduce + 0.0 (map :area row))
        strip-d (if horiz?
                  (if (pos? h) (min w (/ row-area h)) 0.0)
                  (if (pos? w) (min h (/ row-area w)) 0.0))
        [rects _] (reduce #(step-row-rect rect horiz? strip-d %1 %2)
                          [[] 0.0] row)
        rem-rect (if horiz?
                   {:x (+ x strip-d) :y y :w (max 0.0 (- w strip-d)) :h h}
                   {:x x :y (+ y strip-d) :w w :h (max 0.0 (- h strip-d))})]
    [rects rem-rect]))

(defn- clamp-rect-to-parent
  [{:keys [x y w h]} par]
  (let [px (:x par) py (:y par) pw (:w par) ph (:h par)
        cx (max px (min (+ px pw) x))
        cy (max py (min (+ py ph) y))
        cw (max 0.0 (min (- (+ px pw) cx) w))
        ch (max 0.0 (min (- (+ py ph) cy) h))]
    {:x cx :y cy :w cw :h ch}))

(defn- squarify-children
  [kids parent-rect]
  (let [tot (reduce + 0.0 (map :norm-value kids))
        area (* (:w parent-rect) (:h parent-rect))]
    (if (or (empty? kids) (<= tot 0.0) (<= area 0.0))
      []
      (let [items (mapv #(assoc % :area (* (/ (:norm-value %) tot) area))
                        (sort-children kids))]
        (loop [rem-i items rect parent-rect out []]
          (if (empty? rem-i)
            (mapv #(merge % (clamp-rect-to-parent % parent-rect)) out)
            (let [horiz? (>= (:w rect) (:h rect))
                  side (min (:w rect) (:h rect))
                  [row rest-i] (take-row rem-i side)
                  [placed rem-rect] (layout-row-rects row rect horiz?)]
              (recur rest-i rem-rect (into out placed)))))))))

(defn- shrink-rect
  [{:keys [x y w h]} pad]
  (if (<= pad 0.0)
    {:x x :y y :w w :h h}
    (let [dx (min (* 0.2 w) pad)
          dy (min (* 0.2 h) pad)]
      {:x (+ x dx) :y (+ y dy)
       :w (max 0.0 (- w (* 2.0 dx)))
       :h (max 0.0 (- h (* 2.0 dy)))})))

(defn- child-color
  [parent ch idx base-col]
  (if (zero? (:depth parent))
    (or (:color ch) (color/category-color idx))
    (or (:color ch) base-col)))

(defn- assign-rects
  [node parent-id rect inner-pad inherited-col ov?]
  (let [base-col (or (:color node) inherited-col (color/category-color 0))
        val (if ov? (:norm-value node) (:raw-value node))
        self (merge (dissoc node :children :area :overflow?)
                    (select-keys rect [:x :y :w :h])
                    {:parent-id parent-id :color base-col
                     :raw-value val :value val
                     :area (* (:w rect) (:h rect))})
        kids (:children node)]
    (if (empty? kids)
      [self]
      (let [placed (squarify-children kids (shrink-rect rect inner-pad))]
        (into [self]
              (mapcat (fn [[i ch]]
                        (assign-rects ch (:id node)
                                      (select-keys ch [:x :y :w :h])
                                      inner-pad
                                      (child-color node ch i base-col) ov?))
                      (map-indexed vector placed)))))))

(defn- sanitize-bounds
  [b]
  (let [bx (if (p/finite? (:x b)) (max 0.0 (min 1.0 (double (:x b)))) 0.0)
        by (if (p/finite? (:y b)) (max 0.0 (min 1.0 (double (:y b)))) 0.0)
        max-w (max 0.0 (- 1.0 bx))
        max-h (max 0.0 (- 1.0 by))
        bw (if (p/finite? (:w b)) (max 0.0 (min max-w (double (:w b)))) max-w)
        bh (if (p/finite? (:h b)) (max 0.0 (min max-h (double (:h b)))) max-h)]
    {:x bx :y by :w bw :h bh}))

(defn- root-bounds
  [opts]
  (let [b (:bounds opts)
        pad (if (p/finite? (:padding opts))
              (max 0.0 (min 0.2 (double (:padding opts))))
              0.04)]
    (if (map? b)
      (sanitize-bounds b)
      {:x pad :y pad
       :w (max 0.0 (- 1.0 (* 2.0 pad)))
       :h (max 0.0 (- 1.0 (* 2.0 pad)))})))

(defn- parse-tm-opts
  [opts]
  {:max-d (int (if (p/finite? (:max-depth opts))
                 (max 1.0 (min 64.0 (double (:max-depth opts))))
                 default-max-depth))
   :bounds (root-bounds opts)
   :inner-pad (if (p/finite? (:inner-pad opts))
                (max 0.0 (min 0.05 (double (:inner-pad opts))))
                0.0)})

(defn compute-treemap
  "Computes normalized [0..1] Squarify treemap rectangles.
   opts: {:padding 0.04 :inner-pad 0.0 :max-depth 32 :bounds {:x :y :w :h}}"
  ([root] (compute-treemap root {}))
  ([root opts]
   (let [{:keys [max-d bounds inner-pad]} (parse-tm-opts opts)
         max-v (max-leaf-value root 0 #{} max-d)
         [clean _] (if (pos? max-v)
                     (sanitize-tree root 0 #{} #{} max-d max-v 0)
                     [nil #{}])]
     (if (or (nil? clean) (<= (:norm-value clean) 0.0))
       {:layout/nodes [] :layout/leaves [] :layout/bounds bounds
        :layout/total-value 0.0 :layout/overflow? false}
       (let [ov? (or (boolean (:overflow? clean))
                     (not (p/finite? (:raw-value clean))))
             nodes (assign-rects clean nil bounds inner-pad nil ov?)
             tot (if ov? (:norm-value clean) (:raw-value clean))]
         {:layout/nodes nodes :layout/leaves (vec (filter :leaf? nodes))
          :layout/bounds bounds :layout/scale-base max-v
          :layout/total-value tot :layout/overflow? ov?})))))
