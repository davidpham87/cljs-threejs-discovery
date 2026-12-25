(ns discovery.layouts.movingbubbles
  "Pure cross-platform (.cljc) timeline state-transition layout with foci
   attraction, deterministic collision relaxation, and scrubber state."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(defn- clamp
  [x lo hi]
  (cond
    (not (number? x)) lo
    (p/nan? x) lo
    (p/finite? x) (max lo (min hi (double x)))
    (pos? (double x)) hi
    :else lo))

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

(defn- default-focus-pos
  [idx n]
  (if (<= n 1)
    [0.5 0.5]
    (let [ang (+ p/half-pi (* (- p/two-pi) (/ (double idx) (double n))))
          rad 0.30]
      [(clamp (+ 0.5 (* rad (p/cos ang))) 0.14 0.86)
       (clamp (+ 0.5 (* rad (p/sin ang))) 0.14 0.86)])))

(defn- explicit-ids
  [src id-fn]
  (into #{} (keep #(canon-id (id-fn %) nil)) src))

(defn- fresh-synth-id
  [prefix start taken]
  (loop [k start]
    (let [cand (str prefix k)]
      (if (contains? taken cand)
        (recur (inc k))
        cand))))

(defn- dedup-by-id
  [src id-fn prefix]
  (let [reserved (explicit-ids src id-fn)]
    (first
     (reduce (fn [[acc seen taken] item]
               (let [raw-id (canon-id (id-fn item) nil)
                     cid (or raw-id (fresh-synth-id prefix (count acc) taken))]
                 (if (contains? seen cid)
                   [acc seen taken]
                   [(conj acc (assoc item :id cid))
                    (conj seen cid)
                    (conj taken cid)])))
             [[] #{} reserved] src))))

(defn- build-state-entry
  [i n st]
  (let [[dx dy] (default-focus-pos i n)
        sx (if (p/finite? (:x st)) (:x st) dx)
        sy (if (p/finite? (:y st)) (:y st) dy)]
    {:id (:id st)
     :label (str (or (:label st) (:name st) (:id st)))
     :color (or (:color st) (color/category-color i))
     :x (clamp sx 0.105 0.895)
     :y (clamp sy 0.105 0.895)}))

(defn- sanitize-states
  [raw-states events]
  (let [valid-states (when (sequential? raw-states)
                       (filter map? raw-states))
        ev-ids (when (sequential? events)
                 (distinct (keep #(when (map? %) (canon-id (:state %) nil))
                                 events)))
        src (if (seq valid-states)
              valid-states
              (map (fn [sid] {:id sid :label sid}) ev-ids))
        dedup (dedup-by-id src #(or (:id %) (:state %)) "s")
        n (count dedup)]
    (vec (map-indexed #(build-state-entry %1 n %2) dedup))))

(defn- sanitize-events
  [raw-events]
  (if-not (sequential? raw-events)
    []
    (vec (sort-by
          (fn [e] [(:time e) (:entity e) (:state e)])
          (keep (fn [e]
                  (when (map? e)
                    (let [ent (canon-id (or (:entity e) (:id e)) nil)
                          st (canon-id (:state e) nil)
                          t (or (:time e) (:t e))]
                      (when (and (seq ent) (seq st) (p/finite? t))
                        {:entity ent :state st :time (double t)}))))
                raw-events)))))

(defn- sanitize-entities
  [raw-entities events default-r]
  (let [valid-ents (when (sequential? raw-entities)
                     (filter map? raw-entities))
        src (if (seq valid-ents)
              valid-ents
              (map (fn [eid] {:id eid :label eid})
                   (distinct (map :entity events))))
        dedup (dedup-by-id src #(or (:id %) (:entity %)) "e")]
    (vec (sort-by :id
                  (map-indexed
                   (fn [i e]
                     {:id (:id e)
                      :label (str (or (:label e) (:name e) (:id e)))
                      :r (clamp (if (p/finite? (:r e)) (:r e) default-r)
                                0.008 0.08)
                      :color (or (:color e) (color/category-color i))})
                   dedup)))))

(defn- entity-state-at
  [ent-events t fallback-state]
  (if (empty? ent-events)
    {:state fallback-state :prev-state fallback-state :alpha 1.0}
    (let [past (filterv #(<= (:time %) t) ent-events)]
      (when (seq past)
        (let [curr (peek past)
              prev (when (> (count past) 1) (nth past (- (count past) 2)))
              dt (- t (:time curr))
              alpha (if (and prev (< dt 6.0))
                      (clamp (/ dt 6.0) 0.0 1.0)
                      1.0)]
          {:state (:state curr)
           :prev-state (if prev (:state prev) (:state curr))
           :alpha alpha})))))

(defn- init-entity-pos
  [idx n fx fy]
  (let [ang (* (double idx) 2.399963229728653)
        rad (* 0.03 (p/sqrt (double (inc (mod idx (max 1 n))))))]
    [(clamp (+ fx (* rad (p/cos ang))) 0.05 0.95)
     (clamp (+ fy (* rad (p/sin ang))) 0.05 0.95)]))

(defn- push-pair
  [items i j gap]
  (let [a (nth items i) b (nth items j)
        dx (- (:x b) (:x a)) dy (- (:y b) (:y a))
        d (p/sqrt (+ (* dx dx) (* dy dy)))
        min-d (+ (:r a) (:r b) gap)]
    (if (>= d min-d)
      items
      (let [ux (if (> d 1e-9) (/ dx d) (p/cos (* 1.618 (+ i j))))
            uy (if (> d 1e-9) (/ dy d) (p/sin (* 1.618 (+ i j))))
            shift (* 0.5 (- min-d d))]
        (-> items
            (assoc i (assoc a :x (- (:x a) (* ux shift))
                            :y (- (:y a) (* uy shift))))
            (assoc j (assoc b :x (+ (:x b) (* ux shift))
                            :y (+ (:y b) (* uy shift)))))))))

(defn- pull-toward-target
  [items target-fn pull margin]
  (mapv (fn [it]
          (let [f (target-fn it)
                nx (+ (:x it) (* pull (- (:x f) (:x it))))
                ny (+ (:y it) (* pull (- (:y f) (:y it))))
                r (:r it)]
            (assoc it
                   :x (clamp nx (+ margin r) (- 1.0 margin r))
                   :y (clamp ny (+ margin r) (- 1.0 margin r)))))
        items))

(defn- attract-and-clamp
  [items focus-m pull margin]
  (pull-toward-target items #(get focus-m (:state %) {:x 0.5 :y 0.5})
                      pull margin))

(defn- clamp-bubble-bounds
  [items margin]
  (mapv (fn [it]
          (let [r (:r it)]
            (assoc it
                   :x (clamp (:x it) (+ margin r) (- 1.0 margin r))
                   :y (clamp (:y it) (+ margin r) (- 1.0 margin r)))))
        items))

(defn resolve-collisions
  "Runs bounded deterministic collision-separation ticks on bubbles."
  ([items] (resolve-collisions items {}))
  ([items opts]
   (let [n (count items)
         iters (int (clamp (or (:iterations opts) 8) 0 40))
         gap (clamp (or (:gap opts) 0.004) 0.0 0.05)
         margin (clamp (or (:margin opts) 0.04) 0.0 0.2)
         pairs (for [i (range n) j (range (inc i) n)] [i j])]
     (loop [k 0 cur (vec items)]
       (if (>= k iters)
         cur
         (let [sep (reduce (fn [acc [i j]] (push-pair acc i j gap)) cur pairs)]
           (recur (inc k) (clamp-bubble-bounds sep margin))))))))

(defn time-domain
  "Returns [t-min t-max] doubles for sanitized events."
  [events]
  (if (empty? events)
    [0.0 100.0]
    (let [ts (map :time events)]
      [(reduce min ts) (reduce max ts)])))

(defn- safe-norm-time
  [t lo hi half-span]
  (let [span (- hi lo)]
    (cond
      (and (<= half-span 0.0) (not (pos? span))) 0.0
      (<= t lo) 0.0
      (>= t hi) 1.0
      (pos? half-span) (clamp (/ (- (* 0.5 t) (* 0.5 lo)) half-span) 0.0 1.0)
      :else (clamp (/ (- t lo) span) 0.0 1.0))))

(defn- lerp-norm-time
  [tn lo hi mid half-span span]
  (let [tn* (clamp tn 0.0 1.0)]
    (if (and (zero? half-span) (pos? span))
      (clamp (+ lo (* tn* span)) lo hi)
      (clamp (+ mid (* (- (* 2.0 tn*) 1.0) half-span)) lo hi))))

(defn make-scrubber
  "Creates an immutable scrubber state map for a movingbubbles timeline."
  ([t-min t-max] (make-scrubber t-min t-max {}))
  ([t-min t-max opts]
   (let [lo (if (p/finite? t-min) (double t-min) 0.0)
         hi (if (and (p/finite? t-max) (>= (double t-max) lo))
              (double t-max) lo)
         span (- hi lo)
         mid (+ (* 0.5 lo) (* 0.5 hi))
         half-span (- (* 0.5 hi) (* 0.5 lo))
         t (cond
             (some? (:time opts)) (clamp (:time opts) lo hi)
             (some? (:t-norm opts))
             (lerp-norm-time (:t-norm opts) lo hi mid half-span span)
             :else lo)
         tn (safe-norm-time t lo hi half-span)]
     {:t-min lo :t-max hi :time t :t-norm tn
      :playing? (boolean (:playing? opts))})))

(defn set-scrubber-time
  "Sets scrubber :time clamped to [:t-min :t-max] and updates :t-norm."
  [scrubber t]
  (make-scrubber (:t-min scrubber) (:t-max scrubber)
                 {:time t :playing? (:playing? scrubber)}))

(defn set-scrubber-norm
  "Sets scrubber :t-norm clamped to [0..1] and updates :time."
  [scrubber t-norm]
  (make-scrubber (:t-min scrubber) (:t-max scrubber)
                 {:t-norm t-norm :playing? (:playing? scrubber)}))

(defn- wrap-scrubber-time
  [lo span half-span raw]
  (let [diff (- raw lo)]
    (cond
      (and (p/finite? span) (p/finite? diff))
      (if (p/finite? (/ diff span))
        (+ lo (mod diff span))
        lo)
      (pos? half-span)
      (let [hd (- (* 0.5 raw) (* 0.5 lo))]
        (if (and (p/finite? hd) (p/finite? (/ hd half-span)))
          (let [m (mod hd half-span)]
            (+ (+ lo m) m))
          lo))
      :else lo)))

(defn step-scrubber
  "Advances scrubber time by dt; loops when wrap? true else clamps."
  ([scrubber dt] (step-scrubber scrubber dt true))
  ([scrubber dt wrap?]
   (let [lo (:t-min scrubber) hi (:t-max scrubber)
         half-span (- (* 0.5 hi) (* 0.5 lo))
         span (- hi lo)
         zero-span? (and (<= half-span 0.0) (<= span 0.0))
         d (if (p/finite? dt) (double dt) 0.0)
         raw (+ (:time scrubber) d)]
     (cond
       zero-span? (set-scrubber-time scrubber lo)
       (not (p/finite? raw))
       (if wrap?
         (set-scrubber-time scrubber lo)
         (set-scrubber-time scrubber (if (pos? raw) hi lo)))
       (and wrap? (or (> raw hi) (< raw lo)))
       (set-scrubber-time scrubber (wrap-scrubber-time lo span half-span raw))
       :else (set-scrubber-time scrubber raw)))))

(defn toggle-playing
  "Returns scrubber state with :playing? inverted."
  [scrubber]
  (update scrubber :playing? not))

(defn- build-bubble-item
  [i n ent by-ent focus-m first-sid t]
  (when-let [{:keys [state prev-state alpha]}
             (entity-state-at (get by-ent (:id ent)) t first-sid)]
    (let [f-curr (get focus-m state {:x 0.5 :y 0.5 :color (:color ent)})
          f-prev (get focus-m prev-state f-curr)
          bx (+ (:x f-prev) (* alpha (- (:x f-curr) (:x f-prev))))
          by (+ (:y f-prev) (* alpha (- (:y f-curr) (:y f-prev))))
          [ix iy] (init-entity-pos i n bx by)]
      {:id (:id ent) :label (:label ent) :r (:r ent)
       :state state :prev-state prev-state :alpha alpha
       :target-x bx :target-y by
       :x ix :y iy :color (or (:color f-curr) (:color ent))})))

(defn- prepare-mb-ctx
  [data t opts]
  (let [events (sanitize-events (:events data))
        states (sanitize-states (:states data) events)
        [t-min t-max] (time-domain events)
        scrubber (set-scrubber-time (make-scrubber t-min t-max) t)
        default-r (clamp (or (:radius opts) 0.028) 0.01 0.08)]
    {:events events :states states :scrubber scrubber
     :entities (sanitize-entities (:entities data) events default-r)
     :focus-m (into {} (map (juxt :id identity)) states)
     :by-ent (group-by :entity events)}))

(defn- pull-interpolated
  [raw]
  (let [pulled (pull-toward-target raw
                                   #(hash-map :x (:target-x %) :y (:target-y %))
                                   0.25 0.04)]
    (mapv #(dissoc % :target-x :target-y) pulled)))

(defn layout-at-time
  "Computes deterministic bubble positions at time t with foci attraction
   and collision separation."
  ([data t] (layout-at-time data t {}))
  ([data t opts]
   (let [{:keys [states scrubber entities focus-m by-ent]}
         (prepare-mb-ctx data t opts)
         first-sid (some-> states first :id)
         n (count entities)
         raw (keep-indexed #(build-bubble-item %1 n %2 by-ent focus-m
                                               first-sid (:time scrubber))
                           entities)
         settled (resolve-collisions (pull-interpolated raw) opts)]
     {:layout/states states :layout/bubbles settled
      :layout/scrubber scrubber
      :layout/counts (frequencies (map :state settled))})))

(defn step-bubbles
  "Advances an existing movingbubbles layout by one foci+collision tick."
  ([layout target-focus-m] (step-bubbles layout target-focus-m {}))
  ([layout target-focus-m opts]
   (let [pull (clamp (or (:pull opts) 0.18) 0.0 1.0)
         margin (clamp (or (:margin opts) 0.04) 0.0 0.2)
         pulled (attract-and-clamp (:layout/bubbles layout)
                                   target-focus-m pull margin)
         settled (resolve-collisions pulled opts)]
     (assoc layout :layout/bubbles settled
            :layout/counts (frequencies (map :state settled))))))
