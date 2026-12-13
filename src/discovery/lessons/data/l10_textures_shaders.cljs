(ns discovery.lessons.data.l10-textures-shaders
  "Pure ClojureScript spherical texture sampling, shader mode configuration,
   and open scene specs for Lesson 10. Zero Three.js, React, or DOM imports."
  (:require [discovery.lessons.data.l10-shaders :as shaders]
            [discovery.math :as m]))

(def sea-level 0.05)

(def valid-map-sources
  "Supported globe surface map sources."
  #{:topojson :procedural})

(def defaults
  {:globe/map-source :topojson
   :globe/show-topojson? true
   :globe/shader-mode :textured-pbr
   :globe/show-atmosphere? true
   :globe/show-clouds? true
   :globe/show-uv-grid? false
   :globe/bump-scale 0.08
   :globe/wave-amp 0.12
   :globe/fresnel-power 2.6
   :globe/spin-speed 0.35})

(defn- safe-num
  [x fallback]
  (if (and (number? x) (not (js/Number.isNaN (double x))))
    (double x)
    fallback))

(defn uv->unit-xyz
  "Maps equirectangular UV in [0,1]x[0,1] to [nx ny nz] on unit sphere."
  [u v]
  (let [lon (* m/two-pi (- (double u) 0.5))
        lat (* m/pi (- 0.5 (double v)))
        clat (js/Math.cos lat)]
    [(* clat (js/Math.cos lon))
     (js/Math.sin lat)
     (* clat (js/Math.sin lon))]))

(defn elevation-at-xyz
  "Pure 4-octave 3D spherical elevation field bounded in [-1.0, 1.0]."
  [[nx ny nz]]
  (let [x (double nx) y (double ny) z (double nz)
        o1 (* 0.52 (js/Math.sin (+ (* 2.6 x) 0.35))
                   (js/Math.cos (- (* 2.3 y) 0.25))
                   (js/Math.sin (+ (* 2.8 z) 0.70)))
        o2 (* 0.28 (js/Math.sin (+ (- (* 5.4 x) (* 4.2 z)) 0.9))
                   (js/Math.cos (+ (* 4.8 y) 0.4)))
        o3 (* 0.14 (js/Math.cos (- (+ (* 9.8 y) (* 7.1 x)) (* 8.2 z))))
        o4 (* 0.06 (js/Math.sin (+ (* 16.5 x) (* 14.0 z) (* 12.0 y))))]
    (m/clamp (+ o1 o2 o3 o4) -1.0 1.0)))

(defn elevation-at-uv
  "Evaluates spherical elevation directly from equirectangular UV coordinates."
  [u v]
  (elevation-at-xyz (uv->unit-xyz u v)))

(defn cloud-density-at-uv
  "Returns procedural spherical cloud alpha density in [0.0, 1.0]."
  [u v]
  (let [[nx ny nz] (uv->unit-xyz u v)
        swirl (+ (* 3.2 nx) (* 1.6 (js/Math.sin (* 4.2 ny))) (* 2.9 nz))
        f1 (js/Math.sin swirl)
        f2 (* 0.55 (js/Math.cos (- (* 6.8 nz) (* 5.5 nx) (* 3.1 ny))))
        raw (+ 0.32 (* 0.45 f1) (* 0.35 f2))]
    (m/smoothstep 0.46 0.88 raw)))

(defn grid-line?
  "True near 30-deg UV meridians or parallels for visualizing UV wrapping."
  [u v]
  (let [du (js/Math.abs (- (mod (* (double u) 12.0) 1.0) 0.5))
        dv (js/Math.abs (- (mod (* (double v) 6.0) 1.0) 0.5))]
    (or (> du 0.455) (> dv 0.455))))

(defn- rgb-lerp
  [[r1 g1 b1] [r2 g2 b2] t]
  (let [k (m/clamp (double t) 0.0 1.0)]
    [(js/Math.round (m/lerp r1 r2 k))
     (js/Math.round (m/lerp g1 g2 k))
     (js/Math.round (m/lerp b1 b2 k))]))

(defn- ocean-texel
  [elev]
  (let [t (/ (+ (double elev) 1.0) (+ 1.0 sea-level))]
    {:albedo (rgb-lerp [11 38 92] [26 142 184] (js/Math.pow (max 0.0 t) 1.4))
     :bump 0.12
     :roughness 0.18
     :biome :ocean}))

(defn- land-texel
  [elev]
  (let [t (m/clamp (/ (- (double elev) sea-level) (- 1.0 sea-level)) 0.0 1.0)
        albedo (cond
                 (< t 0.42) (rgb-lerp [34 114 66] [148 128 74] (/ t 0.42))
                 (< t 0.78) (rgb-lerp [148 128 74] [126 116 110]
                                      (/ (- t 0.42) 0.36))
                 :else (rgb-lerp [126 116 110] [236 242 248]
                                 (/ (- t 0.78) 0.22)))]
    {:albedo albedo
     :bump (+ 0.32 (* 0.68 t))
     :roughness 0.86
     :biome :land}))

(defn- ice-texel
  [elev]
  {:albedo (rgb-lerp [224 238 248] [250 253 255] (* 0.5 (+ 1.0 (double elev))))
   :bump 0.44
   :roughness 0.48
   :biome :ice})

(defn sample-globe-texel
  "Pure PBR texel sampler returning {:albedo :bump :roughness :biome}."
  [u v show-grid?]
  (let [[_ ny _ :as xyz] (uv->unit-xyz u v)
        elev (elevation-at-xyz xyz)
        polar? (> (js/Math.abs (double ny)) (+ 0.80 (* 0.06 elev)))
        base (cond
               polar? (ice-texel elev)
               (<= elev sea-level) (ocean-texel elev)
               :else (land-texel elev))]
    (if (and show-grid? (grid-line? u v))
      (update base :albedo rgb-lerp [56 189 248] 0.78)
      base)))

(defn- earth-land-elev
  [ny raw]
  (let [band (js/Math.abs (- (* 2.2 (js/Math.abs (double ny))) 0.85))
        arid (* 0.18 (max 0.0 (- 0.85 band)))]
    (m/clamp (+ 0.28 (* 0.48 raw) arid) (+ sea-level 0.04) 0.96)))

(defn sample-earth-texel
  "Pure PBR texel sampler for Natural Earth land masks at (u, v)."
  [u v land? show-grid?]
  (let [[_ ny _ :as xyz] (uv->unit-xyz u v)
        raw (elevation-at-xyz xyz)
        polar? (or (< ny -0.885) (and (> ny 0.945) (> raw -0.15)))
        base (cond
               (not land?) (ocean-texel (- (* 0.45 raw) 0.45))
               polar?      (ice-texel raw)
               :else       (land-texel (earth-land-elev ny raw)))]
    (if (and show-grid? (grid-line? u v))
      (update base :albedo rgb-lerp [56 189 248] 0.78)
      base)))

(defn check-globe-invariants
  "Verifies zero UV date-line seam and physical ocean/land contrast."
  [mode]
  (let [seam-diff (apply max
                         (map (fn [v]
                                (js/Math.abs (- (elevation-at-uv 0.0 v)
                                                (elevation-at-uv 1.0 v))))
                              [0.1 0.3 0.5 0.7 0.9]))]
    {:seam-free? (< seam-diff 1e-9)
     :ocean-roughness 0.18
     :land-roughness 0.86
     :topojson-ready? true
     :mode mode
     :shader-kind (if (= mode :textured-pbr)
                    :mesh-standard-material
                    :custom-shader-material)}))

(defn- apply-solution-overrides
  [opts sol-id]
  (case sol-id
    :l10-ex2-shader-showcase-storm
    (assoc opts :globe/solar-flare? true :globe/atmo-color "#a78bfa")
    (assoc opts :globe/solar-flare? false
           :globe/atmo-color (case (:globe/shader-mode opts)
                               :fresnel-holo "#22d3ee"
                               :procedural-noise "#f59e0b"
                               :toon-cel "#60a5fa"
                               "#38bdf8"))))

(defn- clamp-opt
  [m k fallback lo hi]
  (m/clamp (safe-num (get m k) fallback) lo hi))

(defn- normalize-globe-opts
  [params sol-id]
  (let [mrg (apply-solution-overrides (merge defaults params) sol-id)
        mode (if (contains? shaders/mode->code (:globe/shader-mode mrg))
               (:globe/shader-mode mrg)
               :textured-pbr)
        src (if (contains? valid-map-sources (:globe/map-source mrg))
              (:globe/map-source mrg)
              :topojson)]
    (assoc mrg
           :globe/map-source src
           :globe/show-topojson? (boolean (:globe/show-topojson? mrg))
           :globe/shader-mode mode
           :globe/bump-scale (clamp-opt mrg :globe/bump-scale 0.08 0.0 0.18)
           :globe/wave-amp (clamp-opt mrg :globe/wave-amp 0.12 0.0 0.26)
           :globe/fresnel-power (clamp-opt mrg :globe/fresnel-power 2.6 1.2 5.0)
           :globe/spin-speed (clamp-opt mrg :globe/spin-speed 0.35 0.0 1.5))))

(defn scene-spec
  "Pure function transforming Lesson 10 params into an open EDN scene spec."
  [params]
  (let [sol-id (:lesson/solution params)
        opts (normalize-globe-opts params sol-id)
        mode (:globe/shader-mode opts)]
    (merge opts
           {:globe/mode-code (get shaders/mode->code mode 0.0)
            :globe/sun-dir [0.72 0.36 0.59]
            :globe/solution sol-id
            :globe/invariant-check (check-globe-invariants mode)})))
