(ns discovery.math
  "Pure cross-platform (.cljc) math helpers for geometry, damping, and color.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(def pi p/pi)
(def two-pi p/two-pi)
(def half-pi p/half-pi)
(def quarter-pi p/quarter-pi)

(defn clamp
  "Clamps x into the inclusive range [lo, hi]."
  [x lo hi]
  (max lo (min hi x)))

(defn lerp
  "Linearly interpolates between a and b at fraction t."
  [a b t]
  (+ a (* (- b a) t)))

(defn damp
  "Frame-rate-independent exponential smoothing toward target."
  [current target lambda dt]
  (lerp current target (- 1.0 (p/exp (* (- lambda) dt)))))

(defn smoothstep
  "Hermite interpolation between 0 and 1 as x moves from edge0 to edge1."
  [edge0 edge1 x]
  (let [span (- edge1 edge0)]
    (if (zero? span)
      (if (< x edge0) 0.0 1.0)
      (let [t (clamp (/ (- x edge0) span) 0.0 1.0)]
        (* t t (- 3.0 (* 2.0 t)))))))

(defn deg->rad
  "Converts degrees to radians."
  [deg]
  (* deg (/ pi 180.0)))

(defn spherical->cartesian
  "Converts Y-up Three.js spherical coordinates to Cartesian [x y z].
   x = r*sin(polar)*sin(az), y = r*cos(polar), z = r*sin(polar)*cos(az)."
  [radius azimuth-rad polar-rad]
  (let [sin-polar (p/sin polar-rad)]
    [(* radius sin-polar (p/sin azimuth-rad))
     (* radius (p/cos polar-rad))
     (* radius sin-polar (p/cos azimuth-rad))]))

(defn hsl->rgb
  "Converts HSL floats (h, s, l in [0.0, 1.0]) to [r g b] floats in [0.0, 1.0]."
  [h s l]
  (color/hsl->rgb h s l))
