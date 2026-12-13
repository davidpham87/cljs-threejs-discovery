(ns discovery.lessons.scenes.l10-textures-shaders
  "Lesson 10 R3F scene: Natural Earth TopoJSON + procedural PBR Globe
   with 3D LineSegments borders and custom GLSL ShaderMaterial modes."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [applied-science.js-interop :as j]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l10-shaders :as shaders]
            [discovery.lessons.data.l10-textures-shaders :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [discovery.topojson :as topo]))

(defn- make-canvas-2d
  [w h]
  (let [^js canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) w)
        _ (set! (.-height canvas) h)
        ^js ctx (.getContext canvas "2d")
        ^js img (.createImageData ctx w h)]
    [canvas ctx img]))

(defn- write-rgba!
  [arr idx r g b a]
  (aset arr idx r)
  (aset arr (+ idx 1) g)
  (aset arr (+ idx 2) b)
  (aset arr (+ idx 3) a))

(defn- write-pbr-sample!
  [d-alb d-bmp d-rgh idx {:keys [albedo bump roughness]}]
  (let [[r g b] albedo
        bv (js/Math.round (* 255.0 (double bump)))
        rv (js/Math.round (* 255.0 (double roughness)))]
    (write-rgba! d-alb idx r g b 255)
    (write-rgba! d-bmp idx bv bv bv 255)
    (write-rgba! d-rgh idx rv rv rv 255)))

(defn- canvas->tex
  [canvas srgb?]
  (let [^js tex (THREE/CanvasTexture. canvas)]
    (set! (.-wrapS tex) THREE/RepeatWrapping)
    (set! (.-wrapT tex) THREE/ClampToEdgeWrapping)
    (set! (.-anisotropy tex) 4)
    (when srgb?
      (set! (.-colorSpace tex) THREE/SRGBColorSpace))
    (set! (.-needsUpdate tex) true)
    tex))

(defn- trace-subpath!
  [^js ctx pts w h]
  (when (seq pts)
    (let [[[lon0 lat0] & rest-pts] pts
          x0 (* (/ (+ (double lon0) 180.0) 360.0) w)
          y0 (* (/ (- 90.0 (double lat0)) 180.0) h)]
      (.moveTo ctx x0 y0)
      (doseq [[lon lat] rest-pts]
        (.lineTo ctx
                 (* (/ (+ (double lon) 180.0) 360.0) w)
                 (* (/ (- 90.0 (double lat)) 180.0) h)))
      (.closePath ctx))))

(defn- create-land-mask
  [topology w h]
  (let [^js canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) w)
        _ (set! (.-height canvas) h)
        ^js ctx (.getContext canvas "2d")]
    (.clearRect ctx 0 0 w h)
    (set! (.-fillStyle ctx) "#ffffff")
    (.beginPath ctx)
    (doseq [ring (topo/topology->land-rings topology)
            subpath (topo/ring->equirect-subpaths ring)]
      (trace-subpath! ctx subpath w h))
    (.fill ctx "evenodd")
    (.-data (.getImageData ctx 0 0 w h))))

(defn- paint-globe-pixels!
  [w h mask show-grid? d-alb d-bmp d-rgh]
  (dotimes [py h]
    (let [v (/ (+ 0.5 py) h)]
      (dotimes [px w]
        (let [u (/ (+ 0.5 px) w)
              idx (* 4 (+ (* py w) px))
              land? (and mask (> (aget mask (+ idx 3)) 127))
              texel (if mask
                      (data/sample-earth-texel u v land? show-grid?)
                      (data/sample-globe-texel u v show-grid?))]
          (write-pbr-sample! d-alb d-bmp d-rgh idx texel))))))

(defn- create-globe-maps
  [map-source topology show-grid?]
  (let [topo? (= map-source :topojson)
        w (if topo? 512 256)
        h (if topo? 256 128)
        mask (when topo? (create-land-mask topology w h))
        [c-alb ^js ctx-alb ^js i-alb] (make-canvas-2d w h)
        [c-bmp ^js ctx-bmp ^js i-bmp] (make-canvas-2d w h)
        [c-rgh ^js ctx-rgh ^js i-rgh] (make-canvas-2d w h)]
    (paint-globe-pixels! w h mask show-grid?
                         (.-data i-alb) (.-data i-bmp) (.-data i-rgh))
    (.putImageData ctx-alb i-alb 0 0)
    (.putImageData ctx-bmp i-bmp 0 0)
    (.putImageData ctx-rgh i-rgh 0 0)
    {:albedo-tex (canvas->tex c-alb true)
     :bump-tex (canvas->tex c-bmp false)
     :roughness-tex (canvas->tex c-rgh false)}))

(defn- create-cloud-texture
  []
  (let [w 256 h 128
        [canvas ^js ctx ^js img] (make-canvas-2d w h)
        arr (.-data img)]
    (dotimes [py h]
      (let [v (/ (+ 0.5 py) h)]
        (dotimes [px w]
          (let [u (/ (+ 0.5 px) w)
                idx (* 4 (+ (* py w) px))
                a (js/Math.round (* 255.0 (data/cloud-density-at-uv u v)))]
            (write-rgba! arr idx 248 250 252 a)))))
    (.putImageData ctx img 0 0)
    (canvas->tex canvas true)))

(defn- coords->float32
  [coords]
  (let [n (count coords)
        arr (js/Float32Array. n)]
    (dotimes [i n]
      (aset arr i (nth coords i)))
    arr))

(defn- create-topo-geometry
  [topology radius]
  (let [coords (topo/arcs->segment-coords topology radius)
        arr (coords->float32 coords)
        ^js geom (THREE/BufferGeometry.)]
    (.setAttribute geom "position" (THREE/BufferAttribute. arr 3))
    (.computeBoundingSphere geom)
    geom))

(defn- make-uniform
  [val]
  (js-obj "value" val))

(defn- create-globe-shader-mat
  []
  (THREE/ShaderMaterial.
   #js {:vertexShader shaders/globe-vertex-glsl
        :fragmentShader shaders/globe-fragment-glsl
        :uniforms
        (js-obj "uTime" (make-uniform 0.0)
                "uMode" (make-uniform 1.0)
                "uWaveAmp" (make-uniform 0.12)
                "uFresnelPower" (make-uniform 2.6)
                "uSunDir" (make-uniform (THREE/Vector3. 0.72 0.36 0.59))
                "uAccentColor" (make-uniform (THREE/Color. "#38bdf8")))}))

(defn- create-atmo-shader-mat
  []
  (THREE/ShaderMaterial.
   #js {:vertexShader shaders/atmosphere-vertex-glsl
        :fragmentShader shaders/atmosphere-fragment-glsl
        :transparent true
        :blending THREE/AdditiveBlending
        :depthWrite false
        :uniforms
        (js-obj "uFresnelPower" (make-uniform 2.6)
                "uGlowStrength" (make-uniform 0.92)
                "uGlowColor" (make-uniform (THREE/Color. "#38bdf8"))
                "uSunDir" (make-uniform (THREE/Vector3. 0.72 0.36 0.59)))}))

(defn- set-u!
  [uniforms k v]
  (when-let [entry (j/get uniforms k)]
    (j/assoc! entry :value v)))

(defn- set-color-u!
  [uniforms k hex]
  (when-let [^js c (j/get-in uniforms [k :value])]
    (.set c hex)))

(defn- sync-uniforms!
  [globe-mat atmo-mat spec]
  (let [gu (j/get globe-mat :uniforms)
        au (j/get atmo-mat :uniforms)
        fresnel (:globe/fresnel-power spec)]
    (set-u! gu :uMode (:globe/mode-code spec))
    (set-u! gu :uWaveAmp (:globe/wave-amp spec))
    (set-u! gu :uFresnelPower fresnel)
    (set-color-u! gu :uAccentColor (:globe/atmo-color spec))
    (set-u! au :uFresnelPower fresnel)
    (set-color-u! au :uGlowColor (:globe/atmo-color spec))
    (set-u! au :uGlowStrength (if (:globe/solar-flare? spec) 1.12 0.92))))

(defn- step-globe!
  [globe-ref cloud-ref probe-ref globe-mat spin-speed delta]
  (let [dt (m/clamp delta 0.0 0.05)
        u-time (j/get-in globe-mat [:uniforms :uTime])
        s (* dt spin-speed)]
    (when u-time
      (j/update! u-time :value + dt))
    (when-let [^js g (.-current globe-ref)]
      (set! (.. g -rotation -y) (+ (.. g -rotation -y) (* s 0.45))))
    (when-let [^js c (.-current cloud-ref)]
      (set! (.. c -rotation -y) (+ (.. c -rotation -y) (* s 0.62))))
    (when-let [^js p (.-current probe-ref)]
      (set! (.. p -rotation -z) (+ (.. p -rotation -z) (* s 0.9))))))

(defn- stage-lights
  []
  (hiccup/normalize-r3f-tree
   [:<>
    [:ambient-light {:intensity 0.22}]
    [:directional-light {:position [6.0 3.0 5.0] :intensity 2.6}]
    [:point-light {:position [-5.0 -2.0 -4.0]
                   :intensity 0.55 :decay 0 :color "#38bdf8"}]]))

(defn- solar-probe-ring
  [probe-ref accent]
  (hiccup/normalize-r3f-tree
   [:mesh {:ref probe-ref :rotation [1.22 0.25 0.0]}
    [:torus-geometry {:args [2.05 0.018 12 80]}]
    [:mesh-basic-material {:color accent}]]))

(defn- globe-sphere
  [spec maps globe-mat]
  (if (= :textured-pbr (:globe/shader-mode spec))
    ^{:key :pbr}
    [:mesh
     [:sphere-geometry {:args [1.6 64 48]}]
     [:mesh-standard-material
      {:map (:albedo-tex maps)
       :bump-map (:bump-tex maps)
       :bump-scale (:globe/bump-scale spec)
       :roughness-map (:roughness-tex maps)
       :roughness 1.0
       :metalness 0.06}]]
    ^{:key :custom}
    [:mesh {:material globe-mat}
     [:sphere-geometry {:args [1.6 64 48]}]]))

(defn- topo-border-lines
  [spec topo-geom]
  (when (:globe/show-topojson? spec)
    (let [pbr? (= :textured-pbr (:globe/shader-mode spec))]
      [:line-segments {:geometry topo-geom}
       [:line-basic-material
        {:color (if pbr? "#bae6fd" "#f0f9ff")
         :transparent true
         :opacity (if pbr? 0.55 0.78)}]])))

(defn- use-topology-data
  []
  (let [[topology set-topology!] (react/useState topo/sample-topology)]
    (react/useEffect
     (fn []
       (let [cancelled? (atom false)]
         (when (exists? js/fetch)
           (-> (js/fetch "data/countries-110m.json")
               (.then (fn [^js resp] (when (.-ok resp) (.json resp))))
               (.then (fn [raw]
                        (when (and (not @cancelled?) raw)
                          (set-topology!
                           (js->clj raw :keywordize-keys true)))))
               (.catch (fn [_] nil))))
         (fn [] (reset! cancelled? true))))
     #js [])
    topology))

(defn- use-dispose-all!
  [maps topo-geom cloud-tex globe-mat atmo-mat]
  (r3f/use-dispose! (:albedo-tex maps))
  (r3f/use-dispose! (:bump-tex maps))
  (r3f/use-dispose! (:roughness-tex maps))
  (r3f/use-dispose! topo-geom)
  (r3f/use-dispose! cloud-tex)
  (r3f/use-dispose! globe-mat)
  (r3f/use-dispose! atmo-mat))

(defn- topo-border-radius
  [spec]
  (if (= :vertex-waves (:globe/shader-mode spec))
    (+ 1.64 (* 0.6 (double (:globe/wave-amp spec))))
    1.608))

(defn- use-globe-resources
  [spec topology]
  (let [map-src (:globe/map-source spec)
        grid? (boolean (:globe/show-uv-grid? spec))
        topo-dep (when (= map-src :topojson) topology)
        maps (react/useMemo #(create-globe-maps map-src topology grid?)
                            #js [map-src topo-dep grid?])
        r (topo-border-radius spec)
        topo-geom (react/useMemo #(create-topo-geometry topology r)
                                 #js [topology r])
        cloud-tex (react/useMemo create-cloud-texture #js [])
        globe-mat (react/useMemo create-globe-shader-mat #js [])
        atmo-mat (react/useMemo create-atmo-shader-mat #js [])]
    (use-dispose-all! maps topo-geom cloud-tex globe-mat atmo-mat)
    (react/useEffect #(do (sync-uniforms! globe-mat atmo-mat spec) js/undefined)
                     #js [spec])
    {:maps maps :topo-geom topo-geom :cloud-tex cloud-tex
     :globe-mat globe-mat :atmo-mat atmo-mat}))

(defn- cloud-layer
  [cloud-ref cloud-tex]
  [:mesh {:ref cloud-ref}
   [:sphere-geometry {:args [1.635 48 36]}]
   [:mesh-standard-material {:map cloud-tex :transparent true :opacity 0.78
                             :roughness 0.95 :depth-write false}]])

(defn- render-globe-group
  [globe-ref cloud-ref probe-ref spec
   {:keys [maps topo-geom cloud-tex globe-mat atmo-mat]}]
  (hiccup/normalize-r3f-tree
   [:group
    [:group {:ref globe-ref}
     (globe-sphere spec maps globe-mat)
     (topo-border-lines spec topo-geom)]
    (when (and (= :textured-pbr (:globe/shader-mode spec))
               (:globe/show-clouds? spec))
      (cloud-layer cloud-ref cloud-tex))
    (when (:globe/show-atmosphere? spec)
      [:mesh {:material atmo-mat} [:sphere-geometry {:args [1.72 48 36]}]])
    (when (:globe/solar-flare? spec)
      (solar-probe-ring probe-ref (:globe/atmo-color spec)))]))

(defn- globe-rig
  [{:keys [spec paused?]}]
  (let [globe-ref (react/useRef nil)
        cloud-ref (react/useRef nil)
        probe-ref (react/useRef nil)
        topology (use-topology-data)
        res (use-globe-resources spec topology)
        globe-mat (:globe-mat res)]
    (r3f-lib/useFrame
     (fn [_ d]
       (when-not paused?
         (step-globe! globe-ref cloud-ref probe-ref
                      globe-mat (:globe/spin-speed spec) d)))
     0)
    (render-globe-group globe-ref cloud-ref probe-ref spec res)))

(defn scene
  "R3F scene component for Lesson 10: Textures, Shaders & The Living Globe."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)]
    [:group
     (stage-lights)
     [:f> globe-rig {:spec spec :paused? paused?}]]))
