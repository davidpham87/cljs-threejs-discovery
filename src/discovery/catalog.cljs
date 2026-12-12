(ns discovery.catalog
  "Single source of truth for the 9 interactive discovery lessons, binding pure
   data models, R3F scenes, Pólya guides, camera presets, and control specs."
  (:require [discovery.lessons.data.l01-stage :as d01]
            [discovery.lessons.data.l02-hierarchy :as d02]
            [discovery.lessons.data.l03-motion :as d03]
            [discovery.lessons.data.l04-lighting :as d04]
            [discovery.lessons.data.l05-interaction :as d05]
            [discovery.lessons.data.l06-data-artefact :as d06]
            [discovery.lessons.data.l07-procedural-instancing :as d07]
            [discovery.lessons.data.l08-cyber-pavilion :as d08]
            [discovery.lessons.data.l09-webgl-flex :as d09]
            [discovery.lessons.guides :as guides]
            [discovery.lessons.scenes.l01-stage :as s01]
            [discovery.lessons.scenes.l02-hierarchy :as s02]
            [discovery.lessons.scenes.l03-motion :as s03]
            [discovery.lessons.scenes.l04-lighting :as s04]
            [discovery.lessons.scenes.l05-interaction :as s05]
            [discovery.lessons.scenes.l06-data-artefact :as s06]
            [discovery.lessons.scenes.l07-procedural-instancing :as s07]
            [discovery.lessons.scenes.l08-cyber-pavilion :as s08]
            [discovery.lessons.scenes.l09-webgl-flex :as s09]
            [discovery.lessons.solutions :as solutions]))

(def lessons
  "Ordered vector of open namespaced lesson descriptors."
  [{:lesson/id :01-minimal-stage
    :lesson/number "01"
    :lesson/title "The Minimal Stage: Scene, Camera, Light & Mesh"
    :lesson/level "Foundation"
    :lesson/concept "Declarative R3F scene graph in Reagent Hiccup, camera framing, Y-up coordinates, and r170 lighting."
    :lesson/camera {:position [3.4 2.6 4.2] :fov 45}
    :lesson/target [0 0.4 0]
    :lesson/background "#0f172a"
    :lesson/aria-description "Interactive 3D stage displaying a lit central polyhedron hovering above a reference grid with optional coordinate axes. Drag to orbit, scroll to zoom, and use the Controls tab to change shape, size, wireframe, axes, color, camera FOV, and lighting mode."
    :lesson/defaults d01/defaults
    :lesson/controls [{:control/key :stage/shape
                       :control/label "Geometry Shape"
                       :control/type :choice
                       :control/options [{:value :box :label "Box"}
                                         {:value :octahedron :label "Octahedron"}
                                         {:value :torus-knot :label "Torus Knot"}
                                         {:value :dodecahedron :label "Dodecahedron"}]}
                      {:control/key :stage/size
                       :control/label "Scale"
                       :control/type :range
                       :control/min 0.5
                       :control/max 2.2
                       :control/step 0.1
                       :control/unit "×"}
                      {:control/key :stage/wireframe?
                       :control/label "Wireframe"
                       :control/type :toggle}
                      {:control/key :stage/show-axes?
                       :control/label "Show XYZ Axes"
                       :control/type :toggle}
                      {:control/key :stage/color
                       :control/label "Surface Color"
                       :control/type :choice
                       :control/options [{:value "#ff7a59" :label "Coral"}
                                         {:value "#38bdf8" :label "Sky"}
                                         {:value "#a78bfa" :label "Violet"}
                                         {:value "#34d399" :label "Mint"}]}
                      {:control/key :stage/fov
                       :control/label "Camera FOV (Lens)"
                       :control/type :range
                       :control/min 25
                       :control/max 85
                       :control/step 5
                       :control/unit "°"}
                      {:control/key :stage/light-mode
                       :control/label "Lighting Mode"
                       :control/type :choice
                       :control/options [{:value :studio :label "Studio"}
                                         {:value :ambient-only :label "Ambient Only"}
                                         {:value :lights-off :label "Lights Off"}
                                         {:value :rim-only :label "Rim Only"}]}]
    :lesson/data-fn d01/scene-spec
    :lesson/scene s01/scene
    :lesson/guide (get guides/guides :01-minimal-stage)
    :lesson/solutions (get solutions/by-lesson :01-minimal-stage)}

   {:lesson/id :02-transforms-hierarchy
    :lesson/number "02"
    :lesson/title "Transforms & Scene Graph Hierarchy"
    :lesson/level "Foundation"
    :lesson/concept "Nested [:group] parent-child coordinate frames in a Solar Orrery with axial tilt and orbiting moon."
    :lesson/camera {:position [0 5.2 8.2] :fov 45}
    :lesson/target [0 0 0]
    :lesson/background "#090d16"
    :lesson/aria-description "Interactive 3D Solar Orrery with a glowing central Sun, an orbiting ringed planet with adjustable axial tilt, and an orbiting moon nested inside the tilted coordinate frame."
    :lesson/defaults d02/defaults
    :lesson/controls [{:control/key :orrery/orbit-speed
                       :control/label "Orbit Speed"
                       :control/type :range
                       :control/min 0.0
                       :control/max 2.5
                       :control/step 0.1
                       :control/unit "×"}
                      {:control/key :orrery/planet-distance
                       :control/label "Planet Distance"
                       :control/type :range
                       :control/min 2.2
                       :control/max 4.8
                       :control/step 0.2
                       :control/unit " m"}
                      {:control/key :orrery/axial-tilt-deg
                       :control/label "Axial Tilt"
                       :control/type :range
                       :control/min 0
                       :control/max 45
                       :control/step 1
                       :control/unit "°"}
                      {:control/key :orrery/show-orbits?
                       :control/label "Show Orbital Rings"
                       :control/type :toggle}]
    :lesson/data-fn d02/scene-spec
    :lesson/scene s02/scene
    :lesson/guide (get guides/guides :02-transforms-hierarchy)
    :lesson/solutions (get solutions/by-lesson :02-transforms-hierarchy)}

   {:lesson/id :03-time-and-motion
    :lesson/number "03"
    :lesson/title "Time & Motion: The Frame Loop vs. React State"
    :lesson/level "Foundation"
    :lesson/concept "Epochal Time Model separating discrete React renders from zero-allocation 60fps useFrame mutations."
    :lesson/camera {:position [6.5 3.6 7.5] :fov 45}
    :lesson/target [0 0 0]
    :lesson/background "#0f172a"
    :lesson/aria-description "Interactive 3D harmonic pendulum wave showing a row of phase-shifted suspended spheres swinging beneath an anchor bar without triggering React state updates per frame."
    :lesson/defaults d03/defaults
    :lesson/controls [{:control/key :wave/count
                       :control/label "Pendulum Count"
                       :control/type :range
                       :control/min 5
                       :control/max 18
                       :control/step 1}
                      {:control/key :wave/speed
                       :control/label "Oscillation Speed"
                       :control/type :range
                       :control/min 0.2
                       :control/max 3.0
                       :control/step 0.1
                       :control/unit "×"}
                      {:control/key :wave/amplitude
                       :control/label "Swing Amplitude"
                       :control/type :range
                       :control/min 0.4
                       :control/max 2.2
                       :control/step 0.1}
                      {:control/key :wave/phase-step
                       :control/label "Phase Step"
                       :control/type :range
                       :control/min 0.1
                       :control/max 1.2
                       :control/step 0.05
                       :control/unit " rad"}]
    :lesson/data-fn d03/scene-spec
    :lesson/scene s03/scene
    :lesson/guide (get guides/guides :03-time-and-motion)
    :lesson/solutions (get solutions/by-lesson :03-time-and-motion)}

   {:lesson/id :04-lighting-pbr
    :lesson/number "04"
    :lesson/title "Light, Shadow & PBR Materials"
    :lesson/level "Intermediate"
    :lesson/concept "Physically-based roughness/metalness, spherical light placement, r170 decay, and real-time shadow maps."
    :lesson/camera {:position [4.2 3.2 5.4] :fov 45}
    :lesson/target [0 1.0 0]
    :lesson/background "#0b1120"
    :lesson/aria-description "Interactive 3D PBR lighting studio featuring a stepped pedestal, hovering torus, and spheres illuminated by an orbiting shadow-casting spotlight."
    :lesson/defaults d04/defaults
    :lesson/controls [{:control/key :pbr/roughness
                       :control/label "Roughness"
                       :control/type :range
                       :control/min 0.05
                       :control/max 1.0
                       :control/step 0.05}
                      {:control/key :pbr/metalness
                       :control/label "Metalness"
                       :control/type :range
                       :control/min 0.0
                       :control/max 1.0
                       :control/step 0.05}
                      {:control/key :pbr/light-angle-deg
                       :control/label "Light Azimuth"
                       :control/type :range
                       :control/min 0
                       :control/max 360
                       :control/step 5
                       :control/unit "°"}
                      {:control/key :pbr/key-intensity
                       :control/label "Key Light Intensity"
                       :control/type :range
                       :control/min 0.5
                       :control/max 4.0
                       :control/step 0.25}
                      {:control/key :pbr/shadows?
                       :control/label "Cast Shadows"
                       :control/type :toggle}]
    :lesson/data-fn d04/scene-spec
    :lesson/scene s04/scene
    :lesson/guide (get guides/guides :04-lighting-pbr)
    :lesson/solutions (get solutions/by-lesson :04-lighting-pbr)}

   {:lesson/id :05-interaction-damping
    :lesson/number "05"
    :lesson/title "Raycasting, Interaction & Damped Motion"
    :lesson/level "Intermediate"
    :lesson/concept "Pointer raycasting with .stopPropagation and frame-rate-independent exponential damping via math/damp."
    :lesson/camera {:position [4.4 4.2 4.8] :fov 45}
    :lesson/target [0 0.2 0]
    :lesson/background "#111827"
    :lesson/aria-description "Interactive 3D grid of tactile acoustic tiles. Hover over or click individual tiles in the canvas to lift and spin them with exponential damping."
    :lesson/defaults d05/defaults
    :lesson/controls [{:control/key :tiles/grid-size
                       :control/label "Grid Size (N×N)"
                       :control/type :range
                       :control/min 2
                       :control/max 5
                       :control/step 1}
                      {:control/key :tiles/damping
                       :control/label "Damping Lambda"
                       :control/type :range
                       :control/min 1.0
                       :control/max 14.0
                       :control/step 0.5}
                      {:control/key :tiles/lift-height
                       :control/label "Lift Height"
                       :control/type :range
                       :control/min 0.2
                       :control/max 1.6
                       :control/step 0.1
                       :control/unit " m"}
                      {:control/key :tiles/spin-active?
                       :control/label "Spin Active Tiles"
                       :control/type :toggle}]
    :lesson/data-fn d05/scene-spec
    :lesson/scene s05/scene
    :lesson/guide (get guides/guides :05-interaction-damping)
    :lesson/solutions (get solutions/by-lesson :05-interaction-damping)}

   {:lesson/id :06-data-artefact
    :lesson/number "06"
    :lesson/title "Data-Driven 3D Artefacts: Composing Worlds from Values"
    :lesson/level "Intermediate"
    :lesson/concept "Generating a Parametric Brutalist Spiral Tower as pure inspectable EDN part maps before rendering."
    :lesson/camera {:position [6.2 5.2 7.2] :fov 45}
    :lesson/target [0 2.2 0]
    :lesson/background "#0f172a"
    :lesson/aria-description "Interactive 3D parametric brutalist spiral tower composed from pure EDN slab, column, and crown data maps."
    :lesson/defaults d06/defaults
    :lesson/controls [{:control/key :tower/tiers
                       :control/label "Tower Tiers"
                       :control/type :range
                       :control/min 3
                       :control/max 14
                       :control/step 1}
                      {:control/key :tower/twist-deg
                       :control/label "Twist Per Tier"
                       :control/type :range
                       :control/min 0
                       :control/max 45
                       :control/step 1
                       :control/unit "°"}
                      {:control/key :tower/radius
                       :control/label "Base Radius"
                       :control/type :range
                       :control/min 1.2
                       :control/max 3.0
                       :control/step 0.1
                       :control/unit " m"}
                      {:control/key :tower/columns
                       :control/label "Perimeter Columns"
                       :control/type :range
                       :control/min 3
                       :control/max 8
                       :control/step 1}]
    :lesson/data-fn d06/scene-spec
    :lesson/scene s06/scene
    :lesson/guide (get guides/guides :06-data-artefact)
    :lesson/solutions (get solutions/by-lesson :06-data-artefact)}

   {:lesson/id :07-procedural-instancing
    :lesson/number "07"
    :lesson/title "Procedural Geometry & Instanced Rendering"
    :lesson/level "Advanced"
    :lesson/concept "Revolved THREE.LatheGeometry vessels, single-draw-call [:instancedMesh] shard swarms, and .dispose cleanup."
    :lesson/camera {:position [5.2 3.2 6.2] :fov 45}
    :lesson/target [0 1.2 0]
    :lesson/background "#0a0f1d"
    :lesson/aria-description "Interactive 3D procedurally revolved LatheGeometry vessel surrounded by a swarm of orbiting crystalline shards rendered in a single GPU instanced draw call."
    :lesson/defaults d07/defaults
    :lesson/controls [{:control/key :vessel/profile
                       :control/label "Vessel Profile"
                       :control/type :choice
                       :control/options [{:value :amphora :label "Amphora"}
                                         {:value :chalice :label "Chalice"}
                                         {:value :spindle :label "Spindle"}
                                         {:value :goblet :label "Goblet"}]}
                      {:control/key :vessel/segments
                       :control/label "Radial Segments"
                       :control/type :range
                       :control/min 8
                       :control/max 48
                       :control/step 4}
                      {:control/key :swarm/count
                       :control/label "Instanced Shards"
                       :control/type :range
                       :control/min 40
                       :control/max 320
                       :control/step 20}
                      {:control/key :swarm/orbit-radius
                       :control/label "Swarm Orbit Radius"
                       :control/type :range
                       :control/min 2.2
                       :control/max 4.8
                       :control/step 0.2
                       :control/unit " m"}]
    :lesson/data-fn d07/scene-spec
    :lesson/scene s07/scene
    :lesson/guide (get guides/guides :07-procedural-instancing)
    :lesson/solutions (get solutions/by-lesson :07-procedural-instancing)}

   {:lesson/id :08-cyber-pavilion
    :lesson/number "08"
    :lesson/title "Capstone: The Neon Cyber-Pavilion"
    :lesson/level "Capstone"
    :lesson/concept "100% procedural neon torus tunnel, scrolling CanvasTexture floor, crystal core, and dual shadow spotlights."
    :lesson/camera {:position [4.8 2.4 7.8] :fov 50}
    :lesson/target [0 0.8 0]
    :lesson/background "#05050a"
    :lesson/aria-description "Interactive 3D Neon Cyber-Pavilion featuring a generalized glowing torus ring tunnel, a scrolling procedural grid floor, a faceted crystal sculpture, and dual colored spotlights."
    :lesson/defaults d08/defaults
    :lesson/controls [{:control/key :pavilion/ring-count
                       :control/label "Tunnel Rings"
                       :control/type :range
                       :control/min 6
                       :control/max 18
                       :control/step 2}
                      {:control/key :pavilion/speed
                       :control/label "Tunnel Speed"
                       :control/type :range
                       :control/min 0.2
                       :control/max 2.5
                       :control/step 0.1
                       :control/unit "×"}
                      {:control/key :pavilion/palette
                       :control/label "Neon Palette"
                       :control/type :choice
                       :control/options [{:value :synthwave :label "Synthwave"}
                                         {:value :emerald :label "Emerald"}
                                         {:value :solar :label "Solar"}
                                         {:value :bioluminescent :label "Bioluminescent"}]}
                      {:control/key :pavilion/core-facets
                       :control/label "Core Detail Level"
                       :control/type :range
                       :control/min 0
                       :control/max 2
                       :control/step 1}]
    :lesson/data-fn d08/scene-spec
    :lesson/scene s08/scene
    :lesson/guide (get guides/guides :08-cyber-pavilion)
    :lesson/solutions (get solutions/by-lesson :08-cyber-pavilion)}

   {:lesson/id :09-webgl-flex-html
    :lesson/number "09"
    :lesson/title "WebGL Flexbox & 3D HTML Layout"
    :lesson/level "Extension"
    :lesson/concept "Compare pure WebGL Flexbox meshes side-by-side with live projected 3D DOM Flexbox (<Html transform>), using kebab-case R3F tags."
    :lesson/camera {:position [0 1.4 9.6] :fov 48}
    :lesson/target [0 0.15 0]
    :lesson/background "#080d18"
    :lesson/aria-description "Interactive 3D comparison stage displaying an extruded pure WebGL Flexbox board beside a live projected HTML CSS Flexbox board inside the WebGL canvas."
    :lesson/defaults d09/defaults
    :lesson/controls [{:control/key :flex/render-mode
                       :control/label "Render Mode"
                       :control/type :choice
                       :control/options [{:value :compare :label "Compare Both"}
                                         {:value :webgl :label "WebGL Only"}
                                         {:value :html :label "3D <Html> Only"}]}
                      {:control/key :flex/preset
                       :control/label "Card Preset"
                       :control/type :choice
                       :control/options [{:value :balanced :label "Balanced (Slack)"}
                                         {:value :hero-split :label "Hero 2:1:1"}]}
                      {:control/key :flex/direction
                       :control/label "flex-direction"
                       :control/type :choice
                       :control/options [{:value :row :label "Row"}
                                         {:value :column :label "Column"}]}
                      {:control/key :flex/justify
                       :control/label "justify-content"
                       :control/type :choice
                       :control/options [{:value :flex-start :label "Start"}
                                         {:value :center :label "Center"}
                                         {:value :space-between :label "Between"}
                                         {:value :space-around :label "Around"}
                                         {:value :space-evenly :label "Evenly"}]}
                      {:control/key :flex/align
                       :control/label "align-items"
                       :control/type :choice
                       :control/options [{:value :stretch :label "Stretch"}
                                         {:value :flex-start :label "Start"}
                                         {:value :center :label "Center"}
                                         {:value :flex-end :label "End"}]}
                      {:control/key :flex/gap
                       :control/label "Flex Gap"
                       :control/type :range
                       :control/min 0.04
                       :control/max 0.40
                       :control/step 0.04
                       :control/unit " u"}
                      {:control/key :flex/card-depth
                       :control/label "WebGL Extrusion Depth"
                       :control/type :range
                       :control/min 0.04
                       :control/max 0.42
                       :control/step 0.02
                       :control/unit " u"}
                      {:control/key :flex/tilt-deg
                       :control/label "Board Tilt Angle"
                       :control/type :range
                       :control/min -35
                       :control/max 35
                       :control/step 1
                       :control/unit "°"}]
    :lesson/data-fn d09/scene-spec
    :lesson/scene s09/scene
    :lesson/guide (get guides/guides :09-webgl-flex-html)
    :lesson/solutions (get solutions/by-lesson :09-webgl-flex-html)}])

(def by-id
  "Lookup map from :lesson/id keyword to full lesson descriptor."
  (into {} (map (juxt :lesson/id identity)) lessons))

(def defaults-by-lesson
  "Map from :lesson/id keyword to default parameter map for state/initial-state."
  (into {} (map (juxt :lesson/id :lesson/defaults)) lessons))

(def valid-ids
  "Set of valid :lesson/id keywords."
  (into #{} (map :lesson/id) lessons))
