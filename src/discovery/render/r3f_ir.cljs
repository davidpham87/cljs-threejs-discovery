(ns discovery.render.r3f-ir
  "Unified R3F v8 / Three.js 0.170 renderer for canonical Plot IR.
   Supports both :r3f-2d (Ortho) and :r3f-3d (Persp) via pure r3f-plan."
  (:require ["react" :as react]
            ["three" :as THREE]
            [applied-science.js-interop :as j]
            [discovery.blocks.particles :as particles]
            [discovery.layouts.graph-layout :as gl]
            [discovery.platform :as p]
            [discovery.r3f :as r3f]
            [discovery.render.r3f-plan :as plan]
            [discovery.render.svg-xml :as xml]
            [discovery.render.webgl-geom :as wgeom]
            [discovery.render.webgl-sdf :as wsdf]
            [reagent.core :as r]))

(def ir->render-plan
  "Re-export of pure discovery.render.r3f-plan/ir->render-plan."
  plan/ir->render-plan)

(def ^:private points-vert-glsl
  "attribute vec3 aFrom;
attribute vec3 aColor;
attribute float aSize;
attribute float aShape;
uniform float uMorph;
uniform float uScale;
uniform float uOrtho;
varying vec3 vColor;
varying float vShape;
void main() {
  vec3 pos = mix(aFrom, position, uMorph);
  vColor = aColor;
  vShape = aShape;
  vec4 mvPos = modelViewMatrix * vec4(pos, 1.0);
  float dist = uOrtho > 0.5 ? 1.0 : max(0.8, -mvPos.z * 0.25);
  gl_PointSize = clamp(aSize * uScale / dist, 3.0, 48.0);
  gl_Position = projectionMatrix * mvPos;
}")

(def ^:private points-frag-glsl
  "varying vec3 vColor;
varying float vShape;
void main() {
  vec2 p = gl_PointCoord * 2.0 - 1.0;
  float d = length(p);
  if (vShape > 0.5 && vShape < 1.5) {
    d = max(abs(p.x), abs(p.y));
  } else if (vShape >= 1.5 && vShape < 2.5) {
    float q = max(p.y * -0.5 + abs(p.x) * 0.866, p.y - 0.5);
    if (p.y < -0.75 || q > 0.42) discard;
    d = 0.0;
  } else if (vShape >= 2.5) {
    d = abs(p.x) + abs(p.y);
  }
  if (d > 1.0) discard;
  gl_FragColor = vec4(vColor, 0.94);
}")

(def ^:private wipe-vert-glsl
  "varying vec2 vUv;
void main() {
  vUv = uv;
  gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
}")

(def ^:private wipe-frag-glsl
  "uniform sampler2D uBefore;
uniform sampler2D uAfter;
uniform float uSplit;
uniform float uShowDivider;
varying vec2 vUv;
void main() {
  vec4 b = texture2D(uBefore, vUv);
  vec4 a = texture2D(uAfter, vUv);
  vec4 col = vUv.x <= uSplit ? b : a;
  float line = uShowDivider * smoothstep(0.008, 0.0, abs(vUv.x - uSplit));
  gl_FragColor = mix(col, vec4(0.97, 0.98, 0.99, 1.0), line);
  #include <colorspace_fragment>
}")

(defn- write-point-buffers!
  [pts pos-buf frm-buf col-buf sz-buf shp-buf]
  (dotimes [i (count pts)]
    (let [{:keys [pos from to rgb r shape-code]} (nth pts i)
          [px py pz] (or to pos)
          [fx fy fz] (or from to pos)
          [cr cg cb] rgb
          b (* 3 i)]
      (aset pos-buf b px) (aset pos-buf (+ b 1) py) (aset pos-buf (+ b 2) pz)
      (aset frm-buf b fx) (aset frm-buf (+ b 1) fy) (aset frm-buf (+ b 2) fz)
      (aset col-buf b cr) (aset col-buf (+ b 1) cg) (aset col-buf (+ b 2) cb)
      (aset sz-buf i r) (aset shp-buf i shape-code))))

(defn- build-points-geometry
  [pts]
  (let [n (count pts)
        pos (js/Float32Array. (* 3 n))
        frm (js/Float32Array. (* 3 n))
        col (js/Float32Array. (* 3 n))
        sz (js/Float32Array. n)
        shp (js/Float32Array. n)
        geom (THREE/BufferGeometry.)]
    (write-point-buffers! pts pos frm col sz shp)
    (.setAttribute geom "position" (THREE/BufferAttribute. pos 3))
    (.setAttribute geom "aFrom" (THREE/BufferAttribute. frm 3))
    (.setAttribute geom "aColor" (THREE/BufferAttribute. col 3))
    (.setAttribute geom "aSize" (THREE/BufferAttribute. sz 1))
    (.setAttribute geom "aShape" (THREE/BufferAttribute. shp 1))
    geom))

(defn- make-points-material
  [ortho?]
  (THREE/ShaderMaterial.
   #js {:vertexShader points-vert-glsl
        :fragmentShader points-frag-glsl
        :transparent true
        :depthWrite true
        :uniforms (js-obj "uMorph" (js-obj "value" 1.0)
                          "uScale" (js-obj "value" (if ortho? 420.0 210.0))
                          "uOrtho" (js-obj "value" (if ortho? 1.0 0.0)))}))

(defn- points-batch
  [{:keys [items engine morph-t]}]
  (let [ortho? (= engine :r3f-2d)
        geom (react/useMemo #(build-points-geometry items) #js [items])
        mat (react/useMemo #(make-points-material ortho?) #js [ortho?])]
    (r3f/use-dispose! geom)
    (r3f/use-dispose! mat)
    (react/useEffect
     (fn []
       (let [u (j/get mat :uniforms)]
         (j/assoc-in! u [:uMorph :value] (if (number? morph-t) morph-t 1.0)))
       js/undefined)
     #js [mat morph-t])
    (when (seq items)
      [:points {:geometry geom :material mat}])))

(defn- rect-mesh
  [{:keys [id pos size fill opacity]}]
  (let [[w h d] size]
    ^{:key id}
    [:mesh {:position pos}
     [:boxGeometry {:args [(max 0.002 w) (max 0.002 h) (max 0.004 d)]}]
     [:meshStandardMaterial {:color fill :roughness 0.55 :metalness 0.1
                             :transparent (< opacity 0.99) :opacity opacity}]]))

(defn- make-line-geometry
  [pts]
  (let [n (count pts)
        arr (js/Float32Array. (* 3 n))
        geom (THREE/BufferGeometry.)]
    (dotimes [i n]
      (let [[x y z] (nth pts i) b (* 3 i)]
        (aset arr b x) (aset arr (+ b 1) y) (aset arr (+ b 2) z)))
    (.setAttribute geom "position" (THREE/BufferAttribute. arr 3))
    geom))

(defn- thick-polyline-mesh
  [{:keys [points stroke opacity stroke-width]} vp]
  (let [world-w (* (max 0.5 (or stroke-width 1.5))
                   (min (nth vp 0 1.0) (nth vp 1 1.0))
                   0.0028)
        geom (react/useMemo
              #(wgeom/build-thick-polyline-geom points world-w)
              #js [points world-w])]
    (r3f/use-dispose! geom)
    (when geom
      [:mesh {:geometry geom}
       [:meshStandardMaterial {:color stroke :side THREE/DoubleSide
                               :roughness 0.4 :metalness 0.05
                               :transparent (< opacity 0.99)
                               :opacity opacity}]])))

(defn- thin-polyline-el
  [{:keys [points stroke opacity]}]
  (let [geom (react/useMemo #(make-line-geometry points) #js [points])
        mat (react/useMemo
             #(THREE/LineBasicMaterial.
               #js {:color stroke :transparent (< opacity 0.99)
                    :opacity opacity})
             #js [stroke opacity])
        line (react/useMemo #(THREE/Line. geom mat) #js [geom mat])]
    (r3f/use-dispose! geom)
    (r3f/use-dispose! mat)
    (when (>= (count points) 2)
      [:primitive {:object line}])))

(defn- polyline-el
  [{:keys [id points stroke-width] :as ln} vp]
  (if (and (>= (count points) 2) (>= (or stroke-width 1.5) 1.8))
    ^{:key id} [:f> thick-polyline-mesh ln vp]
    ^{:key id} [:f> thin-polyline-el ln]))

(defn- poly-outline
  [points z depth stroke]
  (when (and (string? stroke) (seq stroke) (>= (count points) 3))
    (let [closed (conj (vec points) (first points))
          top-z (+ (or z 0.0) (or depth 0.0) 0.002)
          lifted (mapv (fn [[x y]] [x y top-z]) closed)]
      [:f> thin-polyline-el {:points lifted :stroke stroke :opacity 0.62}])))

(defn- poly-mesh
  [{:keys [points z depth fill stroke opacity]}]
  (let [geom (react/useMemo
              #(when (>= (count points) 3)
                 (wgeom/build-polygon-geom points {:z z :depth depth}))
              #js [points z depth])
        trans? (< opacity 0.99)]
    (r3f/use-dispose! geom)
    (when geom
      [:<>
       [:mesh {:geometry geom}
        [:meshStandardMaterial {:color fill :side THREE/DoubleSide
                                :roughness 0.5 :metalness 0.08
                                :transparent trans?
                                :depthWrite (not trans?)
                                :opacity opacity}]]
       (when (and trans? stroke)
         (poly-outline points z depth stroke))])))

(defn- arc-mesh
  [{:keys [pos r-outer r-inner start-angle end-angle depth fill opacity]}]
  (let [geom (react/useMemo
              #(wgeom/build-arc-geom r-inner r-outer start-angle end-angle
                                     {:segments 28 :depth (or depth 0.0)})
              #js [r-inner r-outer start-angle end-angle depth])]
    (r3f/use-dispose! geom)
    (when geom
      [:mesh {:position pos :geometry geom}
       [:meshStandardMaterial {:color fill :side THREE/DoubleSide
                               :roughness 0.48 :metalness 0.12
                               :transparent (< opacity 0.99)
                               :opacity opacity}]])))

(defn- straight-ribbon-mesh
  [{:keys [id source target width fill opacity]}]
  (let [[sx sy sz] source
        [tx ty tz] target
        mx (* 0.5 (+ sx tx))
        my (* 0.5 (+ sy ty))
        dx (- tx sx) dy (- ty sy)
        len (max 0.002 (js/Math.hypot dx dy))
        ang (js/Math.atan2 dy dx)]
    ^{:key id}
    [:mesh {:position [mx my (* 0.5 (+ sz tz))] :rotation [0.0 0.0 ang]}
     [:planeGeometry {:args [len (max 0.002 width)]}]
     [:meshStandardMaterial {:color fill :side THREE/DoubleSide
                             :transparent true :opacity opacity}]]))

(defn- quad-ribbon-mesh
  [{:keys [mode s0 s1 t0 t1 center depth fill opacity]}]
  (let [geom (react/useMemo
              #(wgeom/build-bezier-ribbon-geom
                s0 s1 t0 t1 {:mode mode :center center
                             :segments 20 :depth (or depth 0.0)})
              #js [mode s0 s1 t0 t1 center depth])]
    (r3f/use-dispose! geom)
    (when geom
      [:mesh {:geometry geom}
       [:meshStandardMaterial {:color fill :side THREE/DoubleSide
                               :roughness 0.45 :metalness 0.08
                               :transparent true :opacity opacity}]])))

(defn- ribbon-mesh
  [{:keys [id mode s0 s1 t0 t1] :as rb}]
  (if (and s0 s1 t0 t1 (not= mode :straight))
    ^{:key id} [:f> quad-ribbon-mesh rb]
    (straight-ribbon-mesh rb)))

(defn- axis-el
  [{:keys [id p0 p1 stroke]} vp]
  (polyline-el {:id id :points [p0 p1] :stroke stroke :opacity 0.85
                :stroke-width 1.0} vp))

(defn- label-el
  [{:keys [id pos text fill font-size]} ortho?]
  (let [base {:position pos :center true
              :style {:pointerEvents "none" :whiteSpace "nowrap"
                      :color fill :fontSize (str (min 15 font-size) "px")
                      :fontWeight "600"
                      :textShadow "0 1px 3px rgba(2,6,23,0.9)"}}]
    ^{:key id}
    [r3f/html (if ortho? base (assoc base :distanceFactor 8))
     (r/as-element [:span text])]))

(defn- use-safe-texture
  [href]
  (let [clean (xml/safe-href href)
        tex (react/useMemo
             (fn []
               (when (seq clean)
                 (let [loader (THREE/TextureLoader.)
                       t (.load loader clean)]
                   (j/assoc! t :colorSpace THREE/SRGBColorSpace)
                   t)))
             #js [clean])]
    (r3f/use-dispose! tex)
    tex))

(defn- make-wipe-material
  [t-before t-after split show-divider?]
  (THREE/ShaderMaterial.
   #js {:vertexShader wipe-vert-glsl
        :fragmentShader wipe-frag-glsl
        :uniforms (js-obj "uBefore" (js-obj "value" t-before)
                          "uAfter" (js-obj "value" t-after)
                          "uSplit" (js-obj "value" (or split 0.5))
                          "uShowDivider"
                          (js-obj "value" (if show-divider? 1.0 0.0)))}))

(defn- split-wipe-quad
  [{:keys [pos size href pair-href split show-divider?]}]
  (let [[w h] size
        t-before (use-safe-texture href)
        t-after (use-safe-texture pair-href)
        mat (react/useMemo
             #(make-wipe-material t-before t-after split show-divider?)
             #js [t-before t-after])]
    (r3f/use-dispose! mat)
    (react/useEffect
     (fn []
       (let [u (j/get mat :uniforms)]
         (j/assoc-in! u [:uSplit :value] (or split 0.5))
         (j/assoc-in! u [:uShowDivider :value] (if show-divider? 1.0 0.0)))
       js/undefined)
     #js [mat split show-divider?])
    (when (and t-before t-after)
      [:mesh {:position pos :material mat}
       [:planeGeometry {:args [w h]}]])))

(defn- single-image-quad
  [{:keys [pos size href]}]
  (let [tex (use-safe-texture href)
        [w h] size]
    (when tex
      [:mesh {:position pos}
       [:planeGeometry {:args [w h]}]
       [:meshBasicMaterial {:map tex :side THREE/DoubleSide}]])))

(defn- clamp01-num
  [x]
  (cond
    (not (number? x)) 0.0
    (p/nan? x) 0.0
    (not (p/finite? x)) (if (pos? (double x)) 1.0 0.0)
    :else (max 0.0 (min 1.0 (double x)))))

(defn- image-el
  [{:keys [id pair-href role] :as img} opts has-divider?]
  (let [raw (if (some? (:split opts)) (:split opts) (:split img))
        split-v (if (nil? raw) 0.5 (clamp01-num raw))
        img* (assoc img :split split-v :show-divider? (not has-divider?))]
    (cond
      (and (= role :before) (seq pair-href))
      ^{:key id} [:f> split-wipe-quad img*]
      (= role :after) nil
      :else ^{:key id} [:f> single-image-quad img*])))

(defn- effective-morph-u
  [plot-ir opts]
  (if (number? (:morph-t opts))
    (particles/ease-in-out (:morph-t opts))
    (get-in plot-ir [:ir/meta :particles/eased-t] 1.0)))

(defn- render-points-layer
  [points engine morph-u]
  (let [sdf-pts (filterv :sdf-circle? points)
        reg-pts (filterv (complement :sdf-circle?) points)]
    [:<>
     (when (seq reg-pts)
       [:f> points-batch {:items reg-pts :engine engine :morph-t morph-u}])
     (when (seq sdf-pts)
       (wsdf/sdf-circles-batch sdf-pts (= engine :r3f-2d)))]))

(defn- ray->plane-xy
  [ray z-plane]
  (let [o (and ray (j/get ray :origin))
        d (and ray (j/get ray :direction))
        oz (when o (j/get o :z))
        dz (when d (j/get d :z))]
    (when (and (p/finite? oz) (p/finite? dz) (> (p/abs dz) 1e-6))
      (let [t (/ (- (double z-plane) oz) dz)
            px (+ (j/get o :x) (* t (j/get d :x)))
            py (+ (j/get o :y) (* t (j/get d :y)))]
        (when (and (p/finite? t) (p/finite? px) (p/finite? py))
          [px py])))))

(defn- event->xy
  [^js e z-plane]
  (if-let [ray (and e (.-ray e))]
    (ray->plane-xy ray z-plane)
    (when-let [pt (and e (.-point e))]
      [(j/get pt :x) (j/get pt :y)])))

(defn- world->unit-2d
  [[px py] vp engine]
  (let [[vw vh _] vp]
    (when (and (p/finite? vw) (p/finite? vh)
               (pos? (p/abs vw)) (pos? (p/abs vh))
               (p/finite? px) (p/finite? py))
      (let [ux (if (= engine :r3f-2d) (/ px vw) (+ 0.5 (/ px vw)))
            uy (if (= engine :r3f-2d) (/ py vh) (+ 0.5 (/ py vh)))]
        (when (and (p/finite? ux) (p/finite? uy))
          (gl/clamp-pin [ux uy] 0.06))))))

(defn- set-hit-capture!
  [^js e capture?]
  (when-let [^js t (and e (.-target e))]
    (let [pid (.-pointerId e)]
      (when (some? pid)
        (if (and capture? (fn? (.-setPointerCapture t)))
          (.setPointerCapture t pid)
          (when (and (not capture?) (fn? (.-releasePointerCapture t)))
            (.releasePointerCapture t pid)))))))

(defn- hit-pointer-props
  [node-id node-z drag-ref vp engine on-pin-node]
  (let [pin! (fn [^js e]
               (when-let [u (world->unit-2d (event->xy e node-z) vp engine)]
                 (on-pin-node node-id u)))
        end! (fn [^js e]
               (when (= (.-current drag-ref) node-id)
                 (set-hit-capture! e false)
                 (set! (.-current drag-ref) nil)))]
    {:on-pointer-down (fn [^js e]
                        (.stopPropagation e)
                        (set! (.-current drag-ref) node-id)
                        (set-hit-capture! e true)
                        (pin! e))
     :on-pointer-move (fn [^js e]
                        (when (= (.-current drag-ref) node-id)
                          (.stopPropagation e)
                          (pin! e)))
     :on-pointer-up end!
     :on-pointer-cancel end!}))

(defn- node-hit-handles-layer
  [{:keys [points vp engine on-pin-node]}]
  (let [geom (react/useMemo #(THREE/CircleGeometry. 1.0 12) #js [])
        mat (react/useMemo
             #(THREE/MeshBasicMaterial.
               #js {:transparent true :opacity 0.0 :depthWrite false})
             #js [])
        drag-ref (react/useRef nil)]
    (r3f/use-dispose! geom)
    (r3f/use-dispose! mat)
    (into [:<>]
          (for [{:keys [id node-id pos r]} points :when node-id
                :let [s (max 0.03 (* 1.6 r)) [px py pz] pos]]
            ^{:key (str "hit-" id)}
            [:mesh (merge {:position [px py (+ pz 0.01)]
                           :scale [s s 1.0]
                           :geometry geom :material mat}
                          (hit-pointer-props node-id pz drag-ref vp engine
                                             on-pin-node))]))))

(defn- node-hit-handles
  [points vp engine on-pin-node]
  (when on-pin-node
    [:f> node-hit-handles-layer
     {:points points :vp vp :engine engine :on-pin-node on-pin-node}]))

(defn- render-batches
  [plan plot-ir opts]
  (let [{:keys [points rects arcs ribbons lines beziers polys axes labels
                images]} (:batches plan)
        engine (:engine plan) vp (:viewport plan)
        morph-u (effective-morph-u plot-ir opts)
        has-div? (boolean (some #(= "divider" (:id %)) lines))]
    [:group {:name (str "ir-" (:ir-id plan))}
     (when (seq points) (render-points-layer points engine morph-u))
     (for [rt rects] (rect-mesh rt))
     (for [pl polys] ^{:key (:id pl)} [:f> poly-mesh pl])
     (for [ac arcs] ^{:key (:id ac)} [:f> arc-mesh ac])
     (for [rb ribbons] (ribbon-mesh rb))
     (for [ln lines] (polyline-el ln vp))
     (for [bz beziers] (polyline-el bz vp))
     (for [ax axes] (axis-el ax vp))
     (for [im images] (image-el im opts has-div?))
     (node-hit-handles points vp engine (:on-pin-node opts))
     (when (not= false (:show-labels? opts))
       (for [lb labels] (label-el lb (= engine :r3f-2d))))]))

(defn render-ir-scene
  "Renders a canonical Plot IR map into an R3F Hiccup subtree."
  ([plot-ir] (render-ir-scene plot-ir {}))
  ([plot-ir opts]
   (let [plan (ir->render-plan plot-ir opts)]
     [:<>
      [:ambientLight {:intensity 0.72}]
      [:directionalLight {:position [4 6 8] :intensity 0.9}]
      [:directionalLight {:position [-4 -3 5] :intensity 0.35}]
      (render-batches plan plot-ir opts)])))
