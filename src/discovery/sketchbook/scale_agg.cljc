(ns discovery.sketchbook.scale-agg
  "Pure cross-platform (.cljc) test.check-seeded 5k/100k raw-event aggregators
   whose structural complexity (cohorts, chord groups, sankey stages/nodes,
   ERD tables) grows monotonically with sample size n."
  (:require [clojure.string :as str]
            [clojure.test.check.generators :as gen]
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

(defn- scale-t
  [n]
  (gh/clamp (/ (- (p/log (max 1000.0 (double n))) (p/log 5000.0))
               (- (p/log 100000.0) (p/log 5000.0)))
            0.0 1.0))

(defn- lerp-int [lo hi t] (long (p/round (+ lo (* t (- hi lo))))))

;; --- 1. Violin (:multimodal / :skew / :regimes) -----------------------------

(defn- violin-sample
  [preset-id gi k u1 u2 u3]
  (let [frac (/ (double gi) (double (max 1 (dec k))))]
    (case preset-id
      :skew (let [pw (+ 1.5 (* 2.1 frac))
                  raw (+ 6.0 (* 86.0 (p/pow u1 pw)))]
              (gh/clamp (if (>= gi (quot (* 3 k) 4)) (- 100.0 raw) raw)
                        2.0 98.0))
      :regimes (let [mu (+ 12.0 (* 76.0 frac))
                     sig (max 2.8 (/ 26.0 (double k)))]
                 (gh/clamp (+ mu (* sig (gauss u1 u2))) 2.0 98.0))
      (let [w (+ 0.35 (* 0.40 (mod (* 0.37 (inc gi)) 1.0)))
            m1 (+ 18.0 (* 36.0 frac))
            m2 (+ 48.0 (* 38.0 (- 1.0 frac)))
            mu (if (< u1 w) m1 m2)]
        (gh/clamp (+ mu (* 5.8 (gauss u2 u3))) 2.0 98.0)))))

(def ^:private violin-base-names
  ["API" "Cache" "Worker" "Batch" "Ingest"
   "Auth" "Search" "Stream" "Edge" "Core"])

(defn- violin-labels
  [preset-id k]
  (case preset-id
    :skew (mapv #(str (if (>= % (quot (* 3 k) 4)) "L" "S") (inc %)) (range k))
    :regimes (mapv #(str "R" (inc %)) (range k))
    (mapv #(nth violin-base-names (mod % (count violin-base-names)))
          (range k))))

(defn- violin-sums
  [preset-id n k seed]
  (loop [i 0 s (long seed) acc (vec (repeat k 0.0))]
    (if (>= i n)
      acc
      (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2)
            gi (mod i k)
            v (violin-sample preset-id gi k (unit s1) (unit s2) (unit s3))]
        (recur (inc i) s3 (update acc gi + v))))))

(defn- violin-group
  [preset-id seed per-g k gi lbl]
  {:group/id (str "g" gi) :group/label lbl
   :group/samples
   (mapv (fn [j]
           (let [s1 (lcg (+ seed (* 37 gi) j)) s2 (lcg s1) s3 (lcg s2)]
             (violin-sample preset-id gi k (unit s1) (unit s2) (unit s3))))
         (range per-g))})

(defn- agg-violin
  [preset-id n seed]
  (let [k (lerp-int 6 10 (scale-t n))
        per-g (max 24 (min 180 (quot n (* 5 k))))
        t0 (now-ms)
        sums (violin-sums preset-id n k seed)
        groups (mapv #(violin-group preset-id seed per-g k %1 %2)
                     (range k) (violin-labels preset-id k))
        lbl (str k " cohorts")]
    {:data {:domain [0.0 100.0] :groups groups}
     :raw-count n :gen-ms (- (now-ms) t0)
     :complexity k :complexity-label lbl
     :detail (str "Aggregated " n " " (name preset-id) " samples across " lbl
                  " (m0=" (p/format-num (/ (first sums) (/ (double n) k)) 1)
                  ").")}))

;; --- 2. Chord (:ring / :hub / :asym) ----------------------------------------

(defn- chord-step
  [preset-id k u1 u2]
  (let [a (mod (long (* u1 (double k))) k)]
    (case preset-id
      :hub (if (< u2 0.72)
             (if (zero? a)
               [0 (inc (mod (long (* u2 (double (* 2 (dec k))))) (dec k)))]
               [a 0])
             [a (mod (inc a) k)])
      :asym (let [b (mod (long (* u2 (double k))) k)]
              (cond (= a b) [a (mod (inc a) k)]
                    (< a b) [a b]
                    (< u2 0.25) [a b]
                    :else [b a]))
      (let [off (if (< u2 0.68) 1 (if (< u2 0.90) 2 3))]
        [a (mod (+ a off) k)]))))

(def ^:private chord-name-pool
  {:hub ["Hub" "North" "NE" "East" "SE" "South"
         "SW" "West" "NW" "Core" "Edge" "Relay"]
   :asym ["EU" "US" "APAC" "LATAM" "MEA" "UK"
          "JP" "IN" "BR" "CA" "AU" "SG"]
   :ring ["Core" "Ingest" "Parse" "Route" "Compute" "Cache"
          "Store" "Index" "Query" "Serve" "Audit" "API"]})

(defn- chord-labels
  [preset-id k]
  (let [pool (get chord-name-pool preset-id (:ring chord-name-pool))]
    (vec (take k pool))))

(defn- agg-chord
  [preset-id n seed]
  (let [k (lerp-int 8 12 (scale-t n))
        t0 (now-ms)
        cnts (loop [i 0 s (long seed) m (vec (repeat (* k k) 0))]
               (if (>= i n)
                 m
                 (let [s1 (lcg s) s2 (lcg s1)
                       [a b] (chord-step preset-id k (unit s1) (unit s2))]
                   (recur (inc i) s2 (update m (+ b (* a k)) inc)))))
        mat (mapv #(subvec cnts (* % k) (* (inc %) k)) (range k))
        lbl (str k " groups")]
    {:data {:labels (chord-labels preset-id k) :colors (gh/palette k)
            :matrix mat}
     :raw-count n :gen-ms (- (now-ms) t0)
     :complexity k :complexity-label lbl
     :detail (str "Aggregated " n " " (name preset-id) " chord flows across "
                  lbl ".")}))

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

(defn- split-flow
  [total weights]
  (let [m (count weights)
        w-sum (reduce + 0.0 weights)]
    (loop [idx 0 rem-v total out []]
      (if (= idx (dec m))
        (conj out (max 1 rem-v))
        (let [share (max 1 (min (- rem-v (- m idx 1))
                                (long (* total (/ (nth weights idx) w-sum)))))]
          (recur (inc idx) (- rem-v share) (conj out share)))))))

(def ^:private sankey-catalog
  {:funnel
   {:lo [[["org" "Organic"] ["ads" "Paid"] ["ref" "Referral"]]
         [["land" "Landing"] ["sign" "Signup"]]
         [["act" "Activate"] ["trial" "Trial"]]
         [["conv" "Convert"] ["ret" "Retain"] ["drop" "Drop"]]]
    :hi [[["org" "Organic"] ["ads" "Paid"] ["ref" "Referral"]]
         [["land" "Landing"] ["sign" "Signup"] ["promo" "Promo"]]
         [["act" "Activate"] ["trial" "Trial"] ["demo" "Demo"]]
         [["qual" "Qualified"] ["nurt" "Nurture"]]
         [["conv" "Convert"] ["ret" "Retain"] ["drop" "Drop"]]]}
   :recirc
   {:lo [[["in1" "Raw A"] ["in2" "Raw B"] ["in3" "Raw C"]]
         [["ing" "Ingest"] ["prs" "Parse"]]
         [["qa" "QA"] ["aud" "Audit"]]
         [["rel" "Release"] ["arc" "Archive"] ["fix" "Rework"]]]
    :hi [[["in1" "Raw A"] ["in2" "Raw B"] ["in3" "Raw C"]]
         [["ing" "Ingest"] ["prs" "Parse"] ["flt" "Filter"]]
         [["trn" "Transform"] ["enr" "Enrich"] ["val" "Validate"]]
         [["qa" "QA"] ["aud" "Audit"]]
         [["rel" "Release"] ["arc" "Archive"] ["fix" "Rework"]]]}
   :energy
   {:lo [[["sol" "Solar"] ["wnd" "Wind"] ["hyd" "Hydro"]]
         [["sub" "Substation"] ["bat" "Battery"]]
         [["grd" "Main Grid"] ["mic" "Microgrid"]]
         [["hm" "Homes"] ["ind" "Industry"] ["trn" "Transit"]]]
    :hi [[["sol" "Solar"] ["wnd" "Wind"] ["hyd" "Hydro"]]
         [["sub" "Substation"] ["bat" "Battery"] ["pum" "Pumped"]]
         [["grd" "Main Grid"] ["mic" "Microgrid"] ["dc" "HVDC"]]
         [["dst" "Distribute"] ["bal" "Balance"]]
         [["hm" "Homes"] ["ind" "Industry"] ["trn" "Transit"]]]}})

(defn- sankey-stages-spec
  [preset-id hi?]
  (get-in sankey-catalog [(if (contains? sankey-catalog preset-id)
                            preset-id :energy)
                          (if hi? :hi :lo)]))

(defn- stage-weights
  [preset-id src-idx n-dst]
  (case preset-id
    :funnel (mapv #(+ 0.15 (/ 1.0 (double (+ 1 % (mod src-idx 2)))))
                  (range n-dst))
    :recirc (mapv #(+ 0.25 (if (= % (mod src-idx n-dst)) 0.65 0.20))
                  (range n-dst))
    (mapv #(+ 0.20 (if (zero? (mod (+ src-idx %) n-dst)) 0.80 0.25))
          (range n-dst))))

(defn- connect-stage
  [preset-id src-vals dst-ids]
  (let [links (vec (for [[si [sid sval]] (map-indexed vector src-vals)
                         :let [ws (stage-weights preset-id si (count dst-ids))
                               parts (split-flow sval ws)]
                         [di did] (map-indexed vector dst-ids)]
                     {:source sid :target did :value (nth parts di)}))
        totals (reduce (fn [m {:keys [target value]}]
                         (update m target (fnil + 0) value))
                       {} links)]
    [links (mapv (fn [did] [did (get totals did 1)]) dst-ids)]))

(defn- build-sankey-dag
  [preset-id stages c0 c1 c2]
  (let [nodes (vec (map-indexed
                    (fn [i [id lbl]]
                      {:id id :label lbl :color (color/category-color i)})
                    (apply concat stages)))
        init-vals (mapv (fn [[id _] v] [id (max 1 v)])
                        (first stages) [c0 c1 c2])]
    (loop [cur init-vals rest-s (next stages) all-links []]
      (if-not rest-s
        {:nodes nodes :links all-links}
        (let [dst-ids (mapv first (first rest-s))
              [ls nxt] (connect-stage preset-id cur dst-ids)]
          (recur nxt (next rest-s) (into all-links ls)))))))

(defn- agg-sankey
  [preset-id n seed]
  (let [[w0 w1] (gh/generate-at-seed
                 (gen/tuple (gh/gen-range 0.30 0.50) (gh/gen-range 0.20 0.35))
                 seed 12)
        hi? (>= n 50000)
        t0 (now-ms)
        [c0 c1 c2] (sankey-bucket-counts n seed w0 w1)
        stages (sankey-stages-spec preset-id hi?)
        data (build-sankey-dag preset-id stages c0 c1 c2)
        n-nodes (count (:nodes data))
        lbl (str (count stages) " stages · " n-nodes " nodes")]
    {:data data :raw-count n :gen-ms (- (now-ms) t0)
     :complexity n-nodes :complexity-label lbl
     :detail (str "Conserved " n " " (name preset-id) " transactions ("
                  lbl ").")}))

;; --- 4. ERD (:ecommerce / :social / :warehouse) -----------------------------

(def ^:private erd-catalog
  {:social
   {:tables ["USER" "POST" "COMMENT" "LIKE" "FOLLOW" "MEDIA" "TAG" "ALERT"]
    :rels ["USER ||--o{ POST : writes"
           "POST ||--o{ COMMENT : receives"
           "POST ||--o{ LIKE : earns"
           "USER ||--o{ FOLLOW : follows"
           "POST ||--o{ MEDIA : embeds"
           "POST }o--o{ TAG : tagged"
           "USER ||--o{ ALERT : gets"]}
   :warehouse
   {:tables ["FACT_EVENT" "DIM_USER" "DIM_TIME" "DIM_GEO" "DIM_DEVICE"
             "DIM_CAMPAIGN" "DIM_CHANNEL" "AGG_DAILY"]
    :rels ["FACT_EVENT }o--|| DIM_USER : by"
           "FACT_EVENT }o--|| DIM_TIME : at"
           "FACT_EVENT }o--|| DIM_GEO : in"
           "FACT_EVENT }o--|| DIM_DEVICE : via"
           "FACT_EVENT }o--|| DIM_CAMPAIGN : from"
           "DIM_CAMPAIGN }o--|| DIM_CHANNEL : uses"
           "AGG_DAILY }o--|| DIM_TIME : rolls"]}
   :ecommerce
   {:tables ["CUSTOMER" "ORDER" "LINE_ITEM" "PRODUCT" "PAYMENT"
             "CATEGORY" "WAREHOUSE" "SHIPMENT"]
    :rels ["CUSTOMER ||--o{ ORDER : places"
           "ORDER ||--|{ LINE_ITEM : contains"
           "PRODUCT ||--o{ LINE_ITEM : refs"
           "ORDER ||--o{ PAYMENT : settles"
           "CATEGORY ||--o{ PRODUCT : groups"
           "WAREHOUSE ||--o{ SHIPMENT : ships"
           "ORDER ||--o{ SHIPMENT : fulfills"]}})

(defn- erd-spec
  [preset-id hi?]
  (let [entry (get erd-catalog preset-id (:ecommerce erd-catalog))]
    {:tables (take (if hi? 8 5) (:tables entry))
     :rels (take (if hi? 7 4) (:rels entry))}))

(defn- erd-tbl-str
  [idx nm n a b]
  (let [rows (max 1 (case (mod idx 3) 0 (quot n (+ 4 idx)) 1 a b))]
    (str nm " {\n  string id PK\n  int rows_" rows "\n}\n")))

(defn- agg-erd
  [preset-id n seed]
  (let [share (gh/generate-at-seed (gh/gen-range 0.35 0.65) seed 12)
        hi? (>= n 50000)
        t0 (now-ms)
        a (long (* n share))
        b (- n a)
        {:keys [tables rels]} (erd-spec preset-id hi?)
        n-tbl (count tables)
        lbl (str n-tbl " tables")
        mermaid (str "erDiagram\n"
                     (str/join "\n" rels) "\n"
                     (apply str (map-indexed #(erd-tbl-str %1 %2 n a b)
                                             tables)))]
    {:data {:mermaid mermaid} :raw-count n :gen-ms (- (now-ms) t0)
     :complexity n-tbl :complexity-label lbl
     :detail (str "Telemetry across " n " " (name preset-id) " rows ("
                  lbl ").")}))

(defn generate-agg
  "Generates n test.check-seeded events with n-scaled schema/group complexity."
  [block-id preset-id n seed]
  (case block-id
    :violin (agg-violin preset-id n seed)
    :chord (agg-chord preset-id n seed)
    :sankey (agg-sankey preset-id n seed)
    :erd (agg-erd preset-id n seed)
    (agg-chord preset-id n seed)))
