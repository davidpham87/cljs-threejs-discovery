(ns discovery.sketchbook.scale-view
  "Thin Three.js 1-2 draw-call renderer for all 5k/100k GPU-direct modes:
   :gpu-cloud, :gpu-lines, :gpu-matrix, :gpu-graph, and :gpu-texture,
   plus a guarded WebGL-vs-SVG comparison view."
  (:require ["react" :as react]
            ["three" :as THREE]
            [applied-science.js-interop :as j]
            [discovery.platform :as p]
            [discovery.r3f :as r3f]
            [discovery.sketchbook.massive :as massive]))

(def ^:private pt-vert
  "attribute vec3 aFrom; attribute vec3 aColor; attribute float aSize;
uniform float uMorph; uniform float uScale;
uniform float uOrtho; uniform float uPtScale;
varying vec3 vColor;
void main() {
  vColor = aColor;
  vec3 p = mix(aFrom, position, uMorph);
  vec3 pos = vec3(p.x * uScale, p.y * uScale,
                  uOrtho > 0.5 ? 0.0 : p.z * uScale);
  vec4 mv = modelViewMatrix * vec4(pos, 1.0);
  float d = uOrtho > 0.5 ? 1.0 : max(1.0, -mv.z * 0.22);
  gl_PointSize = clamp(aSize * uPtScale / d, 1.3, 10.0);
  gl_Position = projectionMatrix * mv;
}")

(def ^:private pt-frag
  "varying vec3 vColor;
void main() {
  vec2 c = gl_PointCoord * 2.0 - 1.0;
  float r2 = dot(c, c);
  if (r2 > 1.0) discard;
  gl_FragColor = vec4(vColor, mix(0.65, 0.96, 1.0 - smoothstep(0.4, 1.0, r2)));
}")

(def ^:private wipe-vert
  "varying vec2 vUv;
void main() {
  vUv = uv;
  gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
}")

(def ^:private wipe-frag
  "uniform sampler2D uA; uniform sampler2D uB; uniform float uSplit;
varying vec2 vUv;
void main() {
  vec4 ca = texture2D(uA, vUv);
  vec4 cb = texture2D(uB, vUv);
  vec4 col = vUv.x <= uSplit ? ca : cb;
  float bar = smoothstep(0.008, 0.0, abs(vUv.x - uSplit));
  gl_FragColor = mix(col, vec4(0.97, 0.98, 0.99, 1.0), bar);
}")

(defn- make-cloud-geom
  [buf]
  (let [pos (:positions buf)
        frm (or (:from-positions buf) pos)]
    (doto (THREE/BufferGeometry.)
      (.setAttribute "position" (THREE/BufferAttribute. pos 3))
      (.setAttribute "aFrom" (THREE/BufferAttribute. frm 3))
      (.setAttribute "aColor" (THREE/BufferAttribute. (:colors buf) 3))
      (.setAttribute "aSize" (THREE/BufferAttribute. (:sizes buf) 1)))))

(defn- make-cloud-mat
  [ortho? pt-sc]
  (THREE/ShaderMaterial.
   #js {:vertexShader pt-vert :fragmentShader pt-frag
        :transparent true :depthWrite false
        :blending THREE/AdditiveBlending
        :uniforms (js-obj "uMorph" (js-obj "value" 1.0)
                          "uScale" (js-obj "value" (if ortho? 0.92 4.6))
                          "uOrtho" (js-obj "value" (if ortho? 1.0 0.0))
                          "uPtScale" (js-obj "value" pt-sc))}))

(defn- cloud-mesh
  [{:keys [buf ortho? morph-t]}]
  (let [n (:count buf)
        geom (react/useMemo #(make-cloud-geom buf) #js [buf])
        pt-sc (if (>= n 50000) (if ortho? 200.0 210.0) (if ortho? 420.0 340.0))
        mat (react/useMemo #(make-cloud-mat ortho? pt-sc) #js [ortho? pt-sc])
        u (if (:from-positions buf) (or morph-t 0.5) 1.0)]
    (r3f/use-dispose! geom)
    (r3f/use-dispose! mat)
    (react/useEffect
     #(do (j/assoc-in! mat [:uniforms :uMorph :value] u) js/undefined)
     #js [mat u])
    [:points {:geometry geom :material mat}]))

(defn- lines-mesh
  [{:keys [buf ortho?]}]
  (let [sc (if ortho? 0.92 4.8)
        geom (react/useMemo
              #(doto (THREE/BufferGeometry.)
                 (.setAttribute "position"
                                (THREE/BufferAttribute. (:positions buf) 3))
                 (.setAttribute "color"
                                (THREE/BufferAttribute. (:colors buf) 3)))
              #js [buf])
        mat (react/useMemo
             #(THREE/LineBasicMaterial. #js {:vertexColors true
                                             :transparent true :opacity 0.92})
             #js [])]
    (r3f/use-dispose! geom)
    (r3f/use-dispose! mat)
    [:lineSegments {:geometry geom :material mat
                    :scale [sc sc (if ortho? 1.0 sc)]
                    :position (if ortho? [0.5 0.5 0.0] [0.0 0.0 0.0])}]))

(defn- make-edge-geom
  [buf]
  (doto (THREE/BufferGeometry.)
    (.setAttribute "position"
                   (THREE/BufferAttribute. (:edge-positions buf) 3))
    (.setAttribute "color"
                   (THREE/BufferAttribute. (:edge-colors buf) 3))))

(defn- graph-mesh
  [{:keys [buf ortho?]}]
  (let [sc (if ortho? 0.92 4.6)
        eg (react/useMemo #(make-edge-geom buf) #js [buf])
        op (if (>= (:count buf) 50000) 0.14 0.34)
        em (react/useMemo
            #(THREE/LineBasicMaterial.
              #js {:vertexColors true :transparent true :opacity op})
            #js [op])]
    (r3f/use-dispose! eg)
    (r3f/use-dispose! em)
    [:group {:position (if ortho? [0.5 0.5 0.0] [0.0 0.0 0.0])}
     [:lineSegments {:geometry eg :material em
                     :scale [sc sc (if ortho? 1.0 sc)]}]
     [:f> cloud-mesh {:buf buf :ortho? ortho?}]]))

(defn- make-data-tex
  [rgba w h]
  (let [t (THREE/DataTexture. rgba w h THREE/RGBAFormat)]
    (j/assoc! t :colorSpace THREE/SRGBColorSpace)
    (j/assoc! t :needsUpdate true)
    t))

(defn- matrix-mesh
  [{:keys [buf ortho?]}]
  (let [side (:side buf)
        tex (react/useMemo #(make-data-tex (:rgba buf) side side) #js [buf])
        sz (if ortho? 0.88 4.4)]
    (r3f/use-dispose! tex)
    [:mesh {:position (if ortho? [0.5 0.5 0.0] [0.0 0.0 0.0])}
     [:planeGeometry {:args [sz sz]}]
     [:meshBasicMaterial {:map tex :side THREE/DoubleSide}]]))

(defn- make-wipe-mat
  [ta tb]
  (THREE/ShaderMaterial.
   #js {:vertexShader wipe-vert :fragmentShader wipe-frag
        :side THREE/DoubleSide
        :uniforms (js-obj "uA" (js-obj "value" ta)
                          "uB" (js-obj "value" tb)
                          "uSplit" (js-obj "value" 0.5))}))

(defn- texture-wipe-mesh
  [{:keys [buf ortho? split]}]
  (let [{:keys [w h rgba-a rgba-b]} buf
        ta (react/useMemo #(make-data-tex rgba-a w h) #js [buf])
        tb (react/useMemo #(make-data-tex rgba-b w h) #js [buf])
        mat (react/useMemo #(make-wipe-mat ta tb) #js [ta tb])]
    (r3f/use-dispose! ta)
    (r3f/use-dispose! tb)
    (r3f/use-dispose! mat)
    (react/useEffect
     #(do (j/assoc-in! mat [:uniforms :uSplit :value] (or split 0.5))
          js/undefined)
     #js [mat split])
    [:mesh {:material mat
            :position (if ortho? [0.5 0.5 0.0] [0.0 0.0 0.0])}
     [:planeGeometry {:args (if ortho? [0.9 0.56] [5.0 3.125])}]]))

(defn- fmt-mb [b] (str (p/format-num (/ (double b) 1048576.0) 2) " MB"))

(defn- draw-call-label
  [mode]
  (case mode
    :gpu-graph "2 draw calls (Points+Lines)"
    :gpu-matrix "1 draw call (DataTexture)"
    :gpu-lines "1 draw call (LineSegments)"
    :gpu-texture "1 draw call (Shader wipe)"
    "1 draw call (Points)"))

(defn- svg-guard
  [{:keys [packet on-switch-engine]}]
  (let [n (:scale/raw-count packet)
        est (massive/estimate-svg-metrics n)]
    [:div.massive-svg-guard {:role "region" :aria-label "WebGL vs SVG Guard"}
     [:h2 (str n " items — WebGL Only (" (name (:scale/block-id packet)) ")")]
     [:p (str "Raw SVG would create " n " DOM nodes (~"
              (p/format-num (:est-mb est) 2)
              " MB XML). WebGL renders all " n " items via "
              (draw-call-label (:scale/render-mode packet))
              " (" (fmt-mb (:scale/gpu-bytes packet))
              " typed buffer, " (p/format-num (:scale/gen-ms packet) 1)
              " ms).")]
     [:div.choice-row
      [:button.choice-btn {:type "button"
                           :on-click #(on-switch-engine :r3f-2d)}
       "Open in 2D WebGL"]
      [:button.choice-btn {:type "button"
                           :on-click #(on-switch-engine :r3f-3d)}
       "Open in 3D WebGL"]]]))

(defn scale-scene-component
  "Stage scene component dispatching 5k/100k WebGL modes or guarded SVG card."
  [{:keys [backend params]}]
  (let [pkt (:scale-packet params)
        buf (:scale/buf pkt)
        ortho? (= backend :r3f-2d)
        mode (:scale/render-mode pkt)]
    (if (= backend :svg)
      [svg-guard {:packet pkt :on-switch-engine (:on-switch-engine params)}]
      [:group {:position (if (and ortho? (= mode :gpu-cloud))
                           [0.5 0.5 0.0] [0.0 0.0 0.0])}
       (case mode
         :gpu-lines [:f> lines-mesh {:buf buf :ortho? ortho?}]
         :gpu-matrix [:f> matrix-mesh {:buf buf :ortho? ortho?}]
         :gpu-graph [:f> graph-mesh {:buf buf :ortho? ortho?}]
         :gpu-texture [:f> texture-wipe-mesh {:buf buf :ortho? ortho?
                                              :split (:split params)}]
         [:f> cloud-mesh {:buf buf :ortho? ortho?
                          :morph-t (:morph-t params)}])])))

(defn- graph-extra-stats
  [pkt]
  [:<>
   (when (or (:scale/complexity-label pkt) (:scale/complexity pkt))
     [:<> [:dt "Complexity"]
      [:dd (or (:scale/complexity-label pkt) (str (:scale/complexity pkt)))]])
   (when (:scale/node-count pkt)
     [:<> [:dt "Nodes"] [:dd (str (:scale/node-count pkt))]])
   (when (:scale/edge-count pkt)
     [:<> [:dt "Edges"] [:dd (str (:scale/edge-count pkt))]])
   (when (:scale/layers pkt)
     [:<> [:dt "Layers"] [:dd (str (:scale/layers pkt))]])
   (when (pos? (or (:scale/decision-count pkt) 0))
     [:<> [:dt "Decisions"] [:dd (str (:scale/decision-count pkt))]])])

(defn scale-metrics-panel
  "Inspector summary for any 5k/100k test.check-seeded scale packet."
  [pkt]
  (let [n (+ (or (:scale/node-count pkt) (:scale/raw-count pkt))
             (or (:scale/edge-count pkt) 0))
        mode (:scale/render-mode pkt)
        est (massive/estimate-svg-metrics n)
        rlbl (if (= mode :ir-agg) "Aggregated IR" (draw-call-label mode))]
    [:section.ir-inspector {:aria-label "Scale Metrics"}
     [:h2 "test.check Scale Metrics"]
     [:p.sketch-summary (:scale/summary pkt)]
     [:dl.ir-stats
      [:dt "Raw N"] [:dd (str (:scale/raw-count pkt))]
      [graph-extra-stats pkt]
      [:dt "Gen time"] [:dd (str (p/format-num (:scale/gen-ms pkt) 1) " ms")]
      [:dt "Render"] [:dd rlbl]
      (when (pos? (:scale/gpu-bytes pkt))
        [:<> [:dt "GPU buf"] [:dd (fmt-mb (:scale/gpu-bytes pkt))]])
      [:dt "Raw SVG"] [:dd (str (:dom-nodes est) " nodes (~"
                                (p/format-num (:est-mb est) 2) " MB)")]]]))
