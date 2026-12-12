(ns discovery.lessons.data.l08-cyber-pavilion
  "Pure ClojureScript data model, palettes, and generalized tunnel ring math
   for Lesson 8: Capstone Neon Cyber-Pavilion.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:pavilion/ring-count 12
   :pavilion/speed 1.0
   :pavilion/palette :synthwave
   :pavilion/core-facets 1})

(def palettes
  {:synthwave {:palette/ring-a [1.0 0.08 0.58]
               :palette/ring-b [0.10 0.82 1.0]
               :palette/spot-a "#ff1493"
               :palette/spot-b "#22d3ee"
               :palette/core-color "#f472b6"
               :palette/core-emissive "#7c3aed"
               :palette/halo-color "#38bdf8"
               :palette/grid-line "#38bdf8"
               :palette/grid-glow "#ec4899"
               :palette/floor-bg "#060611"}

   :emerald   {:palette/ring-a [0.06 0.92 0.56]
               :palette/ring-b [0.18 0.72 0.96]
               :palette/spot-a "#10b981"
               :palette/spot-b "#38bdf8"
               :palette/core-color "#6ee7b7"
               :palette/core-emissive "#059669"
               :palette/halo-color "#34d399"
               :palette/grid-line "#10b981"
               :palette/grid-glow "#22d3ee"
               :palette/floor-bg "#040d0a"}

   :solar     {:palette/ring-a [1.0 0.44 0.08]
               :palette/ring-b [1.0 0.84 0.18]
               :palette/spot-a "#f97316"
               :palette/spot-b "#facc15"
               :palette/core-color "#fdba74"
               :palette/core-emissive "#ea580c"
               :palette/halo-color "#fbbf24"
               :palette/grid-line "#f59e0b"
               :palette/grid-glow "#ef4444"
               :palette/floor-bg "#0e0804"}

   :bioluminescent {:palette/ring-a [0.04 0.96 0.88]
                    :palette/ring-b [0.45 0.25 1.0]
                    :palette/spot-a "#06b6d4"
                    :palette/spot-b "#8b5cf6"
                    :palette/core-color "#67e8f9"
                    :palette/core-emissive "#0284c7"
                    :palette/halo-color "#a78bfa"
                    :palette/grid-line "#22d3ee"
                    :palette/grid-glow "#6366f1"
                    :palette/floor-bg "#020814"}})

(def ^:private ring-spacing 3.2)
(def ^:private tunnel-velocity 2.2)

(defn resolve-palette
  "Returns palette map for palette-key, defaulting to :synthwave."
  [palette-key]
  (get palettes palette-key (:synthwave palettes)))

(defn ring-z
  "Generalized tunnel Z position for ring idx out of count at elapsed."
  [idx count elapsed]
  (let [n (max 1 (int count))
        span (* (double n) ring-spacing)
        half-span (* 0.5 span)
        offset (* (- (double idx) (* 0.5 (double (dec n)))) ring-spacing)
        raw-z (+ offset (* (double elapsed) tunnel-velocity))]
    (- (mod (+ raw-z half-span) span) half-span)))

(defn ring-scale
  "Generalized perspective scale for ring at z within count rings."
  ([z count]
   (ring-scale z count false))
  ([z count pulse-aperture?]
   (let [n (max 1 (int count))
         half-span (max 1.0 (* 0.5 (double n) ring-spacing))
         norm-dist (m/clamp (/ (js/Math.abs (double z)) half-span) 0.0 1.0)
         base-sc (- 1.15 (* 0.45 norm-dist))
         flare (if pulse-aperture?
                 (* 0.36 (- 1.0 (m/smoothstep 0.0 0.35 norm-dist)))
                 0.0)]
     (m/clamp (+ base-sc flare) 0.35 1.55))))

(defn ring-emissive-boost
  "Brightness multiplier in [0.18, 1.0] fading smoothly near tunnel ends."
  [z count]
  (let [n (max 1 (int count))
        half-span (max 1.0 (* 0.5 (double n) ring-spacing))
        norm-dist (m/clamp (/ (js/Math.abs (double z)) half-span) 0.0 1.0)
        fade (- 1.0 (m/smoothstep 0.50 1.0 norm-dist))]
    (+ 0.18 (* 0.82 fade))))

(defn ring-frame
  "Pure generalized ring state {:ring/z :ring/scale :ring/emissive}."
  ([idx count elapsed palette]
   (ring-frame idx count elapsed palette false))
  ([idx count elapsed palette pulse-aperture?]
   (let [n (max 1 (int count))
         z (ring-z idx n elapsed)
         sc (ring-scale z n pulse-aperture?)
         boost (ring-emissive-boost z n)
         pal (resolve-palette palette)
         [r0 g0 b0] (if (even? idx)
                      (:palette/ring-a pal)
                      (:palette/ring-b pal))]
     {:ring/z z
      :ring/scale sc
      :ring/emissive [(* r0 boost) (* g0 boost) (* b0 boost)]})))

(defn scene-spec
  "Returns a pure EDN description of the Lesson 8 Cyber-Pavilion."
  [params]
  (let [{:pavilion/keys [ring-count speed palette core-facets]}
        (merge defaults params)
        cnt (int (m/clamp ring-count 6 18))
        spd (double (m/clamp speed 0.2 2.5))
        pal-key (if (contains? palettes palette) palette :synthwave)
        facets (int (m/clamp core-facets 0 2))
        pulse? (= (:lesson/solution params) :l08-ex2-pulse-aperture)]
    {:pavilion/ring-count cnt
     :pavilion/speed spd
     :pavilion/palette pal-key
     :pavilion/core-facets facets
     :pavilion/pulse-aperture? pulse?
     :pavilion/palette-spec (resolve-palette pal-key)
     :pavilion/rings (mapv #(ring-frame % cnt 0.0 pal-key pulse?)
                           (range cnt))}))
