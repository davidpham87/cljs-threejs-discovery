(ns discovery.hiccup-and-flex-test
  "Unit and property tests for discovery.hiccup kebab-case parser,
   hash normalization, and Lesson 9 Flexbox layout invariants."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.catalog :as catalog]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l09-webgl-flex :as l09]
            [discovery.lessons.solutions :as solutions]
            [discovery.math :as m]
            [discovery.state :as state]))

(defn- approx=
  ([a b] (approx= a b 1e-5))
  ([a b eps]
   (<= (js/Math.abs (- (double a) (double b))) eps)))

(deftest kebab-hiccup-parser-test
  (testing "kebab->camel-str transforms multi-segment keywords accurately"
    (is (= "boxGeometry" (hiccup/kebab->camel-str "box-geometry")))
    (is (= "meshStandardMaterial"
           (hiccup/kebab->camel-str "mesh-standard-material")))
    (is (= "directionalLight" (hiccup/kebab->camel-str "directional-light")))
    (is (= "group" (hiccup/kebab->camel-str "group"))))

  (testing "r3f-tag? and normalize-r3f-tag convert R3F tags and skip HTML"
    (is (= :boxGeometry (hiccup/normalize-r3f-tag :box-geometry)))
    (is (= :meshStandardMaterial
           (hiccup/normalize-r3f-tag :mesh-standard-material)))
    (is (= :instancedMesh (hiccup/normalize-r3f-tag :instanced-mesh)))
    (is (= :orbitControls (hiccup/normalize-r3f-tag :orbit-controls)))
    (is (= :div.flex3d-card (hiccup/normalize-r3f-tag :div.flex3d-card)))
    (is (= :button#cta (hiccup/normalize-r3f-tag :button#cta)))
    (is (= :custom-widget (hiccup/normalize-r3f-tag :custom-widget)))))

(deftest hiccup-tree-normalization-and-idempotence-test
  (let [sample ^{:key :board}
        [:group {:position [0 1 2] :cast-shadow true}
         [:mesh {:receive-shadow true}
          [:box-geometry {:args [1 2 3]}]
          [:mesh-standard-material {:color "#38bdf8"}]]
         [:point-light {"shadow-mapSize-width" 1024 :decay 0}]
         [:div.flex3d-board [:button.flex3d-card "Tap me"]]]
        normalized (hiccup/normalize-r3f-tree sample)]
    (testing "normalizes nested R3F tags while preserving props, meta, HTML"
      (is (= :board (:key (meta normalized))))
      (is (= :group (first normalized)))
      (is (= [0 1 2] (get-in normalized [1 :position])))
      (is (= :boxGeometry (get-in normalized [2 2 0])))
      (is (= :meshStandardMaterial (get-in normalized [2 3 0])))
      (is (= :pointLight (get-in normalized [3 0])))
      (is (= 1024 (get-in normalized [3 1 "shadow-mapSize-width"])))
      (is (= :div.flex3d-board (get-in normalized [4 0]))))

    (testing "normalize-r3f-tree is idempotent"
      (is (= normalized (hiccup/normalize-r3f-tree normalized))))))

(deftest state-hash-kebab-normalization-test
  (let [ids catalog/valid-ids]
    (testing "accepts canonical kebab, snake_case, and camelCase hashes"
      (is (= :09-webgl-flex-html
             (state/parse-lesson-hash "#09-webgl-flex-html" ids)))
      (is (= :09-webgl-flex-html
             (state/parse-lesson-hash "#09_webgl_flex_html" ids)))
      (is (= :09-webgl-flex-html
             (state/parse-lesson-hash "#09WebglFlexHtml" ids)))
      (is (= :02-transforms-hierarchy
             (state/parse-lesson-hash "#02_transforms_hierarchy" ids))))

    (testing "rejects unknown or empty hashes cleanly"
      (is (nil? (state/parse-lesson-hash "#99_unknown" ids)))
      (is (nil? (state/parse-lesson-hash "   " ids)))
      (is (nil? (state/parse-lesson-hash nil ids))))))

(defn- assert-valid-flex-spec
  [params]
  (let [spec (l09/scene-spec params)
        inv (:flex/invariant-check spec)
        boxes (:flex/boxes spec)]
    (is (true? (:in-bounds? inv)))
    (is (true? (:non-overlapping? inv)))
    (is (= 3 (:item-count inv)))
    (is (every? #(and (pos? (:box/width %)) (pos? (:box/height %))) boxes))))

(deftest l09-flex-layout-exhaustive-properties-test
  (testing "bounds and non-overlap hold across axes, justify, align, and gap"
    (doseq [preset [:balanced :hero-split]
            dir [:row :column]
            just [:flex-start :center :space-between
                  :space-around :space-evenly]
            align [:stretch :flex-start :center :flex-end]
            gap [0.0 0.16 0.40 0.90]]
      (assert-valid-flex-spec
       {:flex/preset preset
        :flex/direction dir
        :flex/justify just
        :flex/align align
        :flex/gap gap}))))

(deftest l09-hero-split-and-scale-parity-test
  (let [spec (l09/scene-spec {:flex/preset :hero-split
                              :flex/direction :row
                              :flex/align :stretch
                              :flex/gap 0.16})
        boxes (:flex/boxes spec)
        [primary metrics feed] boxes
        html (:flex/html-board spec)
        {:container/keys [width height padding]} (:flex/container spec)
        inner-w (- width (* 2.0 padding))]
    (testing "hero-split distributes free space in 2:1:1 ratio cleanly"
      (is (approx= (+ (:box/width primary) (:box/width metrics)
                      (:box/width feed) (* 2.0 0.16))
                   inner-w))
      (is (> (:box/width primary) (:box/width metrics)))
      (is (approx= (:box/width metrics) (:box/width feed))))

    (testing "HTML pixel dimensions match world geometry at 100 px/unit"
      (is (= 340 (:board/width-px html)))
      (is (= 260 (:board/height-px html)))
      (is (= 20 (:board/padding-px html)))
      (is (= 16 (:board/gap-px html)))
      (is (= "row" (:board/flex-direction html))))))

(deftest l09-solutions-and-catalog-wiring-test
  (testing "catalog registers Lesson 09 and all three solution overrides"
    (is (contains? catalog/valid-ids :09-webgl-flex-html))
    (is (= 3 (count (get solutions/by-lesson :09-webgl-flex-html))))
    (let [ex1 (l09/scene-spec {:lesson/solution :l09-ex1-hero-flex-grow})
          ex2 (l09/scene-spec {:lesson/solution :l09-ex2-extruded-lighting
                               :flex/tilt-deg 28
                               :flex/card-depth 0.36})
          ex3 (l09/scene-spec {:lesson/solution :l09-ex3-html-in-canvas})]
      (is (false? (:flex/rim-light? ex1)))
      (is (true? (:flex/rim-light? ex2)))
      (is (approx= 0.36 (:box/depth (first (:flex/boxes ex2)))))
      (is (approx= (m/deg->rad 28) (:flex/tilt-rad ex2)))
      (is (= :html-in-canvas (:flex/render-mode ex3)))
      (is (= "Primary 2×"
             (:item/label
              (first (get-in ex3 [:flex/html-board :board/items])))))
      (is (= "2 1 50px"
             (:item/css-flex
              (first (get-in ex3 [:flex/html-board :board/items])))))
      (is (approx= 0.08 (:flex/ripple-amp ex3)))
      (is (approx= 0.0 (:flex/ripple-amp ex1)))
      (is (= :compare
             (:flex/render-mode (l09/scene-spec {:flex/render-mode :bad})))))))

(deftest l09-escape-xml-and-svg-serializer-test
  (testing "escape-xml neutralizes special XML/XHTML characters"
    (is (= "&lt;div title=&quot;a &amp; b&quot;&gt;&#39;x&#39;&lt;/div&gt;"
           (l09/escape-xml "<div title=\"a & b\">'x'</div>")))
    (is (= "Primary 2×" (l09/escape-xml "Primary 2×"))))

  (testing "html-in-canvas-svg-str produces valid untainted XHTML SVG"
    (doseq [preset [:balanced :hero-split]
            dir [:row :column]
            just [:flex-start :space-between :space-evenly]
            align [:stretch :center]]
      (let [spec (l09/scene-spec {:flex/render-mode :html-in-canvas
                                  :flex/preset preset
                                  :flex/direction dir
                                  :flex/justify just
                                  :flex/align align})
            hb (:flex/html-board spec)
            svg (:flex/hic-svg spec)]
        (is (= svg (l09/html-in-canvas-svg-str hb)))
        (is (str/includes? svg "<svg "))
        (is (str/includes? svg "<foreignObject "))
        (is (str/includes? svg "xmlns=\"http://www.w3.org/1999/xhtml\""))
        (is (str/includes? svg "width=\"340\""))
        (is (str/includes? svg "height=\"260\""))
        (is (str/includes? svg (str "flex-direction:" (name dir))))
        (is (str/includes? svg (str "justify-content:" (name just))))
        (is (str/includes? svg (str "align-items:" (name align))))
        (is (str/includes? svg "Live CanvasTex"))
        (is (str/includes? svg "HTML-in-Canvas"))
        (is (not (str/includes? svg "url(")))
        (is (not (str/includes? svg "@import")))
        (doseq [item (:board/items hb)]
          (is (str/includes? svg (l09/escape-xml (:item/label item))))
          (is (str/includes? svg (:item/css-flex item)))
          (is (str/includes? svg (:item/color item)))
          (when-let [wpx (:item/width-px item)]
            (is (str/includes? svg (str "width:" wpx))))
          (when-let [hpx (:item/height-px item)]
            (is (str/includes? svg (str "height:" hpx))))))))

  (testing "svg serializer escapes untrusted item labels safely"
    (let [svg (l09/html-in-canvas-svg-str
               {:board/width-px 340 :board/height-px 260
                :board/items [{:item/label "<script>&\"x'"
                               :item/tag "a<b"
                               :item/color "#38bdf8"
                               :item/css-flex "1 1 50px"}]})]
      (is (not (str/includes? svg "<script>")))
      (is (str/includes? svg "&lt;script&gt;&amp;&quot;x&#39;")))))

(deftest l09-hic-glsl-shader-contracts-test
  (testing "GLSL shaders declare entrypoints cleanly with zero clashes"
    (is (str/includes? l09/hic-vertex-glsl "gl_Position"))
    (is (str/includes? l09/hic-vertex-glsl "uTime"))
    (is (str/includes? l09/hic-vertex-glsl "uRipple"))
    (is (str/includes? l09/hic-vertex-glsl "vUv"))
    (is (str/includes? l09/hic-vertex-glsl "vDisp"))
    (is (not (str/includes? l09/hic-vertex-glsl "#version")))
    (is (not (str/includes? l09/hic-vertex-glsl "attribute vec3 position")))
    (is (not (str/includes? l09/hic-vertex-glsl "attribute vec3 normal")))
    (is (not (str/includes? l09/hic-vertex-glsl "attribute vec2 uv")))
    (is (not (str/includes? l09/hic-vertex-glsl "uniform mat4")))
    (is (str/includes? l09/hic-fragment-glsl "gl_FragColor"))
    (is (str/includes? l09/hic-fragment-glsl "texture2D(uMap, vUv)"))
    (is (str/includes? l09/hic-fragment-glsl "0.0001"))
    (is (not (str/includes? l09/hic-fragment-glsl "#version")))))
