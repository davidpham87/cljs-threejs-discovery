(ns discovery.render.webgl-sdf
  "Custom GLSL SDF anti-aliased circle/ring ShaderMaterial renderer for
   circlepacking and movingbubbles. Uses world-space quad geometry so large
   container discs never clip against gl_PointSize hardware limits."
  (:require ["react" :as react]
            ["three" :as THREE]
            [discovery.color :as color]
            [discovery.r3f :as r3f]))

(def ^:private sdf-circle-vert
  "varying vec2 vUv;
void main() {
  vUv = uv * 2.0 - 1.0;
  gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
}")

(def ^:private sdf-circle-frag
  "uniform vec3 uFill;
uniform vec3 uStroke;
uniform float uFillAlpha;
uniform float uOpacity;
uniform float uStrokeWidth;
uniform float uIsRing;
varying vec2 vUv;
void main() {
  float d = length(vUv) - 1.0;
  float aa = max(0.008, fwidth(d));
  float outerMask = 1.0 - smoothstep(-aa, aa, d);
  if (outerMask <= 0.004) discard;
  float hasStroke = step(0.001, uStrokeWidth);
  float borderMask = smoothstep(-uStrokeWidth - aa, -uStrokeWidth + aa, d)
                     * hasStroke;
  if (uIsRing > 0.5) {
    vec3 col = mix(uFill, uStroke, borderMask);
    float alpha = mix(uFillAlpha, 0.92 * uOpacity, borderMask) * outerMask;
    gl_FragColor = vec4(col, alpha);
  } else {
    vec3 col = mix(uFill, uStroke, borderMask);
    gl_FragColor = vec4(col, uFillAlpha * outerMask);
  }
}")

(defn- safe-nonneg
  [v fallback]
  (if (and (number? v) (js/Number.isFinite v) (>= v 0.0)) v fallback))

(defn- safe-unit
  [v fallback]
  (if (and (number? v) (js/Number.isFinite v))
    (max 0.0 (min 1.0 v))
    fallback))

(defn- hex->vec3
  [hex fallback]
  (let [[r g b] (color/hex->rgb (or hex fallback))]
    (THREE/Vector3. r g b)))

(defn- sdf-uniforms
  [fill* stroke* op* sw* ring?]
  (js-obj
   "uFill" (js-obj "value" (hex->vec3 fill* "#38bdf8"))
   "uStroke" (js-obj "value" (hex->vec3 stroke* "#f8fafc"))
   "uFillAlpha" (js-obj "value" op*)
   "uOpacity" (js-obj "value" op*)
   "uStrokeWidth" (js-obj "value" sw*)
   "uIsRing" (js-obj "value" (if ring? 1.0 0.0))))

(defn make-sdf-circle-material
  "Creates a custom GLSL smoothstep-AA SDF disc or ring ShaderMaterial."
  [{:keys [fill stroke opacity stroke-width shape depth-write?]}]
  (let [ring? (= shape :sdf-ring)
        fill* (or fill "#38bdf8")
        stroke* (or stroke fill* "#f8fafc")
        op* (safe-unit opacity 0.9)
        sw* (min 0.35 (* 0.025 (safe-nonneg stroke-width 0.0)))
        dw? (if (false? depth-write?) false (not ring?))]
    (THREE/ShaderMaterial.
     #js {:vertexShader sdf-circle-vert
          :fragmentShader sdf-circle-frag
          :transparent true
          :depthWrite dw?
          :side THREE/DoubleSide
          :uniforms (sdf-uniforms fill* stroke* op* sw* ring?)})))

(defn sdf-circle-mesh
  "Renders a single world-space SDF anti-aliased disc or ring quad."
  [{:keys [pos r fill hex stroke opacity stroke-width shape order
           depth-write?]}]
  (let [diam (* 2.0 (max 0.004 (safe-nonneg r 0.05)))
        fill* (or fill hex "#38bdf8")
        stroke* (or stroke fill* "#f8fafc")
        op* (safe-unit opacity 0.9)
        sw* (safe-nonneg stroke-width 0.0)
        dw? (if (false? depth-write?) false (not= shape :sdf-ring))
        ord (if (and (number? order) (js/Number.isFinite order)) order 0)
        mat (react/useMemo
             #(make-sdf-circle-material
               {:fill fill* :stroke stroke* :opacity op*
                :stroke-width sw* :shape shape :depth-write? dw?})
             #js [fill* stroke* op* sw* shape dw?])]
    (r3f/use-dispose! mat)
    [:mesh {:position pos :renderOrder ord :material mat}
     [:planeGeometry {:args [diam diam]}]]))

(defn sdf-circles-batch
  "Renders a sequence of SDF circle plan items as smoothstep-AA quads."
  ([items] (sdf-circles-batch items false))
  ([items ortho?]
   (map-indexed
    (fn [idx it]
      (let [it* (assoc it
                       :order (if (number? (:order it)) (:order it) idx)
                       :depth-write? (not ortho?))]
        ^{:key (:id it)}
        [:f> sdf-circle-mesh it*]))
    items)))
