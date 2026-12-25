(ns discovery.wave3-edge-cases-test
  "Targeted Wave 3 regression tests for all reviewer & challenger findings:
   TM-CR1, MB-CR1, TM1-TM6, CP1-CP3, CP-OV, MB1-MB4, MB-CLAMP, T1-T7,
   H-1..H-8, M-1..M-5, and F1-F3."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.circlepacking :as cp-block]
            [discovery.blocks.movingbubbles :as mb-block]
            [discovery.blocks.tree :as tree-block]
            [discovery.blocks.treemap :as tm-block]
            [discovery.ir :as ir]
            [discovery.layouts.circlepack :as cpack]
            [discovery.layouts.movingbubbles :as mb]
            [discovery.layouts.tree :as tree]
            [discovery.layouts.treemap :as treemap]
            [discovery.platform :as p]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.webgl-sdf :as wsdf]
            [discovery.topojson :as topo]))

(defn- dist
  [x1 y1 x2 y2]
  (let [dx (- x2 x1) dy (- y2 y1)]
    (p/sqrt (+ (* dx dx) (* dy dy)))))

(defn- all-finite-values?
  [nodes]
  (every? #(and (p/finite? (:value %))
                (or (nil? (:raw-value %)) (p/finite? (:raw-value %))))
          nodes))

(deftest tree-ids-collapse-and-padding-test
  (testing "T1-T3 / H-6: disambiguate duplicate, kw/str, and diamond DAG IDs"
    (let [shared {:id "s" :children [{:id "x"}]}
          dag {:id "r"
               :children [{:id "l" :children [shared]}
                          {:id "rt" :children [shared]}
                          {:id :dup :label "kw"}
                          {:id "dup" :label "str"}]}
          res (tree/compute-tree dag)
          ids (map :id (:layout/nodes res))
          plot-ir (tree-block/build-ir dag)]
      (is (= 9 (count ids)))
      (is (= 9 (count (set ids))))
      (is (:valid? (ir/validate-ir plot-ir))
          (str (:errors (ir/validate-ir plot-ir))))))
  (testing "T4: safe padding keeps collapsed nodes strictly in [0..1]"
    (let [src {:id "root" :children [{:id "a" :children [{:id "a1"}]}
                                     {:id "b" :children [{:id "b1"}]}]}]
      (doseq [orient [:vertical :horizontal :radial]]
        (let [plot-ir (tree-block/build-ir
                       src {:orientation orient :padding 0.02
                            :collapsed #{"a" "b"}})
              rep (ir/validate-ir plot-ir)]
          (is (:valid? rep) (str orient " " (:errors rep)))))))
  (testing "T5-T7: unnamed :name fallback and self-cycle root collapse flag"
    (let [src {:id "root"
               :children [{:name "sub"
                           :children [{:name "leaf1"} {:name "leaf2"}]}]}
          coll (tree/compute-tree src {:collapsed #{"sub"}})
          sub (first (filter #(= "sub" (:id %)) (:layout/nodes coll)))
          self-cyc {:id "a" :children [{:id "a"}]}
          r-cyc (first (:layout/nodes
                        (tree/compute-tree self-cyc {:collapsed #{"a"}})))]
      (is (= 2 (:hidden-count sub)))
      (is (true? (:collapsed? sub)))
      (is (false? (:collapsed? r-cyc)))
      (is (= 0 (:hidden-count r-cyc))))))

(deftest treemap-regressions-test
  (testing "TM-CR1: worst-aspect guards [1e10, 100.0, 1e-308] without throwing"
    (let [src {:id "r" :children [{:id "a" :value 1e10}
                                  {:id "b" :value 100.0}
                                  {:id "c" :value 1e-308}]}
          res (treemap/compute-treemap src)]
      (is (= 3 (count (:layout/leaves res))))
      (is (all-finite-values? (:layout/nodes res)))))
  (testing "TM1/TM2: unnamed depth >= 2 nodes are never dropped"
    (let [src {:children [{:children [{:value 10} {:value 20}]}
                          {:children [{:value 30}]}]}
          res (treemap/compute-treemap src)]
      (is (= 3 (count (:layout/leaves res))))))
  (testing "TM3/H-4: custom :bounds sanitized inside [0..1]"
    (let [src {:id "r" :children [{:id "a" :value 1} {:id "b" :value 2}]}
          res (treemap/compute-treemap
               src {:bounds {:x ##NaN :y 0.8 :w 2.0 :h 0.5}})
          b (:layout/bounds res)]
      (is (<= 0.0 (:x b) 1.0))
      (is (<= 0.0 (:y b) 1.0))
      (is (<= (+ (:x b) (:w b)) 1.0000001))
      (is (<= (+ (:y b) (:h b)) 1.0000001))))
  (testing "TM4-5/H-6, M-1, and depth-1 caller color preservation"
    (let [shared {:id "s" :value 5}
          dag {:id "r" :children [{:id "g1" :color "#ff0000"
                                   :children [shared {:id :k :value 3}]}
                                  {:id "g2" :children [shared
                                                       {:id "k" :value 4}]}]}
          res (treemap/compute-treemap dag)
          g1 (first (filter #(= "g1" (:id %)) (:layout/nodes res)))
          huge {:id "r" :children [{:id "a" :value 1e308}
                                   {:id "b" :value 1e308}]}
          hv (treemap/compute-treemap huge)
          h-ir (tm-block/build-ir huge)]
      (is (= "#ff0000" (:color g1)))
      (is (:valid? (ir/validate-ir (tm-block/build-ir dag))))
      (is (true? (:layout/overflow? hv)))
      (is (p/finite? (:layout/total-value hv)))
      (is (all-finite-values? (:layout/nodes hv)))
      (is (p/finite? (get-in h-ir [:ir/meta :treemap/total-value]))))))

(defn- max-relative-overlap
  [nodes]
  (let [leaves (filter :leaf? nodes)]
    (reduce (fn [mx i]
              (reduce (fn [m j]
                        (let [a (nth leaves i) b (nth leaves j)
                              d (dist (:x a) (:y a) (:x b) (:y b))
                              ov (- (+ (:r a) (:r b)) d)
                              min-r (min (:r a) (:r b))]
                          (max m (if (pos? min-r) (/ ov min-r) 0.0))))
                      mx (range (inc i) (count leaves))))
            0.0 (range (count leaves)))))

(deftest circlepack-regressions-test
  (testing "CP1, CP2/CP3/H-6, M-1, and caller depth-1 color"
    (let [unnamed {:children [{:children [{:value 5} {:value 8}]}
                              {:children [{:value 13}]}]}
          shared {:id "s" :value 4}
          dag {:id "r" :children [{:id "g1" :color "#00ff88"
                                   :children [shared {:id :k :value 2}]}
                                  {:id "g2" :children [shared
                                                       {:id "k" :value 3}]}]}
          res (cpack/compute-circlepack dag)
          g1 (first (filter #(= "g1" (:id %)) (:layout/nodes res)))
          huge {:id "r" :children [{:id "a" :value 1e308}
                                   {:id "b" :value 1e308}]}
          hv (cpack/compute-circlepack huge)]
      (is (= 3 (count (filter :leaf? (:layout/nodes
                                      (cpack/compute-circlepack unnamed))))))
      (is (= "#00ff88" (:color g1)))
      (is (:valid? (ir/validate-ir (cp-block/build-ir dag))))
      (is (true? (:layout/overflow? hv)))
      (is (p/finite? (:layout/total-value hv)))
      (is (all-finite-values? (:layout/nodes hv)))))
  (testing "CP-OV: extreme 1e18 vs 1.0 ratio keeps 0 pairs >5% overlap"
    (let [smalls (mapv (fn [i] {:id (str "s" i) :value 1.0}) (range 10))
          src {:id "r" :children (into [{:id "b1" :value 1e18}
                                        {:id "b2" :value 1e18}] smalls)}
          res (cpack/compute-circlepack src)]
      (is (<= (max-relative-overlap (:layout/nodes res)) 0.05))))
  (testing "perf sanity: 40 siblings pack cleanly and deterministically"
    (let [src {:id "r" :children (mapv (fn [i] {:id (str "n" i)
                                                :value (double (inc i))})
                                       (range 40))}
          r1 (cpack/compute-circlepack src)
          r2 (cpack/compute-circlepack src)]
      (is (= r1 r2))
      (is (= 41 (count (:layout/nodes r1))))
      (is (<= (max-relative-overlap (:layout/nodes r1)) 0.01)))))

(deftest movingbubbles-regressions-test
  (testing "MB1 & non-map states fallback & unspawned entity omission"
    (let [bad {:states ["not-a-map" 42]
               :events [{:state "s1" :time 0}
                        {:entity "e1" :time 0}
                        {:entity "e0" :state "s1" :time 0}
                        {:entity "e1" :state "s1" :time 10}]}
          at-0 (mb/layout-at-time bad 0.0)
          at-10 (mb/layout-at-time bad 10.0)]
      (is (= ["s1"] (mapv :id (:layout/states at-0))))
      (is (= ["e0"] (mapv :id (:layout/bubbles at-0))))
      (is (= ["e0" "e1"] (mapv :id (:layout/bubbles at-10))))))
  (testing "MB4 continuity at dt=0 and interpolated focus attraction"
    (let [data {:states [{:id "a" :x 0.2 :y 0.5} {:id "b" :x 0.8 :y 0.5}]
                :events [{:entity "e" :state "a" :time 0}
                         {:entity "e" :state "b" :time 10}
                         {:entity "z" :state "b" :time 20}]}
          b0 (first (filter #(= "e" (:id %))
                            (:layout/bubbles (mb/layout-at-time data 10.0))))
          b3 (first (filter #(= "e" (:id %))
                            (:layout/bubbles (mb/layout-at-time data 13.0))))]
      (is (= 0.0 (:alpha b0)))
      (is (< (:x b0) 0.35))
      (is (= 0.5 (:alpha b3)))
      (is (< 0.4 (:x b3) 0.6))))
  (testing "MB2/H-5 focus clamp + non-finite coords/times + MB-CLAMP"
    (let [data {:states [{:id "a" :x ##NaN :y ##Inf}
                         {:id "b" :x -5.0 :y 5.0}]
                :events [{:entity "e" :state "a" :time 0}
                         {:entity "f" :state "b" :time ##NaN}]}
          plot-ir (mb-block/build-ir data {:time ##Inf})]
      (is (:valid? (ir/validate-ir plot-ir))
          (str (:errors (ir/validate-ir plot-ir))))
      (is (= 1.0 (:t-norm (mb/make-scrubber 0.0 10.0 {:time ##Inf}))))
      (is (= 0.0 (:t-norm (mb/make-scrubber 0.0 10.0 {:time ##-Inf}))))
      (is (= 0.0 (:t-norm (mb/make-scrubber 0.0 10.0 {:time ##NaN}))))))
  (testing "MB3/H-8/MB-CR1 overflow-safe scrubber on -1e308..1e308"
    (let [s0 (mb/make-scrubber -1e308 1e308 {:time -1e308})
          s-mid (mb/make-scrubber -1e308 1e308 {:t-norm 0.5})
          s-hi (mb/make-scrubber -1e308 1e308 {:time 1e308})
          s-wrap (mb/step-scrubber (mb/make-scrubber -1e308 1e308
                                                     {:time 0.9e308})
                                   0.2e308 true)
          s-inf (mb/step-scrubber s-hi 1e308 true)]
      (is (= 0.0 (:t-norm s0)))
      (is (p/finite? (:time s-mid)))
      (is (= 1.0 (:t-norm s-hi)))
      (is (p/finite? (:time s-wrap)))
      (is (p/finite? (:time s-inf))))))

(deftest topojson-and-render-plan-regressions-test
  (testing "H-1..H-3 / F3 / M-2: topojson malformed inputs"
    (is (= [] (topo/ring->equirect-subpaths [nil "bad" [nil 1]])))
    (is (= [] (topo/stitch-ring [[[0 0]]] :not-a-seq)))
    (is (= [] (topo/topology->features
               {:objects {:countries {:type "GeometryCollection"
                                      :geometries :bad}}} :countries)))
    (is (= [[1e308 0.0]]
           (topo/decode-arc [[1e308 0] [1e308 0]] [1.0 1.0] [0.0 0.0])))
    (is (= [] (topo/arcs->segment-coords topo/sample-topology ##NaN))))
  (testing "F1: :r3f-3d square aspect preserves circlepacking containment"
    (let [cp-ir (cp-block/build-ir)
          mb-ir (mb-block/build-ir)
          rt-ir (tree-block/build-ir tree-block/default-data
                                     {:orientation :radial})
          p3d (r3f-plan/ir->render-plan cp-ir {:engine :r3f-3d})
          [vw vh _] (:viewport p3d)
          pts (get-in p3d [:batches :points])
          root-p (first (filter #(= "grp-world" (:id %)) pts))]
      (is (= vw vh))
      (is (= :square (:ir/aspect mb-ir)))
      (is (= :square (:ir/aspect rt-ir)))
      (doseq [c pts :when (not= "grp-world" (:id c))]
        (let [[rx ry _] (:pos root-p)
              [cx cy _] (:pos c)]
          (is (<= (+ (dist rx ry cx cy) (:r c)) (+ (:r root-p) 1e-6)))))))
  (testing "F2 / H-7 / M-3 / M-5: monotonic SDF order, sanitize, shader guard"
    (let [cp-ir (cp-block/build-ir)
          p2d (r3f-plan/ir->render-plan cp-ir {:engine :r3f-2d})
          orders (map :order (get-in p2d [:batches :points]))
          ^js m-2d (wsdf/make-sdf-circle-material
                    {:fill "#38bdf8" :stroke "#fff" :opacity ##NaN
                     :stroke-width -2.0 :shape :sdf-ring :depth-write? false})]
      (is (apply < orders))
      (is (false? (.-depthWrite m-2d)))
      (is (str/includes? (.-fragmentShader m-2d) "uOpacity"))
      (is (str/includes? (.-fragmentShader m-2d) "step(0.001, uStrokeWidth)"))
      (is (= 0.0 (.-value (.-uStrokeWidth (.-uniforms m-2d)))))
      (.dispose m-2d))))

(deftest mb-wrap-overflow-and-subnormal-test
  (testing "R2-1/MB-WRAP-OVF/NEW-1: finite span overflow diff & half-span wrap"
    (let [s-ovf (mb/step-scrubber (mb/make-scrubber -1e308 0.5e308
                                                    {:time 0.4e308})
                                  0.5e308 true)
          s-neg1 (mb/step-scrubber (mb/make-scrubber -1e308 1e308
                                                     {:time -1e308})
                                   -1e307 true)
          s-neg2 (mb/step-scrubber (mb/make-scrubber -1e308 1e308
                                                     {:time -1e308})
                                   -1e306 true)
          s-neg3 (mb/step-scrubber (mb/make-scrubber -1.7e308 1.7e308
                                                     {:time -1.7e308})
                                   -1e306 true)]
      (doseq [sc [s-ovf s-neg1 s-neg2 s-neg3]]
        (is (p/finite? (:time sc)))
        (is (p/finite? (:t-norm sc)))
        (is (<= (:t-min sc) (:time sc) (:t-max sc)))
        (is (<= 0.0 (:t-norm sc) 1.0)))
      (is (< (:time s-ovf) 0.0))))
  (testing "MB-SUBNORMAL: 0.0..4.9e-324 preserves t-norm and step"
    (let [hi 4.9e-324
          s-t (mb/make-scrubber 0.0 hi {:time hi})
          s-n (mb/make-scrubber 0.0 hi {:t-norm 1.0})
          s-step (mb/step-scrubber (mb/make-scrubber 0.0 hi) hi false)]
      (is (= 1.0 (:t-norm s-t)))
      (is (= hi (:time s-n)))
      (is (= 1.0 (:t-norm s-n)))
      (is (= hi (:time s-step)))
      (is (= 1.0 (:t-norm s-step))))))

(deftest mb-nil-id-tree-edge-coll-and-new2-test
  (testing "MB-NIL-ID-COLL: nil state id does not drop explicit s0"
    (let [data {:states [{:id nil :label "Blank"}
                         {:id "s0" :label "Zero"}]
                :events [{:entity "e" :state "s0" :time 0}]}
          sts (:layout/states (mb/layout-at-time data 0.0))
          by-id (into {} (map (juxt :id :label)) sts)]
      (is (= 2 (count sts)))
      (is (= "Zero" (get by-id "s0")))
      (is (some #(= "Blank" (:label %)) sts))))
  (testing "TREE-EDGE-COLL: ambiguous -> edge ids remain unique"
    (let [src {:id "r" :children [{:id "a" :children [{:id "b->c"}]}
                                  {:id "a->b" :children [{:id "c"}]}]}
          edges (:layout/edges (tree/compute-tree src))
          rep (ir/validate-ir (tree-block/build-ir src))]
      (is (= 4 (count edges)))
      (is (= 4 (count (set (map :id edges)))))
      (is (:valid? rep) (str (:errors rep)))))
  (testing "NEW-2: direct-call guards for decode-arc and collapsed"
    (is (= [[0.0 0.0] [1.0 1.0]] (topo/decode-arc [[0 0] [1 1]] 42 42)))
    (is (= #{"a"} (tree/toggle-collapsed 42 "a")))
    (let [res (tree/compute-tree {:id "r" :children [{:id "a"}]}
                                 {:collapsed 42})]
      (is (= #{} (:layout/collapsed res)))
      (is (= 2 (count (:layout/nodes res)))))))

(deftest mb-mod-overflow-wrap-test
  (testing "W3C-1/MB-MOD-OVF: wrap? true stays finite and in bounds"
    (let [cases [[0.0 4.9e-324 1.0]
                 [0.0 4.9e-324 -1.0]
                 [0.0 4.9e-324 1e308]
                 [0.0 4.9e-324 -1e308]
                 [-4.9e-324 4.9e-324 1e308]
                 [0.0 1e-300 1e10]
                 [0.0 1e-200 1e200]
                 [0.0 1e-2 1e307]]]
      (doseq [[lo hi dt] cases]
        (let [sc (mb/step-scrubber (mb/make-scrubber lo hi) dt true)]
          (is (p/finite? (:time sc)) (str [lo hi dt :time (:time sc)]))
          (is (p/finite? (:t-norm sc)) (str [lo hi dt :t-norm (:t-norm sc)]))
          (is (<= (:t-min sc) (:time sc) (:t-max sc))
              (str [lo hi dt :range (:time sc)]))
          (is (<= 0.0 (:t-norm sc) 1.0)
              (str [lo hi dt :norm (:t-norm sc)])))))))
