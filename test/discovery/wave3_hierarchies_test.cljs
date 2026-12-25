(ns discovery.wave3-hierarchies-test
  "Wave 3 unit, regression (C-1..C-3), seeded PBT invariants for tree, treemap,
   circlepacking, and movingbubbles, SDF shader check, and 14-block parity."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.catalog :as bcat]
            [discovery.ir :as ir]
            [discovery.layouts.chord :as chord]
            [discovery.layouts.circlepack :as cpack]
            [discovery.layouts.kde2d :as kde2d]
            [discovery.layouts.movingbubbles :as mb]
            [discovery.layouts.sankey :as sankey]
            [discovery.layouts.tree :as tree]
            [discovery.layouts.treemap :as treemap]
            [discovery.pbt :as pbt]
            [discovery.platform :as p]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.svg :as svg]
            [discovery.render.webgl-sdf :as wsdf]
            [discovery.topojson :as topo]))

(defn- unit01?
  [x]
  (and (p/finite? x) (<= -1e-9 x 1.000000001)))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps] (and (p/finite? a) (p/finite? b) (<= (p/abs (- a b)) eps))))

(defn- dist
  [x1 y1 x2 y2]
  (let [dx (- x2 x1) dy (- y2 y1)]
    (p/sqrt (+ (* dx dx) (* dy dy)))))

(defn- gen-weighted-tree
  [rng prefix depth]
  (let [[r1 n-ch] (pbt/gen-int rng 2 4)]
    (if (>= depth 2)
      (let [[r2 v] (pbt/gen-double r1 1.0 100.0)]
        [r2 {:id prefix :label prefix :value v}])
      (let [[r-end kids]
            (reduce (fn [[r acc] i]
                      (let [[r* c] (gen-weighted-tree
                                    r (str prefix "-" i) (inc depth))]
                        [r* (conj acc c)]))
                    [r1 []]
                    (range n-ch))]
        [r-end {:id prefix :label prefix :children kids}]))))

(defn- leaf-weight-sum
  [node]
  (if (seq (:children node))
    (reduce + 0.0 (map leaf-weight-sum (:children node)))
    (max 0.0 (double (or (:value node) 0.0)))))

(defn- rects-overlap?
  [a b eps]
  (and (< (:x a) (- (+ (:x b) (:w b)) eps))
       (> (+ (:x a) (:w a)) (+ (:x b) eps))
       (< (:y a) (- (+ (:y b) (:h b)) eps))
       (> (+ (:y a) (:h a)) (+ (:y b) eps))))

(defn- rect-contained?
  [child parent eps]
  (and (>= (:x child) (- (:x parent) eps))
       (>= (:y child) (- (:y parent) eps))
       (<= (+ (:x child) (:w child)) (+ (:x parent) (:w parent) eps))
       (<= (+ (:y child) (:h child)) (+ (:y parent) (:h parent) eps))))

(deftest carry-over-c1-c2-c3-regression-test
  (testing "C-1: kde2d rejects extreme negative grid dims before (long ...)"
    (let [grid {:grid/nx -1e30 :grid/ny -1.7e308
                :grid/values [[0.1 0.2] [0.3 0.4]] :grid/max-density 0.4}]
      (is (= [] (kde2d/extract-contours grid [0.5])))
      (is (= [] (kde2d/extract-contours
                 (assoc grid :grid/nx -1e300 :grid/ny 2) [0.5])))))
  (testing "C-2: topojson guards malformed arcs, transforms, list arcs, coords"
    (is (= [[[1.0 2.0]]] (topo/decode-arcs
                          {:arcs [[[1 2]]]
                           :transform {:scale 42 :translate "bad"}}))
        "non-seq scale/translate still decode safely with defaults")
    (is (= [] (topo/geometry->rings [] {:type "Polygon" :arcs 99})))
    (is (= [] (topo/geometry->rings [] {:type "MultiPolygon" :arcs :bad})))
    (is (= [[2 2] [1 1]] (topo/resolve-arc-ref (list (list [1 1] [2 2])) -1)))
    (is (= [] (topo/resolve-arc-ref [[[0 0]]] -99999999999999999999)))
    (is (= [] (topo/unwrap-ring [nil "x" [nil 1] [1 nil]])))
    (is (= [[0.0 1.0]] (topo/unwrap-ring [nil [0 1] [5 nil]]))))
  (testing "C-3: sankey and chord flag :layout/overflow? on Double/MAX sums"
    (let [sk-ov (sankey/compute-sankey
                 {:nodes [{:id "a"} {:id "b"} {:id "c"}]
                  :links [{:source "a" :target "c" :value 1.5e308}
                          {:source "b" :target "c" :value 1.5e308}]})
          sk-ok (sankey/compute-sankey
                 {:nodes [{:id "a"} {:id "b"}]
                  :links [{:source "a" :target "b" :value 10.0}]})
          ch-ov (chord/compute-chord [[0.0 1.5e308] [1.5e308 1.5e308]])
          ch-ok (chord/compute-chord [[0.0 10.0] [5.0 0.0]])]
      (is (true? (:layout/overflow? sk-ov)))
      (is (false? (:layout/overflow? sk-ok)))
      (is (true? (:layout/overflow? ch-ov)))
      (is (false? (:layout/overflow? ch-ok))))))

(deftest tree-invariants-and-collapse-test
  (testing "cycle safety, bounded depth, determinism, and H/V/radial bounds"
    (let [cyc {:id "a" :children [{:id "b" :children [{:id "a"}]}]}
          deep (reduce (fn [acc i] {:id (str "d" i) :children [acc]})
                       {:id "leaf"} (range 25))]
      (is (= 2 (count (:layout/nodes (tree/compute-tree cyc)))))
      (is (<= (:layout/max-depth (tree/compute-tree deep {:max-depth 5})) 5))
      (doseq [orient [:vertical :horizontal :radial]]
        (let [r1 (tree/compute-tree deep {:orientation orient :max-depth 8})
              r2 (tree/compute-tree deep {:orientation orient :max-depth 8})]
          (is (= r1 r2))
          (is (every? #(and (unit01? (:x %)) (unit01? (:y %)))
                      (:layout/nodes r1)))))))
  (testing "collapse reduces visible nodes cleanly"
    (let [src {:id "root" :children [{:id "a" :children [{:id "a1"}
                                                          {:id "a2"}]}
                                     {:id "b"}]}
          full (tree/compute-tree src)
          coll (tree/compute-tree
                src {:collapsed (tree/toggle-collapsed #{} "a")})]
      (is (= 5 (count (:layout/nodes full))))
      (is (= 3 (count (:layout/nodes coll)))))))

(defn- check-treemap-tree
  [sample]
  (let [res (treemap/compute-treemap sample {:padding 0.04 :inner-pad 0.0})
        nodes (:layout/nodes res)
        leaves (:layout/leaves res)
        by-id (into {} (map (juxt :id identity)) nodes)
        by-par (group-by :parent-id nodes)
        tot-area (* (:w (:layout/bounds res)) (:h (:layout/bounds res)))
        tot-w (leaf-weight-sum sample)
        sum-leaf-area (reduce + 0.0 (map #(* (:w %) (:h %)) leaves))]
    (is (every? #(and (unit01? (:x %)) (unit01? (:y %))
                      (>= (:w %) 0.0) (>= (:h %) 0.0)) nodes))
    (is (every? #(rect-contained? % (get by-id (:parent-id %)) 1e-9)
                (filter :parent-id nodes)))
    (doseq [[_ sibs] by-par
            i (range (count sibs))
            j (range (inc i) (count sibs))]
      (is (not (rects-overlap? (nth sibs i) (nth sibs j) 1e-9))))
    (is (approx= (/ sum-leaf-area tot-area)
                 (/ tot-w tot-w) 1e-6))))

(deftest treemap-pbt-and-edge-cases-test
  (testing "seeded PBT: containment, no sibling overlap, area conservation"
    (loop [k 0 rng (pbt/make-rng 303)]
      (when (< k 18)
        (let [[r* sample] (gen-weighted-tree rng "r" 0)]
          (check-treemap-tree sample)
          (recur (inc k) r*)))))
  (testing "extreme weights 1e308, 1e-308, zero, empty, singleton"
    (let [huge {:id "r" :children [{:id "a" :value 1e308}
                                   {:id "b" :value 1e308}]}
          tiny {:id "r" :children [{:id "a" :value 1e-308}
                                   {:id "b" :value 2e-308}]}
          zero {:id "r" :children [{:id "a" :value 0} {:id "b" :value -5}]}
          one {:id "solo" :value 42.0}]
      (is (true? (:layout/overflow? (treemap/compute-treemap huge))))
      (is (= 2 (count (:layout/leaves (treemap/compute-treemap huge)))))
      (is (= 2 (count (:layout/leaves (treemap/compute-treemap tiny)))))
      (is (empty? (:layout/nodes (treemap/compute-treemap zero))))
      (is (empty? (:layout/nodes (treemap/compute-treemap nil))))
      (is (= 1 (count (:layout/leaves (treemap/compute-treemap one))))))))

(defn- check-circlepack-tree
  [sample]
  (let [opts {:padding 0.05 :inner-pad 0.02}
        res (cpack/compute-circlepack sample opts)
        res2 (cpack/compute-circlepack sample opts)
        nodes (:layout/nodes res)
        by-id (into {} (map (juxt :id identity)) nodes)]
    (is (= res res2))
    (is (every? #(and (unit01? (:x %)) (unit01? (:y %))
                      (p/finite? (:r %)) (>= (:r %) 0.0)) nodes))
    (is (every? (fn [c]
                  (let [par (get by-id (:parent-id c))]
                    (<= (+ (dist (:x c) (:y c) (:x par) (:y par)) (:r c))
                        (+ (:r par) 1e-6))))
                (filter :parent-id nodes)))
    (doseq [[_ sibs] (group-by :parent-id nodes)
            i (range (count sibs)) j (range (inc i) (count sibs))]
      (let [a (nth sibs i) b (nth sibs j)]
        (is (>= (dist (:x a) (:y a) (:x b) (:y b))
                (- (+ (:r a) (:r b)) 1e-6)))))))

(deftest circlepack-pbt-and-edge-cases-test
  (testing "seeded PBT: containment, no sibling overlap, determinism"
    (loop [k 0 rng (pbt/make-rng 404)]
      (when (< k 15)
        (let [[r* sample] (gen-weighted-tree rng "c" 0)]
          (check-circlepack-tree sample)
          (recur (inc k) r*)))))
  (testing "extreme weights, zero, empty, singleton"
    (let [huge {:id "r" :children [{:id "a" :value 1e308}
                                   {:id "b" :value 1e308}]}
          tiny {:id "r" :children [{:id "a" :value 1e-308}
                                   {:id "b" :value 3e-308}]}
          one {:id "solo" :value 7.0}]
      (is (true? (:layout/overflow? (cpack/compute-circlepack huge))))
      (is (= 3 (count (:layout/nodes (cpack/compute-circlepack tiny)))))
      (is (empty? (:layout/nodes (cpack/compute-circlepack nil))))
      (is (= 1 (count (:layout/nodes (cpack/compute-circlepack one))))))))

(deftest movingbubbles-and-scrubber-test
  (testing "scrubber monotonicity, clamping, and wrap"
    (let [s0 (mb/make-scrubber 10.0 50.0)
          s1 (mb/step-scrubber s0 15.0 false)
          s2 (mb/step-scrubber s1 99.0 false)
          s3 (mb/step-scrubber s1 40.0 true)]
      (is (approx= 0.0 (:t-norm s0)))
      (is (approx= 25.0 (:time s1)))
      (is (approx= 50.0 (:time s2)))
      (is (approx= 1.0 (:t-norm s2)))
      (is (approx= 25.0 (:time s3)))))
  (testing "collision separation, determinism, and empty/single-event safety"
    (let [data {:states [{:id "s1" :x 0.3 :y 0.5} {:id "s2" :x 0.7 :y 0.5}]
                :events [{:entity "a" :state "s1" :time 0}
                         {:entity "b" :state "s1" :time 0}
                         {:entity "c" :state "s1" :time 0}
                         {:entity "a" :state "s2" :time 10}]}
          r1 (mb/layout-at-time data 0.0 {:iterations 16 :radius 0.03})
          r2 (mb/layout-at-time data 0.0 {:iterations 16 :radius 0.03})
          bubs (:layout/bubbles r1)]
      (is (= r1 r2))
      (is (every? #(and (unit01? (:x %)) (unit01? (:y %))) bubs))
      (doseq [i (range (count bubs)) j (range (inc i) (count bubs))]
        (let [a (nth bubs i) b (nth bubs j)]
          (is (>= (dist (:x a) (:y a) (:x b) (:y b))
                  (- (+ (:r a) (:r b)) 1e-3)))))
      (is (empty? (:layout/bubbles (mb/layout-at-time {} 0.0))))
      (is (= 1 (count (:layout/bubbles
                       (mb/layout-at-time
                        {:events [{:entity "x" :state "a" :time 5}]} 5.0))))))))

(deftest sdf-circle-material-and-all-14-blocks-parity-test
  (testing "custom GLSL SDF circle/ring ShaderMaterial builds cleanly"
    (let [^js m-disc (wsdf/make-sdf-circle-material
                      {:fill "#38bdf8" :stroke "#fff" :shape :sdf-disc})
          ^js m-ring (wsdf/make-sdf-circle-material
                      {:fill "#1e293b" :stroke "#38bdf8" :shape :sdf-ring})]
      (is (string? (.-fragmentShader m-disc)))
      (is (str/includes? (.-fragmentShader m-disc) "smoothstep"))
      (is (= 0.0 (.-value (.-uIsRing (.-uniforms m-disc)))))
      (is (= 1.0 (.-value (.-uIsRing (.-uniforms m-ring)))))
      (.dispose m-disc)
      (.dispose m-ring)))
  (testing "all 14+ catalog blocks validate & match across SVG/2D/3D"
    (is (>= (count bcat/blocks) 14))
    (doseq [bid bcat/block-ids]
      (let [plot-ir (bcat/build-default bid)
            rep (ir/validate-ir plot-ir)
            ir-ids (set (map ir/canonical-id (ir/ir-mark-ids plot-ir)))
            ir-cnt (ir/ir-mark-count plot-ir)
            svg-tree (svg/render-ir plot-ir {:y-flip? true :background "#000"})
            s-stats (svg/svg-stats svg-tree)
            p2d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-2d})
            p3d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-3d})]
        (is (:valid? rep) (str bid " errors: " (:errors rep)))
        (is (pos? ir-cnt) (str bid))
        (is (= ir-cnt (:mark-count s-stats)) (str bid " svg count"))
        (is (= ir-ids (:mark-ids s-stats)) (str bid " svg ids"))
        (is (= ir-cnt (:mark-count p2d)) (str bid " r3f-2d count"))
        (is (= ir-ids (:mark-ids p2d)) (str bid " r3f-2d ids"))
        (is (= ir-cnt (:mark-count p3d)) (str bid " r3f-3d count"))
        (is (= ir-ids (:mark-ids p3d)) (str bid " r3f-3d ids"))))))
