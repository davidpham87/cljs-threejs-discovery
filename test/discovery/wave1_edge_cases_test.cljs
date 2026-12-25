(ns discovery.wave1-edge-cases-test
  "Wave 1 regression tests for security fuzzing, edge cases, stack safety,
   WCAG contrast, morph math, degenerate parity, and Tukey invariants."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.blocks.heatmap :as heatmap]
            [discovery.blocks.imageslider :as imageslider]
            [discovery.blocks.matrix :as matrix]
            [discovery.blocks.particles :as particles]
            [discovery.blocks.scatter :as scatter]
            [discovery.blocks.violin :as violin]
            [discovery.color :as color]
            [discovery.distributions :as dist]
            [discovery.ir :as ir]
            [discovery.layouts.kde2d :as kde2d]
            [discovery.platform :as p]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.svg :as svg]
            [discovery.render.svg-xml :as xml]))

(defn- approx=
  [a b]
  (and (p/finite? a) (p/finite? b) (<= (p/abs (- a b)) 1e-6)))

(deftest safe-dom-id-injectivity-test
  (testing "nil, empty string, and 'empty'/'nil' never collide"
    (let [inputs [nil "" "empty" "nil" "a-b" "a_b" "a:b" "a/b" "a_2d_b"]
          ids (mapv xml/safe-dom-id inputs)]
      (is (= (count inputs) (count (distinct ids))))
      (is (every? #(re-matches #"[A-Za-z][A-Za-z0-9_-]*" %) ids)))))

(deftest safe-href-security-fuzz-test
  (testing "rejects controls, format chars, non-strings, backslashes, bad URIs"
    (let [bad [nil 42 :kw {:a 1} [:a]
               "\u061cjavascript:alert(1)" "\u034fjavascript:alert(1)"
               "\u115fjavascript:alert(1)" "\u1160javascript:alert(1)"
               "\u17b4javascript:alert(1)" "\u17b5javascript:alert(1)"
               "\u180fjavascript:alert(1)" "\u3164javascript:alert(1)"
               "\uffa0javascript:alert(1)" "javascript\uff1aalert(1)"
               "\udb40\udc01javascript:alert(1)"
               "\ud804\udcbdjavascript:alert(1)"
               "\\evil.com/a.png" "\\/evil.com/a.png" "/\\evil.com/a.png"
               "//evil.com/a.png"
               "https:javascript:alert(1)" "http:evil.com"
               "https:/evil.com" "https ://evil.com/a.png"
               "http: //evil.com/a.png" "data :image/png;base64,AAAA"
               "data:image/png;x=1,<script>alert(1)</script>"
               "data:image/png;base64,<script>alert(1)</script>"
               "data:image/jpeg;charset=utf-8,<svg/>"
               "data:image/webp;foo=bar"
               "data:image/svg+xml;base64,AAAA"
               "#bad frag"]]
      (doseq [h bad]
        (is (= "" (xml/safe-href h)) (pr-str h)))))
  (testing "allows clean fragments, relative, http(s)://, strict base64"
    (doseq [ok ["#section-1" "./a.png" "../b.png" "/c.png" "local/img.png"
                "https://example.com/a.png" "http://example.com/b.jpg"
                "data:image/png;base64,AAAA"
                "data:image/jpeg;base64,BBBB"
                "data:image/webp;base64,CCCC"]]
      (is (= ok (xml/safe-href ok)) (pr-str ok)))))

(deftest xml-escape-and-format-attr-test
  (testing "escape-xml strips invalid XML 1.0 control chars"
    (let [s (xml/escape-xml "a\u0000b\u0007c\u000bd\u000ce\u001ff")]
      (is (= "abcdef" s))))
  (testing "format-attr rejects injected names and handles string keys"
    (is (nil? (xml/format-attr [(keyword "x=\"0\" onclick") "alert(1)"])))
    (is (nil? (xml/format-attr ["x=\"0\" onclick" "alert(1)"])))
    (is (= " data-ok=\"1\"" (xml/format-attr ["data-ok" "1"])))
    (is (= " xlink:href=\"#a\"" (xml/format-attr [:xlink/href "#a"])))))

(deftest ir-validation-guards-test
  (testing "rejects numeric ribbon, non-seq marks/children, non-map entries"
    (let [r-num (ir/make-ir :t :r [(ir/make-mark :ribbon "r"
                                                 {:mark/ribbon 42})])
          bad-ms {:ir/id :t :ir/width 1 :ir/height 1 :ir/marks 42}
          bad-ch (ir/make-ir :t :g [(ir/make-mark :group "g"
                                                  {:mark/children 42})])
          bad-el {:ir/id :t :ir/width 1 :ir/height 1
                  :ir/marks ["bad" {:mark/id "ok" :mark/kind :point
                                    :mark/x 0.5 :mark/y 0.5}]}
          bad-fr (ir/make-ir :t :p [(ir/make-mark :point "p"
                                                  {:mark/x 0.5 :mark/y 0.5
                                                   :mark/from [##NaN 0 0]})])
          bad-tk (ir/make-ir :t :a [(ir/make-mark :axis "a"
                                                  {:mark/ticks
                                                   [{:tick/coord ##NaN}]})])]
      (doseq [x [r-num bad-ms bad-ch bad-el bad-fr bad-tk]]
        (is (false? (:valid? (ir/validate-ir x))) (pr-str x))))))

(defn- make-nested-group-ir
  [depth]
  (loop [i 0
         node (ir/make-mark :point "leaf" {:mark/x 0.5 :mark/y 0.5})]
    (if (>= i depth)
      (ir/make-ir :deep :group [node])
      (recur (inc i)
             (ir/make-mark :group (str "g-" i) {:mark/children [node]})))))

(deftest stack-safety-and-renderer-guards-test
  (testing "depth 3000 nested group does not overflow stack"
    (let [deep-ir (make-nested-group-ir 3000)
          flat (ir/flatten-marks (:ir/marks deep-ir))
          rep (ir/validate-ir deep-ir)
          svg-tree (svg/render-ir deep-ir)
          stats (svg/svg-stats svg-tree)
          plan (r3f-plan/ir->render-plan deep-ir)]
      (is (= 3001 (count flat)))
      (is (true? (:valid? rep)))
      (is (= 3001 (:mark-count stats)))
      (is (= 3001 (:mark-count plan)))))
  (testing "non-seq points/curve/ticks never throw in svg or r3f-plan"
    (let [bad (ir/make-ir :t :m
                          [(ir/make-mark :line "l" {:mark/x 0 :mark/y 0
                                                    :mark/x2 1 :mark/y2 1
                                                    :mark/points 42})
                           (ir/make-mark :bezier "b" {:mark/curve 42})
                           (ir/make-mark :poly "p" {:mark/points 42})
                           (ir/make-mark :axis "a" {:mark/ticks 42})])]
      (is (map? (r3f-plan/ir->render-plan bad)))
      (is (vector? (svg/render-ir bad))))))

(deftest svg-clip-opacity-and-degenerate-parity-test
  (testing "svg clamps clip-x to [0..w] and removes duplicate inner opacity"
    (let [m (ir/make-mark :image "img"
                          {:mark/x 0.08 :mark/y 0.1 :mark/w 0.84 :mark/h 0.7
                           :mark/clip-x 99.0 :mark/opacity 0.6
                           :mark/href imageslider/before-png-data-uri})
          tree (svg/render-ir (ir/make-ir :t :img [m]) {:width 800 :padding 32})
          g-node (last tree)
          img-node (nth g-node 3)
          rect-w (get-in g-node [2 1 2 1 :width])
          s (svg/hiccup->svg-str tree)]
      (is (< (p/parse-float rect-w) 700.0))
      (is (= "0.60" (get-in g-node [1 :opacity])))
      (is (nil? (get-in img-node [1 :opacity])))
      (is (not (str/includes? s "72864")))))
  (testing "degenerate arc/bezier/poly/unknown match between svg and r3f-plan"
    (let [deg (ir/make-ir :deg :mix
                          [(ir/make-mark :arc "arc-zero-r" {:mark/r 0.0})
                           (ir/make-mark :arc "arc-zero-span"
                                         {:mark/r 0.2 :mark/start-angle 0.5
                                          :mark/end-angle 0.5})
                           (ir/make-mark :bezier "bez-1pt"
                                         {:mark/curve [[0.1 0.1]]})
                           (ir/make-mark :poly "poly-2pt"
                                         {:mark/points [[0.1 0.1] [0.2 0.2]]})
                           (ir/make-mark :group "grp-empty"
                                         {:mark/children []})
                           (ir/make-mark :bogus "unk-1" {})])
          ss (svg/svg-stats (svg/render-ir deg))
          p2 (r3f-plan/ir->render-plan deg {:engine :r3f-2d})
          p3 (r3f-plan/ir->render-plan deg {:engine :r3f-3d})]
      (is (= #{"grp-empty"} (:mark-ids ss)))
      (is (= (:mark-ids ss) (:mark-ids p2) (:mark-ids p3))))))

(deftest r3f-plan-sanitizes-hrefs-test
  (testing "ir->render-plan sanitizes image :href and :pair-href"
    (let [evil (ir/make-ir :ev :img
                           [(ir/make-mark :image "i"
                                          {:mark/x 0 :mark/y 0 :mark/w 1
                                           :mark/h 1 :mark/role :before
                                           :mark/href "javascript:alert(1)"
                                           :mark/pair-href
                                           "data:image/svg+xml,<svg/>"})])
          im (first (get-in (r3f-plan/ir->render-plan evil)
                            [:batches :images]))]
      (is (= "" (:href im)))
      (is (= "" (:pair-href im))))))

(deftest particles-edge-cases-and-morph-meta-test
  (testing "empty strings fall back to ring without throwing"
    (let [ir-map (particles/build-ir {:from "" :to ""})]
      (is (true? (:valid? (ir/validate-ir ir-map))))
      (is (pos? (count (particles/sample-pattern ""))))))
  (testing "ease-in-out handles Inf, -Inf, NaN cleanly"
    (is (= 1.0 (particles/ease-in-out ##Inf)))
    (is (= 0.0 (particles/ease-in-out ##-Inf)))
    (is (= 0.0 (particles/ease-in-out ##NaN))))
  (testing "morph-state handles 2D and NaN coords and writes eased-t meta"
    (let [src (ir/make-ir :p :particles
                          [(ir/make-mark :point "p0"
                                         {:mark/x 0.5 :mark/y 0.5
                                          :mark/from [0.0 0.0]
                                          :mark/to [1.0 1.0]})
                           (ir/make-mark :point "p1"
                                         {:mark/x 0.5 :mark/y 0.5
                                          :mark/from [##NaN 0.0 0.0]
                                          :mark/to [1.0 1.0 0.0]})])
          res (particles/morph-state src 0.35)
          plan (r3f-plan/ir->render-plan res {:engine :r3f-3d})
          pt0 (first (get-in plan [:batches :points]))
          pt1 (second (:ir/marks res))
          valid-2d (particles/morph-state
                    (ir/make-ir :p2 :particles [(first (:ir/marks src))]) 0.35)
          eased (get-in res [:ir/meta :particles/eased-t])]
      (is (approx= 0.1715 eased))
      (is (approx= 0.1715 (:mark/x (first (:ir/marks res)))))
      (is (p/finite? (:mark/x pt1)))
      (is (p/finite? (:mark/y pt1)))
      (is (p/finite? (:mark/z pt1)))
      (is (some? (:to pt0)))
      (is (true? (:valid? (ir/validate-ir valid-2d))))
      (is (= [0.0 0.0 0.0] (:mark/from pt1)))
      (is (true? (:valid? (ir/validate-ir res)))))))

(deftest imageslider-sanitization-and-split-test
  (testing "malicious or non-string hrefs fall back to safe built-in PNGs"
    (doseq [bad ["javascript:alert(1)" "data:image/svg+xml,<svg/>"
                 "//evil.com/x.png" 123]]
      (let [ir-map (imageslider/build-ir {:before-href bad :after-href bad}
                                         {:split ##Inf})
            imgs (filter #(= :image (:mark/kind %)) (:ir/marks ir-map))]
        (is (every? #(str/starts-with? (:mark/href %) "data:image/png;base64,")
                    imgs))
        (is (approx= 1.0 (get-in ir-map [:ir/meta :split]))))))
  (testing "nil, NaN, -Inf, and out-of-range splits clamp safely"
    (is (approx= 0.5 (get-in (imageslider/build-ir nil {:split ##NaN})
                             [:ir/meta :split])))
    (is (approx= 0.0 (get-in (imageslider/build-ir nil {:split ##-Inf})
                             [:ir/meta :split])))
    (is (approx= 0.0 (get-in (imageslider/build-ir nil {:split -5.0})
                             [:ir/meta :split])))))

(deftest matrix-contrast-mismatch-dupes-domain-test
  (testing "WCAG luminance picks dark text for bright rd-bu & turbo midpoints"
    (doseq [ramp [:rd-bu :turbo]]
      (let [ir-map (matrix/build-ir {:rows ["R0"] :cols ["C0"] :values [[0.0]]}
                                    {:ramp ramp :domain [-1.0 1.0]
                                     :show-labels? true})
            lbl (first (filter #(= "lbl-r0-c0" (:mark/id %))
                               (:ir/marks ir-map)))]
        (is (= "#000000" (:mark/fill lbl)) (str "ramp=" ramp)))))
  (testing "mismatched row/value counts emit full R*C cells"
    (let [more-v (heatmap/build-ir {:rows ["R0" "R1"] :cols ["C0" "C1"]
                                    :values [[1 2] [3 4] [5 6]]})
          fewer-v (heatmap/build-ir {:rows ["R0" "R1" "R2"] :cols ["C0" "C1"]
                                     :values [[1 2]]})
          cells-m (filter #(= :rect (:mark/kind %)) (:ir/marks more-v))
          cells-f (filter #(= :rect (:mark/kind %)) (:ir/marks fewer-v))]
      (is (= 4 (count cells-m)))
      (is (= 6 (count cells-f)))))
  (testing "duplicate labels produce distinct cell positions"
    (let [dup (heatmap/build-ir {:rows ["A" "A"] :cols ["X" "X"]
                                 :values [[0.1 0.9] [0.4 0.6]]})
          cells (filter #(= :rect (:mark/kind %)) (:ir/marks dup))]
      (is (= 2 (count (distinct (map :mark/x cells)))))
      (is (= 2 (count (distinct (map :mark/y cells)))))))
  (testing "domain ignores NaN, rejects bad explicit, centers diverging"
    (let [nan-ir (heatmap/build-ir {:rows ["A" "B"] :cols ["X" "Y"]
                                    :values [[100.0 150.0] [200.0 ##NaN]]})
          bad-d (matrix/build-ir matrix/default-data {:domain [##NaN 1.0]})
          rev-d (matrix/build-ir matrix/default-data {:domain [1.0 -1.0]})
          eq-d (matrix/build-ir matrix/default-data {:domain [0.0 0.0]})
          sym-d (heatmap/build-ir {:rows ["A" "B"] :cols ["X" "Y"]
                                   :values [[-10.0 -5.0] [0.0 5.0]]}
                                  {:ramp :rdbu})]
      (is (= [100.0 200.0] (get-in nan-ir [:ir/meta :domain])))
      (is (< (first (get-in bad-d [:ir/meta :domain]))
             (second (get-in bad-d [:ir/meta :domain]))))
      (is (< (first (get-in rev-d [:ir/meta :domain]))
             (second (get-in rev-d [:ir/meta :domain]))))
      (is (< (first (get-in eq-d [:ir/meta :domain]))
             (second (get-in eq-d [:ir/meta :domain]))))
      (is (= [-10.0 10.0] (get-in sym-d [:ir/meta :domain]))))))

(deftest kde2d-scatter-violin-tukey-edge-cases-test
  (testing "kde2d guards nil/NaN opts, sorts reversed domains, skips >=1 lvl"
    (let [pts [[0.2 0.3] [0.5 0.5] [0.8 0.7]]
          g1 (kde2d/compute-grid pts {:bw-scale nil :nx nil :ny nil})
          g2 (kde2d/compute-grid pts {:bw-scale ##NaN
                                      :domain-x [##NaN 1.0]
                                      :domain-y [1.0 0.0]})]
      (is (p/finite? (kde2d/silverman-bw-1d [1.0 ##NaN 2.0 3.0] [0.0 10.0])))
      (is (p/finite? (:grid/max-density g1)))
      (is (p/finite? (:grid/max-density g2)))
      (is (= [0.0 1.0] (:grid/domain-y g2)))
      (is (= [] (kde2d/extract-contours g1 [-0.5 0.0 1.0 1.5 ##NaN])))))
  (testing "scatter guards string/NaN/neg :size and clamps :z"
    (let [sc (scatter/build-ir {:points [{:x 0.2 :y 0.2 :z -5.0 :size "0.02"}
                                         {:x 0.5 :y 0.5 :z ##NaN :size ##NaN}
                                         {:x 0.8 :y 0.8 :z 9.0 :size -1.0}]})]
      (is (true? (:valid? (ir/validate-ir sc))))))
  (testing "violin handles negative samples, NaN domain, duplicate ids"
    (let [neg (violin/build-ir {:groups [{:group/id "neg"
                                          :group/samples [-150 -100 -20 -1]}]})
          nan (violin/build-ir {:domain [##NaN 100.0]
                                :groups [{:group/id "a"
                                          :group/samples [10 50 90]}]})
          dup (violin/build-ir {:groups [{:group/id "dup"
                                          :group/samples [10 20 30]}
                                         {:group/id "dup"
                                          :group/samples [40 50 60]}]})]
      (is (true? (:valid? (ir/validate-ir neg))))
      (is (true? (:valid? (ir/validate-ir nan))))
      (is (true? (:valid? (ir/validate-ir dup))))))
  (testing "tukey-summary filters NaN and keeps whisker order on skewed n=4"
    (let [s-nan (dist/tukey-summary [1.0 ##NaN 2.0 3.0])
          s-skw (dist/tukey-summary [1e15 2e15 3e15 1e16])]
      (is (= 3 (:stat/n s-nan)))
      (is (p/finite? (:stat/median s-nan)))
      (is (<= (:stat/min s-skw) (:stat/whisker-low s-skw) (:stat/q1 s-skw)
              (:stat/median s-skw) (:stat/q3 s-skw)
              (:stat/whisker-high s-skw) (:stat/max s-skw))))))

(defn- chan-lin
  [c]
  (let [u (color/clamp01 c)]
    (if (<= u 0.04045) (/ u 12.92) (p/pow (/ (+ u 0.055) 1.055) 2.4))))

(defn- wcag-ratio
  [hex1 hex2]
  (let [lum (fn [[r g b]] (+ (* 0.2126 (chan-lin r)) (* 0.7152 (chan-lin g))
                             (* 0.0722 (chan-lin b))))
        l1 (lum (color/hex->rgb hex1))
        l2 (lum (color/hex->rgb hex2))]
    (/ (+ (max l1 l2) 0.05) (+ (min l1 l2) 0.05))))

(deftest wave1-r2-xml-security-and-empty-hiccup-test
  (testing "escape-xml strips FFFE, FFFF, lone surrogates; keeps emoji pair"
    (is (= "ab" (xml/escape-xml "a\ufffe\uffffb")))
    (is (= "a\ud83d\ude00b" (xml/escape-xml "a\ud800\ud83d\ude00\udfffb")))
    (is (= "" (xml/escape-xml "\ud800")))
    (is (= "" (xml/escape-xml "\udfff"))))
  (testing "safe-href rejects 11 added Cf code points and 6 lookalikes"
    (let [extra ["\u0600" "\u0601" "\u0602" "\u0603" "\u0604" "\u0605"
                 "\u06dd" "\u070f" "\u0890" "\u0891" "\u08e2"
                 "\u2800" "\uff0f" "\uff3c" "\ufe55" "\ufe13" "\u2236"]]
      (doseq [ch extra]
        (is (= "" (xml/safe-href (str "https://example.com/" ch "a")))))))
  (testing "hiccup->svg-str guards empty vectors without throwing"
    (is (= "" (xml/hiccup->svg-str [])))
    (is (= "<g><circle r=\"1\"/></g>"
           (xml/hiccup->svg-str [:g [] [:circle {:r 1}]])))))

(deftest wave1-r2-contrast-clip-violin-kde2d-test
  (testing "WCAG contrast >= 4.5:1 across 101-pt sweep on all 4 ramps"
    (doseq [ramp [:viridis :plasma :turbo :rd-bu]
            i (range 101)]
      (let [v (/ (double i) 100.0)
            m (matrix/build-ir {:rows ["R"] :cols ["C"] :values [[v]]}
                               {:ramp ramp :domain [0.0 1.0]
                                :show-labels? true})
            bg (color/rgb->hex (color/sample-ramp ramp v))
            lbl (first (filter #(= "lbl-r0-c0" (:mark/id %)) (:ir/marks m)))]
        (is (>= (wcag-ratio bg (:mark/fill lbl)) 4.5)
            (str ramp " @ " v)))))
  (testing "clip-x parity & nil mark id parity across svg and r3f-plan"
    (let [mk (fn [cx]
               (ir/make-ir :c :i
                           [(ir/make-mark :image "im"
                                          {:mark/x 0 :mark/y 0 :mark/w 0.5
                                           :mark/h 1 :mark/clip-x cx
                                           :mark/href "#ok"})]))
          p-inf (first (get-in (r3f-plan/ir->render-plan (mk ##Inf))
                               [:batches :images]))
          p-ninf (first (get-in (r3f-plan/ir->render-plan (mk ##-Inf))
                                [:batches :images]))
          p-nan (first (get-in (r3f-plan/ir->render-plan (mk ##NaN))
                               [:batches :images]))
          p-str (first (get-in (r3f-plan/ir->render-plan (mk "0.5"))
                               [:batches :images]))
          s-inf (last (svg/render-ir (mk ##Inf)))
          s-ninf (last (svg/render-ir (mk ##-Inf)))
          s-nan (last (svg/render-ir (mk ##NaN)))
          s-str (last (svg/render-ir (mk "0.5")))
          nil-ir (ir/make-ir :n :p [{:mark/kind :point :mark/x 0.5
                                     :mark/y 0.5}])]
      (is (= 1.0 (:split p-inf)))
      (is (= :g (first s-inf)))
      (is (= "368.00" (get-in s-inf [2 1 2 1 :width])))
      (is (= 0.0 (:split p-ninf)))
      (is (= :g (first s-ninf)))
      (is (= "0.00" (get-in s-ninf [2 1 2 1 :width])))
      (is (nil? (:split p-nan)))
      (is (= :image (first s-nan)))
      (is (nil? (:split p-str)))
      (is (= :image (first s-str)))
      (is (= (:mark-ids (svg/svg-stats (svg/render-ir nil-ir)))
             (:mark-ids (r3f-plan/ir->render-plan nil-ir))))))
  (testing "violin guards bad :kde-steps and non-seq :group/samples"
    (doseq [steps [##Inf ##-Inf ##NaN "32" nil -4 0]]
      (let [v (violin/build-ir {:groups [{:group/id "g"
                                          :group/samples [10 20 30]}]}
                               {:kde-steps steps})]
        (is (true? (:valid? (ir/validate-ir v))))))
    (let [v2 (violin/build-ir {:groups [{:group/id "b" :group/samples 42}]})]
      (is (true? (:valid? (ir/validate-ir v2))))))
  (testing "kde2d/extract-contours guards nil/non-finite/non-pos max-density"
    (doseq [md [nil ##NaN ##Inf ##-Inf 0.0 -1.0]]
      (is (= [] (kde2d/extract-contours {:grid/nx 4 :grid/ny 4
                                         :grid/values [] :grid/max-density md}
                                        [0.5]))))))

(deftest wave1-close-href-surrogate-test
  (testing "safe-href rejects lone surrogates and FFFE/FFFF noncharacters"
    (doseq [bad ["\ud800//evil.com/x.png" "\udfff//evil.com/x.png"
                 "\ufffe//evil.com/x.png" "\uffff//evil.com/x.png"]]
      (is (= "" (xml/safe-href bad)) (pr-str bad))))
  (testing "safe-href preserves valid emoji surrogate pairs"
    (let [ok "https://example.com/\ud83d\ude00.png"]
      (is (= ok (xml/safe-href ok))))))

(deftest wave1-close-violin-kde2d-clamp-test
  (testing "violin clamps extreme :kde-steps and guards non-seq :groups"
    (doseq [steps [2147483648 9007199254740991 1.0e20 ##NaN ##Inf]]
      (let [v (violin/build-ir {:groups [{:group/id "g"
                                          :group/samples [10 20 30]}]}
                               {:kde-steps steps})]
        (is (true? (:valid? (ir/validate-ir v))))))
    (is (true? (:valid? (ir/validate-ir (violin/build-ir {:groups 42}))))))
  (testing "kde2d clamps extreme :nx/:ny without overflow or wrap"
    (doseq [dim [2147483648 9007199254740991 1.0e20]]
      (let [g (kde2d/compute-grid [] {:nx dim :ny dim})]
        (is (= 256 (:grid/nx g)))
        (is (= 256 (:grid/ny g)))))
    (doseq [dim [##NaN ##Inf ##-Inf]]
      (let [g (kde2d/compute-grid [] {:nx dim :ny dim})]
        (is (= 24 (:grid/nx g)))
        (is (= 24 (:grid/ny g)))))))

(deftest wave1-close-clip-u-overflow-test
  (testing "r3f-plan clamp-clip-u handles huge finite clip-x without Inf->0"
    (doseq [cx [1.0e308 1.7976931348623157e308]]
      (let [im (ir/make-ir :c :i [(ir/make-mark :image "im"
                                                {:mark/x 0 :mark/y 0 :mark/w 0.5
                                                 :mark/h 1 :mark/clip-x cx
                                                 :mark/href "#ok"})])
            res (first (get-in (r3f-plan/ir->render-plan im)
                               [:batches :images]))]
        (is (= 1.0 (:split res)))))))
