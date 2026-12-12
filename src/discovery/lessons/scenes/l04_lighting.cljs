(ns discovery.lessons.scenes.l04-lighting
  "R3F scene renderer for Lesson 4: Light, Shadow & PBR Materials."
  (:require ["react" :as react]
            ["three" :as THREE]
            [discovery.lessons.data.l04-lighting :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- make-studio-env-texture
  "Generates a procedural equirectangular studio reflection CanvasTexture
   so high-metalness PBR surfaces display realistic specular gradients offline."
  []
  (let [^js canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) 256)
        _ (set! (.-height canvas) 128)
        ^js ctx (.getContext canvas "2d")
        ^js grad (.createLinearGradient ctx 0 0 0 128)]
    (.addColorStop grad 0.0 "#0f172a")
    (.addColorStop grad 0.28 "#38bdf8")
    (.addColorStop grad 0.48 "#f8fafc")
    (.addColorStop grad 0.54 "#1e293b")
    (.addColorStop grad 1.0 "#090d16")
    (set! (.-fillStyle ctx) grad)
    (.fillRect ctx 0 0 256 128)
    ;; Soft studio softbox bands for clear metallic reflection cues
    (set! (.-fillStyle ctx) "rgba(255, 248, 225, 0.75)")
    (.fillRect ctx 36 22 48 26)
    (set! (.-fillStyle ctx) "rgba(147, 197, 253, 0.55)")
    (.fillRect ctx 152 28 52 22)
    (let [^js tex (THREE/CanvasTexture. canvas)]
      (set! (.-mapping tex) THREE/EquirectangularReflectionMapping)
      (set! (.-colorSpace tex) THREE/SRGBColorSpace)
      (set! (.-needsUpdate tex) true)
      tex)))

(defn- pbr-totem
  [{:keys [spec]}]
  (let [env-tex (react/useMemo make-studio-env-texture #js [])
        {:pbr/keys [key-light pedestal-steps hero-sphere hovering-torus
                    metallic-sphere matte-sphere ground]} spec
        {:light/keys [position intensity angle penumbra color cast-shadow orb-radius]} key-light]
    (r3f/use-dispose! env-tex)
    [:group
     ;; Gentle hemisphere + cool fill so shadow interiors stay readable
     [:hemisphereLight {:args ["#bae6fd" "#0f172a" 0.42]}]
     [:directionalLight {:position [-4.5 3.5 -4.0]
                         :intensity 0.35
                         :color "#93c5fd"}]
     ;; Orbitable key spotlight (explicitly :decay 0 for Three.js r170 physical lights)
     [:spotLight {"shadow-mapSize-width" 1024
                  "shadow-mapSize-height" 1024
                  "shadow-bias" -0.0005
                  :position position
                  :intensity intensity
                  :angle angle
                  :penumbra penumbra
                  :color color
                  :decay 0
                  :cast-shadow cast-shadow}]
     ;; Visible light-source orb indicator
     [:mesh {:position position}
      [:sphereGeometry {:args [orb-radius 16 16]}]
      [:meshBasicMaterial {:color "#fef08a"}]]
     ;; Shadow-receiving ground disc
     [:mesh {:rotation [(- m/half-pi) 0.0 0.0]
             :position [0.0 (:ground/y ground) 0.0]
             :receive-shadow true}
      [:circleGeometry {:args [(:ground/radius ground) 64]}]
      [:meshStandardMaterial {:color (:ground/color ground)
                              :roughness 0.85
                              :metalness 0.1}]]
     ;; Stepped cylindrical pedestal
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
                 pedestal-steps))
     ;; Hero PBR sphere (controlled by :pbr/roughness and :pbr/metalness)
     [:mesh {:position (:sphere/position hero-sphere)
             :cast-shadow true
             :receive-shadow true}
      [:sphereGeometry {:args [(:sphere/radius hero-sphere) 36 36]}]
      [:meshStandardMaterial {:color (:sphere/color hero-sphere)
                              :roughness (:sphere/roughness hero-sphere)
                              :metalness (:sphere/metalness hero-sphere)
                              :env-map env-tex
                              :env-map-intensity 0.9}]]
     ;; Hovering torus (controlled by :pbr/roughness and :pbr/metalness)
     [:mesh {:position (:torus/position hovering-torus)
             :rotation (:torus/rotation hovering-torus)
             :cast-shadow true
             :receive-shadow true}
      [:torusGeometry {:args (:torus/args hovering-torus)}]
      [:meshStandardMaterial {:color (:torus/color hovering-torus)
                              :roughness (:torus/roughness hovering-torus)
                              :metalness (:torus/metalness hovering-torus)
                              :env-map env-tex
                              :env-map-intensity 0.9}]]
     ;; Reference metallic sphere
     [:mesh {:position (:sphere/position metallic-sphere)
             :cast-shadow true
             :receive-shadow true}
      [:sphereGeometry {:args [(:sphere/radius metallic-sphere) 28 28]}]
      [:meshStandardMaterial {:color (:sphere/color metallic-sphere)
                              :roughness (:sphere/roughness metallic-sphere)
                              :metalness (:sphere/metalness metallic-sphere)
                              :env-map env-tex
                              :env-map-intensity 0.95}]]
     ;; Reference matte dielectric sphere
     [:mesh {:position (:sphere/position matte-sphere)
             :cast-shadow true
             :receive-shadow true}
      [:sphereGeometry {:args [(:sphere/radius matte-sphere) 28 28]}]
      [:meshStandardMaterial {:color (:sphere/color matte-sphere)
                              :roughness (:sphere/roughness matte-sphere)
                              :metalness (:sphere/metalness matte-sphere)
                              :env-map env-tex
                              :env-map-intensity 0.5}]]]))

(defn scene
  "Renders the Lesson 4 sculptural PBR totem with orbitable shadow-casting spotlight."
  [{:keys [params]}]
  (let [spec (data/scene-spec params)]
    [:group
     [:f> pbr-totem {:spec spec}]]))
