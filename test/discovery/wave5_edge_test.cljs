(ns discovery.wave5-edge-test
  "Wave 5 regression & edge-case tests covering reviewer and challenger fixes."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.elk-adapter :as elk]
            [discovery.blocks.erd :as erd-block]
            [discovery.blocks.flowgraph :as fg-block]
            [discovery.blocks.sequence :as seq-block]
            [discovery.blocks.shared-chrome :as chrome]
            [discovery.ir :as ir]
            [discovery.layouts.graph-hull :as gh]
            [discovery.layouts.graph-layout :as gl]
            [discovery.layouts.sequence :as seq-layout]
            [discovery.layouts.sugiyama :as sugiyama]
            [discovery.mermaid.flowchart :as fc-parse]
            [discovery.mermaid.sequence :as seq-parse]
            [discovery.platform :as p]
            [discovery.render.r3f-hit :as rhit]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.r3f-sdf-text :as sdf-text]
            [discovery.render.svg :as svg]
            [discovery.text-metrics :as tm]))

(deftest sequence-layout-and-block-regressions-test
  (testing "2-message self-msg loops downward and activation pads outward"
    (let [lay (seq-layout/layout
               {:participants [{:id "A"} {:id "B"}]
                :messages [{:id "m0" :from "A" :to "A"
                            :self? true :head :solid}
                           {:id "m1" :from "A" :to "B" :head :solid}]
                :activations [{:participant "A" :start 0 :end 0}]})
          m0 (first (:messages lay))
          act (first (:activations lay))]
      (is (< (:y2 m0) (:y1 m0)))
      (is (<= 0.08 (:y2 m0) 0.96))
      (is (> (:h act) 0.02))
      (is (< (:y act) (:y1 m0)))
      (is (> (+ (:y act) (:h act)) (:y1 m0)))))
  (testing "loop/opt self-msg diagram produces valid IR"
    (let [src (str "sequenceDiagram\nloop Every 5s\n  A->>A: ping\nend\n"
                   "opt Maybe\n  A-->>B: notify\nend\n"
                   "Note left of A: hi\nNote right of B: bye")
          rep (ir/validate-ir (seq-block/build-ir src))]
      (is (:valid? rep) (str (:errors rep)))))
  (testing "nil indices, duplicate IDs, trailing note clamp, non-finite step"
    (let [edn {:participants [{:id "A"} {:id "A"}]
               :messages [{:id "m0" :from "A" :to "A" :self? true}
                          {:id "m0" :from "A" :to "A"}]
               :activations [{:participant "A" :start nil :end nil}]
               :frames [{:kind :loop :start nil :end nil
                         :branches [{:at nil :label "b"}]}]
               :notes [{:id "n0" :text "hi" :at 99}
                       {:id "n1" :text "lo" :at nil}]}
          plot-ir (seq-block/build-ir edn)
          lay (seq-layout/layout edn)]
      (is (:valid? (ir/validate-ir plot-ir)))
      (is (= 1 (count (:participants lay))))
      (is (every? #(<= 0.08 (:y %) 0.92) (:notes lay))))
    (doseq [st [##Inf ##-Inf ##NaN]]
      (is (:valid? (ir/validate-ir
                    (seq-block/build-ir seq-block/default-mermaid
                                        {:step st})))))))

(deftest sugiyama-and-flowchart-regressions-test
  (testing "nested outer swimlanes, invalid direction, dedup, crow markers"
    (let [src (str "flowchart TD\n  subgraph outer [Outer]\n"
                   "    subgraph inner [Inner]\n"
                   "      A[Alpha] --> B[Beta]\n"
                   "    end\n  end\n")
          ast (fc-parse/parse src)
          lay (sugiyama/layout-dag ast {:direction :bogus})]
      (is (= :td (:direction lay)))
      (is (= 2 (count (:subgraphs lay)))))
    (is (not= (sugiyama/crow-foot-markers :one [0.5 0.5] [1.0 0.0] 0.02)
              (sugiyama/crow-foot-markers :zero-or-one
                                          [0.5 0.5] [1.0 0.0] 0.02)))
    (is (not= (sugiyama/crow-foot-markers :one-or-many [0.5 0.5] [1.0 0.0] 0.02)
              (sugiyama/crow-foot-markers :zero-or-many
                                          [0.5 0.5] [1.0 0.0] 0.02)))
    (is (= [] (sugiyama/crow-foot-markers :one [nil 0.5] [1.0 0.0] 0.02)))
    (is (= [] (sugiyama/crow-foot-markers :one [##NaN 0.5] [1.0 0.0] 0.02)))
    (is (= [] (sugiyama/crow-foot-markers :one [0.5 0.5] [1.0 0.0] -0.02))))
  (testing "flowchart header case, warnings, bracket labels, chains, dup sg"
    (let [ast (fc-parse/parse "flowchart lr\nA --> B")]
      (is (= :lr (:direction ast)))
      (is (= 2 (count (:nodes ast))))
      (is (empty? (:warnings ast))))
    (let [bad (fc-parse/parse
               (str "flowchart TD\nclassDef foo fill:#f00\n"
                    "subgraph \nA[unclosed\nA->>B: hi\n"))]
      (is (empty? (:nodes bad)))
      (is (>= (count (:warnings bad)) 4)))
    (let [ch (fc-parse/parse "flowchart LR\nA --> B --> C")]
      (is (= 3 (count (:nodes ch))))
      (is (= 2 (count (:edges ch)))))
    (let [br (fc-parse/parse "flowchart LR\nA[a-->b] --> B[c|d]")]
      (is (= ["a-->b" "c|d"] (mapv :label (:nodes br))))
      (is (= 1 (count (:edges br)))))
    (let [sp (fc-parse/parse "flowchart LR\nA -- v1.0 --> B")]
      (is (= "v1.0" (:label (first (:edges sp))))))
    (let [dup-sg (str "flowchart LR\nsubgraph s1 [One]\nA-->B\nend\n"
                      "subgraph s1 [Two]\nC-->D\nend\n")]
      (is (:valid? (ir/validate-ir (fg-block/build-ir dup-sg)))))))

(deftest sequence-warnings-and-text-metrics-overflow-test
  (testing "sequence parser reports 1-based line numbers and bad else/mod"
    (let [ws (:warnings (seq-parse/parse
                         "sequenceDiagram\nend\nelse x\nloop L\nelse y\nend"))]
      (is (= [2 3 5] (mapv :line ws))))
    (let [ws (:warnings (seq-parse/parse "sequenceDiagram\nA->>-B: hi"))]
      (is (= 1 (count ws)))
      (is (= 2 (:line (first ws))))))
  (testing "text_metrics stays finite on extreme finite inputs"
    (is (p/finite? (tm/measure-width "hello" 1e308)))
    (let [bb (tm/text-bbox "hello" {:font-size 1e308 :pad-x 1e308
                                    :pad-y 1e308 :line-height-ratio 1e308})]
      (is (p/finite? (:width bb)))
      (is (p/finite? (:height bb)))
      (is (p/finite? (:line-height bb))))
    (let [[uw uh] (tm/unit-text-size "hello" {:canvas-w 1e-308
                                              :canvas-h 1e-308})]
      (is (p/finite? uw))
      (is (p/finite? uh)))))

(deftest duplicate-edn-ids-and-elk-adapter-test
  (testing "erd and flowgraph deduplicate structured EDN IDs"
    (is (:valid? (ir/validate-ir
                  (erd-block/build-ir {:entities [{:id "A"} {:id "A"}]
                                       :relations []}))))
    (is (:valid? (ir/validate-ir
                  (fg-block/build-ir {:nodes [{:id "A"} {:id "A"}]
                                      :edges []
                                      :subgraphs [{:id "s"} {:id "s"}]})))))
  (testing "elk_adapter validates strictly, matches keyword IDs, keeps dir"
    (let [g {:direction :lr
             :nodes [{:id :a :label "A"} {:id :b :label "B"}]
             :edges [{:id :e0 :from :a :to :b}]}
          bad-fns [(fn [_] {:children []})
                   (fn [_] {:children [{:id "a" :x 0 :y 0}]})
                   (fn [_] {:children [nil 123]})
                   (fn [_] {:children [{:id "a" :x ##NaN :y 0}
                                       {:id "b" :x 10 :y 0}]})
                   (fn [_] {:children [{:id "a" :x 0 :y 0 :width -5}
                                       {:id "b" :x 10 :y 0}]})
                   (fn [_] #js {:children #js []})]]
      (doseq [f bad-fns]
        (is (= :sugiyama-fallback
               (:layout-engine
                (elk/layout-with-elk-or-sugiyama g {:elk-layout-fn f})))))
      (let [ok-fn (fn [spec]
                    {:layoutOptions {}
                     :children (mapv (fn [i ch]
                                       (assoc ch :x (* i 120.0) :y 10.0))
                                     (range) (:children spec))})
            res (elk/layout-with-elk-or-sugiyama g {:elk-layout-fn ok-fn})]
        (is (= :elk-injected (:layout-engine res)))
        (is (= :lr (:direction res)))
        (is (= 1 (count (:edges res))))))))

(deftest chrome-hit-sdf-and-opacity-parity-test
  (testing "shared_chrome clamp-step, play guard, dim marks, key guards"
    (is (= 0 (chrome/clamp-step ##NaN 5)))
    (is (= 0 (chrome/clamp-step 1 ##Inf)))
    (is (false? (:playing? (chrome/step-walkthrough
                            {:index 0 :total 1 :playing? false}
                            :toggle-play))))
    (let [pir (seq-block/build-ir)
          flt (chrome/filter-ir-by-query pir "UI")
          non-m (remove #(contains?
                          (get-in flt [:ir/meta :search/match-ids])
                          (ir/canonical-id (:mark/id %)))
                        (ir/flatten-marks (:ir/marks flt)))]
      (is (seq non-m))
      (is (every? #(< (:mark/opacity % 1.0) 0.5) non-m)))
    (is (nil? (chrome/key->step-action "ArrowRight" {:ctrlKey true})))
    (is (nil? (chrome/key->step-action " " {:target {:tagName "INPUT"}})))
    (is (= :next (chrome/key->step-action
                  "ArrowRight" {:target {:tagName "DIV"}}))))
  (testing "r3f_hit, r3f_sdf_text, and non-finite opacity parity"
    (is (nil? (rhit/world->unit-2d [1 1] [-6 -4 1] :r3f-3d)))
    (is (nil? (rhit/event->xy #js {:point #js {:x ##NaN :y 1.0}} 0.0)))
    (is (nil? (rhit/ray->plane-xy
               #js {:origin #js {:x 0 :y 0 :z 5}
                    :direction #js {:x 0 :y 0 :z -1}} ##NaN)))
    (is (nil? (sdf-text/label-plan
               {:id "l" :text "x" :pos [##NaN 0 0]} true)))
    (let [lp (sdf-text/label-plan
              {:id "l" :text "x" :pos [0 0 0]
               :font-size 500 :opacity 0.25} true)]
      (is (= 28.0 (:font-size-px lp)))
      (is (= 0.25 (:opacity lp))))
    (let [bad-ir (ir/make-ir "op" :custom
                             [{:mark/id "r1" :mark/kind :rect
                               :mark/x 0.1 :mark/y 0.1 :mark/w 0.2 :mark/h 0.2
                               :mark/opacity ##NaN}
                              {:mark/id "l1" :mark/kind :line
                               :mark/x 0.1 :mark/y 0.1 :mark/x2 0.3 :mark/y2 0.3
                               :mark/opacity ##Inf}])
          xml-s (svg/hiccup->svg-str (svg/render-ir bad-ir))
          pl (r3f-plan/ir->render-plan bad-ir)]
      (is (not (str/includes? xml-s "NaN")))
      (is (not (str/includes? xml-s "Infinity")))
      (is (= 1.0 (:opacity (first (get-in pl [:batches :rects])))))
      (is (= 1.0 (:opacity (first (get-in pl [:batches :lines]))))))))

(deftest hull-graph-layout-and-hostile-xml-test
  (testing "diagonal thin hull, CW hull, mixed-type sort, clamp-pin, focus"
    (let [w 5e-7
          h (gh/convex-hull [[0.0 0.0] [1.0 1.0] [0.5 (+ 0.5 w)]])
          hs (gh/convex-hull [[0.0 0.0] [1e308 1e308]
                              [0.5e308 (+ 0.5e308 5e301)]])]
      (is (false? (gh/point-in-hull? [0.5 (- 0.5 (* 0.5 w))] h)))
      (is (false? (gh/point-in-hull? [0.5e308 (- 0.5e308 2.5e301)] hs))))
    (is (true? (gh/point-in-hull? [0.5 0.5] [[0 0] [0 1] [1 1] [1 0]])))
    (is (map? (gh/collapse-groups
               {:nodes [{:id "a" :group "g1"} {:id "b" :group 2}] :edges []}
               ["g1" 2])))
    (is (map? (gl/layout-grouped-2d
               [{:id "a" :group "g1"} {:id :b :group 2}])))
    (is (= {} (gl/layout-grouped-2d "bad")))
    (is (= 2 (count (gl/clamp-pin [0.5]))))
    (let [rad (gl/layout-radial-hops
               {:focus :a :rings {0 [:a]} :unreachable [:a :u] :max-hop 0})]
      (is (= [0.5 0.5] (get rad :a)))))
  (testing "hostile XML escaping across sequence, erd, and flowgraph"
    (let [hostile "<script>&\"'\u0000\u0007"
          irs [(seq-block/build-ir (str "sequenceDiagram\nA->>B: " hostile))
               (erd-block/build-ir
                {:entities [{:id "E1" :attributes
                             [{:type "str" :name hostile :keys []}]}]
                 :relations []})
               (fg-block/build-ir
                {:nodes [{:id "N1" :label hostile :shape :rect}]
                 :edges []})]]
      (doseq [pir irs]
        (let [xs (svg/hiccup->svg-str (svg/render-ir pir {:y-flip? true}))]
          (is (not (str/includes? xs "<script")))
          (is (str/includes? xs "&lt;script")))))))

(deftest wave5-close-regressions-test
  (testing "safe-idx, activation header cap, and step-messages clamping"
    (doseq [idx [2.147483648E9 1e10 1e18 1e20 -1e20 1e308 -1e308]]
      (let [lay (seq-layout/layout
                 {:participants [{:id "A"} {:id "B"}]
                  :messages [{:id "m0" :from "A" :to "B"}
                             {:id "m1" :from "B" :to "A"}]
                  :activations [{:participant "A" :start idx :end idx}]})]
        (is (every? #(and (<= 0.08 (:y %))
                          (<= (+ (:y %) (:h %)) 0.8500001)
                          (>= (:h %) 0.01))
                    (:activations lay)))))
    (doseq [m-cnt [2 3]]
      (let [msgs (mapv #(hash-map :id (str "m" %) :from "A" :to "B")
                       (range m-cnt))
            lay (seq-layout/layout
                 {:participants [{:id "A"} {:id "B"}]
                  :messages msgs
                  :activations [{:participant "A" :start 0 :end 0}]})
            act (first (:activations lay))]
        (is (<= 0.08 (:y act)))
        (is (<= (+ (:y act) (:h act)) 0.8500001))
        (is (>= (:h act) 0.01))))
    (doseq [st [1e25 1e308 -1e308]]
      (is (:valid? (ir/validate-ir
                    (seq-block/build-ir seq-block/default-mermaid
                                        {:step st}))))))
  (testing "mixed-type dedup-items and non-sequential collections"
    (is (:valid? (ir/validate-ir
                  (seq-block/build-ir
                   {:participants [{:id "0"} {:id 0} {:id :a} {:id ":a"}]
                    :messages 42 :notes 42}))))
    (is (:valid? (ir/validate-ir
                  (erd-block/build-ir
                   {:entities [{:id "0"} {:id 0} {:id "1"} {:id 1}
                               {:id :a} {:id ":a"}]
                    :relations 42}))))
    (is (:valid? (ir/validate-ir
                  (fg-block/build-ir
                   {:nodes [{:id "0"} {:id 0} {:id "1"} {:id 1}
                            {:id :a} {:id "a"}]
                    :edges 42 :subgraphs 42})))))
  (testing "elk overflow/duplicate fallback, ray nil coords, flowchart, hull"
    (let [g {:nodes [{:id :a :label "A"} {:id :b :label "B"}]
             :edges [{:id :e0 :from :a :to :b}]}
          bad [(fn [_] {:children [{:id "a" :x 1e308 :y 0 :width 1e308}
                                   {:id "b" :x 0 :y 0 :width 10}]})
               (fn [_] {:children [{:id "a" :x -1e308 :y 0 :width 10}
                                   {:id "b" :x 1e308 :y 0 :width 10}]})
               (fn [_] {:children [{:id "a" :x 0 :y 0 :width 10}
                                   {:id "a" :x 20 :y 0 :width 10}]})]]
      (doseq [f bad]
        (is (= :sugiyama-fallback
               (:layout-engine
                (elk/layout-with-elk-or-sugiyama g {:elk-layout-fn f}))))))
    (is (nil? (rhit/ray->plane-xy
               #js {:origin #js {:x nil :y nil :z 5}
                    :direction #js {:x 0 :y 0 :z -1}} 0.0)))
    (is (nil? (rhit/ray->plane-xy
               #js {:origin #js {:x 0 :y 0 :z 5}
                    :direction #js {:x nil :y 0 :z -1}} 0.0)))
    (let [spam (str "flowchart TD\n" (apply str (repeat 4000 "-- ")) "X")
          ast (fc-parse/parse spam)]
      (is (empty? (:nodes ast))))
    (let [res (gh/collapse-groups
               {:nodes [{:id "a" :group "g1"}
                        {:id "b" :group 2}
                        {:id "c" :group :g3}]
                :edges [{:source "b" :target "c" :weight 1.0}]}
               [2 :g3])]
      (is (= #{"2" "g3"} (set (:collapsed-groups res))))
      (is (= #{"g1"} (set (:expanded-groups res))))
      (is (= 2 (count (filter :supernode? (:nodes res)))))
      (is (= 1 (count (remove :supernode? (:nodes res))))))))

(deftest sequence-final-edge-regressions-test
  (testing "non-sequential :activations and :frames return valid IR (B1)"
    (doseq [edn [{:participants [{:id "A"}] :activations 42}
                 {:participants [{:id "A"}] :frames 42}
                 {:participants [{:id "A"}] :activations 42 :frames 42}]]
      (let [rep (ir/validate-ir (seq-block/build-ir edn))]
        (is (:valid? rep) (str (:errors rep))))))
  (testing "message, note, and frame colliding IDs stay unique (B2)"
    (let [edn {:participants [{:id "A"} {:id "B"}]
               :messages [{:id "0" :from "A" :to "B" :text "m0"}
                          {:id "frame-0" :from "B" :to "A" :text "mf"}]
               :notes [{:id "0" :text "n0" :at 0}
                       {:id "frame-0" :text "nf" :at 1}]
               :frames [{:kind :loop :label "L" :start 0 :end 1}]}
          rep (ir/validate-ir (seq-block/build-ir edn))]
      (is (:valid? rep) (str (:errors rep)))
      (is (true? (:unique-ids? rep)))))
  (testing "activation y stays strictly >= 0.08 after clamp (N1)"
    (let [lay (seq-layout/layout
               {:participants [{:id "A"} {:id "B"}]
                :messages [{:id "m0" :from "A" :to "B"}
                           {:id "m1" :from "B" :to "A"}]
                :activations [{:participant "A" :start 0 :end 1}]})]
      (is (every? #(>= (:y %) 0.08) (:activations lay))))))
