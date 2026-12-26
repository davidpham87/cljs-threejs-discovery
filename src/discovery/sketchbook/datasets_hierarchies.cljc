(ns discovery.sketchbook.datasets-hierarchies
  "Structured test.check dataset generators for Wave 3 blocks:
   tree, treemap, circlepacking, and movingbubbles."
  (:require [clojure.test.check.generators :as gen]
            [discovery.color :as color]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- leaf [id label val] {:id id :label label :value (long val)})

(defn- branch
  [id label color-hex children]
  {:id id :label label :color color-hex :children (vec children)})

(defn- tree-balanced
  []
  (gen/fmap
   (fn [vals]
     (let [mk (fn [k i] (leaf (str k i) (str k i) (nth vals i)))]
       (branch "root" "Root" (color/category-color 0)
               [(branch "l" "Left" (color/category-color 1)
                        [(mk "a" 0) (mk "a" 1) (mk "a" 2)])
                (branch "m" "Mid" (color/category-color 2)
                        [(mk "b" 3) (mk "b" 4) (mk "b" 5)])
                (branch "r" "Right" (color/category-color 3)
                        [(mk "c" 6) (mk "c" 7)])])))
   (gen/vector (gen/choose 10 40) 8)))

(defn- tree-deep-spine
  []
  (gen/fmap
   (fn [depth]
     (loop [d (long depth) node (leaf "leaf" "Target" 18)]
       (if (zero? d)
         node
         (recur (dec d)
                (branch (str "d" d) (str "L" d) (color/category-color d)
                        [node (leaf (str "s" d) (str "Side " d) (+ 8 d))])))))
   (gen/choose 3 5)))

(defn- tree-bushy
  []
  (gen/fmap
   (fn [cnt]
     (branch "hub" "Hub" (color/category-color 0)
             (mapv #(leaf (str "k" %) (str "Node " (inc %)) (+ 10 (* 3 %)))
                   (range cnt))))
   (gen/choose 6 10)))

(defn- treemap-pareto
  []
  (gen/fmap
   (fn [[big rest-vals]]
     (branch "root" "Pareto" (color/category-color 0)
             [(branch "core" "Core" (color/category-color 1)
                      [(leaf "dom" "Dominant" big)
                       (leaf "sub" "Second" (quot big 2))])
              (branch "tail" "Long Tail" (color/category-color 2)
                      (vec (map-indexed
                            #(leaf (str "t" %1) (str "T" %1) %2) rest-vals)))]))
   (gen/tuple (gen/choose 55 85) (gen/vector (gen/choose 4 14) 5))))

(defn- treemap-quarters
  []
  (gen/fmap
   (fn [vs]
     (let [g (fn [gi lbl]
               (branch (str "q" gi) lbl (color/category-color gi)
                       [(leaf (str "q" gi "a") (str lbl " A")
                              (nth vs (* 2 gi)))
                        (leaf (str "q" gi "b") (str lbl " B")
                              (nth vs (inc (* 2 gi))))]))]
       (branch "root" "Balanced" "#38bdf8"
               [(g 0 "Q1") (g 1 "Q2") (g 2 "Q3") (g 3 "Q4")])))
   (gen/vector (gen/choose 18 28) 8)))

(defn- treemap-micro
  []
  (gen/fmap
   (fn [[a b c]]
     (branch "root" "Nested" "#818cf8"
             [(branch "g1" "Cluster A" "#38bdf8"
                      [(branch "g1a" "Sub A" "#22d3ee"
                               [(leaf "m1" "m1" a) (leaf "m2" "m2" b)])
                       (leaf "m3" "m3" c)])
              (branch "g2" "Cluster B" "#34d399"
                      [(leaf "m4" "m4" (+ a 4)) (leaf "m5" "m5" (+ b 6))
                       (leaf "m6" "m6" (+ c 2))])]))
   (gen/tuple (gen/choose 8 18) (gen/choose 6 16) (gen/choose 10 20))))

(defn- pack-continents
  []
  (gen/fmap
   (fn [vs]
     (branch "world" "Atlas" "#38bdf8"
             [(branch "eu" "Europe" "#38bdf8"
                      [(leaf "fr" "FR" (nth vs 0)) (leaf "de" "DE" (nth vs 1))
                       (leaf "ch" "CH" (nth vs 2))])
              (branch "as" "Asia" "#34d399"
                      [(leaf "jp" "JP" (nth vs 3)) (leaf "vn" "VN" (nth vs 4))
                       (leaf "kr" "KR" (nth vs 5))])
              (branch "am" "Americas" "#f59e0b"
                      [(leaf "us" "US" (nth vs 6))
                       (leaf "ca" "CA" (nth vs 7))])]))
   (gen/vector (gen/choose 12 34) 8)))

(defn- pack-orbital
  []
  (gen/fmap
   (fn [[core sats]]
     (branch "sys" "System" "#818cf8"
             (into [(leaf "sun" "Core" core)]
                   (map-indexed
                    (fn [i v] (leaf (str "p" i) (str "S" (inc i)) v))
                    sats))))
   (gen/tuple (gen/choose 48 72) (gen/vector (gen/choose 6 16) 7))))

(defn- pack-archipelago
  []
  (gen/fmap
   (fn [vs]
     (branch "sea" "Isles" "#22d3ee"
             (vec (map-indexed
                   #(leaf (str "i" %1) (str "I" (inc %1)) %2) vs))))
   (gen/vector (gen/choose 10 28) 9)))

(def ^:private bubble-states
  [{:id "idle" :label "Idle" :color "#94a3b8" :x 0.20 :y 0.72}
   {:id "plan" :label "Plan" :color "#38bdf8" :x 0.50 :y 0.80}
   {:id "work" :label "Work" :color "#a78bfa" :x 0.80 :y 0.70}
   {:id "qa" :label "Verify" :color "#34d399" :x 0.65 :y 0.26}
   {:id "done" :label "Done" :color "#f59e0b" :x 0.34 :y 0.26}])

(defn- funnel-events
  [i d]
  (let [ent (str "e" i)
        t1 (int d)
        t2 (+ t1 18)
        t3 (+ t2 18)]
    [{:entity ent :state "idle" :time 0}
     {:entity ent :state "plan" :time t1}
     {:entity ent :state "work" :time t2}
     {:entity ent :state "qa" :time t3}
     {:entity ent :state "done" :time (min 98 (+ t3 16))}]))

(defn- bubbles-funnel
  []
  (gen/fmap
   (fn [delays]
     {:states bubble-states
      :events (vec (mapcat funnel-events (range 8) delays))})
   (gen/vector (gen/choose 8 36) 8)))

(defn- cyclic-events
  [i off]
  (let [st-ids ["idle" "plan" "work" "qa" "done"]]
    (map-indexed
     (fn [k t]
       {:entity (str "c" i) :state (nth st-ids (mod (+ k off) 5)) :time t})
     [0 25 50 75 95])))

(defn- bubbles-cyclic
  []
  (gen/fmap
   (fn [offsets]
     {:states bubble-states
      :events (vec (mapcat cyclic-events (range 8) offsets))})
   (gen/vector (gen/choose 0 4) 8)))

(defn- burst-events
  [split-t i]
  (let [ent (str "b" i)]
    [{:entity ent :state "idle" :time 0}
     {:entity ent :state (if (even? i) "work" "qa") :time split-t}
     {:entity ent :state "done" :time (min 98 (+ split-t 30))}]))

(defn- bubbles-burst
  []
  (gen/fmap
   (fn [split-t]
     {:states bubble-states
      :events (vec (mapcat #(burst-events split-t %) (range 10)))})
   (gen/choose 20 55)))

(def presets-by-block
  "Map from Wave 3 block-id keyword to vector of 3 test.check presets."
  {:tree
   [(gh/make-preset :balanced "Balanced Tree"
                    "Three symmetric subtrees with leaf weights."
                    tree-balanced)
    (gh/make-preset :spine "Deep Spine"
                    "Tall chain with side leaves (depth 3-5)."
                    tree-deep-spine)
    (gh/make-preset :bushy "Bushy Fan-Out"
                    "Shallow wide hub (6-10 leaves)."
                    tree-bushy)]
   :treemap
   [(gh/make-preset :pareto "Power-Law Pareto"
                    "One dominant tile plus long tail."
                    treemap-pareto)
    (gh/make-preset :quarters "Balanced Quarters"
                    "Four evenly sized nested quadrants."
                    treemap-quarters)
    (gh/make-preset :micro "Nested Micro-Leaves"
                    "3-level hierarchy showing containment."
                    treemap-micro)]
   :circlepacking
   [(gh/make-preset :continents "Continental Clusters"
                    "Three nested geographic regions."
                    pack-continents)
    (gh/make-preset :orbital "Orbital Satellites"
                    "Large center circle ringed by moons."
                    pack-orbital)
    (gh/make-preset :archipelago "Flat Archipelago"
                    "Uniform single-level packed discs."
                    pack-archipelago)]
   :movingbubbles
   [(gh/make-preset :funnel "Funnel Cascade"
                    "Entities flowing Idle->Plan->Work->Verify->Done."
                    bubbles-funnel)
    (gh/make-preset :cyclic "Cyclic Shift"
                    "Round-robin state rotations over time."
                    bubbles-cyclic)
    (gh/make-preset :burst "Burst Migration"
                    "Simultaneous split into two target states."
                    bubbles-burst)]})
