(ns discovery.distributions-draw
  "Pure cross-platform (.cljc) random-draw sampling engine for Lesson 12:
   deterministic Fisher-Yates shuffling, leaf-plot stacking, incremental
   histogram filling, and invariants. Zero Three.js, React, or DOM imports."
  (:require [discovery.distributions :as dist]
            [discovery.distributions-facet :as facet]
            [discovery.distributions-live :as live]
            [discovery.math :as m]
            [discovery.platform :as p]))

(def default-fall-dur 0.08)

(defn shuffled-indices
  "Deterministic Fisher-Yates permutation of [0 .. n-1] using dist/next-rng."
  [seed n]
  (let [n (max 0 (int n))]
    (loop [i (dec n) s (long (or seed 42)) v (vec (range n))]
      (if (<= i 0)
        v
        (let [[ns u] (dist/next-rng s)
              j (min i (int (p/floor (* u (inc i)))))
              vi (nth v i)
              vj (nth v j)]
          (recur (dec i) ns (-> v (assoc i vj) (assoc j vi))))))))

(defn sample-bin-index
  "Maps scalar sample x into equal-width bin index [0 .. k-1]."
  [x [dmin dmax] k]
  (let [span (max 1e-6 (- (double dmax) (double dmin)))
        bw (/ span (double (max 1 k)))]
    (m/clamp (int (p/floor (/ (- (double x) (double dmin)) bw)))
             0 (dec (max 1 k)))))

(defn unit-leaf-height
  "Exact world Y height of one observation under shared panel density ceiling."
  [n bin-width panel-max-h global-max-d]
  (let [denom (max 1e-9 (* (double (max 1 n))
                           (double (max 1e-6 bin-width))
                           (double (max 1e-6 global-max-d))))]
    (/ (double panel-max-h) denom)))

(defn- obs-world-x [x domain grp]
  (if-let [panel (:panel/bounds grp)]
    (facet/local-domain->wx x domain panel)
    (dist/domain->wx x domain)))

(defn- build-obs-entry
  [grp bin b-idx stack-idx draw-rank n unit-h x rank wx-raw]
  (let [span (- 1.0 default-fall-dur)
        arrive-t (* span (/ (double draw-rank) (double (max 1 n))))
        ty (+ dist/floor-y (* (+ (double stack-idx) 0.5) unit-h))]
    {:obs/slot-idx (or (:panel/slot-idx grp) 0)
     :obs/draw-rank draw-rank
     :obs/bin-idx b-idx
     :obs/stack-idx stack-idx
     :obs/value (double x)
     :obs/rank rank
     :obs/wx-raw wx-raw
     :obs/wx (:bin/wx bin)
     :obs/target-y ty
     :obs/top-y (+ dist/floor-y (* (double (inc stack-idx)) unit-h))
     :obs/z (:group/z grp)
     :obs/bin-w (:bin/w bin)
     :obs/unit-h unit-h
     :obs/arrive-t arrive-t
     :obs/color (:group/color grp)}))

(defn- make-obs-at
  [grp xs bins rank-of domain k uh r counts order]
  (let [orig-i (nth order r)
        x (nth xs orig-i)
        bi (sample-bin-index x domain k)
        si (nth counts bi)
        wx-raw (obs-world-x x domain grp)]
    [bi (build-obs-entry grp (nth bins bi) bi si r (count xs) uh
                         x (nth rank-of orig-i) wx-raw)]))

(defn compile-group-draws
  "Compiles a group's samples into a randomly ordered vector of draw events."
  [grp domain global-max-d seed]
  (let [xs (:group/samples grp)
        bins (:group/bins grp)
        n (count xs)
        k (count bins)
        bw (if-let [b (first bins)] (:bin/width b) 1.0)
        mh (get-in grp [:panel/bounds :panel/max-h] dist/max-h)
        uh (unit-leaf-height n bw mh global-max-d)
        order (shuffled-indices seed n)
        rank-of (:rank/of-idx (live/compile-rank-index xs))]
    (loop [r 0 counts (vec (repeat k 0)) out []]
      (if (>= r n)
        out
        (let [[bi entry] (make-obs-at grp xs bins rank-of domain k uh
                                      r counts order)]
          (recur (inc r) (update counts bi inc) (conj out entry)))))))

(defn compile-all-draws
  "Compiles random-draw observation schedules across all compiled facet groups."
  [groups domain global-max-d seed]
  (let [base (long (or seed 42))]
    (vec
     (mapcat (fn [idx grp]
               (compile-group-draws grp domain global-max-d
                                    (+ base (* 1009 (inc idx)))))
             (range) groups))))

(defn ease-out-quad
  "Smooth decelerating landing curve for falling observations."
  [u]
  (let [c (m/clamp (double u) 0.0 1.0)
        inv (- 1.0 c)]
    (- 1.0 (* inv inv))))

(defn eval-obs-at
  "Evaluates one observation's state (:pending | :falling | :landed) and Y."
  [obs progress drop-y fall-dur]
  (let [pt (m/clamp (double (or progress 0.0)) 0.0 1.0)
        fd (max 1e-4 (double (or fall-dur default-fall-dur)))
        t0 (:obs/arrive-t obs)
        t1 (+ t0 fd)
        ty (:obs/target-y obs)]
    (cond
      (<= pt t0) {:state :pending :y drop-y :alpha 0.0}
      (< pt t1) (let [u (ease-out-quad (/ (- pt t0) fd))]
                  {:state :falling :y (m/lerp drop-y ty u) :alpha u})
      :else {:state :landed :y ty :alpha 1.0})))

(defn eval-group-bins-at
  "Computes incremental landed bin counts & bar heights at progress in [0..1]."
  [group-draws n-bins progress fall-dur]
  (let [pt (m/clamp (double (or progress 0.0)) 0.0 1.0)
        fd (max 1e-4 (double (or fall-dur default-fall-dur)))
        uh (if-let [o (first group-draws)] (:obs/unit-h o) 0.02)
        cnts (reduce (fn [acc o]
                       (if (>= pt (+ (:obs/arrive-t o) fd))
                         (update acc (:obs/bin-idx o) inc)
                         acc))
                     (vec (repeat n-bins 0))
                     group-draws)]
    (mapv (fn [i]
            (let [c (nth cnts i)]
              {:bin/index i :bin/landed c :bin/height (* (double c) uh)}))
          (range n-bins))))

(defn- group-stack-contiguous?
  [draws]
  (every? (fn [bin-obs]
            (= (mapv :obs/stack-idx bin-obs)
               (vec (range (count bin-obs)))))
          (vals (group-by :obs/bin-idx draws))))

(defn- group-counts-match?
  [grp draws]
  (let [bins (:group/bins grp)
        by-bin (frequencies (map :obs/bin-idx draws))]
    (every? (fn [b]
              (= (:bin/count b) (get by-bin (:bin/index b) 0)))
            bins)))

(defn- group-tower-heights-match?
  [grp draws global-max-d]
  (let [bins (:group/bins grp)
        mh (get-in grp [:panel/bounds :panel/max-h] dist/max-h)
        uh (if-let [o (first draws)] (:obs/unit-h o) 0.0)]
    (every? (fn [b]
              (let [expected (* mh (/ (:bin/density b) (max 1e-6 global-max-d)))
                    actual (* (double (:bin/count b)) uh)]
                (<= (p/abs (- expected actual)) 1e-4)))
            bins)))

(defn- group-monotonic?
  [draws n-bins]
  (let [ps [0.0 0.25 0.5 0.75 1.0 1.1]
        snapshots (mapv #(mapv :bin/landed
                               (eval-group-bins-at draws n-bins % 0.05))
                        ps)]
    (every? true?
            (map (fn [a b] (every? true? (map <= a b)))
                 snapshots (rest snapshots)))))

(defn- slot-draws [by-slot grp]
  (get by-slot (or (:panel/slot-idx grp) 0) []))

(defn check-draw-invariants
  "Verifies permutation bijectivity, bin conservation, contiguous stacks,
   tower height parity with histograms, and monotonic fill."
  [groups all-draws global-max-d]
  (let [by-slot (group-by :obs/slot-idx all-draws)
        tot (reduce + 0 (map #(count (:group/samples %)) groups))]
    {:draw/total-obs (count all-draws)
     :draw/permutation-bijective? (= tot (count all-draws))
     :draw/counts-conserved?
     (every? #(group-counts-match? % (slot-draws by-slot %)) groups)
     :draw/stack-indices-contiguous?
     (every? #(group-stack-contiguous? (val %)) by-slot)
     :draw/tower-heights-match-histogram?
     (every? #(group-tower-heights-match? % (slot-draws by-slot %) global-max-d)
             groups)
     :draw/monotonic-accumulation?
     (every? #(group-monotonic? (slot-draws by-slot %) (count (:group/bins %)))
             groups)}))
