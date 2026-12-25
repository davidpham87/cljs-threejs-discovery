(ns discovery.wave1-blocks-test
  "Wave 1 unit, security, dual-target parity, and deterministic PBT tests."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.catalog :as bcat]
            [discovery.blocks.heatmap :as heatmap]
            [discovery.blocks.imageslider :as imageslider]
            [discovery.blocks.matrix :as matrix]
            [discovery.blocks.matrix-shared :as ms]
            [discovery.blocks.particles :as particles]
            [discovery.blocks.scatter :as scatter]
            [discovery.blocks.violin :as violin]
            [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.layouts.kde2d :as kde2d]
            [discovery.pbt :as pbt]
            [discovery.platform :as p]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.svg :as svg]
            [discovery.render.svg-xml :as xml]))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps] (and (p/finite? a) (p/finite? b) (<= (p/abs (- a b)) eps))))

(defn- all-plan-z-zero?
  [plan]
  (let [{:keys [points rects arcs ribbons lines beziers polys axes labels
                images]} (:batches plan)]
    (and (every? #(approx= 0.0 (nth (:pos %) 2)) points)
         (every? #(approx= 0.0 (:z %)) polys)
         (every? #(approx= 0.0 (:depth %)) polys)
         (every? #(approx= 0.0 (:depth %)) arcs)
         (every? #(approx= 0.0 (nth (:pos %) 2)) labels)
         (every? #(approx= 0.0 (nth (:pos %) 2)) images)
         (every? (fn [ln] (every? #(approx= 0.0 (nth % 2)) (:points ln))) lines)
         (every? (fn [bz] (every? #(approx= 0.0 (nth % 2)) (:points bz)))
                 beziers)
         (every? #(and (approx= 0.0 (nth (:source %) 2))
                       (approx= 0.0 (nth (:target %) 2))) ribbons)
         (every? #(and (approx= 0.0 (nth (:p0 %) 2))
                       (approx= 0.0 (nth (:p1 %) 2))) axes)
         (every? #(approx= 0.01 (nth (:size %) 2)) rects))))

(deftest svg-xml-and-ir-hygiene-test
  (testing "safe-dom-id is punctuation-distinct and injective"
    (let [samples ["a-b" "a_b" "a:b" "a/b" "a b" "a_2d_b" "a_5f_b" ""
                   "clip-1" "clip_1" "x.y" "x#y"]
          encoded (mapv xml/safe-dom-id samples)]
      (is (= (count samples) (count (distinct encoded))))
      (is (every? #(re-matches #"[A-Za-z][A-Za-z0-9_-]*" %) encoded))))
  (testing "safe-href rejects zero-width, bidi, BOM, NBSP, and //"
    (let [bad ["\u200bjavascript:alert(1)" "java\u200cscript:alert(1)"
               "java\u200dscript:alert(1)" "\u202ejavascript:alert(1)"
               "\ufeffjavascript:alert(1)" "\u00a0https://example.com/a.png"
               "\u200bhttps://example.com/a.png" "//evil.example/a.png"
               "/\\evil.example/a.png" "\\\\evil.example/a.png"
               "data:image/svg+xml,<svg/>" "vbscript:msgbox(1)"]]
      (doseq [h bad]
        (is (= "" (xml/safe-href h)) (pr-str h))))
    (doseq [ok ["https://example.com/a.png" "http://example.com/b.jpg"
                "data:image/png;base64,AAAA" "local/img.png"]]
      (is (= ok (xml/safe-href ok)) (pr-str ok))))
  (testing "escape-xml and hiccup->svg-str escape all XML specials"
    (let [s (xml/hiccup->svg-str [:text {:data-k "a\"b'c"} "<x>&y"])]
      (is (str/includes? s "&quot;"))
      (is (str/includes? s "&apos;"))
      (is (str/includes? s "&lt;x&gt;&amp;y"))))
  (testing "ir/flatten-marks and ribbon-raw-values guard bad inputs"
    (is (= [] (ir/flatten-marks nil)))
    (is (= [] (ir/flatten-marks 42)))
    (is (= [] (ir/flatten-marks "not-a-seq")))
    (is (= [{:mark/id "g" :mark/kind :group :mark/children 99}]
           (ir/flatten-marks
            [{:mark/id "g" :mark/kind :group :mark/children 99}])))
    (let [bad-rib (ir/make-ir :t :ribbon
                              [(ir/make-mark :ribbon "r"
                                             {:mark/ribbon "bad"})])
          rep (ir/validate-ir bad-rib)]
      (is (false? (:valid? rep)))
      (is (false? (:finite-coords? rep))))))

(deftest kde2d-layout-test
  (testing "handles empty, singleton, and zero-variance clouds safely"
    (let [g0 (kde2d/compute-grid [])
          g1 (kde2d/compute-grid [[0.5 0.5]])
          gz (kde2d/compute-grid [[0.3 0.3] [0.3 0.3] [0.3 0.3]])]
      (is (= 0.0 (:grid/max-density g0)))
      (is (= [] (kde2d/extract-contours g0 [0.3 0.6])))
      (is (pos? (:grid/max-density g1)))
      (is (pos? (:grid/max-density gz)))
      (is (every? #(every? p/finite? %) (:grid/values gz)))))
  (testing "extracts finite [0..1] contour polylines on clustered data"
    (let [pts (concat (for [i (range 15)] [(+ 0.25 (* 0.01 i))
                                           (+ 0.3 (* 0.008 (mod i 5)))])
                      (for [i (range 15)] [(+ 0.72 (* 0.009 i))
                                           (+ 0.68 (* 0.007 (mod i 4)))]))
          g (kde2d/compute-grid pts {:nx 18 :ny 18})
          cs (kde2d/extract-contours g [0.25 0.55 0.8])]
      (is (pos? (count cs)))
      (doseq [c cs
              poly (:contour/polylines c)
              [x y] poly]
        (is (and (p/finite? x) (p/finite? y)))
        (is (and (<= 0.0 x 1.0) (<= 0.0 y 1.0)))))))

(deftest wave1-registry-and-dual-target-parity-test
  (testing "catalog exposes all 6 Wave 1 blocks and rejects unknown IDs"
    (let [reg (set bcat/block-ids)]
      (is (every? reg [:violin :scatter :heatmap :matrix
                       :particles :imageslider])))
    (is (>= (count bcat/blocks) 6))
    (is (thrown? js/Error (bcat/build-default :no-such-block))))
  (testing "every Wave 1 block validates & matches across SVG, r3f-2d, r3f-3d"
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
        (is (= ir-ids (:mark-ids s-stats)) (str bid " svg ids"))
        (is (= ir-cnt (:mark-count s-stats)) (str bid " svg count"))
        (is (= ir-ids (:mark-ids p2d)) (str bid " r3f-2d ids"))
        (is (= ir-cnt (:mark-count p2d)) (str bid " r3f-2d count"))
        (is (= ir-ids (:mark-ids p3d)) (str bid " r3f-3d ids"))
        (is (= ir-cnt (:mark-count p3d)) (str bid " r3f-3d count"))
        (is (all-plan-z-zero? p2d) (str bid " r3f-2d z flattened"))
        (is (str/starts-with? xml-str "<svg "))
        (is (str/ends-with? xml-str "</svg>"))))))

(deftest wave1-block-specific-semantics-test
  (testing "violin emits mirrored KDE polygons, boxes, whiskers, and medians"
    (let [v-ir (violin/build-ir)
          kinds (frequencies (map :mark/kind (:ir/marks v-ir)))
          polys (filter #(= :poly (:mark/kind %)) (:ir/marks v-ir))]
      (is (= 4 (:poly kinds)))
      (is (= 4 (:rect kinds)))
      (is (= 8 (:line kinds)))
      (is (every? #(even? (count (:mark/points %))) polys))))
  (testing "scatter contour toggle adds/removes KDE contour lines"
    (let [on-ir (scatter/build-ir scatter/default-data {:contours? true})
          off-ir (scatter/build-ir scatter/default-data {:contours? false})
          cnt (fn [m] (count (filter #(= :line (:mark/kind %))
                                     (:ir/marks m))))]
      (is (pos? (cnt on-ir)))
      (is (zero? (cnt off-ir)))))
  (testing "heatmap/matrix share sorting and :rdbu equals :rd-bu"
    (is (= (color/sample-ramp :rd-bu 0.37) (color/sample-ramp :rdbu 0.37)))
    (let [[sr sc sv] (ms/sort-matrix ["low" "high"] ["b" "a"]
                                     [[1 0] [9 5]] :desc :asc)]
      (is (= ["high" "low"] sr))
      (is (= ["a" "b"] sc))
      (is (= [[5 9] [0 1]] sv)))
    (let [h-ir (heatmap/build-ir heatmap/default-data {:sort-rows :desc})
          m-ir (matrix/build-ir)]
      (is (:valid? (ir/validate-ir h-ir)))
      (is (= 25 (count (filter #(= :rect (:mark/kind %)) (:ir/marks m-ir)))))
      (is (= 26 (count (filter #(= :label (:mark/kind %))
                               (:ir/marks m-ir)))))))
  (testing "particles morph-state interpolates cleanly and clamps t"
    (let [base (particles/build-ir {:from "IR" :to "3D"} {:morph-t 0.5})
          at0 (particles/morph-state base -1.0)
          at1 (particles/morph-state base 2.0)
          p0 (first (:ir/marks at0))
          p1 (first (:ir/marks at1))]
      (is (approx= (nth (:mark/from p0) 0) (:mark/x p0)))
      (is (approx= (nth (:mark/from p0) 1) (:mark/y p0)))
      (is (approx= (nth (:mark/to p1) 0) (:mark/x p1)))
      (is (approx= (nth (:mark/to p1) 1) (:mark/y p1)))
      (is (approx= 0.0 (get-in at0 [:ir/meta :morph-t])))
      (is (approx= 1.0 (get-in at1 [:ir/meta :morph-t])))))
  (testing "imageslider uses safe PNG data URIs and clamps split clip-x"
    (let [lo (imageslider/build-ir imageslider/default-data {:split -0.5})
          hi (imageslider/build-ir imageslider/default-data {:split 1.5})
          mid (imageslider/build-ir imageslider/default-data {:split 0.4})
          xml-mid (svg/hiccup->svg-str (svg/render-ir mid {:y-flip? true}))]
      (is (approx= 0.0 (get-in lo [:ir/meta :split])))
      (is (approx= 1.0 (get-in hi [:ir/meta :split])))
      (is (str/starts-with? (xml/safe-href imageslider/before-png-data-uri)
                            "data:image/png;base64,"))
      (is (str/starts-with? (xml/safe-href imageslider/after-png-data-uri)
                            "data:image/png;base64,"))
      (is (str/includes? xml-mid "<clipPath ")))))

(deftest wave1-pbt-test
  (testing "random scatter clouds produce valid IR & dual-target parity"
    (let [res (pbt/check-prop
               "scatter-pbt" 25 2026
               (fn [rng]
                 (let [[r1 n] (pbt/gen-int rng 3 25)
                       [r2 pts] (pbt/gen-vector
                                 r1 n
                                 (fn [r]
                                   (let [[ra [x y]] (pbt/gen-unit-point r)
                                         [rb shp] (pbt/gen-element
                                                   ra [:circle :square
                                                       :triangle :diamond])]
                                     [rb {:x x :y y :shape shp}])))]
                   [r2 {:points pts}]))
               (fn [data]
                 (let [ir-m (scatter/build-ir data {:contours? true})
                       s (svg/svg-stats (svg/render-ir ir-m))
                       p2 (r3f-plan/ir->render-plan ir-m {:engine :r3f-2d})]
                   (and (:valid? (ir/validate-ir ir-m))
                        (= (:mark-ids s) (:mark-ids p2))
                        (= (:mark-count s) (:mark-count p2))))))]
      (is (:passed? res) (pr-str res))))
  (testing "random particles morph-t always stays valid and in bounds"
    (let [res (pbt/check-prop
               "particles-morph-pbt" 25 99
               (fn [rng] (pbt/gen-double rng -0.5 1.5))
               (fn [t]
                 (let [m (particles/morph-state (particles/build-ir) t)]
                   (:valid? (ir/validate-ir m)))))]
      (is (:passed? res) (pr-str res))))
  (testing "random imageslider splits always stay valid with clipPath"
    (let [res (pbt/check-prop
               "imageslider-split-pbt" 25 77
               (fn [rng] (pbt/gen-double rng -1.0 2.0))
               (fn [s]
                 (let [m (imageslider/build-ir imageslider/default-data
                                               {:split s})
                       xml (svg/hiccup->svg-str (svg/render-ir m))]
                   (and (:valid? (ir/validate-ir m))
                        (<= 0.0 (get-in m [:ir/meta :split]) 1.0)
                        (str/includes? xml "<clipPath ")))))]
      (is (:passed? res) (pr-str res))))
  (testing "random matrices with sorting produce valid heatmap/matrix IR"
    (let [res (pbt/check-prop
               "matrix-sort-pbt" 20 1234
               (fn [rng]
                 (let [[r1 nr] (pbt/gen-int rng 2 6)
                       [r2 nc] (pbt/gen-int r1 2 6)
                       [r3 vals] (pbt/gen-vector
                                  r2 nr
                                  (fn [r]
                                    (pbt/gen-vector r nc
                                                    #(pbt/gen-double
                                                      % -10.0 10.0))))
                       [r4 sr] (pbt/gen-element r3 [:none :asc :desc])
                       [r5 sc] (pbt/gen-element r4 [:none :asc :desc])
                       [r6 rp] (pbt/gen-element
                                r5 [:viridis :plasma :turbo :rd-bu :rdbu])]
                   [r6 {:rows (mapv #(str "R" %) (range nr))
                        :cols (mapv #(str "C" %) (range nc))
                        :values vals :sr sr :sc sc :ramp rp}]))
               (fn [{:keys [rows cols values sr sc ramp]}]
                 (let [m (heatmap/build-ir
                          {:rows rows :cols cols :values values}
                          {:sort-rows sr :sort-cols sc :ramp ramp})]
                   (:valid? (ir/validate-ir m)))))]
      (is (:passed? res) (pr-str res))))
  (testing "safe-dom-id never collides for distinct ASCII pairs"
    (let [alpha "abc_-:/ .#()[]{}\"'"
          res (pbt/check-prop
               "safe-dom-id-injective" 60 555
               (fn [rng]
                 (let [[r1 a] (pbt/gen-vector rng 4 #(pbt/gen-element % alpha))
                       [r2 b] (pbt/gen-vector r1 4 #(pbt/gen-element % alpha))]
                   [r2 [(apply str a) (apply str b)]]))
               (fn [[a b]]
                 (or (= a b)
                     (not= (xml/safe-dom-id a) (xml/safe-dom-id b)))))]
      (is (:passed? res) (pr-str res)))))
