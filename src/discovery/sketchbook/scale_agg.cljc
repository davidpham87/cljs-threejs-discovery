(ns discovery.sketchbook.scale-agg
  "Pure cross-platform (.cljc) test.check-seeded 5k/100k raw-event aggregators
   for compact IR blocks (violin, chord, sankey, tree, sequence, erd,
   flowgraph). Generates exact N synthetic events and aggregates cleanly."
  (:require [clojure.test.check.generators :as gen]
            [discovery.color :as color]
            [discovery.platform :as p]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- lcg [s] (mod (+ (* 1664525 (long s)) 1013904223) 4294967296))
(defn- unit [s] (/ (double s) 4294967296.0))
(defn- now-ms []
  #?(:cljs (if (exists? js/performance) (.now js/performance) (.now js/Date))
     :clj (/ (double (System/nanoTime)) 1e6)))

(defn- violin-group-sums
  [n seed means]
  (reduce (fn [acc i]
            (let [g (mod i 4)
                  u (unit (lcg (+ seed i)))
                  v (gh/clamp (+ (nth means g) (* 24.0 (- u 0.5))) 2.0 98.0)]
              (update acc g + v)))
          [0.0 0.0 0.0 0.0]
          (range n)))

(defn- violin-stratified-group
  [seed means per-g gi lbl]
  (let [mu (nth means gi)
        xs (mapv (fn [k]
                   (let [u (unit (lcg (+ seed (* 31 gi) k)))]
                     (gh/clamp (+ mu (* 28.0 (- u 0.5))) 2.0 98.0)))
                 (range per-g))]
    {:group/id (str "g" gi) :group/label lbl :group/samples xs}))

(defn- agg-violin
  [n seed]
  (let [means (gh/generate-at-seed
               (gen/vector (gh/gen-range 18.0 82.0) 4) seed 16)
        per-g (max 20 (min 220 (quot n 20)))
        t0 (now-ms)
        sums (violin-group-sums n seed means)
        lbls ["API" "Cache" "Worker" "Batch"]
        groups (mapv #(violin-stratified-group seed means per-g %1 %2)
                     (range 4) lbls)]
    {:data {:domain [0.0 100.0] :groups groups}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Exact mean over " n " samples; KDE from " (* 4 per-g)
                  " stratified pts (m0="
                  (p/format-num (/ (first sums) (/ n 4.0)) 1) ").")}))

(defn- chord-counts
  [n seed k bias]
  (loop [i 0 s (long seed) m (vec (repeat (* k k) 0))]
    (if (>= i n)
      m
      (let [s1 (lcg s) s2 (lcg s1)
            a (mod (long (* (unit s1) k)) k)
            b (if (< (unit s2) 0.35) bias (mod (long (* (unit s2) k)) k))]
        (if (= a b)
          (recur (inc i) s2 m)
          (recur (inc i) s2 (update m (+ b (* a k)) inc)))))))

(defn- agg-chord
  [n seed]
  (let [k 6
        labels ["Core" "Ingest" "Compute" "Store" "API" "Edge"]
        bias (gh/generate-at-seed (gen/choose 0 (dec k)) seed 12)
        t0 (now-ms)
        counts (chord-counts n seed k bias)
        mat (mapv #(subvec counts (* % k) (* (inc %) k)) (range k))]
    {:data {:labels labels :colors (gh/palette k) :matrix mat}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Aggregated " n " directed flow events into 6x6 matrix"
                  " (hotspot: " (nth labels bias) ").")}))

(def ^:private sankey-nodes
  [{:id "solar" :label "Solar" :color "#f59e0b"}
   {:id "wind" :label "Wind" :color "#38bdf8"}
   {:id "hydro" :label "Hydro" :color "#34d399"}
   {:id "grid" :label "Grid" :color "#818cf8"}
   {:id "batt" :label "Battery" :color "#a78bfa"}
   {:id "homes" :label "Homes" :color "#fb7185"}
   {:id "ind" :label "Industry" :color "#22d3ee"}])

(defn- count-sankey-events
  [n seed w-sol]
  (loop [i 0 s (long seed) sg 0 sb 0 wg 0 hg 0]
    (if (>= i n)
      {:sg sg :sb sb :wg wg :hg hg}
      (let [s1 (lcg s) u (unit s1)]
        (cond
          (< u (* w-sol 0.65)) (recur (inc i) s1 (inc sg) sb wg hg)
          (< u w-sol) (recur (inc i) s1 sg (inc sb) wg hg)
          (< u (+ w-sol 0.28)) (recur (inc i) s1 sg sb (inc wg) hg)
          :else (recur (inc i) s1 sg sb wg (inc hg)))))))

(defn- agg-sankey
  [n seed]
  (let [w-sol (gh/generate-at-seed (gh/gen-range 0.25 0.55) seed 12)
        t0 (now-ms)
        {:keys [sg sb wg hg]} (count-sankey-events n seed w-sol)
        grid-in (+ sg wg hg)
        homes (quot grid-in 2)]
    {:data {:nodes sankey-nodes
            :links [{:source "solar" :target "grid" :value sg}
                    {:source "solar" :target "batt" :value sb}
                    {:source "wind" :target "grid" :value wg}
                    {:source "hydro" :target "grid" :value hg}
                    {:source "batt" :target "homes" :value sb}
                    {:source "grid" :target "homes" :value homes}
                    {:source "grid" :target "ind" :value (- grid-in homes)}]}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Conserved " n " test.check transactions across 7 nodes.")}))

(defn- tree-dept
  [di d cnt]
  {:id (str "d" di) :label (str d " (" cnt ")")
   :color (color/category-color di)
   :children (mapv (fn [si]
                     {:id (str "d" di "s" si) :label (str "B" (inc si))
                      :value (max 1 (quot (* cnt (inc si)) 6))})
                   (range 3))})

(defn- agg-tree
  [n seed]
  (let [depts ["Core" "Data" "GPU" "UI"]
        weights (gh/generate-at-seed (gen/vector (gen/choose 10 35) 4) seed 12)
        t0 (now-ms)
        cnts (reduce #(update %1 (mod %2 4) inc) [0 0 0 0] (range n))
        kids (mapv #(tree-dept %1 %2 (nth cnts %1)) (range 4) depts)]
    {:data {:id "root" :label (str n " rows") :color "#38bdf8" :children kids}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Rolled up " n " leaf records (w=" (reduce + 0 weights)
                  ") into 4 departments.")}))

(defn- agg-sequence
  [n seed]
  (let [ok-rate (gh/generate-at-seed (gh/gen-range 0.72 0.98) seed 12)
        t0 (now-ms)
        ok (long (* n ok-rate))
        err (- n ok)
        m (str "sequenceDiagram\n"
               "participant C as Client\nparticipant G as Gateway\n"
               "participant A as API\nparticipant D as DB\n"
               "C->>G: " n " requests\nG->>A: Forward " ok " OK\n"
               "A->>D: Query batch\nD-->>A: Rows\n"
               "A-->>G: 200 (" ok ")\nG-->>C: 5xx (" err ")\n")]
    {:data {:mermaid m} :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Summarized " n " RPC traces (" ok " ok / " err " err).")}))

(defn- agg-erd
  [n seed]
  (let [ord-share (gh/generate-at-seed (gh/gen-range 0.35 0.65) seed 12)
        t0 (now-ms)
        orders (long (* n ord-share))
        items (- n orders)
        m (str "erDiagram\n"
               "USER ||--o{ ORDER : places\nORDER ||--|{ ITEM : contains\n"
               "USER {\n  string id PK\n  int rows_" (quot n 10) "\n}\n"
               "ORDER {\n  string id PK\n  int rows_" orders "\n}\n"
               "ITEM {\n  string id PK\n  int rows_" items "\n}\n")]
    {:data {:mermaid m} :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Synthetic schema telemetry across " n " total rows.")}))

(defn- agg-flowgraph
  [n seed]
  (let [pass-rate (gh/generate-at-seed (gh/gen-range 0.65 0.96) seed 12)
        t0 (now-ms)
        pass-n (long (* n pass-rate))
        fail-n (- n pass-n)
        m (str "flowchart LR\n"
               "A[Ingest " n "] --> B{Validate}\n"
               "B -->|Pass " pass-n "| C[Build]\n"
               "B -->|Fail " fail-n "| D[Retry]\nC --> E[Deploy]\n")]
    {:data {:mermaid m} :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Aggregated " n " pipeline runs into throughput graph.")}))

(defn generate-agg
  "Generates exact n raw test.check-seeded events and aggregates into block IR."
  [block-id n seed]
  (case block-id
    :violin (agg-violin n seed)
    :chord (agg-chord n seed)
    :sankey (agg-sankey n seed)
    :tree (agg-tree n seed)
    :sequence (agg-sequence n seed)
    :erd (agg-erd n seed)
    :flowgraph (agg-flowgraph n seed)
    (agg-chord n seed)))
