(ns discovery.wave2-flows-maps-test
  "Wave 2 unit, regression (D1-D3), geometry, dual-target parity across all
   10 catalog blocks, and seeded PBT invariant tests."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.catalog :as bcat]
            [discovery.blocks.timeseries :as ts]
            [discovery.ir :as ir]
            [discovery.layouts.chord :as chord]
            [discovery.layouts.geo-mercator :as merc]
            [discovery.layouts.kde2d :as kde2d]
            [discovery.layouts.sankey :as sankey]
            [discovery.pbt :as pbt]
            [discovery.platform :as p]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.svg :as svg]
            [discovery.render.svg-xml :as xml]
            [discovery.render.webgl-geom :as wgeom]
            [discovery.topojson :as topo]))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps] (and (p/finite? a) (p/finite? b) (<= (p/abs (- a b)) eps))))

(defn- unit01?
  [x]
  (and (p/finite? x) (<= -1e-6 x 1.000001)))

(defn- finite-geom-attrs?
  [^js geom]
  (let [^js pa (.getAttribute geom "position")
        ^js na (.getAttribute geom "normal")
        ^js pos (.-array pa)
        ^js nrm (.-array na)]
    (and (pos? (.-length pos))
         (= (.-length pos) (.-length nrm))
         (every? #(js/Number.isFinite (aget pos %)) (range (.-length pos)))
         (every? #(js/Number.isFinite (aget nrm %)) (range (.-length nrm))))))

(deftest carry-over-d1-d2-d3-regression-test
  (testing "D1: kde2d guards non-sequential pts and scalar elements"
    (let [g-num (kde2d/compute-grid 42)
          g-str (kde2d/compute-grid "hello")
          g-mix (kde2d/compute-grid
                 [42 "ab" [99] nil {:x 0.5 :y 0.5} [0.2 0.3]])]
      (is (= 0 (:grid/point-count g-num)))
      (is (= 0 (:grid/point-count g-str)))
      (is (= 2 (:grid/point-count g-mix)))
      (is (p/finite? (:grid/max-density g-mix)))))
  (testing "D2: kde2d guards overflowing ±1e308 domain spans"
    (let [g-dom (kde2d/compute-grid [[0.2 0.3] [0.8 0.7]]
                                    {:domain-x [-1e308 1e308]
                                     :domain-y [-1.79e308 1.79e308]})
          g-pts (kde2d/compute-grid [[-1e308 -1e308] [1e308 1e308]])]
      (doseq [g [g-dom g-pts]]
        (is (p/finite? (:grid/max-density g)))
        (is (p/finite? (:grid/bw-x g)))
        (is (p/finite? (:grid/bw-y g)))
        (is (every? #(every? p/finite? %) (:grid/values g))))))
  (testing "D3: safe-href rejects all Unicode noncharacters"
    (let [bad ["https://a.test/\ufdd0" "https://a.test/\ufdef"
               "https://a.test/\ufffe" "https://a.test/\uffff"
               (str "https://a.test/" (.fromCodePoint js/String 0x1fffe))
               (str "https://a.test/" (.fromCodePoint js/String 0x2ffff))]]
      (doseq [h bad]
        (is (= "" (xml/safe-href h)) (pr-str h))))))

(defn- gen-balanced-dag
  [rng]
  (let [[r1 a] (pbt/gen-double rng 1.0 30.0)
        [r2 b] (pbt/gen-double r1 1.0 30.0)
        [r3 c] (pbt/gen-double r2 1.0 30.0)
        [r4 d] (pbt/gen-double r3 1.0 30.0)
        t1 (+ a b) t2 (+ c d) f1 (* 0.6 t1) f3 (* 0.4 t2)]
    [r4 {:nodes [{:id "s1"} {:id "s2"} {:id "m1"} {:id "m2"}
                 {:id "t1"} {:id "t2"}]
         :links [{:source "s1" :target "m1" :value a}
                 {:source "s2" :target "m1" :value b}
                 {:source "s1" :target "m2" :value c}
                 {:source "s2" :target "m2" :value d}
                 {:source "m1" :target "t1" :value f1}
                 {:source "m1" :target "t2" :value (- t1 f1)}
                 {:source "m2" :target "t1" :value f3}
                 {:source "m2" :target "t2" :value (- t2 f3)}]}]))

(defn- sankey-node-ok?
  [{:keys [x y w h]}]
  (and (unit01? x) (unit01? y) (unit01? (+ x w)) (unit01? (+ y h))
       (>= w 0.0) (>= h 0.0)))

(defn- sankey-link-ok?
  [lk]
  (and (>= (:w lk) 0.0) (unit01? (:source-x lk)) (unit01? (:target-x lk))
       (unit01? (:source-y0 lk)) (unit01? (:source-y1 lk))
       (unit01? (:target-y0 lk)) (unit01? (:target-y1 lk))))

(defn- sankey-invariants-ok?
  [dag]
  (let [r1 (sankey/compute-sankey dag)
        r2 (sankey/compute-sankey dag)
        links (:layout/links r1)
        sum-by (fn [k id] (reduce + 0.0 (map :value
                                             (filter #(= id (k %)) links))))]
    (and (= r1 r2) (not (:layout/cyclic? r1))
         (every? #(approx= (sum-by :target %) (sum-by :source %) 1e-6)
                 #{"m1" "m2"})
         (every? sankey-node-ok? (:layout/nodes r1))
         (every? sankey-link-ok? links))))

(deftest sankey-pbt-and-safety-test
  (testing "PBT: flow conservation, [0..1] bounds, determinism"
    (let [res (pbt/check-prop "sankey-dag" 40 2026 gen-balanced-dag
                              sankey-invariants-ok?)]
      (is (:passed? res) (pr-str res))))
  (testing "handles cyclic, malformed, self-loop, and negative-weight graphs"
    (let [cyc {:nodes [{:id "a"} {:id "b"} {:id "c"}]
               :links [{:source "a" :target "b" :value 10}
                       {:source "b" :target "c" :value 8}
                       {:source "c" :target "a" :value 5}
                       {:source "a" :target "a" :value 99}
                       {:source "a" :target "missing" :value 4}
                       {:source "a" :target "b" :value -3}
                       {:source "b" :target "c" :value ##NaN}]}
          res (sankey/compute-sankey cyc)]
      (is (true? (:layout/cyclic? res)))
      (is (= 3 (count (:layout/links res))))
      (is (every? #(unit01? (:x %)) (:layout/nodes res)))
      (is (= [] (:layout/nodes
                 (sankey/compute-sankey {:nodes 99 :links "x"})))))))

(defn- gen-flow-matrix
  [rng]
  (let [[r1 n] (pbt/gen-int rng 2 6)]
    (pbt/gen-vector
     r1 n
     (fn [ra]
       (pbt/gen-vector ra n (fn [rb] (pbt/gen-double rb 0.0 50.0)))))))

(defn- slot-ok?
  [{:keys [start-angle end-angle mid-angle]}]
  (and (p/finite? start-angle) (p/finite? end-angle)
       (p/finite? mid-angle) (>= end-angle start-angle)))

(defn- chord-invariants-ok?
  [mat]
  (let [c1 (chord/compute-chord mat {:pad-angle 0.04})
        c2 (chord/compute-chord mat {:pad-angle 0.04})
        gs (:layout/groups c1)
        tot (+ (reduce + 0.0 (map #(- (:end-angle %) (:start-angle %)) gs))
               (* (count gs) (:layout/pad-angle c1)))]
    (and (= c1 c2) (<= tot (+ p/two-pi 1e-6))
         (every? slot-ok? gs)
         (every? #(and (slot-ok? (:source %)) (slot-ok? (:target %)))
                 (:layout/chords c1)))))

(deftest chord-pbt-and-safety-test
  (testing "PBT: chord spans <= 2*pi, non-negative widths, deterministic"
    (let [res (pbt/check-prop "chord-matrix" 40 777 gen-flow-matrix
                              chord-invariants-ok?)]
      (is (:passed? res) (pr-str res))))
  (testing "handles zero, ragged, negative, NaN, and non-seq matrices"
    (let [z (chord/compute-chord [[0 0] [0 0]])
          rag (chord/compute-chord [[10 -5] [##NaN 4 2]])
          bad (chord/compute-chord "not-a-matrix")]
      (is (= 2 (count (:layout/groups z))))
      (is (= 0 (count (:layout/chords z))))
      (is (= 3 (count (:layout/groups rag))))
      (is (= 0 (count (:layout/groups bad)))))))

(defn- gen-lon-lat
  [rng]
  (let [[r1 lon] (pbt/gen-double rng -180.0 180.0)
        [r2 lat] (pbt/gen-double r1 -85.0 85.0)]
    [r2 [lon lat]]))

(deftest geo-mercator-and-earclip-test
  (testing "PBT: Mercator project/unproject round-trip within 1e-6"
    (let [res (pbt/check-prop
               "mercator-rt" 80 1337 gen-lon-lat
               (fn [[lon lat]]
                 (let [[lon2 lat2] (merc/unproject (merc/project [lon lat]))]
                   (and (approx= lon lon2 1e-6)
                        (approx= lat lat2 1e-6)))))]
      (is (:passed? res) (pr-str res))))
  (testing "fit-bounds stays strictly in [0..1] and handles singletons/empty"
    (let [empty-fit (merc/fit-bounds [])
          pt-fit (merc/fit-bounds [[[10.0 20.0]]])
          top-fit (topo/topology->mercator-rings topo/sample-topology
                                                 {:pad 0.08})]
      (is (= [] (:rings empty-fit)))
      (is (= 1 (count (:rings pt-fit))))
      (is (every? (fn [ring] (every? (fn [[x y]] (and (unit01? x) (unit01? y)))
                                     ring))
                  (:rings top-fit)))))
  (testing "ear-clipping conserves area on convex & concave CW/CCW rings"
    (let [sq [[0 0] [4 0] [4 3] [0 3] [0 0]]
          l-shape [[0 0] [4 0] [4 1] [1 1] [1 4] [0 4] [0 0]]
          l-cw (vec (reverse l-shape))
          tri-area (fn [tris]
                     (reduce + 0.0 (map #(p/abs (merc/polygon-area %)) tris)))]
      (is (approx= 12.0 (tri-area (merc/triangulate-ring sq)) 1e-6))
      (is (approx= 7.0 (tri-area (merc/triangulate-ring l-shape)) 1e-6))
      (is (approx= 7.0 (tri-area (merc/triangulate-ring l-cw)) 1e-6))
      (is (= [] (merc/triangulate-ring [[0 0] [1 1] [2 2]])))
      (is (= [] (merc/triangulate-ring [[0 0] [1 0]])))))
  (testing "convex-hull produces CCW outer boundary"
    (let [hull (merc/convex-hull [[0 0] [2 0] [1 1] [2 2] [0 2] [1 0.5]])]
      (is (= 4 (count hull)))
      (is (approx= 4.0 (merc/polygon-area hull) 1e-6)))))

(deftest timeseries-lookup-and-webgl-geom-test
  (testing "bisect-left nearest lookup respects bounds and monotonicity"
    (let [pts [[10 1] [20 5] [40 9] [70 3]]]
      (is (= [10.0 1.0] (ts/lookup-nearest pts -5)))
      (is (= [20.0 5.0] (ts/lookup-nearest pts 28)))
      (is (= [40.0 9.0] (ts/lookup-nearest pts 35)))
      (is (= [70.0 3.0] (ts/lookup-nearest pts 999)))
      (is (nil? (ts/lookup-nearest [] 10)))))
  (testing "webgl_geom builds finite BufferGeometries with zero NaN normals"
    (let [line-g (wgeom/build-thick-polyline-geom
                  [[0 0 0] [0 0 0] [1 0 0] [2 0 0] [2 1 0]] 0.04)
          sk-g (wgeom/build-bezier-ribbon-geom
                [0 0.2 0] [0 0.4 0] [1 0.6 0] [1 0.8 0]
                {:mode :sankey :segments 12 :depth 0.08})
          ch-g (wgeom/build-bezier-ribbon-geom
                [0.4 0.1 0] [0.2 0.3 0] [-0.3 -0.2 0] [-0.1 -0.4 0]
                {:mode :chord :center [0 0 0] :segments 12 :depth 0.05})
          pl-g (wgeom/build-polygon-geom
                [[0 0] [2 0] [2 0.5] [0.5 0.5] [0.5 2] [0 2]]
                {:z 0.0 :depth 0.12})
          ac-g (wgeom/build-arc-geom 0.5 0.8 0.0 1.4
                                     {:segments 16 :depth 0.1})]
      (doseq [g [line-g sk-g ch-g pl-g ac-g]]
        (is (some? g))
        (is (finite-geom-attrs? g))
        (.dispose g)))))

(deftest all-10-blocks-dual-target-parity-test
  (testing "catalog holds all 10 Wave 1 + Wave 2 blocks (accretion-safe)"
    (is (>= (count bcat/blocks) 10))
    (is (every? (set bcat/block-ids)
                [:violin :scatter :heatmap :matrix :particles :imageslider
                 :timeseries :chord :sankey :maps])))
  (testing "every block validates & matches across SVG, r3f-2d, and r3f-3d"
    (doseq [bid bcat/block-ids]
      (let [plot-ir (bcat/build-default bid)
            rep (ir/validate-ir plot-ir)
            ir-ids (set (map ir/canonical-id (ir/ir-mark-ids plot-ir)))
            ir-cnt (ir/ir-mark-count plot-ir)
            svg-tree (svg/render-ir plot-ir {:y-flip? true :background "#000"})
            s-stats (svg/svg-stats svg-tree)
            xml-str (svg/hiccup->svg-str svg-tree)
            p2d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-2d})
            p3d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-3d})]
        (is (:valid? rep) (str bid " errors: " (:errors rep)))
        (is (pos? ir-cnt) (str bid))
        (is (str/starts-with? xml-str "<svg ") (str bid))
        (is (= ir-cnt (:mark-count s-stats)) (str bid " svg count"))
        (is (= ir-ids (:mark-ids s-stats)) (str bid " svg ids"))
        (is (= ir-cnt (:mark-count p2d)) (str bid " r3f-2d count"))
        (is (= ir-ids (:mark-ids p2d)) (str bid " r3f-2d ids"))
        (is (= ir-cnt (:mark-count p3d)) (str bid " r3f-3d count"))
        (is (= ir-ids (:mark-ids p3d)) (str bid " r3f-3d ids"))))))
