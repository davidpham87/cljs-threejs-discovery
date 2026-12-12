(ns discovery.lessons.scenes.l04-lighting
  "R3F scene renderer for Lesson 4: Light, Shadow & PBR Materials."
  (:require ["react" :as react]
            ["three" :as THREE]
            [discovery.lessons.data.l04-lighting :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- paint-studio-gradient!
  [^js ctx]
  (let [^js grad (.createLinearGradient ctx 0 0 0 128)]
    (.addColorStop grad 0.0 "#0f172a")
    (.addColorStop grad 0.28 "#38bdf8")
    (.addColorStop grad 0.48 "#f8fafc")
    (.addColorStop grad 0.54 "#1e293b")
    (.addColorStop grad 1.0 "#090d16")
    (set! (.-fillStyle ctx) grad)
    (.fillRect ctx 0 0 256 128)
    (set! (.-fillStyle ctx) "rgba(255, 248, 225, 0.75)")
    (.fillRect ctx 36 22 48 26)
    (set! (.-fillStyle ctx) "rgba(147, 197, 253, 0.55)")
    (.fillRect ctx 152 28 52 22)))

(defn- make-studio-env-texture
  "Generates a procedural equirectangular studio reflection CanvasTexture."
  []
  (let [^js canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) 256)
        _ (set! (.-height canvas) 128)
        ^js ctx (.getContext canvas "2d")]
    (paint-studio-gradient! ctx)
    (let [^js tex (THREE/CanvasTexture. canvas)]
      (set! (.-mapping tex) THREE/EquirectangularReflectionMapping)
      (set! (.-colorSpace tex) THREE/SRGBColorSpace)
      (set! (.-needsUpdate tex) true)
      tex)))

(defn- light-orb
  [position radius color]
  [:mesh {:position position}
   [:sphereGeometry {:args [radius 16 16]}]
   [:meshBasicMaterial {:color color}]])

(defn- fill-lights
  []
  [:group
   [:hemisphereLight {:args ["#bae6fd" "#0f172a" 0.42]}]
   [:directionalLight {:position [-4.5 3.5 -4.0]
                       :intensity 0.35
                       :color "#93c5fd"}]])

(defn- key-spot-light
  [key-light]
  (let [{:light/keys [position intensity angle penumbra color
                      cast-shadow shadow-map-size shadow-bias]} key-light
        map-sz (or shadow-map-size 1024)
        bias (if (some? shadow-bias) shadow-bias -0.0005)]
    ^{:key (str map-sz "-" bias)}
    [:spotLight {"shadow-mapSize-width" map-sz
                 "shadow-mapSize-height" map-sz
                 "shadow-bias" bias
                 :position position
                 :intensity intensity
                 :angle angle
                 :penumbra penumbra
                 :color color
                 :decay 0
                 :cast-shadow cast-shadow}]))

(defn- render-rim-light
  [rim-light]
  (let [{:light/keys [position intensity color orb-radius]} rim-light]
    [:group
     [:pointLight {:position position
                   :intensity intensity
                   :decay 0
                   :color color}]
     (light-orb position orb-radius color)]))

(defn- render-pedestal
  [pedestal-steps]
  (into [:group]
        (mapv (fn [{:step/keys [id args position color]}]
                ^{:key (name id)}
                [:mesh {:position position
                        :cast-shadow true
                        :receive-shadow true}
                 [:cylinderGeometry {:args args}]
                 [:meshStandardMaterial {:color color
                                         :roughness 0.65
                                         :metalness 0.2}]])
              pedestal-steps)))

(defn- render-ground
  [ground]
  [:mesh {:rotation [(- m/half-pi) 0.0 0.0]
          :position [0.0 (:ground/y ground) 0.0]
          :receive-shadow true}
   [:circleGeometry {:args [(:ground/radius ground) 64]}]
   [:meshStandardMaterial {:color (:ground/color ground)
                           :roughness 0.85
                           :metalness 0.1}]])

(defn- render-pbr-sphere
  [sphere segs env-tex env-intensity]
  [:mesh {:position (:sphere/position sphere)
          :cast-shadow true
          :receive-shadow true}
   [:sphereGeometry {:args [(:sphere/radius sphere) segs segs]}]
   [:meshStandardMaterial {:color (:sphere/color sphere)
                           :roughness (:sphere/roughness sphere)
                           :metalness (:sphere/metalness sphere)
                           :env-map env-tex
                           :env-map-intensity env-intensity}]])

(defn- render-hovering-torus
  [torus env-tex]
  [:mesh {:position (:torus/position torus)
          :rotation (:torus/rotation torus)
          :cast-shadow true
          :receive-shadow true}
   [:torusGeometry {:args (:torus/args torus)}]
   [:meshStandardMaterial {:color (:torus/color torus)
                           :roughness (:torus/roughness torus)
                           :metalness (:torus/metalness torus)
                           :env-map env-tex
                           :env-map-intensity 0.9}]])

(defn- pbr-totem
  [{:keys [spec]}]
  (let [env-tex (react/useMemo make-studio-env-texture #js [])
        {:pbr/keys [key-light rim-light pedestal-steps hero-sphere
                    hovering-torus metallic-sphere matte-sphere ground]} spec]
    (r3f/use-dispose! env-tex)
    [:group
     (fill-lights)
     (key-spot-light key-light)
     (light-orb (:light/position key-light)
                (:light/orb-radius key-light)
                "#fef08a")
     (when rim-light (render-rim-light rim-light))
     (render-ground ground)
     (render-pedestal pedestal-steps)
     (render-pbr-sphere hero-sphere 36 env-tex 0.9)
     (render-hovering-torus hovering-torus env-tex)
     (render-pbr-sphere metallic-sphere 28 env-tex 0.95)
     (render-pbr-sphere matte-sphere 28 env-tex 0.5)]))

(defn scene
  "Renders the Lesson 4 sculptural PBR totem with orbitable spotlight."
  [{:keys [params]}]
  (let [spec (data/scene-spec params)]
    [:group
     [:f> pbr-totem {:spec spec}]]))
