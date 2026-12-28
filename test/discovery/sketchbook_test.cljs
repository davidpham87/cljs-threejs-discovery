(ns discovery.sketchbook-test
  "Property-based tests (real clojure.test.check) covering all 20 IR blocks
   × 3 structured Sketchbook presets = 60 generative dataset pipelines,
   chord isotropic circle-fit regression tests, and 5k/100k WebGL scaling."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.catalog :as bcat]
            [discovery.ir :as ir]
            [discovery.render.r3f-plan :as plan]
            [discovery.render.svg :as svg]
            [discovery.render.svg-xml :as xml]
            [discovery.sketchbook.catalog :as skcat]
            [discovery.sketchbook.massive :as massive]
            [discovery.sketchbook.scale-gen :as sgen]))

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

(deftest chord-ribbons-fit-inner-circle-in-svg-2d-and-3d-test
  (testing "chord IR uses :square aspect so ribbons sit flush on arc r-inner"
    (let [plot-ir (skcat/build-sketch-ir :chord :hub 42 20 {})
          svg-str (xml/hiccup->svg-str
                   (svg/render-ir plot-ir {:width 800 :height 500
                                           :padding 40 :y-flip? true}))
          p3d (plan/ir->render-plan plot-ir {:engine :r3f-3d})
          arc-r (:r-inner (first (:arcs p3d)))
          [cx cy] (:pos (first (:arcs p3d)))
          dist2 #(js/Math.hypot (- (nth % 0) cx) (- (nth % 1) cy))]
      (is (= :square (:ir/aspect plot-ir)))
      (is (str/includes? svg-str " A") "chord SVG ribbons use arc end caps")
      (doseq [rib (:ribbons p3d)]
        (doseq [pt [(:s0 rib) (:s1 rib) (:t0 rib) (:t1 rib)]]
          (is (< (js/Math.abs (- (dist2 pt) arc-r)) 1e-5)
              (str "Ribbon endpoint drifted from circle: " (:id rib))))))))

(deftest massive-5k-and-100k-webgl-datasets-test
  (testing "5k and 100k typed buffers are deterministic, finite, and guarded"
    (let [b5a (massive/generate-buffer :galaxy 5000 42)
          b5b (massive/generate-buffer :galaxy 5000 42)
          b100 (massive/generate-buffer :torus 100000 7)
          est5 (massive/estimate-svg-metrics 5000)
          est100 (massive/estimate-svg-metrics 100000)]
      (is (= 5000 (:count b5a)))
      (is (= 100000 (:count b100)))
      (is (= (aget (:positions b5a) 15) (aget (:positions b5b) 15)))
      (is (js/Number.isFinite (aget (:positions b100) 0)))
      (is (js/Number.isFinite (aget (:positions b100) 299999)))
      (is (false? (:safe-auto? est5)))
      (is (true? (:opt-in-ok? est5)))
      (is (false? (:opt-in-ok? est100))))))

(defn- arr-sample
  [arr]
  (when arr
    (let [n (alength arr)
          step (max 1 (quot n 16))]
      (mapv (fn [idx]
              (let [base (* idx step)]
                (aget arr (min (dec n) (+ base (mod idx 3))))))
            (range 16)))))

(defn- packet-signature
  [pkt]
  (if (= :ir-agg (:scale/render-mode pkt))
    (:scale/data pkt)
    (let [b (:scale/buf pkt)]
      [(arr-sample (:positions b))
       (arr-sample (:edge-positions b))
       (arr-sample (:rgba b))
       (arr-sample (:rgba-a b))
       (arr-sample (:colors b))])))

(deftest all-20-blocks-support-5k-and-100k-test
  (testing "every block supports test.check-seeded :5k and :100k scales"
    (doseq [bid bcat/block-ids
            sc-id [:5k :100k]
            :let [pkt (sgen/generate-scaled bid nil sc-id 42 {})
                  min-raw (if (= sc-id :100k) 99000 4900)]]
      (is (>= (:scale/raw-count pkt) min-raw)
          (str "Raw count too low for " bid " " sc-id))
      (is (js/Number.isFinite (:scale/gen-ms pkt)))
      (if (= :ir-agg (:scale/render-mode pkt))
        (is (:valid? (ir/validate-ir (:scale/ir pkt)))
            (str "Aggregated IR invalid for " bid " " sc-id))
        (is (pos? (:scale/gpu-bytes pkt))
            (str "Missing GPU bytes for " bid " " sc-id))))))

(deftest all-60-presets-distinct-at-5k-test
  (testing "every block follows its 3 Dataset Structure presets at 5k"
    (doseq [bid bcat/block-ids
            :let [pids (mapv :preset/id (skcat/presets-for bid))
                  sigs (mapv #(packet-signature
                               (sgen/generate-scaled bid % :5k 42 {}))
                             pids)]]
      (is (= 3 (count (set sigs)))
          (str "Expected 3 distinct 5k structures for " bid " " pids)))))

(deftest tree-sequence-flow-and-radial-layers-scale-test
  (testing "tree/sequence/flowgraph/graphs scale nodes, edges & layers"
    (doseq [bid [:tree :sequence :flowgraph :d3graph :elasticgraph :radialgraph]
            :let [p5 (sgen/generate-scaled bid nil :5k 42 {})
                  p100 (sgen/generate-scaled bid nil :100k 42 {})]]
      (is (= :gpu-graph (:scale/render-mode p5)))
      (is (>= (:scale/node-count p5) 5000))
      (is (>= (:scale/node-count p100) 100000))
      (is (>= (:scale/edge-count p5) 4999))
      (is (>= (:scale/edge-count p100) 99999)))
    (let [rad5 (sgen/generate-scaled :radialgraph :ego :5k 42 {})
          rad100 (sgen/generate-scaled :radialgraph :ego :100k 42 {})
          tr5 (sgen/generate-scaled :tree :bushy :5k 42 {})
          tr100 (sgen/generate-scaled :tree :bushy :100k 42 {})
          fl5 (sgen/generate-scaled :flowgraph :decision :5k 42 {})
          fl100 (sgen/generate-scaled :flowgraph :decision :100k 42 {})]
      (is (= 12 (:scale/layers rad5)))
      (is (= 24 (:scale/layers rad100)))
      (is (> (:scale/layers tr100) (:scale/layers tr5)))
      (is (> (:scale/decision-count fl100) (:scale/decision-count fl5) 2000)))))

(deftest complexity-grows-monotonically-with-sample-size-test
  (testing "every block x preset grows structural complexity from 5k to 100k"
    (doseq [bid bcat/block-ids
            preset (skcat/presets-for bid)
            :let [pid (:preset/id preset)
                  p5 (sgen/generate-scaled bid pid :5k 42 {})
                  p100 (sgen/generate-scaled bid pid :100k 42 {})]]
      (is (pos? (or (:scale/complexity p5) 0))
          (str "Missing 5k complexity for " bid " " pid))
      (is (> (:scale/complexity p100) (:scale/complexity p5))
          (str "Complexity must grow 5k->100k for " bid " " pid
               " (" (:scale/complexity p5) " vs " (:scale/complexity p100) ")"))
      (is (string? (:scale/complexity-label p100))
          (str "Missing complexity label for " bid " " pid))
      (when (= :ir-agg (:scale/render-mode p5))
        (is (> (ir/ir-mark-count (:scale/ir p100))
               (ir/ir-mark-count (:scale/ir p5)))
            (str "Aggregated IR mark count should grow 5k->100k for "
                 bid " " pid))))))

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
