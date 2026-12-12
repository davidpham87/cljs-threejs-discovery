(ns discovery.lessons.data.l04-lighting
  "Pure ClojureScript lighting geometry and PBR specification for Lesson 4: Light, Shadow & PBR.
   Zero Three.js, React, Reagent, r3f, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:pbr/roughness 0.25
   :pbr/metalness 0.75
   :pbr/light-angle-deg 45
   :pbr/key-intensity 2.5
   :pbr/shadows? true})

(def ^:private light-radius 5.6)
(def ^:private light-polar-deg 42.0)

(defn light-position
  "Computes the key spotLight [x y z] coordinates from azimuth angle in degrees."
  [light-angle-deg]
  (m/spherical->cartesian
   light-radius
   (m/deg->rad (double light-angle-deg))
   (m/deg->rad light-polar-deg)))

(defn scene-spec
  "Returns a pure, inspectable EDN map describing the Lesson 4 PBR totem and key spotlight."
  [params]
  (let [{:pbr/keys [roughness metalness light-angle-deg key-intensity shadows?]}
        (merge defaults params)
        safe-roughness (m/clamp (double (or roughness (:pbr/roughness defaults))) 0.05 1.0)
        safe-metalness (m/clamp (double (or metalness (:pbr/metalness defaults))) 0.0 1.0)
        safe-angle (double (or light-angle-deg (:pbr/light-angle-deg defaults)))
        safe-intensity (m/clamp (double (or key-intensity (:pbr/key-intensity defaults))) 0.0 8.0)
        shadows-on? (boolean shadows?)
        lpos (light-position safe-angle)]
    {:pbr/roughness safe-roughness
     :pbr/metalness safe-metalness
     :pbr/light-angle-deg safe-angle
     :pbr/key-intensity safe-intensity
     :pbr/shadows? shadows-on?
     :pbr/key-light {:light/position lpos
                     :light/intensity safe-intensity
                     :light/angle 0.62
                     :light/penumbra 0.45
                     :light/color "#fff4e0"
                     :light/cast-shadow shadows-on?
                     :light/orb-radius 0.16}
     :pbr/pedestal-steps [{:step/id :base-step
                           :step/args [1.9 2.05 0.18 48]
                           :step/position [0.0 0.09 0.0]
                           :step/color "#334155"}
                          {:step/id :upper-step
                           :step/args [1.15 1.25 0.18 48]
                           :step/position [0.0 0.27 0.0]
                           :step/color "#475569"}
                          {:step/id :column-core
                           :step/args [0.34 0.44 0.34 32]
                           :step/position [0.0 0.53 0.0]
                           :step/color "#64748b"}]
     :pbr/hero-sphere {:sphere/position [0.0 1.42 0.0]
                       :sphere/radius 0.48
                       :sphere/color "#fbbf24"
                       :sphere/roughness safe-roughness
                       :sphere/metalness safe-metalness}
     :pbr/hovering-torus {:torus/position [0.0 1.42 0.0]
                          :torus/rotation [0.55 0.35 0.15]
                          :torus/args [0.85 0.11 24 64]
                          :torus/color "#e2e8f0"
                          :torus/roughness safe-roughness
                          :torus/metalness safe-metalness}
     :pbr/metallic-sphere {:sphere/position [1.54 0.48 0.25]
                           :sphere/radius 0.3
                           :sphere/color "#e2e8f0"
                           :sphere/roughness 0.12
                           :sphere/metalness 0.95}
     :pbr/matte-sphere {:sphere/position [-1.54 0.48 0.25]
                        :sphere/radius 0.3
                        :sphere/color "#fb7185"
                        :sphere/roughness 0.92
                        :sphere/metalness 0.0}
     :pbr/ground {:ground/radius 5.4
                  :ground/y 0.0
                  :ground/color "#1e293b"}}))
