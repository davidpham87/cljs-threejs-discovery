(ns discovery.wave5-diagrams-test
  "Wave 5 unit, PBT, edge-case, and 20/20 dual-target parity tests for
   text_metrics, Mermaid parsers, sequence/sugiyama layouts, elk_adapter,
   shared_chrome, r3f_hit, r3f_sdf_text, and sequence/erd/flowgraph blocks."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.catalog :as bcat]
            [discovery.blocks.elk-adapter :as elk]
            [discovery.blocks.erd :as erd-block]
            [discovery.blocks.flowgraph :as fg-block]
            [discovery.blocks.sequence :as seq-block]
            [discovery.blocks.shared-chrome :as chrome]
            [discovery.ir :as ir]
            [discovery.layouts.sequence :as seq-layout]
            [discovery.layouts.sugiyama :as sugiyama]
            [discovery.mermaid.erd :as erd-parse]
            [discovery.mermaid.flowchart :as fc-parse]
            [discovery.mermaid.sequence :as seq-parse]
            [discovery.pbt :as pbt]
            [discovery.platform :as p]
            [discovery.render.r3f-hit :as rhit]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.r3f-sdf-text :as sdf-text]
            [discovery.render.svg :as svg]
            [discovery.text-metrics :as tm]))

(defn- approx=
  [a b eps]
  (<= (p/abs (- (double a) (double b))) (double eps)))

(defn- finite-in-unit?
  [v]
  (and (p/finite? v) (<= 0.0 (double v) 1.0)))

(defn- all-coords-unit?
  [pts]
  (every? (fn [[x y]] (and (finite-in-unit? x) (finite-in-unit? y))) pts))

(deftest text-metrics-test
  (testing "handles nil, empty, ASCII, Unicode, combining marks, and emoji"
    (is (= 0.0 (tm/measure-width nil 12)))
    (is (= 0.0 (tm/measure-width "" 12)))
    (is (pos? (tm/measure-width "Hello" 12)))
    (is (< (tm/measure-width "iiii" 12) (tm/measure-width "MMMM" 12)))
    (is (> (tm/measure-width "日本語" 12) (tm/measure-width "abc" 12)))
    (is (approx= (tm/measure-width "a" 12)
                 (tm/measure-width "a\u0301" 12) 1e-6))
    (is (pos? (tm/measure-width "🚀" 12))))
  (testing "wrapping, line-count, and bbox invariants"
    (is (= [""] (tm/wrap-text nil 100 12)))
    (is (= [""] (tm/wrap-text "" 100 12)))
    (is (>= (count (tm/wrap-text "alpha beta gamma delta epsilon" 45 12)) 2))
    (is (= 3 (tm/line-count "a\nb\nc")))
    (let [bb (tm/text-bbox "Wide label text" {:font-size 14 :pad-x 8 :pad-y 4})]
      (is (and (p/finite? (:width bb)) (pos? (:width bb))))
      (is (and (p/finite? (:height bb)) (pos? (:height bb))))))
  (testing "PBT monotonicity with string length"
    (let [res (pbt/check-prop
               "text-width-monotone" 40 501
               (fn [r]
                 (let [[r1 n] (pbt/gen-int r 1 20)]
                   [r1 (apply str (repeat n "a"))]))
               (fn [s]
                 (>= (tm/measure-width (str s "x") 12)
                     (tm/measure-width s 12))))]
      (is (:passed? res) (str res)))))

(deftest mermaid-sequence-parser-test
  (testing "parses participants, aliases, arrows, activations, frames, notes"
    (let [ast (seq-parse/parse seq-block/default-mermaid)]
      (is (= :sequence (:type ast)))
      (is (= 4 (count (:participants ast))))
      (is (= "User" (:label (first (:participants ast)))))
      (is (some :self? (:messages ast)))
      (is (some :dashed? (:messages ast)))
      (is (seq (:activations ast)))
      (is (= 1 (count (:frames ast))))
      (is (= 1 (count (:branches (first (:frames ast))))))
      (is (= 1 (count (:notes ast))))
      (is (empty? (:warnings ast)))))
  (testing "strips %% comments, tolerates malformed lines, deterministic"
    (let [src "sequenceDiagram\n%% comment\nA->>+B: hi\nGARBAGE!!!\nB-->>-A: ok"
          a1 (seq-parse/parse src)
          a2 (seq-parse/parse src)]
      (is (= a1 a2))
      (is (= 2 (count (:messages a1))))
      (is (= 1 (count (:activations a1))))
      (is (seq (:warnings a1)))))
  (testing "handles nil and empty input cleanly"
    (is (seq (:warnings (seq-parse/parse nil))))
    (is (= [] (:messages (seq-parse/parse ""))))))

(deftest mermaid-erd-parser-test
  (testing "parses entities, PK/FK/UK attributes, comments, and cardinalities"
    (let [ast (erd-parse/parse erd-block/default-mermaid)]
      (is (= :erd (:type ast)))
      (is (= 4 (count (:entities ast))))
      (is (= 3 (count (:relations ast))))
      (is (= ["PK"] (get-in ast [:entities 0 :attributes 0 :keys])))
      (is (= :zero-or-many (:to-card (first (:relations ast)))))
      (is (true? (:dashed? (nth (:relations ast) 2))))
      (is (empty? (:warnings ast)))))
  (testing "handles weird/unclosed input without throwing"
    (let [ast (erd-parse/parse "erDiagram\nUSER {\n  badline\n")]
      (is (= 1 (count (:entities ast))))
      (is (>= (count (:warnings ast)) 2)))))

(deftest mermaid-flowchart-parser-test
  (testing "parses shapes, edge styles/labels, and nested subgraphs"
    (let [src (str "flowchart TD\n"
                   "  subgraph outer [Outer]\n"
                   "    subgraph inner [Inner]\n"
                   "      A([Start]) -->|go| B{Check}\n"
                   "    end\n"
                   "    B -- fail --> C((Err))\n"
                   "    C -.-> D(Retry)\n"
                   "  end\n")
          ast (fc-parse/parse src)]
      (is (= :td (:direction ast)))
      (is (= 4 (count (:nodes ast))))
      (is (= 3 (count (:edges ast))))
      (is (= 2 (count (:subgraphs ast))))
      (is (= "outer" (:parent (second (:subgraphs ast)))))
      (is (= :stadium (:shape (first (:nodes ast)))))
      (is (= :diamond (:shape (second (:nodes ast)))))
      (is (= :circle (:shape (nth (:nodes ast) 2))))
      (is (empty? (:warnings ast))))))

(deftest sequence-and-sugiyama-layout-test
  (testing "sequence layout keeps all geometry finite and inside [0..1]"
    (let [lay (seq-layout/layout (seq-parse/parse seq-block/default-mermaid))]
      (is (= 4 (count (:participants lay))))
      (is (every? #(and (finite-in-unit? (:x %)) (finite-in-unit? (:y %))
                        (>= (:w %) 0.0) (>= (:h %) 0.0))
                  (:participants lay)))
      (is (every? #(all-coords-unit? (:points %)) (:messages lay)))))
  (testing "sugiyama breaks cycles & self-loops and respects TD/LR/BT/RL"
    (let [g {:nodes [{:id "a" :label "A" :subgraph "s1"}
                     {:id "b" :label "B" :subgraph "s1"}
                     {:id "c" :label "C"}]
             :edges [{:id "e1" :from "a" :to "b"}
                     {:id "e2" :from "b" :to "a"}
                     {:id "e3" :from "a" :to "a"}]
             :subgraphs [{:id "s1" :title "Group"}]}
          br (sugiyama/break-cycles ["a" "b" "c"] (:edges g))]
      (is (= 1 (count (:self-loops br))))
      (is (= 1 (count (:reversed-pairs br))))
      (doseq [dir [:td :lr :bt :rl]]
        (let [lay (sugiyama/layout-dag g {:direction dir})
              sg (first (:subgraphs lay))]
          (is (= dir (:direction lay)))
          (is (some? sg))
          (is (every? #(and (finite-in-unit? (:cx %))
                            (finite-in-unit? (:cy %)))
                      (:nodes lay)))
          (is (every? #(all-coords-unit? (:points %)) (:edges lay)))))))
  (testing "crow's-foot marker geometry returns finite unit segments"
    (doseq [k [:one :zero-or-one :many :one-or-many :zero-or-many]]
      (let [segs (sugiyama/crow-foot-markers k [0.5 0.5] [1.0 0.0] 0.02)]
        (is (seq segs))
        (is (every? all-coords-unit? segs))))))

(deftest elk-adapter-test
  (let [ast (fc-parse/parse fg-block/default-mermaid)]
    (testing "falls back automatically to Sugiyama when no elk fn given"
      (let [res (elk/layout-with-elk-or-sugiyama ast)
            ref (sugiyama/layout-dag ast)]
        (is (= :sugiyama-fallback (:layout-engine res)))
        (is (= (:nodes ref) (:nodes res)))))
    (testing "uses mocked caller-injected layout fn cleanly"
      (let [mock-fn (fn [spec]
                      {:layoutOptions (:layoutOptions spec)
                       :children (mapv (fn [i ch]
                                         (assoc ch :x (* i 150.0) :y 20.0))
                                       (range)
                                       (:children spec))})
            res (elk/layout-with-elk-or-sugiyama
                 ast {:elk-layout-fn mock-fn})]
        (is (= :elk-injected (:layout-engine res)))
        (is (= (count (:nodes ast)) (count (:nodes res))))
        (is (every? #(and (finite-in-unit? (:cx %))
                          (finite-in-unit? (:cy %)))
                    (:nodes res)))))
    (testing "falls back safely if injected elk fn throws"
      (let [res (elk/layout-with-elk-or-sugiyama
                 ast {:elk-layout-fn (fn [_] (throw (js/Error. "boom")))})]
        (is (= :sugiyama-fallback (:layout-engine res)))))))

(deftest shared-chrome-r3f-hit-and-sdf-test
  (testing "walkthrough stepper and keyboard mapping"
    (is (= :prev (chrome/key->step-action "ArrowLeft")))
    (is (= :next (chrome/key->step-action "ArrowRight")))
    (is (= :toggle-play (chrome/key->step-action " ")))
    (is (= :pause (chrome/key->step-action "Escape")))
    (is (nil? (chrome/key->step-action "x")))
    (let [s0 {:index 0 :total 5 :playing? false}
          s1 (chrome/step-walkthrough s0 :next)
          s2 (chrome/step-walkthrough s1 :prev)
          s3 (chrome/step-walkthrough s0 :prev)]
      (is (= 1 (:index s1)))
      (is (= 0 (:index s2)))
      (is (= 0 (:index s3)))))
  (testing "search filter preserves IR mark count, brush, theme, snapshot"
    (let [plot-ir (seq-block/build-ir)
          filtered (chrome/filter-ir-by-query plot-ir "UI")]
      (is (= (ir/ir-mark-count plot-ir) (ir/ir-mark-count filtered)))
      (is (pos? (get-in filtered [:ir/meta :search/match-count]))))
    (is (= #{"a"} (chrome/toggle-brush-id #{} "a")))
    (is (= #{} (chrome/toggle-brush-id #{"a"} "a")))
    (is (= "#f8fafc" (:bg (chrome/theme-for :light))))
    (is (= "data:image/png;base64,ok"
           (chrome/capture-canvas-png
            #js {:toDataURL (fn [_] "data:image/png;base64,ok")})))
    (is (nil? (chrome/capture-canvas-png #js {}))))
  (testing "r3f_hit ray-plane math guards behind-camera & parallel rays"
    (is (= [1.0 2.0]
           (rhit/ray->plane-xy
            #js {:origin #js {:x 1.0 :y 2.0 :z 5.0}
                 :direction #js {:x 0.0 :y 0.0 :z -1.0}} 0.0)))
    (is (nil? (rhit/ray->plane-xy
               #js {:origin #js {:x 1.0 :y 2.0 :z 5.0}
                    :direction #js {:x 0.0 :y 0.0 :z 1.0}} 0.0)))
    (is (nil? (rhit/ray->plane-xy
               #js {:origin #js {:x 0.0 :y 0.0 :z 1.0}
                    :direction #js {:x 1.0 :y 0.0 :z 0.0}} 0.0)))
    (is (= [0.5 0.5] (rhit/world->unit-2d [0.0 0.0] [6.0 4.0 1.0] :r3f-3d)))
    (is (nil? (rhit/set-hit-capture!
               #js {:pointerId 1
                    :target #js {:setPointerCapture
                                 (fn [_] (throw (js/Error. "DOMException")))}}
               true))))
  (testing "r3f_sdf_text label-plan returns pure WebGL-free metadata"
    (let [lp (sdf-text/label-plan
              {:id "l1" :pos [0.1 0.2 0.0] :text "Hello SDF"
               :fill "#fff" :font-size 12.0 :anchor "start"} true)]
      (is (= :troika-sdf (:renderer lp)))
      (is (= "left" (:anchor-x lp)))
      (is (pos? (:est-width lp)))
      (is (pos? (:est-height lp))))))

(deftest xml-escape-and-malformed-pbt-test
  (testing "XML-special chars escape cleanly in sequence SVG output"
    (let [src "sequenceDiagram\nA->>B: <tag attr=\"x\"> & 'y'"
          plot-ir (seq-block/build-ir src)
          xml-s (svg/hiccup->svg-str (svg/render-ir plot-ir {:y-flip? true}))]
      (is (str/includes? xml-s "&lt;tag"))
      (is (str/includes? xml-s "&amp;"))
      (is (str/includes? xml-s "&quot;"))
      (is (not (str/includes? xml-s "<tag")))))
  (testing "PBT: random garbage strings never throw in Mermaid parsers"
    (let [alphabet ["A" "B" "{" "}" "-->" "||--o{" "<x>" "%%" "end"
                    "loop" "alt" "subgraph" "Note" "\n" " " ":"]
          gen-src (fn [r]
                    (let [[r1 n] (pbt/gen-int r 1 18)
                          [r2 toks] (pbt/gen-vector r1 n
                                                    #(pbt/gen-element
                                                      % alphabet))]
                      [r2 (apply str toks)]))
          res (pbt/check-prop
               "mermaid-parsers-no-throw" 60 2026 gen-src
               (fn [s]
                 (let [a (seq-parse/parse s)
                       b (erd-parse/parse s)
                       c (fc-parse/parse s)]
                   (and (map? a) (map? b) (map? c)))))]
      (is (:passed? res) (str res)))))

(deftest all-20-blocks-dual-target-parity-test
  (testing "all 20/20 catalog blocks validate & match across SVG/2D/3D"
    (is (= 20 (count bcat/blocks)))
    (doseq [bid bcat/block-ids]
      (let [plot-ir (bcat/build-default bid)
            rep (ir/validate-ir plot-ir)
            ir-ids (set (map ir/canonical-id (ir/ir-mark-ids plot-ir)))
            ir-cnt (ir/ir-mark-count plot-ir)
            svg-tree (svg/render-ir plot-ir {:y-flip? true :background "#000"})
            s-stats (svg/svg-stats svg-tree)
            p2d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-2d})
            p3d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-3d})
            ir-b (ir/ir-bounds plot-ir)
            xml-s (svg/hiccup->svg-str svg-tree)
            det-ir (bcat/build-default bid)]
        (is (:valid? rep) (str bid " errors: " (:errors rep)))
        (is (= plot-ir det-ir) (str bid " determinism"))
        (is (pos? ir-cnt) (str bid))
        (is (= ir-cnt (:mark-count s-stats)) (str bid " svg count"))
        (is (= ir-ids (:mark-ids s-stats)) (str bid " svg ids"))
        (is (= ir-cnt (:mark-count p2d)) (str bid " r3f-2d count"))
        (is (= ir-ids (:mark-ids p2d)) (str bid " r3f-2d ids"))
        (is (= ir-b (:bounds p2d)) (str bid " r3f-2d bounds"))
        (is (= ir-cnt (:mark-count p3d)) (str bid " r3f-3d count"))
        (is (= ir-ids (:mark-ids p3d)) (str bid " r3f-3d ids"))
        (is (= ir-b (:bounds p3d)) (str bid " r3f-3d bounds"))
        (is (not (str/includes? xml-s "NaN")) (str bid " svg NaN"))
        (is (not (str/includes? xml-s "Infinity")) (str bid " svg Inf"))))))
