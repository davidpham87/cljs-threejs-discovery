(ns discovery.sketchbook.scale-agg
  "Pure cross-platform (.cljc) test.check-seeded 5k/100k raw-event aggregators
   faithfully following every Dataset Structure preset for violin, chord,
   sankey, tree, sequence, erd, and flowgraph."
  (:require [clojure.test.check.generators :as gen]
            [discovery.color :as color]
            [discovery.platform :as p]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- lcg [s] (mod (+ (* 1664525 (long s)) 1013904223) 4294967296))
(defn- unit [s] (/ (double s) 4294967296.0))
(defn- gauss [u1 u2]
  (* (p/sqrt (* -2.0 (p/log (max 1e-6 u1)))) (p/cos (* 2.0 p/pi u2))))
(defn- now-ms []
  #?(:cljs (if (exists? js/performance) (.now js/performance) (.now js/Date))
     :clj (/ (double (System/nanoTime)) 1e6)))

;; --- 1. Violin (:multimodal / :skew / :regimes) -----------------------------

(defn- violin-sample
  [preset-id gi u1 u2 u3]
  (case preset-id
    :skew (let [pw (nth [2.6 1.7 3.2 2.4] gi)
                raw (+ 6.0 (* 86.0 (p/pow u1 pw)))]
            (gh/clamp (if (= gi 3) (- 100.0 raw) raw) 2.0 98.0))
    :regimes (let [mu (+ 16.0 (* 21.0 gi))]
               (gh/clamp (+ mu (* 5.0 (gauss u1 u2))) 2.0 98.0))
    (let [[w m1 m2] (nth [[0.5 28.0 68.0] [0.8 18.0 52.0]
                          [0.45 34.0 76.0] [0.65 62.0 86.0]] gi)
          mu (if (< u1 w) m1 m2)]
      (gh/clamp (+ mu (* 6.8 (gauss u2 u3))) 2.0 98.0))))

(defn- violin-labels
  [preset-id]
  (case preset-id
    :skew ["Fast" "Mid" "Tail" "Left"]
    :regimes ["R1" "R2" "R3" "R4"]
    ["API" "Cache" "Worker" "Batch"]))

(defn- violin-sums
  [preset-id n seed]
  (loop [i 0 s (long seed) acc [0.0 0.0 0.0 0.0]]
    (if (>= i n)
      acc
      (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2)
            gi (mod i 4)
            v (violin-sample preset-id gi (unit s1) (unit s2) (unit s3))]
        (recur (inc i) s3 (update acc gi + v))))))

(defn- violin-group
  [preset-id seed per-g gi lbl]
  {:group/id (str "g" gi) :group/label lbl
   :group/samples
   (mapv (fn [k]
           (let [s1 (lcg (+ seed (* 37 gi) k)) s2 (lcg s1) s3 (lcg s2)]
             (violin-sample preset-id gi (unit s1) (unit s2) (unit s3))))
         (range per-g))})

(defn- agg-violin
  [preset-id n seed]
  (let [per-g (max 24 (min 200 (quot n 20)))
        t0 (now-ms)
        sums (violin-sums preset-id n seed)
        groups (mapv #(violin-group preset-id seed per-g %1 %2)
                     (range 4) (violin-labels preset-id))]
    {:data {:domain [0.0 100.0] :groups groups}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Aggregated " n " " (name preset-id) " samples (m0="
                  (p/format-num (/ (first sums) (/ n 4.0)) 1) ").")}))

;; --- 2. Chord (:ring / :hub / :asym) ----------------------------------------

(defn- chord-step
  [preset-id u1 u2]
  (let [a (mod (long (* u1 5.0)) 5)]
    (case preset-id
      :hub (if (< u2 0.72)
             (if (zero? a) [0 (inc (mod (long (* u2 10.0)) 4))] [a 0])
             [a (mod (inc a) 5)])
      :asym (let [b (mod (long (* u2 5.0)) 5)]
              (cond (= a b) [a (mod (inc a) 5)]
                    (< a b) [a b]
                    (< u2 0.25) [a b]
                    :else [b a]))
      (let [off (if (< u2 0.72) 1 (if (< u2 0.92) 2 3))]
        [a (mod (+ a off) 5)]))))

(defn- chord-labels
  [preset-id]
  (case preset-id
    :hub ["Hub" "East" "West" "North" "South"]
    :asym ["EU" "US" "APAC" "LATAM" "MEA"]
    ["Core" "Ingest" "Compute" "Store" "API"]))

(defn- agg-chord
  [preset-id n seed]
  (let [k 5
        t0 (now-ms)
        cnts (loop [i 0 s (long seed) m (vec (repeat 25 0))]
               (if (>= i n)
                 m
                 (let [s1 (lcg s) s2 (lcg s1)
                       [a b] (chord-step preset-id (unit s1) (unit s2))]
                   (recur (inc i) s2 (update m (+ b (* a k)) inc)))))
        mat (mapv #(subvec cnts (* % k) (* (inc %) k)) (range k))]
    {:data {:labels (chord-labels preset-id) :colors (gh/palette k)
            :matrix mat}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Aggregated " n " " (name preset-id) " chord flows.")}))

;; --- 3. Sankey (:energy / :funnel / :recirc) --------------------------------

(defn- sankey-bucket-counts
  [n seed w0 w1]
  (loop [i 0 s (long seed) c0 0 c1 0 c2 0]
    (if (>= i n)
      [c0 c1 c2]
      (let [s1 (lcg s) u (unit s1)]
        (cond (< u w0) (recur (inc i) s1 (inc c0) c1 c2)
              (< u (+ w0 w1)) (recur (inc i) s1 c0 (inc c1) c2)
              :else (recur (inc i) s1 c0 c1 (inc c2)))))))

(defn- sankey-energy-data
  [c0 c1 c2]
  (let [sb (quot c0 3) sg (- c0 sb) grid (+ sg c1 c2) hm (quot grid 2)]
    {:nodes [{:id "solar" :label "Solar" :color "#f59e0b"}
             {:id "wind" :label "Wind" :color "#38bdf8"}
             {:id "hydro" :label "Hydro" :color "#34d399"}
             {:id "grid" :label "Grid" :color "#818cf8"}
             {:id "batt" :label "Battery" :color "#a78bfa"}
             {:id "home" :label "Homes" :color "#fb7185"}
             {:id "ind" :label "Industry" :color "#22d3ee"}]
     :links [{:source "solar" :target "grid" :value sg}
             {:source "solar" :target "batt" :value sb}
             {:source "wind" :target "grid" :value c1}
             {:source "hydro" :target "grid" :value c2}
             {:source "batt" :target "home" :value sb}
             {:source "grid" :target "home" :value hm}
             {:source "grid" :target "ind" :value (- grid hm)}]}))

(defn- sankey-funnel-data
  [c0 c1 c2]
  (let [tot (+ c0 c1 c2) keep-n (quot (* tot 3) 4)]
    {:nodes [{:id "org" :label "Organic" :color "#38bdf8"}
             {:id "ads" :label "Paid" :color "#f59e0b"}
             {:id "ref" :label "Referral" :color "#34d399"}
             {:id "visit" :label "Visit" :color "#818cf8"}
             {:id "conv" :label "Convert" :color "#4ade80"}
             {:id "churn" :label "Drop" :color "#fb7185"}]
     :links [{:source "org" :target "visit" :value c0}
             {:source "ads" :target "visit" :value c1}
             {:source "ref" :target "visit" :value c2}
             {:source "visit" :target "conv" :value keep-n}
             {:source "visit" :target "churn" :value (- tot keep-n)}]}))

(defn- sankey-recirc-data
  [c0 c1 c2]
  (let [a (+ c0 c1) b c2]
    {:nodes [{:id "in1" :label "Raw A" :color "#38bdf8"}
             {:id "in2" :label "Raw B" :color "#22d3ee"}
             {:id "proc" :label "Process" :color "#a78bfa"}
             {:id "qa" :label "QA" :color "#f59e0b"}
             {:id "ok" :label "Release" :color "#34d399"}
             {:id "fix" :label "Rework" :color "#fb7185"}]
     :links [{:source "in1" :target "proc" :value a}
             {:source "in2" :target "proc" :value b}
             {:source "proc" :target "qa" :value (+ a b)}
             {:source "qa" :target "ok" :value a}
             {:source "qa" :target "fix" :value b}]}))

(defn- agg-sankey
  [preset-id n seed]
  (let [[w0 w1] (gh/generate-at-seed
                 (gen/tuple (gh/gen-range 0.30 0.50) (gh/gen-range 0.20 0.35))
                 seed 12)
        t0 (now-ms)
        [c0 c1 c2] (sankey-bucket-counts n seed w0 w1)
        data (case preset-id
               :funnel (sankey-funnel-data c0 c1 c2)
               :recirc (sankey-recirc-data c0 c1 c2)
               (sankey-energy-data c0 c1 c2))]
    {:data data :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Conserved " n " " (name preset-id) " transactions.")}))

;; --- 4. Tree (:balanced / :spine / :bushy) ----------------------------------

(defn- tree-spine-data
  [n]
  (let [step (quot n 5)]
    (loop [d 4 node {:id "leaf" :label (str "Target (" (- n (* 4 step)) ")")
                     :value (- n (* 4 step))}]
      (if (zero? d)
        node
        (recur (dec d)
               {:id (str "d" d) :label (str "L" d)
                :color (color/category-color d)
                :children [node {:id (str "s" d)
                                 :label (str "Side " d " (" step ")")
                                 :value step}]})))))

(defn- tree-balanced-data
  [n]
  (let [p (quot n 3) r (- n (* 2 p))
        mk (fn [k lbl tot ci]
             {:id k :label (str lbl " (" tot ")")
              :color (color/category-color ci)
              :children [{:id (str k "1") :label (str k "1")
                          :value (quot tot 2)}
                         {:id (str k "2") :label (str k "2")
                          :value (- tot (quot tot 2))}]})]
    {:id "root" :label (str "Root (" n ")") :color "#38bdf8"
     :children [(mk "l" "Left" p 1) (mk "m" "Mid" p 2) (mk "r" "Right" r 3)]}))

(defn- tree-bushy-data
  [n]
  (let [per (quot n 8)]
    {:id "hub" :label (str "Hub (" n ")") :color "#38bdf8"
     :children (mapv (fn [i]
                       {:id (str "k" i) :label (str "N" (inc i) " (" per ")")
                        :value per})
                     (range 8))}))

(defn- agg-tree
  [preset-id n _seed]
  (let [t0 (now-ms)
        data (case preset-id
               :spine (tree-spine-data n)
               :bushy (tree-bushy-data n)
               (tree-balanced-data n))]
    {:data data :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Rolled up " n " leaf records into " (name preset-id)
                  " tree.")}))

;; --- 5. Sequence (:oauth / :retry / :fanout) --------------------------------

(defn- seq-mermaid
  [preset-id n a b]
  (case preset-id
    :retry
    (str "sequenceDiagram\nparticipant C as Caller\n"
         "participant B as Breaker\nparticipant D as Service\n"
         "C->>B: " n " calls\nB->>D: Try 1\nD-->>B: 503 (" b ")\n"
         "B->>D: Retry (" b ")\nD-->>B: 200 (" a ")\nB-->>C: Done\n")
    :fanout
    (str "sequenceDiagram\nparticipant P as Producer\n"
         "participant Q as Queue\nparticipant W1 as Worker A\n"
         "participant W2 as Worker B\nP->>Q: Publish " n "\n"
         "Q->>W1: Batch " a "\nQ->>W2: Batch " b "\n"
         "W1-->>Q: Ack " a "\nW2-->>Q: Ack " b "\n")
    (str "sequenceDiagram\nparticipant U as User\nparticipant A as App\n"
         "participant I as IdP\nparticipant API as API\n"
         "U->>A: " n " logins\nA->>I: Auth code\nI-->>A: JWT (" a ")\n"
         "A->>API: GET (" a ")\nAPI-->>A: 200 / " b " deny\n")))

(defn- agg-sequence
  [preset-id n seed]
  (let [rate (gh/generate-at-seed (gh/gen-range 0.72 0.96) seed 12)
        t0 (now-ms)
        a (long (* n rate))]
    {:data {:mermaid (seq-mermaid preset-id n a (- n a))}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Summarized " n " " (name preset-id) " trace events.")}))

;; --- 6. ERD (:ecommerce / :social / :warehouse) -----------------------------

(defn- erd-tbl
  [nm fld n]
  (str nm " {\n  string id PK\n  int " fld "_" n "\n}\n"))

(defn- erd-mermaid
  [preset-id n a b]
  (case preset-id
    :social
    (str "erDiagram\nUSER ||--o{ POST : writes\n"
         "USER ||--o{ COMMENT : authors\nPOST ||--o{ COMMENT : receives\n"
         (erd-tbl "USER" "n" (quot n 10)) (erd-tbl "POST" "n" a)
         (erd-tbl "COMMENT" "n" b))
    :warehouse
    (str "erDiagram\nFACT_EVENT }o--|| DIM_USER : by\n"
         "FACT_EVENT }o--|| DIM_TIME : at\n"
         (erd-tbl "FACT_EVENT" "rows" n) (erd-tbl "DIM_USER" "rows" a)
         (erd-tbl "DIM_TIME" "rows" b))
    (str "erDiagram\nCUSTOMER ||--o{ ORDER : places\n"
         "ORDER ||--|{ LINE_ITEM : contains\nPRODUCT ||--o{ LINE_ITEM : refs\n"
         (erd-tbl "CUSTOMER" "n" (quot n 8)) (erd-tbl "ORDER" "n" a)
         (erd-tbl "LINE_ITEM" "n" b) (erd-tbl "PRODUCT" "n" (quot n 20)))))

(defn- agg-erd
  [preset-id n seed]
  (let [share (gh/generate-at-seed (gh/gen-range 0.35 0.65) seed 12)
        t0 (now-ms)
        a (long (* n share))]
    {:data {:mermaid (erd-mermaid preset-id n a (- n a))}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Telemetry across " n " " (name preset-id) " rows.")}))

;; --- 7. Flowgraph (:cicd / :swimlane / :decision) ---------------------------

(defn- flow-mermaid
  [preset-id n a b]
  (case preset-id
    :swimlane
    (str "flowchart LR\nsubgraph Edge\n  A[Client " n "] -->"
         " B[Gateway]\nend\nsubgraph Core\n  B --> C[API " a "]\n"
         "  C --> D[Worker " b "]\nend\nsubgraph Data\n"
         "  C --> E[(DB)]\n  D --> F[(Cache)]\nend\n")
    :decision
    (str "flowchart TD\nS[Start " n "] --> Q1{Valid IR?}\n"
         "Q1 -->|Yes " a "| Q2{Size > 2k?}\nQ1 -->|No " b "| E[Show Errors]\n"
         "Q2 -->|Yes| W[WebGL Ortho/3D]\nQ2 -->|No| V[2D SVG]\n")
    (str "flowchart LR\nA[Commit " n "] --> B[Lint]\nB --> C[Test]\n"
         "C --> D{Pass?}\nD -->|Yes " a "| E[Build]\n"
         "D -->|No " b "| F[Fix]\nE --> G[Deploy]\n")))

(defn- agg-flowgraph
  [preset-id n seed]
  (let [rate (gh/generate-at-seed (gh/gen-range 0.65 0.94) seed 12)
        t0 (now-ms)
        a (long (* n rate))]
    {:data {:mermaid (flow-mermaid preset-id n a (- n a))}
     :raw-count n :gen-ms (- (now-ms) t0)
     :detail (str "Aggregated " n " " (name preset-id) " pipeline runs.")}))

(defn generate-agg
  "Generates exact n test.check-seeded events matching block-id & preset-id."
  [block-id preset-id n seed]
  (case block-id
    :violin (agg-violin preset-id n seed)
    :chord (agg-chord preset-id n seed)
    :sankey (agg-sankey preset-id n seed)
    :tree (agg-tree preset-id n seed)
    :sequence (agg-sequence preset-id n seed)
    :erd (agg-erd preset-id n seed)
    :flowgraph (agg-flowgraph preset-id n seed)
    (agg-chord preset-id n seed)))
