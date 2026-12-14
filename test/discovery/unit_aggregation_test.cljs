(ns discovery.unit-aggregation-test
  "Property and unit tests for discovery.aggregation and Lesson 12 stacked
   equal-footprint shapes, conservation, stacking, and Grid/Radial faceting."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.aggregation :as agg]
            [discovery.catalog :as catalog]
            [discovery.lessons.data.l12-unit-aggregation :as d12]
            [discovery.lessons.solutions :as solutions]
            [discovery.state :as state]))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps] (<= (js/Math.abs (- (double a) (double b))) eps)))

(defn- next-rng
  [s]
  (let [n (mod (+ (* 1664525 s) 1013904223) 4294967296)]
    [n (/ n 4294967296.0)]))

(defn- random-obs
  [seed i]
  (let [[s1 u1] (next-rng seed) [s2 u2] (next-rng s1)
        [s3 u3] (next-rng s2) [s4 u4] (next-rng s3)
        regs [:europe :americas :asia :africa]
        secs [:solar :wind :storage :grid]
        qtrs [:q1 :q2 :q3 :q4]]
    [s4 {:obs/id i
         :region (nth regs (long (js/Math.floor (* 4.0 u1))))
         :sector (nth secs (long (js/Math.floor (* 4.0 u2))))
         :quarter (nth qtrs (long (js/Math.floor (* 4.0 u3))))
         :tier (nth [:core :pro :enterprise] (mod i 3))
         :obs/units (+ 0.15 (* 4.5 u4))}]))

(defn- gen-synthetic-case
  [seed idx]
  (let [[s1 u1] (next-rng seed) [s2 u2] (next-rng s1)
        n (+ 8 (long (js/Math.floor (* 150.0 u1))))
        dims [:region :sector :quarter :tier]
        col-dim (nth dims (mod idx 4))
        row-dim (nth (conj dims :none) (long (js/Math.floor (* 5.0 u2))))
        metric (if (zero? (mod idx 2)) :sum :count)
        shape (nth [:disc :square :octagon] (mod idx 3))
        layout (nth [:auto :grid :radial] (mod (+ idx (long (* u1 3))) 3))]
    (loop [s s2 i 0 obs []]
      (if (>= i n)
        [s {:obs obs :shape shape :col-dim col-dim :row-dim row-dim
            :color-dim (nth dims (mod (inc idx) 4)) :metric metric
            :layout layout :sort-by? (even? (quot idx 2))}]
        (let [[ns item] (random-obs s i)]
          (recur ns (inc i) (conj obs item)))))))

(defn- test-compile-opts
  [{:keys [shape stack-mode col-dim row-dim color-dim metric layout sort-by?]}]
  {:shape shape :stack-mode (or stack-mode :stacked)
   :col-dim col-dim :row-dim row-dim
   :col-order (get-in d12/dimensions [col-dim :dim/order])
   :row-order (get-in d12/dimensions [row-dim :dim/order])
   :color-dim color-dim
   :color-order (get-in d12/dimensions [color-dim :dim/order])
   :color-palette (get-in d12/dimensions [color-dim :dim/palette])
   :dim-labels d12/dim-labels :metric metric :weight-field :obs/units
   :layout-mode layout :sort-by-color? sort-by?})

(defn- assert-case-invariants!
  [{:keys [obs] :as tc}]
  (let [res (agg/compile-aggregation obs (test-compile-opts tc))
        inv (:agg/invariant-check res)
        sum-cells (reduce + 0.0 (map :cell/total (:agg/cells res)))]
    (is (= (count obs) (count (:agg/tokens res)) (:obs-count inv)))
    (is (approx= sum-cells (:agg/grand-total res) 1e-6))
    (is (true? (:sum-conserved? inv)))
    (is (true? (:count-conserved? inv)))
    (is (true? (:strictly-stacked? inv)))
    (is (true? (:same-color-stacks? inv)))
    (is (true? (:center-is-max? inv)))
    (is (true? (:non-overlapping-cells? inv)))
    (is (true? (:finite-bounded? inv)))))

(deftest shape-equal-footprint-test
  (testing "Disc, Square, and Octagon match ~0.23 u^2 horizontal area"
    (doseq [k [:disc :square :octagon]]
      (let [{:shape/keys [footprint-area diameter]} (get agg/shape-specs k)]
        (is (pos? diameter))
        (is (< (js/Math.abs (- footprint-area 0.23)) 0.0023))))))

(deftest generative-aggregation-invariants-pbt-test
  (testing "28 generative multi-dim cases preserve conservation & non-overlap"
    (loop [seed 1337 i 0]
      (when (< i 28)
        (let [[next-s tc] (gen-synthetic-case seed i)]
          (assert-case-invariants! tc)
          (recur next-s (inc i)))))))

(deftest generative-radial-cluster-pbt-test
  (testing "28 generative :radial-cluster cases prove center-max & unstacked colors"
    (loop [seed 9001 i 0]
      (when (< i 28)
        (let [[next-s tc] (gen-synthetic-case seed i)]
          (assert-case-invariants! (assoc tc :stack-mode :radial-cluster))
          (recur next-s (inc i)))))))

(defn- assert-radial-order!
  [res]
  (let [inner (filterv #(zero? (:cell/ring %)) (:agg/cells res))
        outer (filterv #(= 1 (:cell/ring %)) (:agg/cells res))
        in-tots (mapv :cell/total inner)
        out-tots (mapv :cell/total outer)]
    (is (apply >= in-tots))
    (when (seq outer)
      (is (apply >= out-tots))
      (is (>= (apply min in-tots) (apply max out-tots))))))

(deftest adaptive-layout-and-radial-ranking-test
  (testing "auto resolves to :grid <= 120 MWh and :radial > 120 MWh"
    (is (= :grid (agg/resolve-layout-mode :auto 120.0 16)))
    (is (= :radial (agg/resolve-layout-mode :auto 120.1 16)))
    (is (= :radial (agg/resolve-layout-mode :auto 40.0 17)))
    (is (= :grid (agg/resolve-layout-mode :grid 240.0 18)))
    (is (= :radial (agg/resolve-layout-mode :radial 20.0 4)))
    (let [s84 (d12/scene-spec {:agg/layout-mode :auto :agg/sample-size 84})
          s168 (d12/scene-spec {:agg/layout-mode :auto :agg/sample-size 168})]
      (is (<= (:agg/grand-total s84) 120.0))
      (is (= :grid (:agg/resolved-layout s84)))
      (is (> (:agg/grand-total s168) 120.0))
      (is (= :radial (:agg/resolved-layout s168)))
      (assert-radial-order! s168))))

(deftest marginal-collapse-and-extreme-stress-test
  (testing ":none x :none with 180 tokens stays bounded and non-overlapping"
    (let [res (d12/scene-spec {:agg/facet-col :none :agg/facet-row :none
                               :agg/sample-size 180 :agg/layout-mode :auto})
          inv (:agg/invariant-check res)
          toks (:agg/tokens res)]
      (is (= :radial (:agg/resolved-layout res)))
      (is (= 1 (:cell-count inv)))
      (is (= 0.0 (:cell/x (first (:agg/cells res)))))
      (is (= 180 (count toks)))
      (is (every? #(<= (:token/y-max %) 4.3) toks))
      (is (true? (:sum-conserved? inv)))
      (is (true? (:count-conserved? inv)))
      (is (true? (:strictly-stacked? inv)))
      (is (true? (:finite-bounded? inv)))))
  (testing "same-dimension :region x :region preserves all invariants"
    (let [res (d12/scene-spec {:agg/facet-col :region :agg/facet-row :region
                               :agg/layout-mode :radial :agg/sample-size 144})
          inv (:agg/invariant-check res)]
      (is (= 4 (:cell-count inv)))
      (is (every? true? (vals (select-keys inv
                                           [:sum-conserved? :count-conserved?
                                            :strictly-stacked?
                                            :non-overlapping-cells?
                                            :finite-bounded?])))))))

(deftest scale-tiers-4k-and-1m-conservation-test
  (testing ":dense-4k (4,000) and :mega-1m (1e6) conserve counts & invariants"
    (doseq [tier [:dense-4k :mega-1m]
            stk [:stacked :radial-cluster]
            shp [:disc :square :octagon]
            lay [:grid :radial]]
      (let [expected (if (= tier :mega-1m) 1000000 4000)
            sp (d12/scene-spec {:agg/scale-tier tier :agg/stack-mode stk
                                :agg/shape shp :agg/layout-mode lay})
            inv (:agg/invariant-check sp)]
        (is (= :gpu-points (:agg/render-mode sp)))
        (is (= expected (:agg/point-count sp) (:point-count inv)))
        (is (<= (count (:agg/segments sp)) 64))
        (is (true? (:sum-conserved? inv)))
        (is (true? (:count-conserved? inv)))
        (is (true? (:strictly-stacked? inv)))
        (is (true? (:same-color-stacks? inv)))
        (is (true? (:center-is-max? inv)))
        (is (true? (:non-overlapping-cells? inv)))
        (is (true? (:finite-bounded? inv)))))))

(deftest lesson-13-catalog-and-solutions-test
  (testing "catalog entry, hash normalization, aliases, and all 6 solutions"
    (is (contains? catalog/valid-ids :13-unit-aggregation))
    (is (= :13-unit-aggregation
           (state/parse-lesson-hash "#13-unit-aggregation" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= :13-unit-aggregation
           (state/parse-lesson-hash "#12-unit-aggregation" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= :13-unit-aggregation
           (state/parse-lesson-hash "#13_unit_aggregation" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= 6 (count (get solutions/by-lesson :13-unit-aggregation)))))
  (testing "all 6 solution presets resolve expected layouts, scale, and invariants"
    (let [ex1 (d12/scene-spec {:lesson/solution :l12-ex1-octagon-grid-sum})
          ex2 (d12/scene-spec {:lesson/solution :l12-ex2-auto-radial-scale})
          ex3 (d12/scene-spec {:lesson/solution :l12-ex3-marginal-collapse})
          ex4 (d12/scene-spec {:lesson/solution :l12-ex4-radial-color-cluster})
          ex5 (d12/scene-spec {:lesson/solution :l12-ex5-dense-4k-radial})
          ex6 (d12/scene-spec {:lesson/solution :l12-ex6-mega-1m-webgl})]
      (is (= :grid (:agg/resolved-layout ex1)))
      (is (= :radial (:agg/resolved-layout ex2)))
      (is (= 4 (:agg/cell-count ex3)))
      (is (= :radial-cluster (:agg/stack-mode ex4)))
      (is (= 4000 (:agg/point-count ex5)))
      (is (= 1000000 (:agg/point-count ex6)))
      (doseq [sp [ex1 ex2 ex3 ex4 ex5 ex6]
              :let [inv (:agg/invariant-check sp)]]
        (is (true? (:sum-conserved? inv)))
        (is (true? (:count-conserved? inv)))
        (is (true? (:strictly-stacked? inv)))
        (is (true? (:same-color-stacks? inv)))
        (is (true? (:center-is-max? inv)))
        (is (true? (:non-overlapping-cells? inv)))
        (is (true? (:finite-bounded? inv)))))))
