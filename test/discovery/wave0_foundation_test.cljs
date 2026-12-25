(ns discovery.wave0-foundation-test
  "Wave 0 unit and property-based tests covering platform, color, scales,
   ir, render/svg, stage_contract, and migrated .cljc module facades."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.aggregation :as agg]
            [discovery.bezier :as bezier]
            [discovery.color :as color]
            [discovery.cosmograph-spec :as cspec]
            [discovery.graph :as graph]
            [discovery.ir :as ir]
            [discovery.pbt :as pbt]
            [discovery.platform :as p]
            [discovery.render.svg :as svg]
            [discovery.scales :as scales]
            [discovery.stage-contract :as sc]
            [discovery.vegalite3d :as vl]))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps] (<= (p/abs (- (double a) (double b))) eps)))

(defn- gen-unit-t [rng]
  (pbt/gen-double rng 0.0 1.0))

(deftest platform-math-and-formatting-test
  (testing "constants and basic math identities"
    (is (approx= p/two-pi (* 2.0 p/pi)))
    (is (approx= p/half-pi (* 0.5 p/pi)))
    (is (approx= p/quarter-pi (* 0.25 p/pi)))
    (is (approx= (p/sqrt 2.0) p/sqrt2 1e-12))
    (is (approx= 1.0 (+ (p/pow (p/sin 0.7) 2) (p/pow (p/cos 0.7) 2))))
    (is (approx= 0.7 (p/atan2 (p/sin 0.7) (p/cos 0.7))))
    (is (approx= 3.0 (p/cbrt 27.0)))
    (is (approx= 2.0 (p/log10 100.0)))
    (is (approx= 1.0 (p/log (p/exp 1.0))))
    (is (approx= 1.0 (p/tan p/quarter-pi)))
    (is (approx= 0.5 (p/sin (p/asin 0.5))))
    (is (approx= 0.5 (p/cos (p/acos 0.5)))))
  (testing "parsing, predicates, rounding, and fixed formatting"
    (is (= 255 (p/parse-int-radix "ff" 16)))
    (is (nil? (p/parse-int-radix "zz" 16)))
    (is (approx= 3.25 (p/parse-float "3.25")))
    (is (nil? (p/parse-float "nope")))
    (is (true? (p/finite? 42.5)))
    (is (false? (p/finite? js/Infinity)))
    (is (false? (p/finite? js/NaN)))
    (is (true? (p/nan? js/NaN)))
    (is (= "3.14" (p/format-num 3.14159 2)))
    (is (= 4 (p/round 3.6)))
    (is (= 3.0 (p/floor 3.9)))
    (is (= 4.0 (p/ceil 3.1)))
    (is (= 9 (p/max-val 1 9 4)))
    (is (= 1 (p/min-val 5 1 4)))))

(deftest color-roundtrip-and-ramps-pbt-test
  (testing "hex->rgb->hex round-trip holds for generated colors"
    (let [res (pbt/check-prop
               "hex-roundtrip" 60 101 pbt/gen-hex-color
               (fn [hx] (= hx (color/rgb->hex (color/hex->rgb hx)))))]
      (is (:passed? res) (pr-str res))))
  (testing "short #rgb, rgba, hsl, lerp, and category10"
    (is (= "#ff00aa" (color/rgb->hex (color/hex->rgb "#f0a"))))
    (is (= [1.0 0.0 0.0 0.5] (color/hex->rgba-unit "#ff0000" 0.5)))
    (is (= (color/hex->rgba-unit "#38bdf8" 0.7)
           (cspec/hex->rgba-unit "#38bdf8" 0.7)))
    (is (= "#808080" (color/lerp-hex "#000000" "#ffffff" 0.5)))
    (is (= 10 (count color/category10)))
    (is (= (first color/category10) (color/category-color 10)))
    (is (every? #(<= 0.0 % 1.0) (color/hsl->rgb 0.6 0.8 0.5))))
  (testing "all ramps stay bounded in [0,1]^3 via sample-ramp multimethod"
    (doseq [ramp [:viridis :turbo :plasma :rd-bu :category10 :unknown]]
      (let [res (pbt/check-prop
                 (str "ramp-bounds-" (name ramp)) 40 202 gen-unit-t
                 (fn [t]
                   (let [rgb (color/sample-ramp ramp t)]
                     (and (= 3 (count rgb))
                          (every? #(and (p/finite? %) (<= 0.0 % 1.0)) rgb)))))]
        (is (:passed? res) (pr-str res)))))
  (testing "viridis luminance increases from t=0 to t=1"
    (let [lum (fn [[r g b]] (+ (* 0.2126 r) (* 0.7152 g) (* 0.0722 b)))]
      (is (< (lum (color/viridis 0.0)) (lum (color/viridis 0.5))
             (lum (color/viridis 1.0)))))))

(deftest scales-new-types-and-bisect-test
  (testing "band scale computes bandwidth, step, start, and center"
    (let [bs (scales/scale-band [:a :b :c :d] [0.0 100.0] {:padding 0.2})]
      (is (= :band (:scale/type bs)))
      (is (pos? (:scale/bandwidth bs)))
      (is (> (:scale/step bs) (:scale/bandwidth bs)))
      (is (< (scales/band-start bs :a) (scales/band-center bs :a)
             (scales/band-start bs :b)))
      (let [f (scales/build-scale {:type :band :domain [:a :b :c :d]
                                   :range [0.0 100.0] :padding 0.2})]
        (is (approx= (scales/band-center bs :c) (f :c))))))
  (testing "ordinal, time, and quantile scales"
    (let [ord (scales/build-scale {:type :ordinal :domain [:x :y :z]
                                   :range ["#111" "#222"]})
          tm (scales/build-scale {:type :time :domain [1000 5000]
                                  :range [0.0 1.0]})
          q (scales/build-scale {:type :quantile :domain [1 2 3 4 5 6 7 8]
                                 :range [:low :mid-lo :mid-hi :high]})]
      (is (= "#111" (ord :x)))
      (is (= "#222" (ord :y)))
      (is (= "#111" (ord :z)))
      (is (approx= 0.5 (tm 3000)))
      (is (= :low (q 1)))
      (is (= :high (q 8)))))
  (testing "bisect-left matches linear scan invariant on sorted vectors"
    (let [res (pbt/check-prop
               "bisect-left" 60 303
               (fn [rng]
                 (let [[r1 xs] (pbt/gen-vector rng 12 #(pbt/gen-int % 0 50))
                       [r2 t] (pbt/gen-double r1 -5.0 55.0)]
                   [r2 [(vec (sort xs)) t]]))
               (fn [[xs t]]
                 (let [i (scales/bisect-left xs t)]
                   (and (<= 0 i (count xs))
                        (every? #(< % t) (subvec xs 0 i))
                        (every? #(>= % t) (subvec xs i))))))]
      (is (:passed? res) (pr-str res))))
  (testing "axis-ticks are strictly numeric; format-tick-label formats"
    (let [ticks (scales/axis-ticks {:type :linear :domain [0 100]
                                    :range [0 1]} 5)]
      (is (seq ticks))
      (is (every? #(and (number? (:tick/value %))
                        (number? (:tick/coord %))
                        (not (contains? % :tick/label))) ticks))
      (is (= "1.5k" (scales/format-tick-label 1500)))
      (is (= "2.5M" (scales/format-tick-label 2500000)))
      (is (identical? scales/build-scale vl/build-scale)))))

(def ^:private sample-all-kinds-marks
  [(ir/make-mark :point "p1" {:mark/x 0.2 :mark/y 0.3 :mark/r 0.02
                              :mark/fill "#38bdf8"})
   (ir/make-mark :rect "r1" {:mark/x 0.1 :mark/y 0.1 :mark/w 0.2 :mark/h 0.15
                             :mark/fill "#60a5fa"})
   (ir/make-mark :arc "a1" {:mark/x 0.5 :mark/y 0.5 :mark/r 0.12
                            :mark/r-inner 0.05 :mark/start-angle 0.0
                            :mark/end-angle p/half-pi})
   (ir/make-mark :ribbon "rb1" {:mark/ribbon {:source [0.1 0.4]
                                              :target [0.9 0.6]
                                              :width 0.04}})
   (ir/make-mark :line "l1" {:mark/x 0.1 :mark/y 0.8 :mark/x2 0.9 :mark/y2 0.8})
   (ir/make-mark :bezier "b1" {:mark/curve [[0.1 0.2] [0.4 0.8]
                                            [0.6 0.2] [0.9 0.8]]})
   (ir/make-mark :poly "pg1" {:mark/points [[0.6 0.1] [0.8 0.1] [0.7 0.25]]})
   (ir/make-mark :axis "ax1" {:mark/x 0.05 :mark/y 0.9 :mark/x2 0.95
                              :mark/y2 0.9
                              :mark/ticks [{:tick/value 0 :tick/coord 0.05}
                                           {:tick/value 1 :tick/coord 0.95}]})
   (ir/make-mark :label "lb1" {:mark/x 0.5 :mark/y 0.08
                               :mark/text "A < B & \"C\""})
   (ir/make-mark :image "im1" {:mark/x 0.7 :mark/y 0.7 :mark/w 0.15
                               :mark/h 0.15 :mark/href "data:image/png;base64,"
                               :mark/clip-x 0.08})
   (ir/make-mark :group "g1" {:mark/children
                              [(ir/make-mark :point "p2" {:mark/x 0.8
                                                          :mark/y 0.3
                                                          :mark/r 0.015})]})])

(defn- sample-all-kinds-ir []
  (ir/make-ir :wave0-demo :demo sample-all-kinds-marks
              {:width 1.0 :height 1.0 :depth 0.0}))

(deftest ir-validation-bounds-and-pbt-test
  (testing "valid IR with all 11 mark kinds passes validate-ir"
    (let [plot (sample-all-kinds-ir)
          v (ir/validate-ir plot)
          b (ir/ir-bounds plot)]
      (is (true? (:valid? v)) (pr-str (:errors v)))
      (is (= 12 (:mark-count v)))
      (is (= 12 (ir/ir-mark-count plot)))
      (is (<= 0.0 (:min-x b) (:max-x b) 1.0))
      (is (<= 0.0 (:min-y b) (:max-y b) 1.0))))
  (testing "invalid IR detects out-of-bounds, negative sizes, dup IDs, bad kind"
    (let [bad (ir/make-ir
               :bad :test
               [(ir/make-mark :point "dup" {:mark/x 1.5 :mark/y 0.5})
                (ir/make-mark :rect "dup" {:mark/x 0.2 :mark/y 0.2
                                           :mark/w -0.1 :mark/h 0.1})
                (ir/make-mark :bogus "u1" {:mark/x js/NaN :mark/y 0.5})])
          v (ir/validate-ir bad)]
      (is (false? (:valid? v)))
      (is (false? (:finite-coords? v)))
      (is (false? (:in-unit-bounds? v)))
      (is (false? (:non-negative-sizes? v)))
      (is (false? (:unique-ids? v)))
      (is (false? (:known-kinds? v)))))
  (testing "generated unit points always satisfy ir/validate-ir"
    (let [res (pbt/check-prop
               "ir-points-valid" 40 404
               #(pbt/gen-vector % 8 pbt/gen-unit-point)
               (fn [pts]
                 (let [ms (map-indexed
                           (fn [i [x y]]
                             (ir/make-mark :point (str "p-" i)
                                           {:mark/x x :mark/y y :mark/r 0.02}))
                           pts)
                       plot (ir/make-ir :pbt-pts :scatter ms)]
                   (:valid? (ir/validate-ir plot)))))]
      (is (:passed? res) (pr-str res)))))

(deftest svg-renderer-and-parity-test
  (testing "escape-xml neutralizes all 5 XML special characters"
    (is (= "&lt;tag attr=&quot;a&apos;b&quot;&gt;&amp;"
           (svg/escape-xml "<tag attr=\"a'b\">&"))))
  (testing "render-ir covers all 11 mark kinds and preserves parity stats"
    (let [plot (sample-all-kinds-ir)
          h (svg/render-ir plot {:width 640 :height 400 :padding 24
                                 :background "#050814"
                                 :title "Demo & Test" :desc "All 11 kinds"})
          xml (svg/hiccup->svg-str h)
          st (svg/svg-stats h)]
      (is (= :svg (first h)))
      (is (= (ir/ir-mark-ids plot) (:mark-ids st)))
      (is (= (ir/ir-mark-count plot) (:mark-count st)))
      (is (= [0.0 0.0 640.0 400.0] (:view-box st)))
      (is (str/includes? xml "role=\"img\""))
      (is (str/includes? xml "<title>Demo &amp; Test</title>"))
      (is (str/includes? xml "A &lt; B &amp; &quot;C&quot;"))
      (is (str/includes? xml "clipPath"))
      (is (str/includes? xml "data-mark-kind=\"ribbon\"")))))

(deftest stage-contract-and-migrated-facades-test
  (testing "resolve-backend maps all 4 backends and defaults to :r3f-3d"
    (is (= #{:svg :r3f-2d :r3f-3d :cosmos-gl} sc/backend-ids))
    (is (= :r3f-3d (sc/resolve-backend {})))
    (is (= :r3f-3d (sc/resolve-backend {:lesson/stage-engine :unknown})))
    (is (= :svg (sc/resolve-backend {:lesson/stage-engine :svg})))
    (is (= :r3f-2d (sc/resolve-backend {:lesson/stage-engine :r3f-2d})))
    (is (= :cosmos-gl (sc/resolve-backend {:lesson/stage-engine :cosmos-gl}))))
  (testing "fit-ortho-bounds centers bounds and preserves aspect zoom"
    (let [fit (sc/fit-ortho-bounds {:min-x 0.0 :max-x 2.0
                                    :min-y 0.0 :max-y 1.0}
                                   {:width 800.0 :height 600.0} 50.0)]
      (is (= [1.0 0.5] (:center fit)))
      (is (approx= 350.0 (:zoom fit)))
      (is (= -400.0 (:left fit)))
      (is (= 400.0 (:right fit)))))
  (testing "aggregation facade, bezier centroids, and graph force step work"
    (is (fn? agg/place-grid-cells))
    (is (fn? agg/check-invariants))
    (is (= [[0.5 0.0 0.0] [2.0 1.0 0.0]]
           (bezier/compute-cluster-centroids [[0 0 0] [1 0 0] [2 1 0]]
                                             [0 0 1] 2)))
    (let [nxt (graph/force-layout-step [[0 0 0] [1 0 0]] [[0 1 0.8]] {})]
      (is (= 2 (count nxt)))
      (is (every? #(every? p/finite? %) nxt)))
    (is (= [[1.0 2.0 3.0]]
           (graph/force-layout-step
            [[1.0 2.0 3.0]] []
            {:attract 0.0 :repulse 0.0 :gravity 0.0 :step 0.12})))))

(deftest platform-and-color-regression-test
  (testing "strict full-string parse-int-radix and parse-float"
    (is (nil? (p/parse-int-radix "12zz" 16)))
    (is (nil? (p/parse-int-radix " 42" 10)))
    (is (nil? (p/parse-int-radix "0x10" 16)))
    (is (nil? (p/parse-int-radix "ffffffff" 16)))
    (is (= -10 (p/parse-int-radix "-a" 16)))
    (is (nil? (p/parse-float "3.14xyz")))
    (is (nil? (p/parse-float " 3.5")))
    (is (approx= 1.5e-3 (p/parse-float "1.5e-3"))))
  (testing "format-num, round, and max-val/min-val parity"
    (is (= "0.0" (p/format-num -0.0 1)))
    (is (string? (p/format-num 3.14 150)))
    (is (= "NaN" (p/format-num nil 2)))
    (is (= "Infinity" (p/format-num ##Inf 1)))
    (is (p/nan? (p/round ##NaN)))
    (is (= 0 (p/round -0.5)))
    (is (p/nan? (p/max-val 1 ##NaN)))
    (is (p/nan? (p/max-val ##NaN 1)))
    (is (p/nan? (p/min-val 1 ##NaN)))
    (is (p/nan? (p/min-val ##NaN 1))))
  (testing "hex->rgb strict validation, clamp01 NaN, hsl, category-color"
    (let [fb (color/hex->rgb "#invalid")]
      (doseq [bad ["#-1-2-3" "#+1+2+3" "#1g2h3i" "# 1 2 3"
                   "#ff0000zzz" "#12345678" 123 nil]]
        (is (= fb (color/hex->rgb bad)) (str "bad hex: " (pr-str bad)))))
    (is (= 0.0 (color/clamp01 ##NaN)))
    (is (= 0.0 (color/clamp01 ##Inf)))
    (is (every? p/finite? (color/hsl->rgb ##NaN 1.0 0.5)))
    (is (every? p/finite? (color/hsl->rgb ##Inf 1.0 0.5)))
    (is (= (first color/category10) (color/category-color 3000000000)))
    (is (= (first color/category10) (color/category-color 1e15)))
    (is (= (color/hex->rgb (last color/category10))
           (color/sample-ramp :category10 1.0)))))

(deftest scales-and-ir-regression-test
  (testing "small/huge linear, reversed/neg log, NaN band, empty linear"
    (let [small (scales/axis-ticks
                 {:type :linear :domain [0 1e-15] :range [0 1]} 5)
          huge (scales/axis-ticks
                {:type :linear :domain [-1e308 1e308] :range [0 1]} 5)
          rev-log (scales/axis-ticks
                   {:type :log :domain [100 1] :range [0 1]} 5)
          neg-log (scales/axis-ticks
                   {:type :log :domain [-10 -1] :range [0 1]} 5)
          bs (scales/scale-band [:a :b] [0 100] {:padding ##NaN})
          q (scales/scale-quantile [1 nil 2 3 4] [:lo :hi])]
      (is (every? #(<= 0.0 (:tick/coord %) 1.0) small))
      (is (every? #(p/finite? (:tick/value %)) huge))
      (is (> (:tick/value (first rev-log)) (:tick/value (last rev-log))))
      (is (= 1 (count neg-log)))
      (is (p/finite? (:scale/bandwidth bs)))
      (is (= 0.0 (scales/scale-linear [] [0 1] 5)))
      (is (= :lo (q 1)))))
  (testing "format-tick-label handles non-finite, nil, keyword, and string"
    (is (= "Infinity" (scales/format-tick-label ##Inf)))
    (is (= "-Infinity" (scales/format-tick-label ##-Inf)))
    (is (= "NaN" (scales/format-tick-label ##NaN)))
    (is (= "" (scales/format-tick-label nil)))
    (is (= "cat" (scales/format-tick-label :cat)))
    (is (= "Q1" (scales/format-tick-label "Q1"))))
  (testing "ir/validate-ir catches map NaN, ribbon NaN, bad strings, depth, ids"
    (let [m-nan (ir/make-ir :t :poly
                            [(ir/make-mark :poly "p"
                                           {:mark/points
                                            [{:x 0.1 :y 0.1 :z ##NaN}]})])
          r-nan (ir/make-ir :t :ribbon
                            [(ir/make-mark :ribbon "r"
                                           {:mark/ribbon
                                            {:source [0.1 0.5 ##NaN]
                                             :target [0.9 0.5]}})])
          bad-s (ir/make-ir :t :poly
                            [(ir/make-mark :poly "p"
                                           {:mark/points [["bad" 0.5]]})])
          neg-d (ir/make-ir :t :s [] {:depth -1.0})
          col-id (ir/make-ir :t :s
                             [(ir/make-mark :point :p1
                                            {:mark/x 0.2 :mark/y 0.2})
                              (ir/make-mark :point "p1"
                                            {:mark/x 0.8 :mark/y 0.8})])
          ns-id (ir/make-ir :t :s
                            [(ir/make-mark :point :a/x
                                           {:mark/x 0.2 :mark/y 0.2})
                             (ir/make-mark :point :b/x
                                           {:mark/x 0.8 :mark/y 0.8})])]
      (is (false? (:valid? (ir/validate-ir m-nan))))
      (is (false? (:valid? (ir/validate-ir r-nan))))
      (is (false? (:valid? (ir/validate-ir bad-s))))
      (is (false? (:valid? (ir/validate-ir neg-d))))
      (is (false? (:unique-ids? (ir/validate-ir col-id))))
      (is (true? (:unique-ids? (ir/validate-ir ns-id)))))))

(deftest svg-and-stage-contract-regression-test
  (testing "full 2pi arcs, y-flip image/axis, namespaced IDs, map pts, quad"
    (let [ctx {:width 800.0 :height 500.0 :pad 32.0
               :inner-w 736.0 :inner-h 436.0 :y-flip? true}
          solid (svg/render-mark
                 (ir/make-mark :arc "c" {:mark/x 0.5 :mark/y 0.5 :mark/r 0.2
                                         :mark/start-angle 0.0
                                         :mark/end-angle p/two-pi})
                 ctx)
          donut (svg/render-mark
                 (ir/make-mark :arc "d" {:mark/x 0.5 :mark/y 0.5 :mark/r 0.2
                                         :mark/r-inner 0.1
                                         :mark/start-angle 0.0
                                         :mark/end-angle p/two-pi})
                 ctx)
          img (svg/render-mark
               (ir/make-mark :image "i" {:mark/x 0 :mark/y 0 :mark/w 1 :mark/h 1
                                         :mark/href "x.png"})
               ctx)
          xss (svg/render-mark
               (ir/make-mark :image "x" {:mark/x 0 :mark/y 0 :mark/w 1 :mark/h 1
                                         :mark/href "javascript:alert(1)"})
               ctx)
          svg-x (svg/render-mark
                 (ir/make-mark :image "s"
                               {:mark/x 0 :mark/y 0 :mark/w 1 :mark/h 1
                                :mark/href "data:image/svg+xml,<s/>"})
                 ctx)
          clip (svg/render-mark
                (ir/make-mark :image "a b)\"x" {:mark/x 0 :mark/y 0 :mark/w 1
                                               :mark/h 1 :mark/clip-x -0.5
                                               :mark/href "ok.png"})
                ctx)
          ax (svg/render-mark
              (ir/make-mark :axis "ax"
                            {:mark/ticks [{:tick/value :a :tick/coord 0.2}
                                          {:tick/value "Q2" :tick/coord 0.8}]})
              ctx)
          mp (svg/render-mark
              (ir/make-mark :poly "mp"
                            {:mark/points [{:x 0.1 :y 0.1} {:x 0.9 :y 0.1}
                                           {:x 0.5 :y 0.9}]})
              ctx)
          rib (svg/render-mark
               (ir/make-mark :ribbon "rb"
                             {:mark/ribbon {:source [0.1 0.2 0.1 0.4]
                                            :target [0.9 0.5 0.9 0.7]}})
               ctx)
          ns-ir (ir/make-ir :ns :t
                            [(ir/make-mark :point :a/x
                                           {:mark/x 0.2 :mark/y 0.2})
                             (ir/make-mark :point :b/x
                                           {:mark/x 0.8 :mark/y 0.8})]
                            {:meta {:title "Meta T" :desc "Meta D"}})
          xml (svg/hiccup->svg-str (svg/render-ir ns-ir))]
      (is (= :circle (first solid)))
      (is (= "evenodd" (get-in donut [1 :fill-rule])))
      (is (= "32.00" (get-in img [1 :y])))
      (is (= "" (get-in xss [1 :href])))
      (is (= "" (get-in svg-x [1 :href])))
      (is (re-matches #"clip-[A-Za-z0-9_-]+" (get-in clip [2 1 1 :id])))
      (is (= "0.00" (get-in clip [2 1 2 1 :width])))
      (is (= "468.00" (get-in ax [2 1 :y1])))
      (is (= :polygon (first mp)))
      (is (= :path (first rib)))
      (is (= 2 (count (:mark-ids (svg/svg-stats (svg/render-ir ns-ir))))))
      (is (str/includes? xml "<title>Meta T</title>"))
      (is (str/includes? xml "<desc>Meta D</desc>"))))
  (testing "fit-ortho-bounds handles zero-area, nil, and NaN bounds"
    (let [z (sc/fit-ortho-bounds {:min-x 0.5 :max-x 0.5 :min-y 0.5 :max-y 0.5}
                                 {:width 800 :height 600} 32)
          n (sc/fit-ortho-bounds {:min-x nil :max-x ##NaN :min-y 0 :max-y 1}
                                 {:width 800 :height 600} 32)]
      (is (<= (:zoom z) 1e4))
      (is (p/finite? (:zoom n)))
      (is (every? p/finite? (:center n)))
      (is (= :svg (sc/resolve-backend {:lesson/stage-engine :bogus
                                       :stage/engine :svg}))))))

(deftest wave0-r2-polish-regression-test
  (testing "safe-href strips control-char/NBSP bypasses; safe-dom-id avoids / vs _"
    (let [ctx {:width 800.0 :height 500.0 :pad 32.0
               :inner-w 736.0 :inner-h 436.0 :y-flip? false}
          href-of (fn [h]
                    (get-in (svg/render-mark
                             (ir/make-mark :image "x"
                                           {:mark/x 0 :mark/y 0 :mark/w 1
                                            :mark/h 1 :mark/href h})
                             ctx)
                            [1 :href]))
          clip-id (fn [id]
                    (get-in (svg/render-mark
                             (ir/make-mark :image id
                                           {:mark/x 0 :mark/y 0 :mark/w 1
                                            :mark/h 1 :mark/clip-x 0.5
                                            :mark/href "ok.png"})
                             ctx)
                            [2 1 1 :id]))]
      (doseq [bad ["java\tscript:alert(1)" "java\nscript:alert(1)"
                   "java\rscript:alert(1)" "\u0001javascript:alert(1)"
                   "\u00a0javascript:alert(1)"]]
        (is (= "" (href-of bad)) (pr-str bad)))
      (doseq [ok ["https://example.com/a.png" "http://example.com/a.png"
                  "data:image/png;base64,AAAA" "relative/img.png"]]
        (is (= ok (href-of ok)) (pr-str ok)))
      (is (not= (clip-id "a/b") (clip-id "a_b")))))
  (testing "ir guards non-numeric depth/z2/points and nil map coords"
    (let [bad-d (ir/make-ir :t :s
                            [(ir/make-mark :rect "r"
                                           {:mark/x 0.1 :mark/y 0.1
                                            :mark/depth "bad"})])
          bad-z2 (ir/make-ir :t :s
                             [(ir/make-mark :line "l"
                                            {:mark/x 0.1 :mark/y 0.1
                                             :mark/x2 0.9 :mark/y2 0.9
                                             :mark/z2 "bad"})])
          nil-z (ir/make-ir :t :poly
                            [(ir/make-mark :poly "p"
                                           {:mark/points
                                            [{:x 0.1 :y 0.2 :z nil}]})])
          nil-x (ir/make-ir :t :poly
                            [(ir/make-mark :poly "p"
                                           {:mark/points
                                            [{:x nil :y 0.2}]})])
          pts-42 (ir/make-ir :t :poly
                             [(ir/make-mark :poly "p" {:mark/points 42})])]
      (doseq [bad [bad-d bad-z2 nil-z nil-x pts-42]]
        (is (false? (:valid? (ir/validate-ir bad))))
        (is (false? (:finite-coords? (ir/validate-ir bad))))
        (is (map? (ir/ir-bounds bad))))))
  (testing "scales scientific notation avoids Long/MAX_VALUE saturation"
    (is (= "1.0e+24" (scales/format-tick-label 1e24)))
    (is (= "1.0e+25" (scales/format-tick-label 1e25)))
    (is (= "-1.0e+25" (scales/format-tick-label -1e25)))
    (is (= "1.0e+308" (scales/format-tick-label 1e308)))
    (is (= "1.0e+25" (scales/format-tick-label 9.99e24)))
    (is (= "2.5M" (scales/format-tick-label 2.5e6))))
  (testing "platform guards radix, decimals, and round"
    (is (nil? (p/parse-int-radix "10" 3000000000)))
    (is (nil? (p/parse-int-radix "10" nil)))
    (is (nil? (p/parse-int-radix "10" 10.9)))
    (is (= "3.1" (p/format-num 3.14 ##Inf)))
    (is (= "3.1" (p/format-num 3.14 "2")))
    (is (str/starts-with? (p/format-num 3.14 3000000000) "3.14"))
    (is (p/nan? (p/round nil)))
    (is (p/nan? (p/round "bad")))))
