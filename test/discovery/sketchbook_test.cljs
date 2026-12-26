(ns discovery.sketchbook-test
  "Property-based tests (real clojure.test.check) covering all 20 IR blocks
   × 3 structured Sketchbook presets = 60 generative dataset pipelines."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.catalog :as bcat]
            [discovery.ir :as ir]
            [discovery.render.svg :as svg]
            [discovery.render.svg-xml :as xml]
            [discovery.sketchbook.catalog :as skcat]))

(deftest sketchbook-covers-all-20-blocks-test
  (testing "every registered IR block has 3 structured test.check presets"
    (is (= 20 (count bcat/block-ids)))
    (doseq [bid bcat/block-ids]
      (let [ps (skcat/presets-for bid)]
        (is (= 3 (count ps)) (str "Expected 3 presets for " bid))
        (is (= 3 (count (distinct (map :preset/id ps))))
            (str "Preset IDs must be distinct for " bid))))))

(deftest sketchbook-deterministic-seed-test
  (testing "same seed reproduces identical dataset and IR mark count"
    (doseq [bid bcat/block-ids
            preset (skcat/presets-for bid)
            :let [pid (:preset/id preset)
                  d1 (skcat/generate-dataset bid pid 42 18)
                  d2 (skcat/generate-dataset bid pid 42 18)]]
      (is (= d1 d2) (str "Determinism failed for " bid " / " pid)))))

(deftest sketchbook-all-presets-valid-and-svg-exportable-test
  (testing "all 60 presets pass real test.check IR validity + SVG export"
    (doseq [bid bcat/block-ids
            preset (skcat/presets-for bid)
            :let [pid (:preset/id preset)
                  res (skcat/run-block-check bid pid 101 4)
                  plot-ir (skcat/build-sketch-ir bid pid 101 18 {})
                  svg-tree (svg/render-ir plot-ir {:width 800 :height 500
                                                   :y-flip? true
                                                   :background "#0b1120"})
                  svg-str (xml/hiccup->svg-str svg-tree)]]
      (is (:pass? res)
          (str "test.check failed for " bid " / " pid ": " (:fail res)))
      (is (str/starts-with? svg-str "<svg")
          (str "SVG export invalid for " bid " / " pid))
      (is (pos? (ir/ir-mark-count plot-ir))
          (str "Empty IR for " bid " / " pid)))))

(deftest sketchbook-usage-snippet-test
  (testing "usage snippets reference block, preset, seed, and engine"
    (let [s-svg (skcat/usage-snippet :sankey :energy 42 :svg)
          s-3d (skcat/usage-snippet :scatter :spirals 7 :r3f-3d)]
      (is (str/includes? s-svg ":sankey"))
      (is (str/includes? s-svg ":energy"))
      (is (str/includes? s-svg "42"))
      (is (str/includes? s-svg "svg/render-ir"))
      (is (str/includes? s-3d ":scatter"))
      (is (str/includes? s-3d ":spirals"))
      (is (str/includes? s-3d ":r3f-3d")))))
