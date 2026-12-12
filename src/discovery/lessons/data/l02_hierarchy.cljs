(ns discovery.lessons.data.l02-hierarchy
  "Pure ClojureScript data and orbital kinematics for Lesson 2:
   Transforms & Scene Graph Hierarchy.
   Zero Three.js, React, Reagent, r3f, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:orrery/orbit-speed 0.8
   :orrery/planet-distance 3.2
   :orrery/axial-tilt-deg 23
   :orrery/show-orbits? true})

(defn planet-orbit-angle
  "Computes planet orbital angle around the Sun in radians."
  [elapsed orbit-speed]
  (* (double elapsed) (double orbit-speed)))

(defn planet-spin-angle
  "Computes planet axial spin angle in radians."
  [elapsed orbit-speed]
  (* (double elapsed) (double orbit-speed) 2.2))

(defn moon-orbit-angle
  "Computes moon orbital angle around its tilted parent planet in radians."
  [elapsed orbit-speed]
  (* (double elapsed) (double orbit-speed) 3.4))

(defn outer-planet-orbit-angle
  "Computes outer ice giant orbital angle around the Sun in radians."
  [elapsed orbit-speed]
  (* (double elapsed) (double orbit-speed) 0.45))

(defn orrery-angles
  "Returns a pure map of orbital and axial rotation angles at elapsed time."
  [elapsed params]
  (let [speed (double (or (:orrery/orbit-speed params)
                          (:orbit-speed params)
                          (:orrery/orbit-speed defaults)))]
    {:orrery/planet-orbit-angle (planet-orbit-angle elapsed speed)
     :orrery/planet-spin-angle (planet-spin-angle elapsed speed)
     :orrery/moon-orbit-angle (moon-orbit-angle elapsed speed)}))

(def ^:private sun-spec
  {:sun/radius 0.72
   :sun/color "#fde68a"
   :sun/emissive "#f59e0b"
   :sun/emissive-intensity 1.65
   :sun/light-intensity 2.4
   :sun/light-color "#fff3c4"})

(defn- normalize-params
  [params]
  (let [{:orrery/keys [orbit-speed planet-distance
                       axial-tilt-deg show-orbits?]}
        (merge defaults params)
        spd (double (or orbit-speed (:orrery/orbit-speed defaults)))
        dst (double (or planet-distance (:orrery/planet-distance defaults)))
        tlt (double (or axial-tilt-deg (:orrery/axial-tilt-deg defaults)))]
    {:orrery/orbit-speed (m/clamp spd 0.0 5.0)
     :orrery/planet-distance (m/clamp dst 1.5 8.0)
     :orrery/axial-tilt-deg (m/clamp tlt -90.0 90.0)
     :orrery/show-orbits? (boolean show-orbits?)}))

(defn- planet-spec
  [safe-dist]
  {:planet/radius 0.42
   :planet/distance safe-dist
   :planet/color "#38bdf8"
   :planet/ring-radius 0.76
   :planet/ring-tube 0.045
   :planet/ring-color "#fcd34d"})

(defn- outer-planet-spec
  [safe-dist]
  {:planet/distance (* 1.55 safe-dist)
   :planet/radius 0.34
   :planet/color "#67e8f9"
   :planet/ring-radius 0.56
   :planet/ring-tube 0.025
   :planet/ring-color "#a5f3fc"
   :planet/tilt-rad (m/deg->rad 12.0)})

(defn- moon-spec
  [safe-dist inclined?]
  {:moon/radius 0.14
   :moon/distance (+ 1.05 (* 0.08 safe-dist))
   :moon/color "#e2e8f0"
   :moon/orbit-inclination-rad (if inclined? 0.35 0.0)})

(defn scene-spec
  "Returns a pure, inspectable EDN map describing the nested Solar Orrery."
  [params]
  (let [{:orrery/keys [planet-distance axial-tilt-deg]
         :as clean} (normalize-params params)
        sol (:lesson/solution params)
        inclined? (= sol :l02-ex1-inclined-moon)
        outer? (= sol :l02-ex2-outer-ice-giant)]
    (cond-> (assoc clean
                   :orrery/axial-tilt-rad (m/deg->rad axial-tilt-deg)
                   :orrery/sun sun-spec
                   :orrery/planet (planet-spec planet-distance)
                   :orrery/moon (moon-spec planet-distance inclined?))
      outer? (assoc :orrery/outer-planet
                    (outer-planet-spec planet-distance)))))
