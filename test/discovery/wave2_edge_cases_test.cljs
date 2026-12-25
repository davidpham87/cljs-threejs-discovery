(ns discovery.wave2-edge-cases-test
  "Wave 2 Gate Iteration 1 regression tests covering geometry winding/area,
   R3F :key metadata, extreme float normalization, XML nonchar stripping,
   parity on degenerate inputs, and malformed-data guards."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.chord :as bchord]
            [discovery.blocks.maps :as bmaps]
            [discovery.blocks.sankey :as bsankey]
            [discovery.blocks.timeseries :as bts]
            [discovery.ir :as ir]
            [discovery.layouts.chord :as chord]
            [discovery.layouts.geo-mercator :as merc]
            [discovery.layouts.kde2d :as kde2d]
            [discovery.layouts.sankey :as sankey]
            [discovery.platform :as p]
            [discovery.render.r3f-ir :as r3f-ir]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.svg :as svg]
            [discovery.render.svg-paths :as sp]
            [discovery.render.svg-xml :as xml]
            [discovery.render.webgl-geom :as wgeom]
            [discovery.topojson :as topo]))

(defn- tri-area-sum-2d
  [^js geom]
  (let [^js pos (.-array (.getAttribute geom "position"))
        ^js idx (.-array (.getIndex geom))
        n (.-length idx)]
    (loop [k 0
           acc 0.0]
      (if (>= k n)
        acc
        (let [a (* 3 (aget idx k))
              b (* 3 (aget idx (+ k 1)))
              c (* 3 (aget idx (+ k 2)))
              ax (aget pos a) ay (aget pos (+ a 1))
              bx (aget pos b) by (aget pos (+ b 1))
              cx (aget pos c) cy (aget pos (+ c 1))
              cr (- (* (- bx ax) (- cy ay)) (* (- by ay) (- cx ax)))]
          (recur (+ k 3) (+ acc (* 0.5 cr))))))))

(defn- all-finite-attrs?
  [^js geom]
  (let [^js pos (.-array (.getAttribute geom "position"))
        ^js nrm (.-array (.getAttribute geom "normal"))]
    (and (pos? (.-length pos))
         (= (.-length pos) (.-length nrm))
         (every? #(js/Number.isFinite (aget pos %)) (range (.-length pos)))
         (every? #(js/Number.isFinite (aget nrm %)) (range (.-length nrm))))))

(defn- collect-keyed-elems
  [node]
  (cond
    (vector? node)
    (let [self (when (:key (meta node)) [(:key (meta node))])]
      (into (vec self) (mapcat collect-keyed-elems (rest node))))
    (seq? node) (vec (mapcat collect-keyed-elems node))
    :else []))

(defn- assert-parity!
  [plot-ir label]
  (let [rep (ir/validate-ir plot-ir)
        ir-ids (set (map ir/canonical-id (ir/ir-mark-ids plot-ir)))
        ir-cnt (ir/ir-mark-count plot-ir)
        s-stats (svg/svg-stats (svg/render-ir plot-ir {:y-flip? true}))
        p2d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-2d})
        p3d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-3d})]
    (is (:valid? rep) (str label " " (:errors rep)))
    (is (= ir-cnt (:mark-count s-stats)) (str label " svg count"))
    (is (= ir-ids (:mark-ids s-stats)) (str label " svg ids"))
    (is (= ir-cnt (:mark-count p2d)) (str label " r3f-2d count"))
    (is (= ir-ids (:mark-ids p2d)) (str label " r3f-2d ids"))
    (is (= ir-cnt (:mark-count p3d)) (str label " r3f-3d count"))
    (is (= ir-ids (:mark-ids p3d)) (str label " r3f-3d ids"))))

(deftest arc-strip-full-circle-area-test
  (testing "O(n) annular quad strip matches full circle area for 2pi/4pi/1x1"
    (let [ri 0.5 ro 1.0 segs 64
          expected (* p/pi (- (* ro ro) (* ri ri)))]
      (doseq [span [p/two-pi (* 2.0 p/two-pi)]]
        (let [g (wgeom/build-arc-geom ri ro 0.0 span {:segments segs})]
          (is (some? g))
          (is (all-finite-attrs? g))
          (is (< (p/abs (- (tri-area-sum-2d g) expected)) 0.03))
          (.dispose g)))
      (let [g3d (wgeom/build-arc-geom ri ro 0.0 p/two-pi
                                      {:segments 24 :depth 0.2})]
        (is (some? g3d))
        (is (all-finite-attrs? g3d))
        (.dispose g3d))
      (let [c1 (bchord/build-ir [[10]])]
        (assert-parity! c1 "chord-1x1")))))

(defn- approx-z?
  [zs lo hi]
  (and (<= (p/abs (- (reduce min zs) lo)) 1e-4)
       (<= (p/abs (- (reduce max zs) hi)) 1e-4)))

(defn- finite-normals-no-nan?
  [^js geom]
  (let [^js pos (.-array (.getAttribute geom "position"))
        ^js nrm (.-array (.getAttribute geom "normal"))]
    (and (pos? (.-length pos))
         (= (.-length pos) (.-length nrm))
         (every? #(not (js/Number.isNaN (aget pos %))) (range (.-length pos)))
         (every? #(js/Number.isFinite (aget nrm %)) (range (.-length nrm))))))

(deftest webgl-geom-guards-and-winding-test
  (testing "2D ribbon pts, non-finite inputs, base z, polyline +Z winding"
    (let [r2d (wgeom/build-bezier-ribbon-geom
               [0 0] [0 1] [1 0] [1 1] {:mode :sankey :segments 8})
          r3d (wgeom/build-bezier-ribbon-geom
               [0 0 5] [0 1 5] [1 0 5] [1 1 5]
               {:mode :sankey :segments 8 :depth 0.5})
          rbad (wgeom/build-bezier-ribbon-geom
                [##NaN 0] [0 ##Inf] [1 0] [1 1] {:mode :chord})
          ln (wgeom/build-thick-polyline-geom [[0 0] [2 0]] 0.4)
          ln-nan (wgeom/build-thick-polyline-geom [[##NaN 0] [1 0]] 0.2)
          ln-inf (wgeom/build-thick-polyline-geom
                  [[-1e308 0] [1e308 0]] 0.2)
          pa (.-array (.getAttribute r3d "position"))
          zs (mapv #(aget pa (+ (* 3 %) 2)) (range (/ (.-length pa) 3)))]
      (doseq [g [r2d r3d rbad ln ln-nan]] (is (all-finite-attrs? g)))
      (is (approx-z? zs 5.0 5.5))
      (is (> (tri-area-sum-2d ln) 0.7))
      (is (finite-normals-no-nan? ln-inf))
      (doseq [g [r2d r3d rbad ln ln-nan ln-inf]]
        (when g (.dispose g))))))

(deftest r3f-ir-keys-on-ribbons-and-axes-test
  (testing "ribbons and axes carry React :key metadata on returned elements"
    (let [s-tree (r3f-ir/render-ir-scene (bsankey/build-ir))
          t-tree (r3f-ir/render-ir-scene (bts/build-ir))
          s-keys (set (collect-keyed-elems s-tree))
          t-keys (set (collect-keyed-elems t-tree))]
      (is (some #(str/starts-with? (str %) "link-") s-keys))
      (is (contains? t-keys "axis-x"))
      (is (contains? t-keys "axis-y"))
      (is (contains? t-keys "crosshair")))))

(deftest sankey-extreme-values-and-order-invariance-test
  (testing "1e308 overflow and MIN_VALUE underflow remain finite"
    (doseq [v [1e308 1e-308 js/Number.MIN_VALUE]]
      (let [d {:nodes [{:id "a"} {:id "b"} {:id "c"}]
               :links [{:source "a" :target "b" :value v}
                       {:source "b" :target "c" :value v}]}
            res (sankey/compute-sankey d)]
        (is (p/finite? (:layout/scale res)))
        (is (pos? (:layout/scale res)))
        (is (every? #(p/finite? (:h %)) (:layout/nodes res)))
        (is (every? #(p/finite? (:source-y0 %)) (:layout/links res))))))
  (testing "duplicate A->B link bands are invariant to input order"
    (let [nodes [{:id "a"} {:id "b"}]
          r1 (sankey/compute-sankey
              {:nodes nodes
               :links [{:source "a" :target "b" :value 10}
                       {:source "a" :target "b" :value 30}]})
          r2 (sankey/compute-sankey
              {:nodes nodes
               :links [{:source "a" :target "b" :value 30}
                       {:source "a" :target "b" :value 10}]})
          bands #(mapv (juxt :value :source-y0 :source-y1) (:layout/links %))]
      (is (= (bands r1) (bands r2))))))

(deftest chord-extreme-values-and-parity-test
  (testing "1e308, 1e-308, MIN_VALUE, and start-angle 1e308 stay finite"
    (doseq [v [1e308 1e-308 js/Number.MIN_VALUE]]
      (let [r (chord/compute-chord [[0 v] [v 0]] {:start-angle 1e308})]
        (is (every? #(p/finite? (:start-angle %)) (:layout/groups r)))
        (is (every? #(p/finite? (:end-angle %)) (:layout/groups r)))
        (is (p/finite? (:layout/total r)))
        (is (<= 0.0 (:start-angle (first (:layout/groups r))) p/two-pi)))))
  (testing "zero-span groups omit :arc marks for full parity"
    (assert-parity! (bchord/build-ir [[0 0] [0 0]]) "chord-zero")
    (assert-parity! (bchord/build-ir [[10 -5] [##NaN 4 2]]) "chord-ragged")
    (assert-parity! (bchord/build-ir [[0 1e308] [1e308 0]] {:depth -0.5})
                    "chord-huge-neg-depth")))

(deftest maps-bad-rings-and-depth-test
  (testing "maps handles empty/NaN/bad rings and negative depth"
    (let [bad-topo {:type "Topology" :arcs [[[##NaN ##NaN]] [] ["bad"]]
                    :objects {:regions
                              {:type "GeometryCollection"
                               :geometries [{:type "Polygon" :id "d"
                                             :arcs [[0]]}
                                            {:type "Polygon" :id "d"
                                             :arcs [[1]]}
                                            {:type "Polygon" :id "d"
                                             :arcs [[2]]}]}}}
          ir-bad (bmaps/build-ir {:topology bad-topo}
                                 {:object-key :regions :depth -1.0})]
      (assert-parity! ir-bad "maps-bad"))))

(deftest maps-dup-ids-and-sankey-neg-depth-test
  (testing "maps dedups IDs and handles 1e308; sankey clamps neg depth"
    (let [sq [[0 0] [5 0] [5 5] [0 5] [0 0]]
          dup-topo {:type "Topology" :arcs [sq]
                    :objects {:countries
                              {:type "GeometryCollection"
                               :geometries [{:type "Polygon" :id "x"
                                             :arcs [[0]]}
                                            {:type "Polygon" :id "x"
                                             :arcs [[0]]}]}}}
          ir-dup (bmaps/build-ir {:topology dup-topo :values {"x" 1e308}}
                                 {:depth -0.3})]
      (assert-parity! ir-dup "maps-dup")
      (is (true? (:unique-ids? (ir/validate-ir ir-dup))))
      (assert-parity! (bsankey/build-ir bsankey/default-data {:depth -0.5})
                      "sankey-neg-depth"))))

(deftest timeseries-focus-and-dup-ids-test
  (testing "focus-t 1e300 stays inside unit bounds; dup IDs deduplicated"
    (let [dup-data {:series [{:id "s" :points [[0 1] [10 5]]}
                             {:id "s" :points [[0 2] [10 8]]}]}
          plot-ir (bts/build-ir dup-data {:focus-t 1e300})
          rep (ir/validate-ir plot-ir)]
      (is (:valid? rep) (pr-str (:errors rep)))
      (is (true? (:in-unit-bounds? rep)))
      (is (true? (:unique-ids? rep))))))

(defn- all-66-nonchars
  []
  (let [bmp (concat (range 0xfdd0 0xfdf0) [0xfffe 0xffff])
        astral (for [plane (range 1 17)
                     off [0xfffe 0xffff]]
                 (+ (* plane 0x10000) off))]
    (concat bmp astral)))

(deftest xml-nonchar-and-emoji-test
  (testing "escape-xml strips all 66 nonchars while keeping astral emoji"
    (let [ncs (all-66-nonchars)
          smile (.fromCodePoint js/String 0x1f600)
          brain (.fromCodePoint js/String 0x1f9e0)]
      (is (= 66 (count ncs)))
      (doseq [cp ncs]
        (let [s (str "a" (.fromCodePoint js/String cp) "b")]
          (is (= "ab" (xml/escape-xml s)) (str "cp=" cp))))
      (is (= (str "hi" smile brain "!")
             (xml/escape-xml (str "hi" smile brain "!")))))))

(deftest mercator-extreme-and-tiny-test
  (testing "geo_mercator clamps unproject, fit-bounds, 1e155, 1e-7"
    (let [[lon _] (merc/unproject [1e308 0.5])
          fb (merc/fit-bounds [[[-1e308 -1e308] [1e308 1e308]]]
                              {:project? false})
          huge [[0 0] [1e155 0] [1e155 1e155] [0 1e155]]
          tiny [[0 0] [1e-7 0] [1e-7 1e-7] [0 1e-7]]]
      (is (= 180.0 lon))
      (is (p/finite? (:scale fb)))
      (is (not (p/nan? (merc/polygon-area huge))))
      (is (= 2 (count (merc/triangulate-ring huge))))
      (is (= 2 (count (merc/triangulate-ring tiny)))))))

(deftest kde-topojson-svg-paths-guards-test
  (testing "kde2d D-K1, topojson bad arc, and svg_paths non-finite guards"
    (is (p/finite? (kde2d/silverman-bw-1d 42 [0 1])))
    (is (= [] (kde2d/extract-contours {:grid/nx 4 :grid/ny 4
                                       :grid/max-density 1.0
                                       :grid/values [[0.1]]} 42)))
    (is (= [] (kde2d/extract-contours {:grid/nx 4 :grid/ny 4
                                       :grid/max-density 1.0
                                       :grid/values [[0.1] [0.2]]} [0.5])))
    (is (= [] (topo/decode-arc "bad" [1 1] [0 0])))
    (is (not (str/includes? (sp/shape-path :square ##NaN 0 ##Inf) "NaN")))
    (is (every? p/finite? (sp/polar-xy ##NaN ##Inf ##NaN ##Inf true)))
    (is (not (str/includes?
              (sp/full-ring-subpath ##NaN 1 ##Inf ##NaN 1 true) "NaN")))
    (is (not (str/includes?
              (sp/wedge-path-d 0 0 ##NaN ##Inf 0 ##Inf false) "NaN")))))

(deftest kde-contour-dim-clamping-test
  (testing "D-K2: clamps extreme/oversized dims and rejects non-finite dims"
    (let [vals [[0.0 1.0] [1.0 0.0]]
          base {:grid/values vals :grid/max-density 1.0}
          c-huge (kde2d/extract-contours
                  (assoc base :grid/nx 1e30 :grid/ny js/Number.MAX_VALUE) [0.5])
          c-dos (kde2d/extract-contours
                 (assoc base :grid/nx 5000 :grid/ny 5000) [0.5])
          c-nan (kde2d/extract-contours
                 (assoc base :grid/nx ##NaN :grid/ny 2) [0.5])
          c-inf (kde2d/extract-contours
                 (assoc base :grid/nx ##Inf :grid/ny 2) [0.5])]
      (is (= 1 (count c-huge)))
      (is (= 1 (count c-dos)))
      (is (= [] c-nan))
      (is (= [] c-inf)))))

(deftest sankey-color-sort-and-units-test
  (testing "D-S4: non-string link :color sorts without ClassCastException"
    (let [d {:nodes [{:id "a"} {:id "b"}]
             :links [{:source "a" :target "b" :value 10 :color :cyan}
                     {:source "a" :target "b" :value 10 :color 123}
                     {:source "a" :target "b" :value 10 :color {:hex "#f00"}}]}
          r (sankey/compute-sankey d)]
      (is (= 3 (count (:layout/links r))))))
  (testing "D-U1: sankey raw node values match link sums; overflow guarded"
    (let [r (sankey/compute-sankey bsankey/default-data)
          grid (first (filter #(= "grid" (:id %)) (:layout/nodes r)))
          ov (sankey/compute-sankey
              {:nodes [{:id "a"} {:id "b"}]
               :links [{:source "a" :target "b" :value 1e308}
                       {:source "a" :target "b" :value 1e308}]})]
      (is (= 118.0 (:value grid) (:in-value grid) (:out-value grid)))
      (is (p/finite? (:norm-value grid)))
      (is (= 2.0 (:value (first (:layout/nodes ov)))))
      (is (= 1e308 (:layout/scale-base ov))))))

(deftest chord-units-and-scale-base-test
  (testing "D-U1: chord group :value uses raw units and exposes :scale-base"
    (let [r (chord/compute-chord [[0 28 16] [18 0 24] [14 12 0]])
          g0 (first (:layout/groups r))
          ov (chord/compute-chord [[0 1e308] [1e308 0]])]
      (is (= 44.0 (:value g0)))
      (is (= 28.0 (:layout/scale-base r)))
      (is (p/finite? (:norm-value g0)))
      (is (= 1e308 (:layout/scale-base ov)))
      (is (= 2.0 (:layout/total ov)))
      (is (= 1e308 (:value (first (:layout/groups ov))))))))

(deftest topojson-unwrap-and-bad-refs-test
  (testing "O(1) unwrap-lon handles 1e308 and non-seq/non-int refs safely"
    (let [u1 (topo/unwrap-ring [[0 0] [1e308 10]])
          u2 (topo/unwrap-ring [[-1e308 0] [1e308 10]])
          bad-arcs {:type "Topology" :arcs [[[0 0] [1 0] [1 1] [0 0]]]
                    :objects {:countries
                              {:type "GeometryCollection"
                               :geometries [{:type "Polygon" :id "b"
                                             :arcs [["bad"]]}]}}}]
      (is (every? #(every? p/finite? %) u1))
      (is (every? #(every? p/finite? %) u2))
      (is (= [] (topo/decode-arcs {:arcs 42})))
      (is (= [] (topo/resolve-arc-ref [[[0 0]]] "bad")))
      (is (true? (:valid? (ir/validate-ir
                           (bmaps/build-ir {:topology bad-arcs}))))))))

(deftest webgl-geom-polish-and-timeseries-midpoint-test
  (testing "full? arc uses lo=0.0; poly skips scalars; safe focus midpoint"
    (let [ri 0.5 ro 1.0 expected (* p/pi (- (* ro ro) (* ri ri)))
          ga (wgeom/build-arc-geom ri ro -1e308 1e308 {:segments 64})
          g-bad (wgeom/build-polygon-geom [42 {:x 1} nil])
          g-mix (wgeom/build-polygon-geom [[0 0] 42 {:x 1} [1 0] [0 1]])
          ts1 (bts/build-ir {:series [{:id "s" :points [[1e308 10]
                                                        [1e308 20]]}]})
          ts2 (bts/build-ir {:series [{:id "s" :points [[-1e308 10]
                                                        [1e308 20]]}]})]
      (is (some? ga))
      (is (< (p/abs (- (tri-area-sum-2d ga) expected)) 0.03))
      (is (nil? g-bad))
      (is (all-finite-attrs? g-mix))
      (is (= 1e308 (get-in ts1 [:ir/meta :timeseries/focus-t])))
      (is (= 0.0 (get-in ts2 [:ir/meta :timeseries/focus-t])))
      (.dispose ga)
      (.dispose g-mix))))
