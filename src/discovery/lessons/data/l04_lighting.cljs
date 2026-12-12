(ns discovery.lessons.data.l04-lighting
  "Pure ClojureScript lighting geometry and PBR specification for Lesson 4:
   Light, Shadow & PBR. Zero Three.js, React, Reagent, r3f, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:pbr/roughness 0.25
   :pbr/metalness 0.75
   :pbr/light-angle-deg 45
   :pbr/key-intensity 2.5
   :pbr/shadows? true})

(def ^:private light-radius 5.6)
(def ^:private light-polar-deg 42.0)

(def ^:private pedestal-steps
  [{:step/id :base-step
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
    :step/color "#64748b"}])

(def ^:private ground-spec
  {:ground/radius 5.4
   :ground/y 0.0
   :ground/color "#1e293b"})

(defn light-position
  "Computes the key spotLight [x y z] from azimuth angle in degrees."
  [light-angle-deg]
  (m/spherical->cartesian
   light-radius
   (m/deg->rad (double light-angle-deg))
   (m/deg->rad light-polar-deg)))

(defn- normalize-params
  [params]
  (let [{:pbr/keys [roughness metalness light-angle-deg
                    key-intensity shadows?]} (merge defaults params)
        r (double (or roughness (:pbr/roughness defaults)))
        mt (double (or metalness (:pbr/metalness defaults)))
        ang (double (or light-angle-deg (:pbr/light-angle-deg defaults)))
        ki (double (or key-intensity (:pbr/key-intensity defaults)))]
    {:pbr/roughness (m/clamp r 0.05 1.0)
     :pbr/metalness (m/clamp mt 0.0 1.0)
     :pbr/light-angle-deg ang
     :pbr/key-intensity (m/clamp ki 0.0 8.0)
     :pbr/shadows? (boolean shadows?)}))

(defn- key-light-spec
  [sol safe-angle safe-intensity shadows-on?]
  (let [acne? (= sol :l04-ex1-shadow-acne)]
    {:light/position (light-position safe-angle)
     :light/intensity safe-intensity
     :light/angle 0.62
     :light/penumbra 0.45
     :light/color "#fff4e0"
     :light/cast-shadow shadows-on?
     :light/shadow-map-size (if acne? 256 1024)
     :light/shadow-bias (if acne? 0.0 -0.0005)
     :light/orb-radius 0.16}))

(defn- rim-light-spec
  [safe-angle]
  {:light/position (light-position (+ safe-angle 180.0))
   :light/intensity 2.6
   :light/color "#38bdf8"
   :light/orb-radius 0.13})

(defn- pbr-sphere-spec
  [pos radius color roughness metalness]
  {:sphere/position pos
   :sphere/radius radius
   :sphere/color color
   :sphere/roughness roughness
   :sphere/metalness metalness})

(defn- hero-torus-spec
  [roughness metalness]
  {:torus/position [0.0 1.42 0.0]
   :torus/rotation [0.55 0.35 0.15]
   :torus/args [0.85 0.11 24 64]
   :torus/color "#e2e8f0"
   :torus/roughness roughness
   :torus/metalness metalness})

(def ^:private metallic-sphere-spec
  {:sphere/position [1.54 0.48 0.25]
   :sphere/radius 0.3
   :sphere/color "#e2e8f0"
   :sphere/roughness 0.12
   :sphere/metalness 0.95})

(def ^:private matte-sphere-spec
  {:sphere/position [-1.54 0.48 0.25]
   :sphere/radius 0.3
   :sphere/color "#fb7185"
   :sphere/roughness 0.92
   :sphere/metalness 0.0})

(defn scene-spec
  "Returns a pure EDN map for the Lesson 4 PBR totem and spotlight."
  [params]
  (let [{:pbr/keys [roughness metalness light-angle-deg
                    key-intensity shadows?] :as clean}
        (normalize-params params)
        sol (:lesson/solution params)]
    (cond-> (assoc clean
                   :pbr/key-light (key-light-spec sol light-angle-deg
                                                  key-intensity shadows?)
                   :pbr/pedestal-steps pedestal-steps
                   :pbr/hero-sphere (pbr-sphere-spec [0.0 1.42 0.0] 0.48
                                                     "#fbbf24"
                                                     roughness metalness)
                   :pbr/hovering-torus (hero-torus-spec roughness metalness)
                   :pbr/metallic-sphere metallic-sphere-spec
                   :pbr/matte-sphere matte-sphere-spec
                   :pbr/ground ground-spec)
      (= sol :l04-ex2-three-point-rim)
      (assoc :pbr/rim-light (rim-light-spec light-angle-deg)))))
