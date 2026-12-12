(ns discovery.lessons.solutions
  "Pure ClojureScript exercise solutions and live parameter presets for all 8
   discovery lessons. Zero Three.js, React, Reagent, r3f, or DOM imports.")

(def by-lesson
  "Ordered vector of exercise solutions keyed by :lesson/id."
  {:01-minimal-stage
   [{:solution/id :l01-ex1-dodecahedron
     :solution/lesson-id :01-minimal-stage
     :solution/exercise-index 0
     :solution/title "Add a fourth polyhedron (:dodecahedron)"
     :solution/summary
     (str "Adding :dodecahedron to shape-geometries maps the new keyword to "
          "Three.js's [:dodecahedronGeometry] without changing scene rendering "
          "code. Both the live stage and Controls options stay data-driven.")
     :solution/watch-for
     (str "The central violet mesh swaps into a 12-sided pentagonal "
          "dodecahedron while keeping the same grid, axes, and studio lights.")
     :solution/code
     (str ";; src/discovery/lessons/data/l01_stage.cljs\n"
          "(def shape-geometries\n"
          "  {:box          {:geometry/type :boxGeometry\n"
          "                  :geometry/args [1.3 1.3 1.3]}\n"
          "   :octahedron   {:geometry/type :octahedronGeometry\n"
          "                  :geometry/args [1.0 0]}\n"
          "   :torus-knot   {:geometry/type :torusKnotGeometry\n"
          "                  :geometry/args [0.72 0.24 128 24]}\n"
          "   :dodecahedron {:geometry/type :dodecahedronGeometry\n"
          "                  :geometry/args [0.95 0]}})")
     :solution/params {:stage/shape :dodecahedron
                       :stage/color "#a78bfa"}}

    {:solution/id :l01-ex2-rim-light
     :solution/lesson-id :01-minimal-stage
     :solution/exercise-index 1
     :solution/title "Add a rim-lit preset to :stage/light-mode"
     :solution/summary
     (str "Adding :rim-only to valid-light-modes and lights-by-mode places one "
          "cool directional lamp behind the mesh with zero front fill. "
          "Pairing it with a wider 65° lens sharpens silhouette depth.")
     :solution/watch-for
     (str "The torus-knot turns into a dark silhouette outlined by an "
          "ice-blue rim glow from behind under a wider 65° camera perspective.")
     :solution/code
     (str ";; src/discovery/lessons/data/l01_stage.cljs\n"
          "(def valid-light-modes\n"
          "  #{:studio :ambient-only :lights-off :rim-only})\n\n"
          "(def ^:private lights-by-mode\n"
          "  {...\n"
          "   :rim-only [{:light/kind :directional\n"
          "               :light/position [-3.2 2.4 -5.2]\n"
          "               :light/intensity 2.8\n"
          "               :light/color \"#bae6fd\"}]})")
     :solution/params {:stage/light-mode :rim-only
                       :stage/fov 65
                       :stage/shape :torus-knot}}

    {:solution/id :l01-ex3-physical-decay
     :solution/lesson-id :01-minimal-stage
     :solution/exercise-index 2
     :solution/title "Explore physical light decay (:decay 0 vs. 2)"
     :solution/summary
     (str "Two equal-intensity point lights sit equidistant from the white "
          "octahedron: cyan uses :decay 0 (constant brightness) while amber "
          "uses Three.js r170 physical :decay 2 (1/r^2 falloff).")
     :solution/watch-for
     (str "The cyan :decay 0 bulb at back-left lights the octahedron brightly, "
          "while the equally intense amber :decay 2 bulb at front-right dims.")
     :solution/code
     (str ";; data/l01_stage.cljs & scenes/l01_stage.cljs\n"
          "{:light/kind :point :light/position [-4.2 3.0 -4.2]\n"
          " :light/intensity 2.4 :light/decay 0 :light/color \"#38bdf8\"}\n"
          "{:light/kind :point :light/position [4.2 3.0 4.2]\n"
          " :light/intensity 2.4 :light/decay 2 :light/color \"#f59e0b\"}\n\n"
          "[:pointLight {:position position :intensity intensity\n"
          "              :decay (if (some? decay) decay 0) :color color}]")
     :solution/params {:stage/shape :octahedron
                       :stage/color "#e2e8f0"}}]

   :02-transforms-hierarchy
   [{:solution/id :l02-ex1-inclined-moon
     :solution/lesson-id :02-transforms-hierarchy
     :solution/exercise-index 0
     :solution/title "Inclined lunar orbit"
     :solution/summary
     (str "Wrapping moon-orbit-ref and its guide ring in a [:group {:rotation "
          "[0.35 0.0 0.0]}] inclines the Moon's orbit 0.35 rad relative to the "
          "planet's rings while still inheriting axial tilt.")
     :solution/watch-for
     (str "A bright cyan lunar orbit ring slices across the golden "
          "equatorial ring at a ~20° tilt as the Moon climbs above and below.")
     :solution/code
     (str ";; src/discovery/lessons/scenes/l02_hierarchy.cljs\n"
          "[:group {:rotation [inclination-rad 0.0 0.0]}\n"
          " (when show-orbits?\n"
          "   [:mesh {:rotation [m/half-pi 0.0 0.0]}\n"
          "    [:torusGeometry {:args [distance 0.009 8 48]}]\n"
          "    [:meshBasicMaterial {:color \"#38bdf8\"\n"
          "                         :transparent true :opacity 0.85}]])\n"
          " [:group {:ref moon-orbit-ref}\n"
          "  [:mesh {:position [distance 0.0 0.0]} ...]]]")
     :solution/params {:orrery/show-orbits? true}}

    {:solution/id :l02-ex2-outer-ice-giant
     :solution/lesson-id :02-transforms-hierarchy
     :solution/exercise-index 1
     :solution/title "Add an outer ice giant"
     :solution/summary
     (str "Adding a sibling [:group {:ref outer-orbit-ref}] around the Sun "
          "places a cyan ice giant at 1.55x planet-distance moving at 0.45x "
          "orbital velocity, modeling slower outer orbits via hierarchy.")
     :solution/watch-for
     (str "A pale-cyan ringed ice giant appears on an outer orbit ring at "
          "4.34 m, gliding around the Sun at less than half the inner speed.")
     :solution/code
     (str ";; data/l02_hierarchy.cljs & scenes/l02_hierarchy.cljs\n"
          "(defn outer-planet-orbit-angle [elapsed orbit-speed]\n"
          "  (* (double elapsed) (double orbit-speed) 0.45))\n\n"
          "[:group {:ref outer-orbit-ref}\n"
          " [:group {:position [(:planet/distance outer-planet) 0.0 0.0]}\n"
          "  [:group {:rotation [0.0 0.0 (:planet/tilt-rad outer-planet)]}\n"
          "   [:mesh [:sphereGeometry {:args [0.34 24 24]}]]\n"
          "   [:mesh {:rotation [m/half-pi 0.0 0.0]}\n"
          "    [:torusGeometry {:args [0.56 0.025 10 48]}]]]]]")
     :solution/params {:orrery/show-orbits? true
                       :orrery/planet-distance 2.8}}]

   :03-time-and-motion
   [{:solution/id :l03-ex1-lissajous
     :solution/lesson-id :03-time-and-motion
     :solution/exercise-index 0
     :solution/title "Lissajous 2D swing"
     :solution/summary
     (str "Computing a pure cosine Z-axis angle at 1.5x frequency beside the "
          "X-axis sine angle turns planar pendulum swings into 3D Lissajous "
          "ellipses with zero allocations inside useFrame.")
     :solution/watch-for
     (str "The rainbow pendulum bobs weave sideways as well as front-to-back, "
          "tracing 3D figure-eight and elliptical waves below the anchor bar.")
     :solution/code
     (str ";; data/l03_motion.cljs & scenes/l03_motion.cljs\n"
          "(defn pendulum-z-angle [idx elapsed speed amplitude phase-step]\n"
          "  (* 0.42 (double amplitude)\n"
          "     (js/Math.cos (+ (* (double elapsed) (double speed) 1.5)\n"
          "                     (* (double idx) (double phase-step))))))\n\n"
          "(r3f/set-rotation!\n"
          " pivot\n"
          " (data/pendulum-angle idx t speed amplitude phase-step)\n"
          " 0.0\n"
          " (data/pendulum-z-angle idx t speed amplitude phase-step))")
     :solution/params {:wave/count 12
                       :wave/amplitude 1.4}}

    {:solution/id :l03-ex2-smooth-pause
     :solution/lesson-id :03-time-and-motion
     :solution/exercise-index 1
     :solution/title "Smooth pause deceleration"
     :solution/summary
     (str "Damping a mutable time-scale ref toward 0.0 (paused) or 1.0 "
          "(active) with m/damp eases time progression smoothly instead of "
          "snapping motion abruptly when Pause toggles.")
     :solution/watch-for
     (str "The wave accelerates gently from stillness up to full speed, and "
          "clicking Pause makes pendulums coast smoothly to rest.")
     :solution/code
     (str ";; src/discovery/lessons/scenes/l03_motion.cljs\n"
          "(let [dt (min delta 0.05)\n"
          "      target-scale (if paused? 0.0 1.0)\n"
          "      next-scale (if smooth-pause?\n"
          "                   (m/damp (.-current time-scale-ref)\n"
          "                           target-scale 2.8 dt)\n"
          "                   target-scale)]\n"
          "  (set! (.-current time-scale-ref) next-scale)\n"
          "  (set! (.-current elapsed-ref)\n"
          "        (+ (.-current elapsed-ref) (* dt next-scale))))")
     :solution/params {:wave/speed 1.5}}]

   :04-lighting-pbr
   [{:solution/id :l04-ex1-shadow-acne
     :solution/lesson-id :04-lighting-pbr
     :solution/exercise-index 0
     :solution/title "Shadow resolution vs. acne"
     :solution/summary
     (str "Lowering shadow-mapSize from 1024 to 256 coarsens the spotlight's "
          "depth buffer into blocky pixels, while setting shadow-bias to 0.0 "
          "causes surfaces to self-shadow into striped moiré acne.")
     :solution/watch-for
     (str "Look closely at the ground disc and pedestal steps: the torus "
          "shadow edges turn blocky and dark stripe artifacts appear on faces.")
     :solution/code
     (str ";; data/l04_lighting.cljs & scenes/l04_lighting.cljs\n"
          "{:light/shadow-map-size 256\n"
          " :light/shadow-bias 0.0}\n\n"
          "^{:key (str shadow-map-size \"-\" shadow-bias)}\n"
          "[:spotLight {\"shadow-mapSize-width\" shadow-map-size\n"
          "             \"shadow-mapSize-height\" shadow-map-size\n"
          "             \"shadow-bias\" shadow-bias\n"
          "             :decay 0 :cast-shadow cast-shadow}]")
     :solution/params {:pbr/shadows? true
                       :pbr/light-angle-deg 35}}

    {:solution/id :l04-ex2-three-point-rim
     :solution/lesson-id :04-lighting-pbr
     :solution/exercise-index 1
     :solution/title "Three-point studio rig"
     :solution/summary
     (str "Placing a cool rim :pointLight at (+ angle 180°) via "
          "data/light-position with :decay 0 completes a three-point rig (warm "
          "key, soft fill, cool rim) that separates edges from the dark void.")
     :solution/watch-for
     (str "A glowing cyan orb appears behind the totem, carving an electric "
          "blue rim highlight on the brushed-gold sphere and chrome torus.")
     :solution/code
     (str ";; data/l04_lighting.cljs & scenes/l04_lighting.cljs\n"
          "(assoc spec :pbr/rim-light\n"
          "  {:light/position (light-position (+ safe-angle 180.0))\n"
          "   :light/intensity 2.6 :light/color \"#38bdf8\"\n"
          "   :light/orb-radius 0.13})\n\n"
          "[:pointLight {:position (:light/position rim-light)\n"
          "              :intensity (:light/intensity rim-light)\n"
          "              :decay 0 :color (:light/color rim-light)}]")
     :solution/params {:pbr/shadows? true
                       :pbr/metalness 0.85
                       :pbr/roughness 0.22}}]

   :05-interaction-damping
   [{:solution/id :l05-ex1-neighbor-ripple
     :solution/lesson-id :05-interaction-damping
     :solution/exercise-index 0
     :solution/title "Neighbor ripple activation"
     :solution/summary
     (str "Lifting active-ids into the parent tile-grid lets any active tile "
          "boost orthogonal neighbors at Manhattan distance 1 to half of "
          "lift-height via pure data/manhattan-distance and tile-target.")
     :solution/watch-for
     (str "The center tile rises to full height while its four cardinal "
          "neighbors rise halfway in a cross—click any tile to move it!")
     :solution/code
     (str ";; src/discovery/lessons/data/l05_interaction.cljs\n"
          "(defn manhattan-distance [r1 c1 r2 c2]\n"
          "  (+ (js/Math.abs (- r1 r2)) (js/Math.abs (- c1 c2))))\n\n"
          "(defn tile-target [{:keys [hovered? active? neighbor-active?]} p]\n"
          "  (let [lift (double (m/clamp (:tiles/lift-height p) 0.2 1.6))\n"
          "        nbr? (boolean (and (not active?) neighbor-active?))]\n"
          "    {:target/y (cond active? (+ base-y lift)\n"
          "                     nbr? (+ base-y (* 0.5 lift))\n"
          "                     hovered? (+ base-y (* 0.24 lift))\n"
          "                     :else base-y)}))")
     :solution/params {:tiles/grid-size 3
                       :tiles/lift-height 1.0}}

    {:solution/id :l05-ex2-velocity-glow
     :solution/lesson-id :05-interaction-damping
     :solution/exercise-index 1
     :solution/title "Velocity-linked emissive glow"
     :solution/summary
     (str "Measuring remaining vertical distance (- (:target/y target) next-y) "
          "inside useFrame modulates r3f/set-emissive-rgb! in place, flashing "
          "bright magenta during travel and cooling down as damping settles.")
     :solution/watch-for
     (str "Opposite corner tiles surge upward with a bright magenta kinetic "
          "flash that fades as they settle—click tiles to trigger new flashes!")
     :solution/code
     (str ";; data/l05_interaction.cljs & scenes/l05_interaction.cljs\n"
          "(defn velocity-emissive-rgb [delta-y]\n"
          "  (let [dy (js/Math.abs (double delta-y))\n"
          "        v  (m/clamp (* 2.8 dy) 0.0 1.0)]\n"
          "    [(* 1.6 v) (* 0.35 v) (* 1.25 v)]))\n\n"
          ";; Inside useFrame (zero-allocation scalar update):\n"
          "(let [dy (- (:target/y target) next-y)\n"
          "      v  (m/clamp (* 2.8 (js/Math.abs dy)) 0.0 1.0)]\n"
          "  (r3f/set-emissive-rgb! mesh (* 1.6 v) (* 0.35 v) (* 1.25 v)))")
     :solution/params {:tiles/grid-size 3
                       :tiles/damping 2.5
                       :tiles/lift-height 1.2}}]

   :06-data-artefact
   [{:solution/id :l06-ex1-architectural-fins
     :solution/lesson-id :06-data-artefact
     :solution/exercise-index 0
     :solution/title "Add architectural fins"
     :solution/summary
     (str "Emitting :part/kind :fin maps on alternating tiers in tower-parts "
          "and adding one :fin case branch in part->geometry adds radial fins "
          "without altering the turntable or material pipeline.")
     :solution/watch-for
     (str "Warm amber cantilevered fins protrude radially between alternating "
          "tiers—open EDN Inspector to inspect the new :part/kind :fin maps.")
     :solution/code
     (str ";; data/l06_data_artefact.cljs & scenes/l06_data_artefact.cljs\n"
          "(let [theta (+ angle (* (+ (double col-idx) 0.5) step))]\n"
          "  {:part/id (keyword (str \"fin-\" tier-idx \"-\" col-idx))\n"
          "   :part/kind :fin :part/tier tier-idx\n"
          "   :part/position [(* 1.18 tier-r (js/Math.sin theta)) slab-y\n"
          "                   (* 1.18 tier-r (js/Math.cos theta))]\n"
          "   :part/rotation [0.0 theta 0.0] :part/size [0.10 0.18 0.95]\n"
          "   :part/color \"#f59e0b\"})\n\n"
          "(case kind\n"
          "  :slab [:cylinderGeometry {:args size}]\n"
          "  :column [:boxGeometry {:args size}]\n"
          "  :fin [:boxGeometry {:args size}]\n"
          "  :crown [:torusGeometry {:args size}])")
     :solution/params {:tower/tiers 8
                       :tower/twist-deg 18
                       :tower/columns 4}}

    {:solution/id :l06-ex2-slab-invariant
     :solution/lesson-id :06-data-artefact
     :solution/exercise-index 1
     :solution/title "Pure structural invariant"
     :solution/summary
     (str "Because every tower element is pure EDN data, "
          "slabs-strictly-ascending? verifies monotonic tier elevation with a "
          "pure Clojure sequence predicate before WebGL mounts.")
     :solution/watch-for
     (str "All 8 verified floor slabs glow emerald-green in 3D, and the live "
          "report below confirms :invariant/slabs-strictly-ascending? true.")
     :solution/code
     (str ";; src/discovery/lessons/data/l06_data_artefact.cljs\n"
          "(defn slabs-strictly-ascending? [parts]\n"
          "  (let [ys (mapv (comp second :part/position)\n"
          "                 (filter #(= :slab (:part/kind %)) parts))]\n"
          "    (if (< (count ys) 2)\n"
          "      true\n"
          "      (every? true? (map < ys (rest ys))))))")
     :solution/params {:tower/tiers 8}}]

   :07-procedural-instancing
   [{:solution/id :l07-ex1-goblet-profile
     :solution/lesson-id :07-procedural-instancing
     :solution/exercise-index 0
     :solution/title "Design a flared goblet profile"
     :solution/summary
     (str "Adding a :goblet vector of [radius y] points (all radii >= 0) to "
          "profiles lets THREE.LatheGeometry revolve a slender-stemmed flared "
          "goblet without modifying scene rendering logic.")
     :solution/watch-for
     (str "The central vessel reshapes into a wide-footed, slender-stemmed "
          "goblet whose hollow interior gleams thanks to THREE/DoubleSide.")
     :solution/code
     (str ";; src/discovery/lessons/data/l07_procedural_instancing.cljs\n"
          ":goblet\n"
          "[[0.00 0.00] [0.78 0.00] [0.80 0.08] [0.46 0.16] [0.18 0.28]\n"
          " [0.10 0.48] [0.09 0.92] [0.11 1.30] [0.22 1.48] [0.68 1.72]\n"
          " [0.98 2.16] [1.06 2.60] [1.02 2.86] [0.94 2.88] [0.90 2.58]\n"
          " [0.78 2.16] [0.48 1.76] [0.16 1.56] [0.00 1.52]]")
     :solution/params {:vessel/profile :goblet
                       :vessel/segments 40}}

    {:solution/id :l07-ex2-animated-colors
     :solution/lesson-id :07-procedural-instancing
     :solution/exercise-index 1
     :solution/title "Animate per-instance colors"
     :solution/summary
     (str "Calling r3f/set-instance-color! with the pre-allocated scratch "
          "THREE/Color inside useFrame and setting instanceColor.needsUpdate "
          "streams 220 shifting hues in the same single GPU draw call.")
     :solution/watch-for
     (str "All 220 orbiting crystal shards ripple continuously through rainbow "
          "hues and shimmering brightness waves at steady 60fps performance.")
     :solution/code
     (str ";; data/l07_procedural_instancing.cljs & scenes/...\n"
          "(defn animated-shard-color [idx count elapsed]\n"
          "  (let [n (max 1 (int count))\n"
          "        h (mod (+ (/ (double idx) n) (* 0.14 elapsed)) 1.0)\n"
          "        l (+ 0.50 (* 0.16 (js/Math.sin (+ (* 2.6 elapsed)\n"
          "                                          (* 0.35 idx)))))]\n"
          "    (m/hsl->rgb h 0.86 l)))\n\n"
          "(dotimes [i count]\n"
          "  (let [[r g b] (data/animated-shard-color i count t)]\n"
          "    (r3f/set-instance-color! inst i scratch-color r g b)))\n"
          "(r3f/mark-instance-colors-dirty! inst)")
     :solution/params {:swarm/count 220}}]

   :08-cyber-pavilion
   [{:solution/id :l08-ex1-bioluminescent
     :solution/lesson-id :08-cyber-pavilion
     :solution/exercise-index 0
     :solution/title "Create a fourth palette (:bioluminescent)"
     :solution/summary
     (str "Adding a single open EDN map under :bioluminescent re-themes tunnel "
          "rings, opposing spotlights, crystal core, and the scrolling "
          "CanvasTexture grid floor without touching WebGL scene code.")
     :solution/watch-for
     (str "The pavilion transforms into deep-sea bioluminescent cyan and "
          "ultraviolet neon across the rings, grid floor, crystal, and spots.")
     :solution/code
     (str ";; src/discovery/lessons/data/l08_cyber_pavilion.cljs\n"
          ":bioluminescent\n"
          "{:palette/ring-a [0.04 0.96 0.88] :palette/ring-b [0.45 0.25 1.0]\n"
          " :palette/spot-a \"#06b6d4\" :palette/spot-b \"#8b5cf6\"\n"
          " :palette/core-color \"#67e8f9\"\n"
          " :palette/core-emissive \"#0284c7\"\n"
          " :palette/halo-color \"#a78bfa\" :palette/grid-line \"#22d3ee\"\n"
          " :palette/grid-glow \"#6366f1\" :palette/floor-bg \"#020814\"}")
     :solution/params {:pavilion/palette :bioluminescent}}

    {:solution/id :l08-ex2-pulse-aperture
     :solution/lesson-id :08-cyber-pavilion
     :solution/exercise-index 1
     :solution/title "Pulse tunnel aperture"
     :solution/summary
     (str "Adding an inverted m/smoothstep flare inside ring-scale widens "
          "each torus ring smoothly as it passes near z = 0 around the central "
          "crystal core while preserving backward-compatible 2-arity calls.")
     :solution/watch-for
     (str "All 14 glowing rings swell outward into a breathing cathedral "
          "aperture each time they glide past the central crystal sculpture.")
     :solution/code
     (str ";; src/discovery/lessons/data/l08_cyber_pavilion.cljs\n"
          "(defn ring-scale\n"
          "  ([z count] (ring-scale z count false))\n"
          "  ([z count pulse-aperture?]\n"
          "   (let [half (max 1.0 (* 0.5 (double (max 1 (int count))) 3.2))\n"
          "         d (m/clamp (/ (js/Math.abs (double z)) half) 0.0 1.0)\n"
          "         base (- 1.15 (* 0.45 d))\n"
          "         flare (if pulse-aperture?\n"
          "                 (* 0.36 (- 1.0 (m/smoothstep 0.0 0.35 d)))\n"
          "                 0.0)]\n"
          "     (m/clamp (+ base flare) 0.35 1.55))))")
     :solution/params {:pavilion/ring-count 14
                       :pavilion/speed 1.1}}]

   :09-webgl-flex-html
   [{:solution/id :l09-ex1-hero-flex-grow
     :solution/lesson-id :09-webgl-flex-html
     :solution/exercise-index 0
     :solution/title "Activate Hero 2:1:1 flex-grow split"
     :solution/summary
     (str "Switching to :hero-split sets flex-grow 2:1:1 across both the pure "
          "CLJS flexbox solver and CSS Flexbox, dividing all free main-axis "
          "space proportionally while preserving container bounds.")
     :solution/watch-for
     (str "Primary 2× widens to capture half the free slack across both the "
          "WebGL meshes and live HTML buttons with zero overflow.")
     :solution/code
     (str ";; discovery.lessons.data.l09-webgl-flex/resolve-main-sizes\n"
          "(mapv (fn [b g] (+ b (* free (/ g total-grow)))) bases grows)\n"
          ";; CSS equivalent emitted in html-board-spec:\n"
          "{:flex \"2 1 50px\"} {:flex \"1 1 50px\"} {:flex \"1 1 50px\"}")
     :solution/params {:flex/render-mode :compare
                       :flex/preset :hero-split
                       :flex/direction :row
                       :flex/align :stretch}}

    {:solution/id :l09-ex2-extruded-lighting
     :solution/lesson-id :09-webgl-flex-html
     :solution/exercise-index 1
     :solution/title "Extruded 3D depth with grazing rim light"
     :solution/summary
     (str "Tilting at 28°, raising depth to 0.36u, and adding a grazing rim "
          ":point-light reveals why pure WebGL meshes participate in 3D shadows "
          "and parallax depth while CSS <Html> remains a flat projected plane.")
     :solution/watch-for
     (str "WebGL cards extrude sharply in column :space-evenly with amber rim "
          "highlights and shadows next to the flat projected HTML board.")
     :solution/code
     (str ";; discovery.lessons.scenes.l09-webgl-flex\n"
          "(hiccup/normalize-r3f-tree\n"
          " [:point-light {:position [-4.4 2.2 2.4] :intensity 2.4\n"
          "                :decay 0 :color \"#f59e0b\"}])")
     :solution/params {:flex/render-mode :compare
                       :flex/preset :balanced
                       :flex/direction :column
                       :flex/justify :space-evenly
                       :flex/card-depth 0.36
                       :flex/tilt-deg 28}}]})

(def by-id
  "Lookup map from :solution/id keyword to full solution map."
  (into {} (map (juxt :solution/id identity)) (mapcat val by-lesson)))
