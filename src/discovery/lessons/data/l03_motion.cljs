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
  "Pure scalar angle (radians around X-axis) for pendulum idx at elapsed."
  [idx elapsed speed amplitude phase-step]
  (let [max-angle (* 0.55 (double amplitude))
        phase (- (* (double elapsed) (double speed))
                 (* (double idx) (double phase-step)))]
    (* max-angle (js/Math.sin phase))))

(defn pendulum-z-angle
  "Pure scalar Z-axis angle (radians) for 2D Lissajous pendulum swing."
  [idx elapsed speed amplitude phase-step]
  (* 0.42 (double amplitude)
     (js/Math.cos (+ (* (double elapsed) (double speed) 1.5)
                     (* (double idx) (double phase-step))))))

(defn- opt-val
  [opts ns-k plain-k default-k]
  (double (or (get opts ns-k) (get opts plain-k) (get defaults default-k))))

(defn pendulum-pose
  "Computes pure kinematics and RGB color for pendulum idx of count.
   Accepts namespaced (:wave/*) or unqualified (:speed ...) keys."
  [idx count elapsed opts]
  (let [cnt (clamp-count count)
        spd (opt-val opts :wave/speed :speed :wave/speed)
        amp (opt-val opts :wave/amplitude :amplitude :wave/amplitude)
        stp (opt-val opts :wave/phase-step :phase-step :wave/phase-step)
        x (- (* (double idx) spacing) (* 0.5 (dec cnt) spacing))
        angle (pendulum-angle idx elapsed spd amp stp)
        bob-y (+ pivot-y (* (- rod-length) (js/Math.cos angle)))
        bob-z (* (- rod-length) (js/Math.sin angle))
        rgb (m/hsl->rgb (/ (double idx) (double cnt)) 0.82 0.62)]
    {:pose/idx idx
     :pose/x x
     :pose/y pivot-y
     :pose/angle angle
     :pose/bob-pos [x bob-y bob-z]
     :pose/color rgb}))

(defn- channel->hex
  [c]
  (let [scaled (* 255.0 (m/clamp (double c) 0.0 1.0))
        s (.toString (long (js/Math.round scaled)) 16)]
    (if (< (count s) 2) (str "0" s) s)))

(defn rgb->hex
  "Formats [r g b] floats in [0.0, 1.0] as a #rrggbb hex string."
  [[r g b]]
  (str "#" (channel->hex r) (channel->hex g) (channel->hex b)))

(defn- normalize-wave-params
  [params]
  (let [{:wave/keys [count speed amplitude phase-step]}
        (merge defaults params)
        spd (double (or speed (:wave/speed defaults)))
        amp (double (or amplitude (:wave/amplitude defaults)))
        stp (double (or phase-step (:wave/phase-step defaults)))]
    {:wave/count (clamp-count count)
     :wave/speed (m/clamp spd 0.0 5.0)
     :wave/amplitude (m/clamp amp 0.0 3.0)
     :wave/phase-step (m/clamp stp 0.0 2.0)}))

(defn- build-pendulum
  [cnt safe-speed safe-amp safe-step idx]
  (let [pose (pendulum-pose idx cnt 0.0
                            {:wave/speed safe-speed
                             :wave/amplitude safe-amp
                             :wave/phase-step safe-step})]
    (assoc pose :pose/hex (rgb->hex (:pose/color pose)))))

(defn scene-spec
  "Returns a pure, inspectable EDN map for the pendulum wave sculpture."
  [params]
  (let [{:wave/keys [count speed amplitude phase-step]
         :as clean} (normalize-wave-params params)
        sol (:lesson/solution params)
        span (* (max 1 (dec count)) spacing)]
    (assoc clean
           :wave/rod-length rod-length
           :wave/pivot-y pivot-y
           :wave/spacing spacing
           :wave/bar-width (+ span 1.0)
           :wave/lissajous? (= sol :l03-ex1-lissajous)
           :wave/smooth-pause? (= sol :l03-ex2-smooth-pause)
           :wave/pendulums (mapv #(build-pendulum count speed amplitude
                                                  phase-step %)
                                 (range count)))))
