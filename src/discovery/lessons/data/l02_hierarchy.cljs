(ns discovery.lessons.data.l02-hierarchy
  "Pure ClojureScript data and orbital kinematics for Lesson 2: Transforms & Scene Graph Hierarchy.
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

(defn orrery-angles
  "Returns a pure map of orbital and axial rotation angles at elapsed time."
  [elapsed params]
  (let [speed (double (or (:orrery/orbit-speed params)
                          (:orbit-speed params)
                          (:orrery/orbit-speed defaults)))]
    {:orrery/planet-orbit-angle (planet-orbit-angle elapsed speed)
     :orrery/planet-spin-angle (planet-spin-angle elapsed speed)
     :orrery/moon-orbit-angle (moon-orbit-angle elapsed speed)}))

(defn scene-spec
  "Returns a pure, inspectable EDN map describing the nested Solar Orrery."
  [params]
  (let [{:orrery/keys [orbit-speed planet-distance axial-tilt-deg show-orbits?]}
        (merge defaults params)
        safe-speed (m/clamp (double (or orbit-speed (:orrery/orbit-speed defaults))) 0.0 5.0)
        safe-dist (m/clamp (double (or planet-distance (:orrery/planet-distance defaults))) 1.5 8.0)
        safe-tilt (m/clamp (double (or axial-tilt-deg (:orrery/axial-tilt-deg defaults))) -90.0 90.0)
        moon-dist (+ 1.05 (* 0.08 safe-dist))]
    {:orrery/orbit-speed safe-speed
     :orrery/planet-distance safe-dist
     :orrery/axial-tilt-deg safe-tilt
     :orrery/axial-tilt-rad (m/deg->rad safe-tilt)
     :orrery/show-orbits? (boolean show-orbits?)
     :orrery/sun {:sun/radius 0.72
                  :sun/color "#fde68a"
                  :sun/emissive "#f59e0b"
                  :sun/emissive-intensity 1.65
                  :sun/light-intensity 2.4
                  :sun/light-color "#fff3c4"}
     :orrery/planet {:planet/radius 0.42
                     :planet/distance safe-dist
                     :planet/color "#38bdf8"
                     :planet/ring-radius 0.76
                     :planet/ring-tube 0.045
                     :planet/ring-color "#fcd34d"}
     :orrery/moon {:moon/radius 0.14
                   :moon/distance moon-dist
                   :moon/color "#e2e8f0"}}))
