(ns discovery.e2e-parity-test
  "M6 Global E2E Dual-Target Parity, Seeded PBT, and Performance Smoke Suite.
   Exercises all 20 registered catalog blocks across canonical IR, 2D SVG,
   :r3f-2d, and :r3f-3d render plans."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.catalog :as catalog]
            [discovery.blocks.d3graph :as d3graph]
            [discovery.blocks.sankey :as sankey]
            [discovery.blocks.scatter :as scatter]
            [discovery.blocks.treemap :as treemap]
            [discovery.ir :as ir]
            [discovery.pbt :as pbt]
            [discovery.platform :as p]
            [discovery.render.r3f-ir :as r3f-ir]
            [discovery.render.svg :as svg]))

(defn- now-ms
  []
  (if (and (exists? js/performance) (.-now js/performance))
    (.now js/performance)
    (js/Date.now)))

(defn- approx=
  [a b eps]
  (<= (p/abs (- (double a) (double b))) (double eps)))

(defn- bounds-approx?
  [a b eps]
  (every? (fn [k]
            (and (contains? a k)
                 (contains? b k)
                 (approx= (get a k) (get b k) eps)))
          [:min-x :max-x :min-y :max-y :min-z :max-z]))

(defn- check-ir-flags
  [label rep]
  (is (:valid? rep) (str label " valid? errors: " (:errors rep)))
  (is (:valid-structure? rep) (str label " valid-structure?"))
  (is (:finite-coords? rep) (str label " finite-coords?"))
  (is (:in-unit-bounds? rep) (str label " in-unit-bounds?"))
  (is (:non-negative-sizes? rep) (str label " non-negative-sizes?"))
  (is (:unique-ids? rep) (str label " unique-ids?"))
  (is (:known-kinds? rep) (str label " known-kinds?"))
  (is (:required-pos? rep) (str label " required-pos?")))

(defn- finite-vec?
  [v]
  (and (sequential? v) (every? p/finite? v)))

(defn- plan-coords-finite?
  [plan]
  (let [pts (get-in plan [:batches :points])]
    (every? (fn [pt]
              (and (finite-vec? (:pos pt))
                   (p/finite? (:r pt))))
            pts)))

(defn- plan-2d-flat-z?
  [plan]
  (let [pts (get-in plan [:batches :points])]
    (every? (fn [pt] (= 0.0 (nth (:pos pt) 2))) pts)))

(defn- assert-svg-parity
  [label plot-ir ir-ids ir-cnt]
  (let [svg-tree (svg/render-ir plot-ir {:y-flip? true :background "#000"})
        s-stats (svg/svg-stats svg-tree)
        xml-s (svg/hiccup->svg-str svg-tree)]
    (is (str/starts-with? xml-s "<svg") (str label " svg root tag"))
    (is (not (str/includes? xml-s "NaN")) (str label " svg no NaN"))
    (is (not (str/includes? xml-s "Infinity")) (str label " svg no Infinity"))
    (is (= ir-cnt (:mark-count s-stats)) (str label " svg count"))
    (is (= ir-ids (:mark-ids s-stats)) (str label " svg ids"))))

(defn- assert-plan-parity
  [label tag plot-ir engine ir-ids ir-cnt ir-b]
  (let [plan (r3f-ir/ir->render-plan plot-ir {:engine engine})]
    (is (= ir-cnt (:mark-count plan)) (str label " " tag " count"))
    (is (= ir-ids (:mark-ids plan)) (str label " " tag " ids"))
    (is (bounds-approx? ir-b (:bounds plan) 1e-9)
        (str label " " tag " bounds"))
    (is (plan-coords-finite? plan) (str label " " tag " finite pts"))
    (when (= engine :r3f-2d)
      (is (plan-2d-flat-z? plan) (str label " r3f-2d zero z")))))

(defn- assert-parity-for-ir
  [label plot-ir]
  (let [rep (ir/validate-ir plot-ir)
        ir-ids (set (map ir/canonical-id (ir/ir-mark-ids plot-ir)))
        ir-cnt (ir/ir-mark-count plot-ir)
        ir-b (ir/ir-bounds plot-ir)]
    (check-ir-flags label rep)
    (is (pos? ir-cnt) (str label " positive mark count"))
    (assert-svg-parity label plot-ir ir-ids ir-cnt)
    (assert-plan-parity label "r3f-2d" plot-ir :r3f-2d ir-ids ir-cnt ir-b)
    (assert-plan-parity label "r3f-3d" plot-ir :r3f-3d ir-ids ir-cnt ir-b)))

(deftest all-20-blocks-dual-target-parity-test
  (testing "catalog registers exactly 20 unique blocks"
    (let [ids (mapv :block/id catalog/blocks)]
      (is (= 20 (count catalog/blocks)))
      (is (= 20 (count (distinct ids))))
      (is (= ids catalog/block-ids))))
  (testing "all 20 blocks are deterministic and match across IR/SVG/2D/3D"
    (doseq [bid catalog/block-ids]
      (let [ir-a (catalog/build-default bid)
            ir-b (catalog/build-default bid)]
        (is (= ir-a ir-b) (str bid " deterministic build-default"))
        (assert-parity-for-ir (name bid) ir-a)))))

(defn- valid-ir-and-deterministic?
  [build-fn input]
  (let [ir-a (build-fn input)
        ir-b (build-fn input)
        rep (ir/validate-ir ir-a)]
    (and (= ir-a ir-b)
         (:valid? rep)
         (:finite-coords? rep)
         (:in-unit-bounds? rep)
         (:non-negative-sizes? rep)
         (:unique-ids? rep)
         (:known-kinds? rep))))

(defn- gen-scatter-pt
  [r]
  (let [[r1 x] (pbt/gen-double r -40.0 40.0)
        [r2 y] (pbt/gen-double r1 -40.0 40.0)
        [r3 z] (pbt/gen-double r2 0.0 1.0)
        [r4 sz] (pbt/gen-double r3 0.005 0.03)
        [r5 shp] (pbt/gen-element r4 [:circle :square :triangle :diamond])]
    [r5 {:x x :y y :z z :size sz :shape shp}]))

(defn- gen-scatter-input
  [r]
  (let [[r1 n] (pbt/gen-int r 5 32)
        [r2 pts] (pbt/gen-vector r1 n gen-scatter-pt)
        [r3 contours?] (pbt/gen-bool r2)]
    [r3 {:data {:points pts} :opts {:contours? contours?}}]))

(deftest pbt-scatter-invariants-test
  (testing "seeded PBT invariants over random scatter datasets"
    (let [res (pbt/check-prop
               "scatter-ir-invariants" 30 6001 gen-scatter-input
               (fn [{:keys [data opts]}]
                 (valid-ir-and-deterministic?
                  #(scatter/build-ir % opts) data)))]
      (is (:passed? res) (str res)))))

(defn- gen-sankey-input
  [r]
  (let [[r1 w1] (pbt/gen-double r 1.0 50.0)
        [r2 w2] (pbt/gen-double r1 1.0 50.0)
        [r3 w3] (pbt/gen-double r2 1.0 50.0)
        [r4 w4] (pbt/gen-double r3 1.0 50.0)]
    [r4 {:nodes [{:id "a" :label "A"} {:id "b" :label "B"}
                 {:id "m" :label "M"}
                 {:id "x" :label "X"} {:id "y" :label "Y"}]
         :links [{:source "a" :target "m" :value w1}
                 {:source "b" :target "m" :value w2}
                 {:source "m" :target "x" :value w3}
                 {:source "m" :target "y" :value w4}]}]))

(deftest pbt-sankey-invariants-test
  (testing "seeded PBT invariants over random sankey DAGs"
    (let [res (pbt/check-prop
               "sankey-ir-invariants" 30 6002 gen-sankey-input
               (fn [data]
                 (valid-ir-and-deterministic?
                  #(sankey/build-ir % {}) data)))]
      (is (:passed? res) (str res)))))

(defn- gen-treemap-input
  [r]
  (let [[r1 vals] (pbt/gen-vector r 6 #(pbt/gen-double % 1.0 100.0))
        leaves-a (mapv (fn [i v] {:id (str "a" i) :label (str "A" i) :value v})
                       (range 3) (subvec vals 0 3))
        leaves-b (mapv (fn [i v] {:id (str "b" i) :label (str "B" i) :value v})
                       (range 3) (subvec vals 3 6))]
    [r1 {:id "root" :label "Root"
         :children [{:id "ga" :label "Group A" :children leaves-a}
                    {:id "gb" :label "Group B" :children leaves-b}]}]))

(deftest pbt-treemap-invariants-test
  (testing "seeded PBT invariants over random treemap hierarchies"
    (let [res (pbt/check-prop
               "treemap-ir-invariants" 30 6003 gen-treemap-input
               (fn [data]
                 (valid-ir-and-deterministic?
                  #(treemap/build-ir % {}) data)))]
      (is (:passed? res) (str res)))))

(defn- gen-edge-pair
  [n r]
  (let [[r1 s] (pbt/gen-int r 0 (dec n))
        [r2 t] (pbt/gen-int r1 0 (dec n))
        [r3 w] (pbt/gen-double r2 0.5 5.0)]
    [r3 {:source (str "n" s)
         :target (str "n" (if (= s t) (mod (inc t) n) t))
         :weight w}]))

(defn- gen-graph-input
  [r]
  (let [[r1 n] (pbt/gen-int r 4 10)
        [r2 m] (pbt/gen-int r1 3 14)
        [r3 edges] (pbt/gen-vector r2 m (partial gen-edge-pair n))
        nodes (mapv (fn [i]
                      {:id (str "n" i) :label (str "N" i)
                       :group (str "g" (mod i 3))})
                    (range n))]
    [r3 {:nodes nodes :edges edges}]))

(deftest pbt-d3graph-invariants-test
  (testing "seeded PBT invariants over random d3graph networks"
    (let [res (pbt/check-prop
               "d3graph-ir-invariants" 25 6004 gen-graph-input
               (fn [data]
                 (valid-ir-and-deterministic?
                  #(d3graph/build-ir % {}) data)))]
      (is (:passed? res) (str res)))))

(defn- make-grid-scatter-data
  [n]
  {:domain-x [0.0 1.0]
   :domain-y [0.0 1.0]
   :points (vec (for [i (range n)]
                  (let [u (/ (double (mod i 100)) 100.0)
                        v (/ (double (quot i 100))
                             (max 1.0 (double (quot n 100))))]
                    {:x (+ 0.05 (* 0.9 u))
                     :y (+ 0.05 (* 0.9 v))
                     :z (mod (* (double i) 0.013) 0.35)
                     :size 0.008
                     :shape :circle
                     :color "#38bdf8"})))})

(deftest perf-smoke-10k-webgl-test
  (testing "10,000-point scatter validates & builds 2D/3D WebGL plans"
    (let [t0 (now-ms)
          plot-ir (scatter/build-ir (make-grid-scatter-data 10000)
                                    {:contours? false})
          rep (ir/validate-ir plot-ir)
          p2d (r3f-ir/ir->render-plan plot-ir {:engine :r3f-2d})
          p3d (r3f-ir/ir->render-plan plot-ir {:engine :r3f-3d})
          elapsed (- (now-ms) t0)
          ir-ids (set (map ir/canonical-id (ir/ir-mark-ids plot-ir)))
          ir-cnt (ir/ir-mark-count plot-ir)]
      (println (str "[perf] 10k scatter build+validate+2D+3D: "
                    (.toFixed elapsed 1) " ms (" ir-cnt " marks)"))
      (is (>= ir-cnt 10000))
      (is (:valid? rep) (str (:errors rep)))
      (is (:finite-coords? rep))
      (is (= ir-cnt (:mark-count p2d) (:mark-count p3d)))
      (is (= ir-ids (:mark-ids p2d) (:mark-ids p3d)))
      (is (plan-coords-finite? p2d))
      (is (plan-coords-finite? p3d))
      (is (< elapsed 10000.0)))))

(deftest perf-smoke-svg-export-test
  (testing "1,000-point scatter exports clean SVG within budget"
    (let [t0 (now-ms)
          plot-ir (scatter/build-ir (make-grid-scatter-data 1000)
                                    {:contours? false})
          svg-tree (svg/render-ir plot-ir {:y-flip? true :background "#000"})
          xml-s (svg/hiccup->svg-str svg-tree)
          s-stats (svg/svg-stats svg-tree)
          elapsed (- (now-ms) t0)
          ir-cnt (ir/ir-mark-count plot-ir)]
      (println (str "[perf] 1k scatter SVG render+serialize: "
                    (.toFixed elapsed 1) " ms (" ir-cnt " marks, "
                    (count xml-s) " chars)"))
      (is (>= ir-cnt 1000))
      (is (= ir-cnt (:mark-count s-stats)))
      (is (str/starts-with? xml-s "<svg"))
      (is (not (str/includes? xml-s "NaN")))
      (is (not (str/includes? xml-s "Infinity")))
      (is (< elapsed 5000.0)))))
