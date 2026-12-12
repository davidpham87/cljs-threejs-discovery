(ns discovery.math
  "Pure ClojureScript math helpers for 3D geometry, damping, and color conversion.
   Zero Three.js, React, Reagent, or DOM imports.")

(def pi js/Math.PI)
(def two-pi (* 2.0 js/Math.PI))
(def half-pi (* 0.5 js/Math.PI))
(def quarter-pi (* 0.25 js/Math.PI))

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
  (lerp current target (- 1.0 (js/Math.exp (* (- lambda) dt)))))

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
  (let [sin-polar (js/Math.sin polar-rad)]
    [(* radius sin-polar (js/Math.sin azimuth-rad))
     (* radius (js/Math.cos polar-rad))
     (* radius sin-polar (js/Math.cos azimuth-rad))]))

(defn- hue->channel
  [p q t]
  (let [t' (mod t 1.0)]
    (cond
      (< t' (/ 1.0 6.0)) (+ p (* (- q p) 6.0 t'))
      (< t' 0.5)         q
      (< t' (/ 2.0 3.0)) (+ p (* (- q p) (- (/ 2.0 3.0) t') 6.0))
      :else              p)))

(defn hsl->rgb
  "Converts HSL floats (h, s, l in [0.0, 1.0]) to [r g b] floats in [0.0, 1.0]."
  [h s l]
  (let [h' (mod h 1.0)
        s' (clamp s 0.0 1.0)
        l' (clamp l 0.0 1.0)]
    (if (zero? s')
      [l' l' l']
      (let [q (if (< l' 0.5)
                (* l' (+ 1.0 s'))
                (- (+ l' s') (* l' s')))
            p (- (* 2.0 l') q)]
        [(hue->channel p q (+ h' (/ 1.0 3.0)))
         (hue->channel p q h')
         (hue->channel p q (- h' (/ 1.0 3.0)))]))))
