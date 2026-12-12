(ns discovery.lessons.data.l03-motion
  "Pure ClojureScript kinematics for Lesson 3: Time & Motion.
   Zero Three.js, React, Reagent, r3f, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:wave/count 12
   :wave/speed 1.2
   :wave/amplitude 1.3
   :wave/phase-step 0.45})

(def ^:private rod-length 2.2)
(def ^:private pivot-y 1.6)
(def ^:private spacing 0.46)

(defn- clamp-count
  [n]
  (long (m/clamp (double (or n (:wave/count defaults))) 1.0 32.0)))

(defn pendulum-angle
  "Pure scalar angle (radians around X-axis) for pendulum idx at time elapsed."
  [idx elapsed speed amplitude phase-step]
  (let [max-angle (* 0.55 (double amplitude))
        phase (- (* (double elapsed) (double speed))
                 (* (double idx) (double phase-step)))]
    (* max-angle (js/Math.sin phase))))

(defn pendulum-pose
  "Computes pure kinematics and RGB color for pendulum idx of count at time elapsed.
   Accepts either namespaced (:wave/speed ...) or unqualified (:speed ...) keys."
  [idx count elapsed {:keys [speed amplitude phase-step] :as opts}]
  (let [cnt (clamp-count count)
        spd (double (or (:wave/speed opts) speed (:wave/speed defaults)))
        amp (double (or (:wave/amplitude opts) amplitude (:wave/amplitude defaults)))
        pstep (double (or (:wave/phase-step opts) phase-step (:wave/phase-step defaults)))
        half-span (* 0.5 (dec cnt) spacing)
        x (- (* (double idx) spacing) half-span)
        angle (pendulum-angle idx elapsed spd amp pstep)
        bob-y (+ pivot-y (* (- rod-length) (js/Math.cos angle)))
        bob-z (* (- rod-length) (js/Math.sin angle))
        rgb (m/hsl->rgb (/ (double idx) (double cnt)) 0.82 0.62)]
    {:pose/idx idx
     :pose/x x
     :pose/y pivot-y
     :pose/angle angle
     :pose/bob-pos [x bob-y bob-z]
     :pose/color rgb}))

(defn rgb->hex
  "Formats [r g b] floats in [0.0, 1.0] as a #rrggbb hex string."
  [[r g b]]
  (let [ch->hex (fn [c]
                  (let [v (long (js/Math.round (* 255.0 (m/clamp (double c) 0.0 1.0))))
                        s (.toString v 16)]
                    (if (< (count s) 2) (str "0" s) s)))]
    (str "#" (ch->hex r) (ch->hex g) (ch->hex b))))

(defn scene-spec
  "Returns a pure, inspectable EDN map describing the pendulum wave sculpture."
  [params]
  (let [{:wave/keys [count speed amplitude phase-step]} (merge defaults params)
        cnt (clamp-count count)
        safe-speed (m/clamp (double (or speed (:wave/speed defaults))) 0.0 5.0)
        safe-amp (m/clamp (double (or amplitude (:wave/amplitude defaults))) 0.0 3.0)
        safe-step (m/clamp (double (or phase-step (:wave/phase-step defaults))) 0.0 2.0)
        span (* (max 1 (dec cnt)) spacing)
        bar-width (+ span 1.0)
        pendulums (mapv (fn [idx]
                          (let [pose (pendulum-pose idx cnt 0.0
                                                    {:wave/speed safe-speed
                                                     :wave/amplitude safe-amp
                                                     :wave/phase-step safe-step})]
                            (assoc pose :pose/hex (rgb->hex (:pose/color pose)))))
                        (range cnt))]
    {:wave/count cnt
     :wave/speed safe-speed
     :wave/amplitude safe-amp
     :wave/phase-step safe-step
     :wave/rod-length rod-length
     :wave/pivot-y pivot-y
     :wave/spacing spacing
     :wave/bar-width bar-width
     :wave/pendulums pendulums}))
