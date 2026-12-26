(ns discovery.sketchbook.massive-view
  "Single-draw-call THREE.Points renderer & WebGL-vs-SVG comparison panel
   for 5k and 100k Sketchbook datasets."
  (:require ["react" :as react]
            ["three" :as THREE]
            [discovery.platform :as p]
            [discovery.r3f :as r3f]
            [discovery.sketchbook.massive :as massive]))

(def ^:private vert-glsl
  "attribute vec3 aColor;
attribute float aSize;
uniform float uScale;
uniform float uOrtho;
uniform float uPointScale;
varying vec3 vColor;
void main() {
  vColor = aColor;
  vec3 pos = vec3(position.x * uScale, position.y * uScale,
                  uOrtho > 0.5 ? 0.0 : position.z * uScale);
  vec4 mvPos = modelViewMatrix * vec4(pos, 1.0);
  float dist = uOrtho > 0.5 ? 1.0 : max(1.0, -mvPos.z * 0.22);
  gl_PointSize = clamp(aSize * uPointScale / dist, 1.25, 10.0);
  gl_Position = projectionMatrix * mvPos;
}")

(def ^:private frag-glsl
  "varying vec3 vColor;
void main() {
  vec2 c = gl_PointCoord * 2.0 - 1.0;
  float r2 = dot(c, c);
  if (r2 > 1.0) discard;
  float soft = 1.0 - smoothstep(0.45, 1.0, r2);
  gl_FragColor = vec4(vColor, mix(0.62, 0.96, soft));
}")

(defn- make-points-geom
  [{:keys [positions colors sizes]}]
  (let [g (THREE/BufferGeometry.)]
    (.setAttribute g "position" (THREE/BufferAttribute. positions 3))
    (.setAttribute g "aColor" (THREE/BufferAttribute. colors 3))
    (.setAttribute g "aSize" (THREE/BufferAttribute. sizes 1))
    g))

(defn- make-points-mat
  [ortho? n]
  (let [pt-sc (cond
                (>= n 50000) (if ortho? 190.0 210.0)
                :else (if ortho? 420.0 340.0))]
    (THREE/ShaderMaterial.
     #js {:vertexShader vert-glsl
          :fragmentShader frag-glsl
          :transparent true
          :depthWrite false
          :blending THREE/AdditiveBlending
          :uniforms (js-obj "uScale" (js-obj "value" (if ortho? 0.92 4.6))
                            "uOrtho" (js-obj "value" (if ortho? 1.0 0.0))
                            "uPointScale" (js-obj "value" pt-sc))})))

(defn- massive-points-inner
  [{:keys [buf ortho?]}]
  (let [geom (react/useMemo #(make-points-geom buf) #js [buf])
        mat (react/useMemo #(make-points-mat ortho? (:count buf))
                           #js [ortho? (:count buf)])]
    (r3f/use-dispose! geom)
    (r3f/use-dispose! mat)
    [:points {:geometry geom :material mat}]))

(defn- fmt-mb
  [bytes]
  (str (p/format-num (/ (double bytes) 1048576.0) 2) " MB"))

(defn- svg-circle-tag
  [positions colors i]
  (let [b (* 3 i)
        x (p/format-num (+ 400.0 (* 400.0 (aget positions b))) 1)
        y (p/format-num (- 250.0 (* 400.0 (aget positions (inc b)))) 1)
        r (js/Math.round (* 255.0 (aget colors b)))
        g (js/Math.round (* 255.0 (aget colors (inc b))))
        bl (js/Math.round (* 255.0 (aget colors (+ b 2))))]
    (str "<circle cx='" x "' cy='" y "' r='1.5' fill='rgb("
         r "," g "," bl ")'/>")))

(defn- svg-benchmark-str
  [buf]
  (let [{:keys [positions colors count]} buf
        t0 (.now js/performance)
        parts (js/Array. (+ count 2))]
    (aset parts 0 "<svg xmlns='http://www.w3.org/2000/svg' "
          "viewBox='0 0 800 500'>")
    (dotimes [i count]
      (aset parts (inc i) (svg-circle-tag positions colors i)))
    (aset parts (inc count) "</svg>")
    {:svg-ms (- (.now js/performance) t0)
     :svg-bytes (.-length (.join parts ""))
     :dom-nodes count}))

(defn- svg-bench-result
  [bench]
  (when bench
    [:p.sketch-pill.is-fail
     (str "SVG serialized " (:dom-nodes bench) " nodes in "
          (p/format-num (:svg-ms bench) 1) " ms ("
          (fmt-mb (:svg-bytes bench)) " XML — before browser DOM layout!)")]))

(defn- guard-actions
  [buf est on-switch-engine on-bench]
  [:div.choice-row
   [:button.choice-btn {:type "button" :on-click #(on-switch-engine :r3f-2d)}
    "Open in 2D WebGL"]
   [:button.choice-btn {:type "button" :on-click #(on-switch-engine :r3f-3d)}
    "Open in 3D WebGL"]
   (when (:opt-in-ok? est)
     [:button.choice-btn
      {:type "button" :on-click #(on-bench (svg-benchmark-str buf))}
      "Run 5k SVG Timing"])])

(defn- svg-guard-view
  [{:keys [buf on-switch-engine bench on-bench]}]
  (let [est (massive/estimate-svg-metrics (:count buf))
        n (:count buf)]
    [:div.massive-svg-guard {:role "region" :aria-label "WebGL vs SVG Guard"}
     [:h2 (str (if (>= n 100000) "100,000" "5,000")
               " Points — WebGL Advantage")]
     [:p (str "Rendering " n " live points as SVG creates " n
              " DOM elements (~" (p/format-num (:est-mb est) 2)
              " MB XML). WebGL renders all " n
              " points in 1 GPU draw call (" (fmt-mb (:gpu-bytes buf))
              " Float32Array, generated in "
              (p/format-num (:gen-ms buf) 1) " ms).")]
     [svg-bench-result bench]
     [guard-actions buf est on-switch-engine on-bench]]))

(defn massive-scene-component
  "Stage scene component rendering 5k/100k structured clouds via WebGL."
  [{:keys [backend params]}]
  (let [buf (:massive-buf params)]
    (if (= backend :svg)
      [svg-guard-view {:buf buf
                       :bench (:svg-bench params)
                       :on-bench (:on-svg-bench params)
                       :on-switch-engine (:on-switch-engine params)}]
      [:<>
       [:f> massive-points-inner {:buf buf :ortho? (= backend :r3f-2d)}]])))

(defn massive-metrics-panel
  "Inspector summary comparing WebGL GPU cost vs SVG DOM cost."
  [buf bench]
  (let [est (massive/estimate-svg-metrics (:count buf))]
    [:section.ir-inspector {:aria-label "WebGL vs SVG Metrics"}
     [:h2 "WebGL vs SVG Scaling"]
     [:dl.ir-stats
      [:dt "Points"] [:dd (str (:count buf))]
      [:dt "Gen time"] [:dd (str (p/format-num (:gen-ms buf) 1) " ms")]
      [:dt "WebGL calls"] [:dd "1 draw call (Points)"]
      [:dt "GPU buffers"] [:dd (fmt-mb (:gpu-bytes buf))]
      [:dt "SVG DOM"] [:dd (str (:dom-nodes est) " nodes (~"
                                (p/format-num (:est-mb est) 2) " MB)")]
      (when bench
        [:<>
         [:dt "SVG build"]
         [:dd (str (p/format-num (:svg-ms bench) 1) " ms")]])]]))
