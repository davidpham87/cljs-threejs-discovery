(ns discovery.lessons.data.l07-procedural-instancing
  "Pure ClojureScript data generator for Lesson 7:
   2D LatheGeometry profiles (radius >= 0) and crystalline shard swarm math.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:vessel/profile :amphora
   :vessel/segments 32
   :swarm/count 180
   :swarm/orbit-radius 3.2})

(def profiles
  "2D [radius height] profile curves for LatheGeometry (every radius >= 0)."
  {:amphora
   [[0.00 0.00] [0.54 0.00] [0.58 0.12] [0.42 0.28] [0.80 0.78]
    [0.96 1.32] [0.80 1.80] [0.42 2.18] [0.36 2.48] [0.56 2.74]
    [0.62 2.84] [0.52 2.86] [0.32 2.50] [0.28 2.16] [0.00 1.94]]

   :chalice
   [[0.00 0.00] [0.74 0.00] [0.76 0.10] [0.34 0.24] [0.18 0.56]
    [0.16 1.04] [0.30 1.26] [0.92 1.72] [1.14 2.34] [1.18 2.52]
    [1.06 2.52] [0.96 2.24] [0.74 1.74] [0.22 1.36] [0.00 1.30]]

   :spindle
   [[0.00 0.00] [0.44 0.00] [0.56 0.18] [1.06 0.96] [0.66 1.48]
    [0.94 1.94] [0.48 2.46] [0.20 2.84] [0.05 2.96] [0.00 2.96]]

   :goblet
   [[0.00 0.00] [0.78 0.00] [0.80 0.08] [0.46 0.16] [0.18 0.28]
    [0.10 0.48] [0.09 0.92] [0.11 1.30] [0.22 1.48] [0.68 1.72]
    [0.98 2.16] [1.06 2.60] [1.02 2.86] [0.94 2.88] [0.90 2.58]
    [0.78 2.16] [0.48 1.76] [0.16 1.56] [0.00 1.52]]})

(defn vessel-profile-points
  "Returns the validated 2D [r y] profile vector for profile-key."
  [profile-key]
  (get profiles profile-key (:amphora profiles)))

(defn shard-color
  "Computes normalized [r g b] floats for shard idx out of count."
  [idx count]
  (let [n (max 1 (int count))
        u (/ (double idx) (double n))
        hue (mod (+ 0.50 (* 0.36 u)) 1.0)
        lightness (+ 0.54 (* 0.14 (js/Math.sin (* u m/two-pi 3.0))))]
    (m/hsl->rgb hue 0.84 lightness)))

(defn animated-shard-color
  "Computes time-varying [r g b] floats cycling hue and lightness."
  [idx count elapsed]
  (let [n (max 1 (int count))
        i (double idx)
        t (double elapsed)
        hue (mod (+ (/ i (double n)) (* 0.14 t)) 1.0)
        light (+ 0.50 (* 0.16 (js/Math.sin (+ (* 2.6 t) (* 0.35 i)))))]
    (m/hsl->rgb hue 0.86 light)))

(defn shard-seed
  "Computes deterministic orbital seed parameters for shard idx."
  [idx count orbit-radius]
  (let [n (max 1 (int count))
        i (double idx)
        u (/ i (double n))]
    {:seed/azimuth0 (* i 2.399963229728653)
     :seed/radius (+ (double orbit-radius) (* 0.34 (js/Math.sin (* i 1.73))))
     :seed/y-base (+ 1.35 (* 1.15 (- (* 2.0 u) 1.0)))
     :seed/bob-amp (+ 0.14 (* 0.16 (js/Math.cos (* i 2.1))))
     :seed/speed (+ 0.32 (* 0.28 (js/Math.sin (+ (* i 0.7) 1.0))))
     :seed/phase (* i 0.61803398875)
     :seed/scale (+ 0.65 (* 0.35 (+ 1.0 (js/Math.sin (* i 3.1)))))}))

(defn shard-transform
  "Computes pure {:shard/position :shard/rotation :shard/scale} at elapsed."
  [idx count orbit-radius elapsed]
  (let [{:seed/keys [azimuth0 radius y-base bob-amp speed phase scale]}
        (shard-seed idx count orbit-radius)
        t (double elapsed)
        az (+ azimuth0 (* speed t))
        x (* radius (js/Math.cos az))
        z (* radius (js/Math.sin az))
        y (+ y-base (* bob-amp (js/Math.sin (+ phase (* t 1.4)))))
        rx (+ phase (* t 1.2))
        ry (+ az (* t 0.8))
        rz (* 0.5 (js/Math.sin (+ phase t)))]
    {:shard/position [x y z]
     :shard/rotation [rx ry rz]
     :shard/scale [scale (* 1.45 scale) scale]}))

(defn scene-spec
  "Returns pure EDN spec for Lesson 7 vessel and instanced shard swarm."
  [params]
  (let [{:vessel/keys [profile segments]
         :swarm/keys [count orbit-radius]} (merge defaults params)
        prof (if (contains? profiles profile) profile :amphora)
        segs (int (m/clamp segments 8 48))
        cnt (int (m/clamp count 40 320))
        rad (double (m/clamp orbit-radius 2.2 4.8))
        pts (vessel-profile-points prof)]
    {:vessel/profile prof
     :vessel/segments segs
     :vessel/points pts
     :swarm/count cnt
     :swarm/orbit-radius rad
     :swarm/animate-colors? (= (:lesson/solution params)
                               :l07-ex2-animated-colors)
     :swarm/sample-shards (mapv #(shard-transform % cnt rad 0.0)
                                (range (min 5 cnt)))}))
