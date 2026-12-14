(ns discovery.stat-distributions-test
  "Unit and property-based tests for discovery.distributions, Lesson 12
   statistical distribution specs, catalog ordering, and clickable solutions."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.catalog :as catalog]
            [discovery.distributions :as dist]
            [discovery.lessons.data.stat-distributions :as d12]
            [discovery.lessons.solutions :as solutions]
            [discovery.state :as state]))

(defn- gen-sample-suite
  [seed n-samples]
  (let [[s1 u1] (dist/next-rng seed)
        [s2 u2] (dist/next-rng s1)
        mu1 (+ 12.0 (* 40.0 u1))
        sd1 (+ 2.0 (* 10.0 u2))
        nrm (dist/sample-normal s2 n-samples mu1 sd1 0.0 100.0)
        bim (dist/sample-bimodal (+ seed 77) n-samples 0.5 22.0 4.0 74.0 5.0
                                 0.0 100.0)
        skw (into (dist/sample-skew-right (+ seed 99) (- n-samples 2) 15.0 9.0
                                          0.85 0.0 100.0)
                  [94.0 98.5])]
    [{:group/id :g1 :group/label "G1" :group/color "#38bdf8" :group/samples nrm}
     {:group/id :g2 :group/label "G2" :group/color "#f59e0b" :group/samples bim}
     {:group/id :g3 :group/label "G3" :group/color "#f472b6" :group/samples skw}]))

(deftest statistical-invariants-pbt-test
  (testing "25 randomized sample suites satisfy all statistical & binning rules"
    (dotimes [k 25]
      (let [groups (gen-sample-suite (+ 400 (* k 37)) (+ 40 (* k 5)))
            lay (if (even? k) :ridgeline :overlaid)
            bins (+ 8 (* 2 (mod k 10)))
            res (dist/compile-distributions
                 {:groups groups :domain [0.0 100.0]
                  :plot-type :raincloud :layout-mode lay
                  :bandwidth-scale (+ 0.5 (* 0.06 k)) :bin-count bins})
            inv (:dist/invariant-check res)]
        (is (true? (:quartile-order? inv)))
        (is (true? (:histogram-conserves-count? inv)))
        (is (true? (:histogram-area-unity? inv)))
        (is (true? (:kde-non-negative? inv)))
        (is (true? (:kde-integrates-near-unity? inv)))
        (is (true? (:outliers-outside-fences? inv)))
        (is (true? (:lanes-separated? inv)))
        (is (true? (:bandwidth-positive? inv))))))
  (testing "constant samples and exact max-boundary values stay valid"
    (let [const-grp {:group/id :c :group/label "Const" :group/color "#34d399"
                       :group/samples (into (vec (repeat 23 50.0)) [100.0])}
          res (dist/compile-distributions
               {:groups [const-grp] :domain [0.0 100.0]
                :plot-type :histogram :layout-mode :ridgeline :bin-count 10})
          inv (:dist/invariant-check res)
          bins (get-in res [:dist/groups 0 :group/bins])]
      (is (true? (:bandwidth-positive? inv)))
      (is (true? (:histogram-conserves-count? inv)))
      (is (true? (:histogram-area-unity? inv)))
      (is (= 1 (:bin/count (peek bins)))))))

(deftest lesson-12-catalog-ordering-and-solutions-test
  (testing "Lesson 12 is inserted right between 11 and 13 with hash aliases"
    (is (contains? catalog/valid-ids :12-stat-distributions))
    (let [ids (mapv :lesson/id catalog/lessons)
          nums (mapv :lesson/number catalog/lessons)]
      (is (= 15 (count ids)))
      (is (= [:11-dataviz-vega-gapminder :12-stat-distributions
              :13-unit-aggregation :14-graph-embeddinggemma2
              :15-cosmograph-gpu-graph]
             (subvec ids 10 15)))
      (is (= ["11" "12" "13" "14" "15"] (subvec nums 10 15))))
    (is (= :12-stat-distributions
           (state/parse-lesson-hash "#12-stat-distributions" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= :12-stat-distributions
           (state/parse-lesson-hash "#12_stat_distributions" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= 4 (count (get solutions/by-lesson :12-stat-distributions)))))
  (testing "all 4 clickable Lesson 12 solutions produce valid specs"
    (doseq [[sid expected-pt expected-ds]
            [[:stat-ex1-bimodal-kde :density :api-latency]
             [:stat-ex2-grouped-histograms :histogram :climate-temps]
             [:stat-ex3-tukey-boxplots :boxplot :ab-conversion]
             [:stat-ex4-raincloud-composite :raincloud :api-latency]]]
      (let [sp (d12/scene-spec {:lesson/solution sid})
            inv (:stat/invariant-check sp)]
        (is (= expected-pt (:stat/plot-type sp)))
        (is (= expected-ds (:stat/dataset sp)))
        (is (= 5 (:n-groups inv)))
        (is (every? true? (vals (select-keys inv [:quartile-order?
                                                  :histogram-conserves-count?
                                                  :histogram-area-unity?
                                                  :kde-non-negative?
                                                  :kde-integrates-near-unity?
                                                  :outliers-outside-fences?
                                                  :lanes-separated?
                                                  :bandwidth-positive?]))))))))
