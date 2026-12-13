(ns discovery.lessons.scenes.l12-point-cloud
  "Single-draw-call GPU point-cloud shader renderer for Lesson 12 high-volume
   tiers (:dense-4k with 4,000 points and :mega-1m with 1,000,000 points)."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            ["three" :as THREE]
            [applied-science.js-interop :as j]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(def ^:private max-segments 64)

(def ^:private point-vertex-glsl
  "uniform vec4 uSegBox[64];
uniform vec3 uPalette[4];
uniform float uRadius;
uniform float uShape;
uniform float uPointSize;
uniform float uDpr;
attribute vec2 aSegCol;
varying vec3 vColor;
varying float vShape;
void main() {
  int segIdx = int(clamp(floor(aSegCol.x + 0.5), 0.0, 63.0));
  int colIdx = int(clamp(floor(aSegCol.y + 0.5), 0.0, 3.0));
  vec4 box = uSegBox[segIdx];
  float uh = position.x;
  float ur = position.y;
  float ua = position.z;
  float ox = 0.0;
  float oz = 0.0;
  float rNorm = 0.0;
  if (uShape > 0.5 && uShape < 1.5) {
    float halfW = uRadius * 0.88889;
    ox = (ur - 0.5) * 2.0 * halfW;
    oz = (ua - 0.5) * 2.0 * halfW;
    rNorm = max(abs(ur - 0.5), abs(ua - 0.5)) * 2.0;
  } else if (uShape >= 1.5) {
    float rr = sqrt(ur) * uRadius * 1.055;
    float ang = ua * 6.2831853;
    float sec = mod(ang + 0.39269908, 0.78539816) - 0.39269908;
    float edgeR = rr * (0.92387953 / max(0.5, cos(sec)));
    ox = edgeR * cos(ang);
    oz = edgeR * sin(ang);
    rNorm = sqrt(ur);
  } else {
    float rr = sqrt(ur) * uRadius;
    float ang = ua * 6.2831853;
    ox = rr * cos(ang);
    oz = rr * sin(ang);
    rNorm = sqrt(ur);
  }
  vec3 worldPos = vec3(box.x + ox, box.y + uh * box.w, box.z + oz);
  float shade = mix(0.68, 1.06, 0.55 * uh + 0.45 * rNorm);
  vColor = uPalette[colIdx] * shade;
  vShape = uShape;
  vec4 mvPos = modelViewMatrix * vec4(worldPos, 1.0);
  gl_PointSize = clamp((uPointSize * uDpr * 14.0) / max(1.5, -mvPos.z),
                       1.5, 16.0);
  gl_Position = projectionMatrix * mvPos;
}")

(def ^:private point-fragment-glsl
  "varying vec3 vColor;
varying float vShape;
void main() {
  vec2 p = gl_PointCoord * 2.0 - 1.0;
  if (vShape < 0.5) {
    if (dot(p, p) > 1.0) discard;
  } else if (vShape >= 1.5) {
    float d = max(max(abs(p.x), abs(p.y)),
                  0.70710678 * (abs(p.x) + abs(p.y)));
    if (d > 1.0) discard;
  }
  gl_FragColor = vec4(vColor, 0.94);
}")

(defn- make-seg-vec4s
  []
  (let [arr (make-array max-segments)]
    (dotimes [i max-segments]
      (aset arr i (THREE/Vector4. 0.0 0.08 0.0 0.01)))
    arr))

(defn- make-palette-colors
  []
  #js [(THREE/Color. "#fbbf24")
       (THREE/Color. "#38bdf8")
       (THREE/Color. "#34d399")
       (THREE/Color. "#f472b6")])

(defn- create-cloud-geometry
  [n]
  (let [cnt (max 1 (int n))
        pos (js/Float32Array. (* 3 cnt))
        seg (js/Uint8Array. (* 2 cnt))
        geom (THREE/BufferGeometry.)]
    (dotimes [i cnt]
      (let [b (* 3 i)]
        (aset pos b (mod (* (double i) 0.81917251) 1.0))
        (aset pos (+ b 1) (mod (* (double i) 0.67104361) 1.0))
        (aset pos (+ b 2) (mod (* (double i) 0.54970048) 1.0))))
    (.setAttribute geom "position" (THREE/BufferAttribute. pos 3))
    (.setAttribute geom "aSegCol" (THREE/BufferAttribute. seg 2 false))
    (j/assoc! geom :boundingSphere (THREE/Sphere. (THREE/Vector3. 0 1.8 0) 14.0))
    {:geom geom :seg-attr (.getAttribute geom "aSegCol") :seg-arr seg :n cnt}))

(defn- fill-seg-col!
  [^js seg-arr ^js seg-attr segments]
  (doseq [{:seg/keys [idx color-idx point-start point-count]} segments]
    (let [si (int (m/clamp idx 0 (dec max-segments)))
          ci (int (m/clamp color-idx 0 3))
          end-p (int (+ point-start point-count))]
      (loop [p (int point-start)]
        (when (< p end-p)
          (let [o (* p 2)]
            (aset seg-arr o si)
            (aset seg-arr (+ o 1) ci))
          (recur (inc p))))))
  (j/assoc! seg-attr :needsUpdate true))

(defn- make-cloud-material
  []
  (THREE/ShaderMaterial.
   #js {:vertexShader point-vertex-glsl
        :fragmentShader point-fragment-glsl
        :transparent true
        :depthWrite true
        :uniforms (js-obj "uSegBox" (js-obj "value" (make-seg-vec4s))
                          "uPalette" (js-obj "value" (make-palette-colors))
                          "uRadius" (js-obj "value" 0.27)
                          "uShape" (js-obj "value" 0.0)
                          "uPointSize" (js-obj "value" 4.5)
                          "uDpr" (js-obj "value" 1.0))}))

(defn- write-seg-targets!
  [^js targ-buf segments]
  (dotimes [i (min max-segments (count segments))]
    (let [{:seg/keys [x z y-min y-max]} (nth segments i)
          b (* i 4)]
      (aset targ-buf b x)
      (aset targ-buf (+ b 1) y-min)
      (aset targ-buf (+ b 2) z)
      (aset targ-buf (+ b 3) (max 0.01 (- y-max y-min))))))

(defn- sync-vec4-uniforms!
  [^js u-arr ^js buf seg-count]
  (dotimes [i seg-count]
    (let [b (* i 4)
          ^js v (aget u-arr i)]
      (.set v (aget buf b) (aget buf (+ b 1))
            (aget buf (+ b 2)) (aget buf (+ b 3))))))

(defn- sync-palette-and-scalars!
  [mat spec]
  (let [u (j/get mat :uniforms)
        pal (j/get-in u [:uPalette :value])
        leg (:agg/color-legend spec)
        s-code (case (:agg/shape spec) :square 1.0 :octagon 2.0 0.0)
        rad (if (= (:agg/stack-mode spec) :radial-cluster) 0.135 0.27)
        pt-sz (if (= (:agg/scale-tier spec) :mega-1m) 1.9 5.2)]
    (dotimes [i (min 4 (count leg))]
      (.set ^js (aget pal i) (:color (nth leg i))))
    (j/assoc-in! u [:uShape :value] s-code)
    (j/assoc-in! u [:uRadius :value] rad)
    (j/assoc-in! u [:uPointSize :value] pt-sz)))

(defn- damp-seg-boxes!
  [^js curr ^js targ seg-count dt]
  (let [total (* 4 seg-count)]
    (loop [i 0 max-d 0.0]
      (if (>= i total)
        max-d
        (let [c (aget curr i) t (aget targ i)
              nxt (m/damp c t 11.0 dt)]
          (aset curr i nxt)
          (recur (inc i) (max max-d (js/Math.abs (- t nxt)))))))))

(defn- use-point-cloud-sync!
  [{:keys [cloud mat curr-buf targ-buf init?-ref settled?-ref]}
   spec paused?]
  (let [segs (:agg/segments spec)
        sc (count segs)
        u-arr (j/get-in mat [:uniforms :uSegBox :value])]
    (react/useEffect
     (fn []
       (fill-seg-col! (:seg-arr cloud) (:seg-attr cloud) segs)
       (write-seg-targets! targ-buf segs)
       (sync-palette-and-scalars! mat spec)
       (when (or paused? (not (j/get init?-ref :current)))
         (dotimes [i (* 4 max-segments)]
           (aset curr-buf i (aget targ-buf i)))
         (j/assoc! init?-ref :current true))
       (sync-vec4-uniforms! u-arr curr-buf sc)
       (j/assoc! settled?-ref :current false)
       js/undefined)
     #js [spec paused?])))

(defn- use-point-cloud-frame!
  [{:keys [mat curr-buf targ-buf settled?-ref]} spec paused?]
  (let [sc (count (:agg/segments spec))
        u-arr (j/get-in mat [:uniforms :uSegBox :value])
        u-dpr (j/get-in mat [:uniforms :uDpr])]
    (r3f-lib/useFrame
     (fn [^js state delta]
       (let [dpr (j/get-in state [:viewport :dpr] 1.0)]
         (j/assoc! u-dpr :value dpr))
       (when (and (not paused?) (not (j/get settled?-ref :current)))
         (let [d (damp-seg-boxes! curr-buf targ-buf sc
                                  (m/clamp delta 0.0 0.05))]
           (sync-vec4-uniforms! u-arr curr-buf sc)
           (when (< d 1e-4)
             (j/assoc! settled?-ref :current true)))))
     0)))

(defn- point-cloud-inner
  [{:keys [spec paused? point-count]}]
  (let [cloud (react/useMemo #(create-cloud-geometry point-count)
                             #js [point-count])
        mat (react/useMemo make-cloud-material #js [])
        refs {:cloud cloud :mat mat
              :curr-buf (react/useMemo #(js/Float32Array. (* 4 max-segments))
                                       #js [])
              :targ-buf (react/useMemo #(js/Float32Array. (* 4 max-segments))
                                       #js [])
              :init?-ref (react/useRef false)
              :settled?-ref (react/useRef false)}]
    (r3f/use-dispose! (:geom cloud))
    (r3f/use-dispose! mat)
    (use-point-cloud-sync! refs spec paused?)
    (use-point-cloud-frame! refs spec paused?)
    [:points {:geometry (:geom cloud) :material mat :frustumCulled false}]))

(defn point-cloud-field
  "Renders 4,000 or 1,000,000 Lesson 12 unit observations in one Points draw call."
  [{:keys [spec paused?]}]
  (let [pt-n (or (:agg/point-count spec) 4000)]
    ^{:key pt-n}
    [:f> point-cloud-inner {:spec spec :paused? paused? :point-count pt-n}]))
