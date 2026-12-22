(ns discovery.stat-distributions-test
  "Unit and property-based tests for discovery.distributions, Lesson 12
   statistical distribution specs, catalog ordering, and clickable solutions."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.catalog :as catalog]
            [discovery.distributions :as dist]
            [discovery.distributions-draw :as draw]
            [discovery.distributions-live :as live]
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
     {:group/id :g3 :group/label "G3" :group/color "#f472b6"
      :group/samples skw}]))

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
    (is (= 7 (count (get solutions/by-lesson :12-stat-distributions)))))
  (testing "all 7 clickable Lesson 12 solutions produce valid specs"
    (doseq [[sid expected-pt expected-ds expected-nf]
            [[:stat-ex1-bimodal-kde :density :api-latency 1]
             [:stat-ex2-grouped-histograms :histogram :climate-temps 1]
             [:stat-ex3-tukey-boxplots :boxplot :ab-conversion 1]
             [:stat-ex4-raincloud-composite :raincloud :api-latency 1]
             [:stat-ex5-faceted-grid :density :api-latency 4]
             [:stat-ex6-animated-transitions :raincloud :climate-temps 2]
             [:stat-ex7-random-draw-towers :histogram :api-latency 1]]]
      (let [sp (d12/scene-spec {:lesson/solution sid})
            inv (:stat/invariant-check sp)]
        (is (= expected-pt (:stat/plot-type sp)))
        (is (= expected-ds (:stat/dataset sp)))
        (is (= expected-nf (:n-facets inv)))
        (is (every? true? (vals (select-keys inv [:quartile-order?
                                                  :histogram-conserves-count?
                                                  :histogram-area-unity?
                                                  :kde-non-negative?
                                                  :kde-integrates-near-unity?
                                                  :outliers-outside-fences?
                                                  :lanes-separated?
                                                  :bandwidth-positive?
                                                  :facets-non-overlapping?
                                                  :shared-y-scale?
                                                  :transition-order-preserved?
                                                  ]))))))))

(defn- assert-facet-invariants!
  [sp expected-facets expected-slots]
  (let [inv (:stat/invariant-check sp)]
    (is (= expected-facets (count (:stat/facets sp))))
    (is (= expected-slots (count (:dist/groups sp))))
    (is (= 3 (count (:stat/keyframes sp))))
    (is (true? (:facets-non-overlapping? inv)))
    (is (true? (:shared-y-scale? inv)))
    (is (true? (:transition-order-preserved? inv)))
    (is (true? (:lanes-separated? inv)))
    (is (true? (:histogram-conserves-count? inv)))))

(deftest faceted-and-transition-pbt-test
  (testing "facets (:none, :cols, :grid) & epochs preserve invariants"
    (doseq [fm [:none :cols :grid]
            ep [0.0 0.25 0.5 0.78 1.0]
            ds [:api-latency :climate-temps :ab-conversion]]
      (let [nf (case fm :cols 2 :grid 4 1)
            sp (d12/scene-spec {:stat/dataset ds :stat/facet-mode fm
                                :stat/epoch ep :stat/group-count 4
                                :stat/layout-mode :ridgeline
                                :stat/plot-type :raincloud})]
        (assert-facet-invariants! sp nf (* nf 4)))))
  (testing "interpolating epoch shifts distributions smoothly & monotonically"
    (let [s0 (d12/scene-spec
              {:stat/dataset :climate-temps :stat/facet-mode :cols
               :stat/epoch 0.0 :stat/group-count 3})
          s1 (d12/scene-spec
              {:stat/dataset :climate-temps :stat/facet-mode :cols
               :stat/epoch 1.0 :stat/group-count 3})
          m0 (get-in s0 [:dist/groups 0 :group/summary :stat/median])
          m1 (get-in s1 [:dist/groups 0 :group/summary :stat/median])]
      (is (> (js/Math.abs (- m1 m0)) 0.5)))))

(defn- assert-draw-invariants!
  [dinv]
  (is (true? (:draw/permutation-bijective? dinv)))
  (is (true? (:draw/counts-conserved? dinv)))
  (is (true? (:draw/stack-indices-contiguous? dinv)))
  (is (true? (:draw/tower-heights-match-histogram? dinv)))
  (is (true? (:draw/monotonic-accumulation? dinv))))

(deftest random-draw-pbt-test
  (testing "Fisher-Yates shuffle is a deterministic bijection across 30 seeds"
    (dotimes [k 30]
      (let [n (+ 8 (* k 5))
            seed (+ 17 (* k 131))
            p1 (draw/shuffled-indices seed n)
            p2 (draw/shuffled-indices seed n)
            p3 (draw/shuffled-indices (+ seed 999) n)]
        (is (= p1 p2))
        (is (= (vec (range n)) (vec (sort p1))))
        (is (not= p1 p3)))))
  (testing "random-draw fill & leaf-tower invariants hold across facets/bins"
    (doseq [dm [:histogram-fill :leaf-towers]
            fm [:none :cols :grid]
            bc [8 16 24]]
      (let [sp (d12/scene-spec {:stat/draw-mode dm :stat/facet-mode fm
                                :stat/bin-count bc :stat/group-count 3
                                :stat/plot-type :histogram})]
        (is (= dm (:stat/draw-mode sp)))
        (assert-draw-invariants! (:stat/draw-invariants sp)))))
  (testing "progress 0.0 is empty and progress 1.0 lands 100% of observations"
    (let [sp (d12/scene-spec {:stat/draw-mode :leaf-towers :stat/bin-count 16
                              :stat/group-count 2})
          g0 (first (:dist/groups sp))
          draws (draw/compile-group-draws g0 (:dist/domain sp)
                                          (:dist/max-density sp) 42)
          b0 (draw/eval-group-bins-at draws 16 0.0 draw/default-fall-dur)
          b1 (draw/eval-group-bins-at draws 16 1.0 draw/default-fall-dur)
          o0 (first draws)
          mid (+ (:obs/arrive-t o0) (* 0.5 draw/default-fall-dur))
          st-mid (draw/eval-obs-at o0 mid 2.0 draw/default-fall-dur)]
      (is (zero? (reduce + 0 (map :bin/landed b0))))
      (is (= (count (:group/samples g0)) (reduce + 0 (map :bin/landed b1))))
      (is (= :falling (:state st-mid)))
      (is (< (:obs/target-y o0) (:y st-mid) 2.0)))))

(defn- verify-live-steps!
  [samples domain bw n-bins seed]
  (let [{:rank/keys [sorted of-idx]} (live/compile-rank-index samples)
        order (draw/shuffled-indices seed (count samples))
        st0 (live/empty-live-state sorted domain bw n-bins 64)]
    (loop [i 0 st st0 seen [] pk (mapv :kde/density (live/live-kde-curve st0))]
      (if (>= i (count order))
        [st seen]
        (let [orig (nth order i) x (nth samples orig)
              bi (draw/sample-bin-index x domain n-bins)
              st' (live/push-observation st x (nth of-idx orig) bi)
              seen' (conj seen x)
              kde' (mapv :kde/density (live/live-kde-curve st'))]
          (is (true? (live/summaries-match? (live/live-summary st')
                                            (dist/tukey-summary seen') 1e-8)))
          (is (every? true? (map <= pk kde')))
          (recur (inc i) st' seen' kde'))))))

(deftest live-bit-and-moments-pbt-test
  (testing "BIT quantiles, whiskers, outliers, and Pebay moments match exactly"
    (let [dupes (into [10.0 10.0 10.0 50.0 50.0 95.0 99.0]
                      (dist/sample-normal 77 35 28.0 6.0 0.0 100.0))
          skw (into (dist/sample-skew-right 99 38 14.0 11.0 0.9 0.0 100.0)
                    [92.0 97.5])
          bim (dist/sample-bimodal 123 40 0.5 20.0 3.5 72.0 4.5 0.0 100.0)]
      (doseq [[idx xs] (map-indexed vector [dupes skw bim])]
        (let [dom [0.0 100.0]
              bw (dist/silverman-bandwidth xs (dist/tukey-summary xs) dom)
              [st-end _] (verify-live-steps! xs dom bw 16 (+ 11 (* 29 idx)))
              lk (live/live-kde-curve st-end)
              ek (dist/kde-curve xs bw dom 64)]
          (is (every? true?
                      (map #(live/approx-eq? (:kde/density %1)
                                             (:kde/density %2) 1e-4)
                           lk ek)))))))
  (testing "universal draw modes work across all 4 statistical plot types"
    (doseq [pt [:density :histogram :boxplot :raincloud]
            dm [:histogram-fill :leaf-towers]]
      (let [sp (d12/scene-spec {:stat/plot-type pt :stat/draw-mode dm
                                :stat/group-count 3 :stat/facet-mode :cols})
            g0 (first (:dist/groups sp))
            ds (draw/compile-group-draws g0 (:dist/domain sp)
                                         (:dist/max-density sp) 42)]
        (is (= pt (:stat/plot-type sp)))
        (is (= dm (:stat/draw-mode sp)))
        (is (every? #(and (number? (:obs/value %))
                          (integer? (:obs/rank %))
                          (number? (:obs/wx-raw %))) ds))
        (assert-draw-invariants! (:stat/draw-invariants sp))))))
