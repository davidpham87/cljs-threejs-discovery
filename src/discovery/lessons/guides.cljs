(ns discovery.lessons.guides
  "Pure ClojureScript Pólya pedagogical guides for all 8 discovery lessons.
   Zero Three.js, React, Reagent, or DOM imports.")

(def guides
  {:01-minimal-stage
   {:polya/summary
    "Translate declarative Reagent Hiccup into a lit Three.js scene graph inside a persistent WebGL stage, using right-handed Y-up coordinates, adjustable camera FOV, and explicit Three.js r170 lighting modes."
    :polya/concepts
    [{:concept/term "Rendering & WebGL"
      :concept/analogy "Virtual Film Studio"
      :concept/detail "Rendering turns 3D shapes, lights, and camera coordinates into a flat 2D picture inside an HTML <canvas>. WebGL lets your graphics card (GPU) paint thousands of triangles in milliseconds."}
     {:concept/term "Scene & 3D Coordinates"
      :concept/analogy "The Stage & Ruler"
      :concept/detail "The Scene holds every 3D object and light on stage. Three.js uses a right-handed Y-up ruler from center origin [0 0 0]: Red +X points right, Green +Y points up, and Blue +Z points toward you."}
     {:concept/term "Camera, FOV & Frustum"
      :concept/analogy "The Eye & Lens"
      :concept/detail "position is where the camera stands, target is where it aims, and FOV (Field of View) sets lens angle—try Camera FOV (Lens) from 25° narrow telephoto zoom to 85° wide angle. Near (0.1) and far (100) planes clip objects outside the view frustum."}
     {:concept/term "Mesh = Geometry + Material"
      :concept/analogy "Wire Skeleton + Paint"
      :concept/detail "A 3D Mesh pairs Geometry (vertices and triangles—toggle Wireframe to see the skeleton!) with a Material (the surface skin controlling color and how light reflects)."}
     {:concept/term "Lighting (Ambient vs. Directional)"
      :concept/analogy "Room Glow vs. Distant Sun"
      :concept/detail "Physically shaded meshStandardMaterial turns pitch-black without light! Ambient light illuminates every face equally (flat 2D look), while Directional light casts parallel sun rays so angled faces show 3D depth—try Lighting Mode: Studio vs. Ambient Only vs. Lights Off."}]
    :polya/understand
    ["Unknown: How to turn a pure ClojureScript parameter map into a framed, interactive 3D mesh and control its camera lens (FOV) and lighting mode without imperative Three.js scene setup."
     "Given: One persistent [r3f/canvas] with OrbitControls in discovery.ui.stage, plus lesson parameters :stage/shape, :stage/size, :stage/wireframe?, :stage/show-axes?, :stage/color, :stage/fov (range 25-85, default 45), and :stage/light-mode (:studio, :ambient-only, :lights-off)."
     "Condition: Switching shape, size, or light-mode updates only the lesson subtree (never recreating the WebGL context), changing :stage/fov updates the camera lens without resetting your orbited viewpoint, and lights remain predictable under Three.js 0.170.0 physical lighting (:decay 0 for point/spot lights)."]
    :polya/plan
    ["Keep shape geometries, subject transforms, grid, axes, clamped :stage/fov (25-85, default 45), and :stage/light-mode light rigs (:studio, :ambient-only, :lights-off) as pure EDN in discovery.lessons.data.l01-stage/scene-spec."
     "Map :stage/shape (:box, :octahedron, :torus-knot) to its R3F geometry keyword and :args vector inside [:mesh ...], and sync :stage/fov to the persistent camera via .updateProjectionMatrix in discovery.ui.stage/camera-sync."
     "Render reference aids ([:gridHelper], optional [:axesHelper]) and active :stage/lights (supporting empty [] when :lights-off) inside a single [:group]."]
    :polya/carry-out
    {:explanation
     "The scene component stays a pure function from parameter values to Hiccup. Reagent converts keyword tags into React elements that React Three Fiber reconciles against Three.js objects."
     :code
     "(let [{:stage/keys [shape wireframe? color subject]} spec\n      {:subject/keys [geometry geometry-args\n                      position rotation scale]} subject]\n  [:mesh {:position position\n          :rotation rotation\n          :scale scale\n          :cast-shadow true}\n   ^{:key (name shape)}\n   [geometry {:args geometry-args}]\n   [:meshStandardMaterial\n    {:color color\n     :roughness 0.35\n     :metalness 0.25\n     :wireframe wireframe?}]])"
     :cljs-note
     "Tagging the geometry child with ^{:key (name shape)} forces a clean geometry swap when :stage/shape changes. On native R3F tags, Reagent turns :args vectors into JS arrays automatically; when adding :pointLight or :spotLight in Three.js r170, pass :decay 0 so 1/r^2 attenuation does not dim the stage."}
    :polya/look-back
    ["Rich Hickey lens: Mounting one persistent Canvas in ui.stage decomplects WebGL context lifecycle from each lesson's pure scene description, and syncing :stage/fov (25-85) separately keeps orbited camera angles intact."
     "Compared with tcoppex/cljs-r3f-projects, which often wraps each example in its own <Canvas>, sharing one Canvas makes lesson switching instantaneous and memory-safe."
     "Comparing :stage/light-mode (:studio vs. :ambient-only vs. :lights-off) reveals why light shapes 3D form: zero lights render meshStandardMaterial black, ambient-only flattens shading, and studio directional rays carve bright and shaded faces."
     "Right-handed Y-up convention: +X points right, +Y points up, and +Z points out of the screen toward the camera at [3.4 2.6 4.2]."]
    :polya/exercises
    [{:title "Add a fourth polyhedron"
      :prompt "Extend shape-geometries in data/l01_stage.cljs and catalog choices with :dodecahedron -> {:geometry/type :dodecahedronGeometry :geometry/args [0.95 0]}."}
     {:title "Add a rim-lit preset to :stage/light-mode"
      :prompt "Extend valid-light-modes in data/l01_stage.cljs with :rim-only (one directionalLight behind the mesh) and compare its silhouette against :studio and :ambient-only while sweeping :stage/fov between 25 and 85."}
     {:title "Explore physical light decay"
      :prompt "Add a fill :pointLight at [-6 4 -6] first with :decay 0 and then omitting :decay to observe Three.js r170 inverse-square falloff."}]}

   :02-transforms-hierarchy
   {:polya/summary
    "Compose a Solar Orrery using nested [:group] coordinate frames so parent orbital motion and axial tilt propagate automatically to planets, rings, and moons."
    :polya/concepts
    [{:concept/term "Transforms (Position, Rotation, Scale)"
      :concept/analogy "Move, Turn, Resize"
      :concept/detail "Every 3D node in Three.js carries three [x y z] transforms: position moves it, rotation tilts or spins it, and scale resizes its width, height, and depth."}
     {:concept/term "Radians & Right-Hand Rule"
      :concept/analogy "Math Angles"
      :concept/detail "Three.js measures rotation in radians rather than degrees: pi (~3.14) equals 180° and 2*pi equals a full 360° turn. Point your right thumb along +Y and your fingers curl in the direction of positive yaw."}
     {:concept/term "Pivot, Origin & Scene Graph ([:group])"
      :concept/analogy "Nested Coordinate Frames"
      :concept/detail "Objects always spin around their own [0 0 0] pivot. Placing a planet at [d 0 0] inside a rotating parent [:group] makes it orbit, and tilting that parent tilts its ring and moon together automatically."}
     {:concept/term "PointLight & Emissive Glow"
      :concept/analogy "Bare Bulb vs. Self-Lit Surface"
      :concept/detail "A :pointLight radiates light outward in all directions from one 3D point like a bare bulb inside the Sun. Setting :emissive lets the Sun glow directly on screen even without an external lamp shining on it."}]
    :polya/understand
    ["Unknown: How to orbit a tilted planet with a ring and an orbiting moon around a central Sun without computing chained world-space trigonometry manually."
     "Given: :orrery/orbit-speed, :orrery/planet-distance, :orrery/axial-tilt-deg, and :orrery/show-orbits?, plus m/deg->rad and r3f/set-rotation!."
     "Condition: Each [:group] owns exactly one transformation (orbit yaw, radial offset, axial tilt, or moon orbit) so Three.js multiplies local matrices into world space automatically."]
    :polya/plan
    ["Express orbital radii, kinematic angle functions (planet-orbit-angle, planet-spin-angle, moon-orbit-angle), and tilt radians in discovery.lessons.data.l02-hierarchy."
     "Nest [:group] frames: Sun at origin -> Planet Orbit -> Radial offset [d 0 0] -> Axial Tilt [0 0 tilt-rad] -> Planet + Ring + Moon Orbit -> Moon."
     "Accumulate phase in a react/useRef inside [:f> orrery-rig ...] and rotate each group ref via r3f/set-rotation!."]
    :polya/carry-out
    {:explanation
     "Nested [:group] elements encode matrix multiplication order (M_world = M_orbit * T_distance * R_tilt * M_moon). Rotating an outer group carries every child frame along automatically."
     :code
     "[:group {:ref planet-orbit-ref}\n [:group {:position [planet-distance 0.0 0.0]}\n  [:group {:rotation [0.0 0.0 axial-tilt-rad]}\n   [:mesh {:ref planet-spin-ref}\n    [:sphereGeometry {:args [(:planet/radius planet) 28 28]}]\n    [:meshStandardMaterial {:color (:planet/color planet)}]]\n   [:mesh {:rotation [m/half-pi 0.0 0.0] :scale [1.0 1.0 0.25]}\n    [:torusGeometry {:args [ring-radius ring-tube 12 64]}]\n    [:meshStandardMaterial {:color ring-color}]]\n   [:group {:ref moon-orbit-ref}\n    [:mesh {:position [distance 0.0 0.0]}\n     [:sphereGeometry {:args [(:moon/radius moon) 20 20]}]\n     [:meshStandardMaterial {:color (:moon/color moon)}]]]]]]"
     :cljs-note
     "Components using react/useRef or r3f-lib/useFrame MUST be invoked as [:f> orrery-rig props] in Reagent. Convert slider degrees once with m/deg->rad because Three.js Euler angles are always radians."}
    :polya/look-back
    ["Rich Hickey lens: Each [:group] isolates one independent concern (orbit vs. radial offset vs. axial tilt) instead of braiding multiple trig functions into flat world coordinates."
     "Unlike flat imperative updates that compute sin/cos world offsets for every child mesh, scene-graph composition scales cleanly to deeper hierarchies."
     "Notice how the Moon orbits inside the planet's tilted equatorial plane simply because its orbit group is a child of the axial-tilt group."]
    :polya/exercises
    [{:title "Inclined lunar orbit"
      :prompt "Wrap moon-orbit-ref in an intermediate [:group {:rotation [0.35 0 0]}] to incline the Moon's orbital plane relative to the planet's rings."}
     {:title "Add an outer ice giant"
      :prompt "Add a second planet-orbit [:group] at 1.55x planet-distance rotating at 0.45x orbital velocity."}]}

   :03-time-and-motion
   {:polya/summary
    "Apply Rich Hickey's Epochal Time Model to separate discrete React state from 60fps Three.js object mutation via useRef, pure pendulum kinematics, and zero-allocation frame updates."
    :polya/concepts
    [{:concept/term "Frames & FPS"
      :concept/analogy "60-Pages-Per-Second Flipbook"
      :concept/detail "3D animation works like a flipbook redrawn 60 to 120 times per second (every ~16.7 ms at 60 FPS). Smooth motion happens by nudging objects slightly before each still frame paints."}
     {:concept/term "The Render Loop (useFrame)"
      :concept/analogy "Before Every Screen Paint"
      :concept/detail "React Three Fiber's useFrame registers a callback that runs right before WebGL renders each frame, providing the scene state and the frame's delta elapsed time."}
     {:concept/term "Delta Time (dt) & Clamping"
      :concept/analogy "Real-Time Speed, Not Frame Counting"
      :concept/detail "Multiplying motion by delta (seconds since last frame) keeps real-world speed identical on 60 Hz and 144 Hz screens. Clamping with (min delta 0.05) prevents huge leaps after switching browser tabs."}
     {:concept/term "Scene Refs (useRef) vs. React State"
      :concept/analogy "Direct GPU Update vs. UI Re-render"
      :concept/detail "React state drives occasional UI clicks and sliders, whereas useRef holds direct handles to Three.js rotation objects so useFrame updates 60+ times per second with zero VDOM overhead."}]
    :polya/understand
    ["Unknown: How to drive N phase-shifted pendulums smoothly at 60-120 fps and pause/resume cleanly without calling React setState every frame."
     "Given: :wave/count, :wave/speed, :wave/amplitude, :wave/phase-step, app paused? flag, and frame delta dt from r3f-lib/useFrame."
     "Condition: Zero Reagent atom swap! calls and zero JS/CLJS map/vector allocations inside useFrame; pausing freezes elapsed time monotonically without jumping on resume."]
    :polya/plan
    ["Implement pure scalar (pendulum-angle idx elapsed speed amplitude phase-step) and inspectable (pendulum-pose ...) in discovery.lessons.data.l03-motion."
     "Keep elapsed-ref and pivot-refs in react/useRef inside [:f> pendulum-wave ...], clamping (min delta 0.05) against tab-switch jumps."
     "On each tick when not paused?, advance elapsed-ref and call (r3f/set-rotation! pivot angle 0.0 0.0) directly on each Three.js Euler."]
    :polya/carry-out
    {:explanation
     "Pure scalar kinematics compute the phase-shifted angle from elapsed time, while useFrame writes that float straight into Three.js's existing Euler rotation with zero allocations."
     :code
     "(r3f-lib/useFrame\n (fn [_state delta]\n   (let [t (if paused?\n             (.-current elapsed-ref)\n             (let [next-t (+ (.-current elapsed-ref)\n                             (min delta 0.05))]\n               (set! (.-current elapsed-ref) next-t)\n               next-t))]\n     (dotimes [idx count]\n       (when-let [pivot (aget (.-current pivot-refs) idx)]\n         (r3f/set-rotation!\n          pivot\n          (data/pendulum-angle idx t speed amplitude phase-step)\n          0.0 0.0))))))"
     :cljs-note
     "Notice how pendulum-angle returns a raw scalar float inside useFrame (zero Clojure map allocations!), while pendulum-pose produces full inspectable EDN maps for scene-spec and Node unit tests."}
    :polya/look-back
    ["Rich Hickey lens: In 'Are We There Yet?', Values are immutable magnitudes (parameters), State is an identity at a point in time, and the GPU loop is a continuous host process—never conflate React renders with animation ticks."
     "Contrasted with tcoppex/cljs-r3f-projects/Boxes.cljs (which calls setState inside useFrame) and rotate-mesh! (which allocates fresh vectors every frame), r3f/set-rotation! performs zero allocations and zero reconciler churn."
     "Inspecting the EDN Inspector tab shows every pendulum's position, angle, and HSL->RGB hex color as pure values even while paused."]
    :polya/exercises
    [{:title "Lissajous 2D swing"
      :prompt "Add a Z-axis cosine angle helper in data/l03_motion.cljs and pass both rx and rz to r3f/set-rotation! to trace 3D elliptical waves."}
     {:title "Smooth pause deceleration"
      :prompt "Instead of freezing immediately when paused? becomes true, smoothly damp a time-scale multiplier toward 0.0 using m/damp."}]}

   :04-lighting-pbr
   {:polya/summary
    "Configure Physically-Based Rendering (roughness vs. metalness), place key lights with spherical coordinates, and emit crisp real-time shadow maps using Reagent string-key dash-piercing."
    :polya/concepts
    [{:concept/term "Surface Normals"
      :concept/analogy "Which Way Each Triangle Faces"
      :concept/detail "Every 3D triangle stores an outward arrow called a surface normal. Faces angled toward a light shine brightly, while faces turned away fall smoothly into shade."}
     {:concept/term "PBR: Roughness & Metalness"
      :concept/analogy "Chalk vs. Chrome"
      :concept/detail "Physically-Based Rendering mimics real materials: roughness blends sharp mirror gloss (0) to matte chalk (1), while metalness separates insulators like plastic or stone (0) from conductors like chrome and gold (1)."}
     {:concept/term "Environment Maps (envMap)"
      :concept/analogy "What Mirrors Reflect"
      :concept/detail "Smooth metal looks dark in an empty black void because it gets most of its look from reflecting its surroundings. An envMap wraps a procedural studio reflection texture around the scene."}
     {:concept/term "SpotLight & Physical Decay"
      :concept/analogy "Theater Flashlight Cone"
      :concept/detail "A SpotLight casts a focused cone (angle) with soft edges (penumbra). Because Three.js r170 dims real lights by inverse-square distance (decay = 2), passing :decay 0 keeps studio brightness steady."}
     {:concept/term "Shadow Maps & Bias"
      :concept/analogy "Hidden Light's-Eye Depth Render"
      :concept/detail "To cast real-time shadows, the GPU renders a hidden depth image from the light's viewpoint to see what blocks light. shadow-mapSize controls sharpness, negative shadow-bias prevents striped shadow acne, and meshes opt in via :cast-shadow and :receive-shadow."}]
    :polya/understand
    ["Unknown: How roughness, metalness, light angle, and shadow-map settings govern PBR highlights and cast shadows in Three.js r170."
     "Given: :pbr/roughness, :pbr/metalness, :pbr/light-angle-deg, :pbr/key-intensity, :pbr/shadows?, and discovery.math/spherical->cartesian."
     "Condition: Canvas has :shadows true, spotlight sets :decay 0 and :cast-shadow, nested shadow props use string keys so Reagent does not camelCase them, and procedural environment maps are disposed cleanly."]
    :polya/plan
    ["Compute the spotlight's [x y z] position purely in discovery.lessons.data.l04-lighting/light-position via m/spherical->cartesian."
     "Generate an equirectangular studio CanvasTexture (with r3f/use-dispose!) so high-metalness surfaces reflect rich gradients offline."
     "Attach shadow-map configuration using exact string keys (\"shadow-mapSize-width\", \"shadow-mapSize-height\", \"shadow-bias\")."]
    :polya/carry-out
    {:explanation
     "Spherical coordinates sweep the key spotlight around the PBR totem at fixed radius and elevation while string-key shadow props pierce cleanly into Three.js's SpotLightShadow."
     :code
     "[:spotLight\n {\"shadow-mapSize-width\" 1024\n  \"shadow-mapSize-height\" 1024\n  \"shadow-bias\" -0.0005\n  :position position\n  :intensity intensity\n  :angle angle\n  :penumbra penumbra\n  :color color\n  :decay 0\n  :cast-shadow cast-shadow}]"
     :cljs-note
     "Reagent converts kebab-case keywords like :shadow-mapSize-width into camelCase (shadowMapSizeWidth), breaking R3F's nested property piercing (light.shadow.mapSize.width). Always pass R3F dashed sub-properties as string keys, and pass :decay 0 in Three.js r170."}
    :polya/look-back
    ["Rich Hickey lens: Pure light coordinates (spherical->cartesian) stay unit-testable in Node, while Three.js host specifics (:decay 0, string-key shadow piercing, and CanvasTexture disposal) remain explicit at the boundary."
     "Legacy Three.js demos in tcoppex/cljs-r3f-projects used pre-r155 lighting defaults and tripped on keyword camelCase rewrites; making both explicit prevents dark scenes and missing shadows."
     "Compare the metallic and matte reference spheres beside the totem as you sweep :pbr/metalness from 0 (dielectric plastic/ceramic) to 1 (conductor)."]
    :polya/exercises
    [{:title "Shadow resolution vs. acne"
      :prompt "Test \"shadow-mapSize-width\" at 256 vs. 2048 and raise \"shadow-bias\" to 0.0 to observe pixelated shadow edges and surface acne."}
     {:title "Three-point studio rig"
      :prompt "Add a cool rim :pointLight at (+180 deg) azimuth using data/light-position and :decay 0 to separate silhouettes from the dark backdrop."}]}

   :05-interaction-damping
   {:polya/summary
    "Combine R3F pointer raycasting with discrete local React state and frame-rate-independent exponential damping (math/damp) instead of heavyweight spring libraries."
    :polya/concepts
    [{:concept/term "2D Pixels to 3D Space (Raycasting)"
      :concept/analogy "Virtual Laser Pointer"
      :concept/detail "A mouse cursor only reports flat 2D (x, y) screen pixels. Three.js shoots an invisible ray from the Camera through that pixel to detect which 3D triangles it pierces."}
     {:concept/term "Occlusion & .stopPropagation"
      :concept/analogy "Stop at the Front Hit"
      :concept/detail "One pointer ray can intersect multiple overlapping meshes front-to-back. Calling (.stopPropagation e) stops the event at the closest tile so tiles behind it stay untouched."}
     {:concept/term "Target State vs. Continuous Settling"
      :concept/analogy "Click Intention vs. Smooth Travel"
      :concept/detail "Clicking toggles a crisp boolean (active?), while useFrame smoothly glides height, scale, and spin toward that goal. Leaving animated :position or :scale props off the inner [:mesh] prevents Hiccup re-renders from snapping tiles back."}
     {:concept/term "Exponential Damping (damp)"
      :concept/analogy "Frame-Rate-Independent Easing"
      :concept/detail "The formula lerp(cur, target, 1 - exp(-lambda * dt)) slows gently as it approaches the target at the exact same real-world speed on 60 Hz and 144 Hz monitors."}]
    :polya/understand
    ["Unknown: How to lift, scale, and spin clicked or hovered tiles in an NxN grid smoothly at any display refresh rate without external animation frameworks."
     "Given: :tiles/grid-size, :tiles/damping (lambda), :tiles/lift-height, :tiles/spin-active?, R3F pointer events, and m/damp."
     "Condition: Pointer events call (.stopPropagation e) so overlapping front tiles block tiles behind them, discrete hover/active toggles stay in React state, and continuous motion uses m/damp in useFrame without Hiccup props overwriting transforms on re-render."]
    :polya/plan
    ["Generate centered NxN tile coordinates and discrete target poses (tile-target) purely in discovery.lessons.data.l05-interaction."
     "Give each [:f> acoustic-tile ...] component local react/useState flags (hovered?, active?) updated on :on-click, :on-pointer-over, and :on-pointer-out with .stopPropagation."
     "Place static [x 0 z] on an outer [:group] and drive the inner [:mesh {:ref mesh-ref}] via m/damp in useFrame—omitting animated :position/:scale props from Hiccup."]
    :polya/carry-out
    {:explanation
     "Discrete state expresses *what* is selected; m/damp handles *how* the mesh settles via 1 - exp(-lambda * dt), yielding identical motion curves at 60Hz and 144Hz."
     :code
     "[:group {:position position}\n [:mesh {:ref mesh-ref\n         :on-click (fn [^js e]\n                     (.stopPropagation e)\n                     (set-active! (fn [prev] (not prev))))\n         :on-pointer-over (fn [^js e]\n                            (.stopPropagation e)\n                            (set-hovered! true))\n         :on-pointer-out (fn [^js e]\n                           (.stopPropagation e)\n                           (set-hovered! false))}\n  [:boxGeometry {:args size}]\n  [:meshStandardMaterial {:color (if active? accent-color color)}]]]"
     :cljs-note
     "Crucial Reagent/R3F pitfall: do NOT pass :position or :scale on the inner [:mesh] if useFrame animates them, or clicking/hovering would trigger a React render that snaps the mesh back! Put static grid [x 0 z] on an outer [:group]."}
    :polya/look-back
    ["Rich Hickey lens: Separating discrete intention (active? boolean) from continuous visual interpolation avoids polluting application state with transient animation frames."
     "Unlike tcoppex/r3f-demos/animation.cljs, which imports @react-spring/three and regenerator-runtime for animated.mesh wrappers, 3 lines of pure math/damp stay transparent and dependency-free."
     "Calling (.stopPropagation e) on R3F raycast events prevents the raycaster from triggering every occluded tile behind the cursor hit."]
    :polya/exercises
    [{:title "Neighbor ripple activation"
      :prompt "Lift active state into the grid parent and boost neighboring tiles within Manhattan distance 1 by half of lift-height."}
     {:title "Velocity-linked emissive glow"
      :prompt "Use (js/Math.abs (- (:target/y target) (.-y st))) to modulate r3f/set-emissive-rgb! while a tile is actively traveling."}]}

   :06-data-artefact
   {:polya/summary
    "Build a Parametric Brutalist Spiral Tower as a plain immutable EDN data value first—inspectable and unit-testable in Node—then translate it into R3F Hiccup with a tiny pure interpreter."
    :polya/concepts
    [{:concept/term "3D Primitives & Segments"
      :concept/analogy "Curved Shapes Built from Triangles"
      :concept/detail "Three.js primitives like cylinderGeometry, boxGeometry, and torusGeometry approximate smooth curves using flat polygons. Higher segment counts look smoother at the cost of extra triangles."}
     {:concept/term "Polar Circle Placement"
      :concept/analogy "Arranging Around a Ring"
      :concept/detail "Placing K columns around a ring of radius r steps angle theta evenly around 2*pi (a full turn) and converts angle + radius into floor coordinates with sine and cosine (x = r*sin(theta), z = r*cos(theta)), twisting each floor by twist-deg."}
     {:concept/term "Scene Blueprints as Pure Data"
      :concept/analogy "Architect's Plan Before Building"
      :concept/detail "Representing every slab, column, and crown as open EDN maps lets you inspect, validate, and unit-test the entire tower sculpture before Three.js builds a single mesh."}]
    :polya/understand
    ["Unknown: How to construct a multi-tier architectural sculpture whose structure can be audited, diffed, and tested before WebGL ever mounts."
     "Given: :tower/tiers, :tower/twist-deg, :tower/radius, and :tower/columns."
     "Condition: data/l06_data_artefact/scene-spec returns {:tower/parts [...]} of open namespaced EDN maps (:part/id, :part/kind, :part/position, :part/rotation, :part/size, :part/color); the scene merely maps those values to Hiccup."]
    :polya/plan
    ["Compute tapered floor slabs, twisted perimeter columns, and a crowning ring as plain EDN maps in discovery.lessons.data.l06-data-artefact/tower-parts."
     "Keep every part self-describing with namespaced keywords (:part/kind #{:slab :column :crown}) and numeric vectors."
     "Write pure part->geometry and render-part interpreters in scenes/l06_data_artefact.cljs, realizing children eagerly via (into [:group] (mapv render-part parts))."]
    :polya/carry-out
    {:explanation
     "Architecture becomes pure data transformation: changing tower parameters produces a brand-new EDN value tree you can inspect directly in the EDN Inspector tab."
     :code
     "(defn render-part\n  [{:part/keys [id kind position rotation\n                color roughness metalness] :as part}]\n  ^{:key id}\n  [:mesh {:position position\n          :rotation rotation\n          :cast-shadow true\n          :receive-shadow true}\n   (case kind\n     :slab   [:cylinderGeometry {:args (:part/size part)}]\n     :column [:boxGeometry {:args (:part/size part)}]\n     :crown  [:torusGeometry {:args (:part/size part)}])\n   [:meshStandardMaterial\n    {:color color :roughness roughness :metalness metalness}]])"
     :cljs-note
     "Always attach metadata ^{:key id} directly on the returned Hiccup element and realize sequences eagerly with mapv or (into [:group] ...)—never pass bare lazy seqs to Reagent."}
    :polya/look-back
    ["Rich Hickey lens: 'The Value of Values'—when a 3D world is an immutable EDN structure, you gain trivial serialization, structural tests in Node.js, and total decoupling from the renderer."
     "Compared with imperative loops or tangled JSX components in tcoppex/cljs-r3f-projects, a data-first pipeline makes structural bugs obvious before a single pixel renders."
     "Open the EDN Inspector tab right now to verify that every slab, column, and crown exists as readable Clojure data."]
    :polya/exercises
    [{:title "Add architectural fins"
      :prompt "Emit a new :fin part kind in tower-parts between alternating tiers and add a :fin branch to part->geometry."}
     {:title "Pure structural invariant"
      :prompt "Write a helper asserting that all :slab :part/position Y-coordinates increase strictly across tower tiers."}]}

   :07-procedural-instancing
   {:polya/summary
    "Generate custom revolved THREE.LatheGeometry from 2D profile vectors, render up to 320 orbiting shards in a single GPU draw call via [:instancedMesh], and dispose GPU buffers deterministically."
    :polya/concepts
    [{:concept/term "Inside BufferGeometry"
      :concept/analogy "Vertices, Triangles & Normals"
      :concept/detail "Under the hood, every mesh stores flat typed arrays of 3D vertex positions, triangle indices, and lighting normals—smoothly recomputed via .computeVertexNormals() after procedural shapes are generated."}
     {:concept/term "LatheGeometry & Back-Face Culling"
      :concept/analogy "Potter's Wheel & Two-Sided Walls"
      :concept/detail "Revolving a 2D [radius y] profile 360° creates a 3D vessel. GPUs skip back-facing triangles by default (back-face culling), so THREE/DoubleSide makes inner vessel walls visible."}
     {:concept/term "Draw Calls & InstancedMesh"
      :concept/analogy "320 Shards in 1 GPU Command"
      :concept/detail "Every separate [:mesh] triggers its own CPU-to-GPU draw call; [:instancedMesh] renders 40 to 320 copies of one geometry in 1 draw call using per-instance 4x4 transform matrices."}
     {:concept/term "GPU Memory (VRAM) & .dispose()"
      :concept/analogy "Manual Cleanup Outside JS GC"
      :concept/detail "JavaScript's garbage collector reclaims CPU objects, not graphics-card buffers in VRAM. Procedural geometries and textures must call .dispose() (via r3f/use-dispose!) when replaced or unmounted."}]
    :polya/understand
    ["Unknown: How to construct procedural revolved vessels and animate hundreds of orbiting shards smoothly without hundreds of draw calls or GPU memory leaks."
     "Given: :vessel/profile (:amphora, :chalice, :spindle), :vessel/segments, :swarm/count (40-320), :swarm/orbit-radius, and r3f instancing helpers."
     "Condition: Profile radii stay >= 0; LatheGeometry is memoized and cleaned up via r3f/use-dispose!; [:instancedMesh] uses a flat Float32Array seed buffer + pre-allocated scratch Object3D/Color and remounts cleanly via ^{:key count}."]
    :polya/plan
    ["Store 2D [r y] profile curves and deterministic shard-seed math in discovery.lessons.data.l07-procedural-instancing."
     "Build THREE.Vector2 points -> THREE.LatheGeometry inside react/useMemo and pass it straight to (r3f/use-dispose! lathe-geom)."
     "Pack static seeds into a Float32Array and update ^{:key count} [:instancedMesh {:args [nil nil count]}] in useFrame via r3f/apply-instance! + r3f/mark-instances-dirty!."]
    :polya/carry-out
    {:explanation
     "LatheGeometry revolves a 2D Clojure curve into a 3D mesh, while a pre-computed Float32Array seed buffer lets InstancedMesh batch 40-320 transforms into one WebGL draw call with zero per-frame allocations."
     :code
     "(let [lathe-geom (react/useMemo\n                   (fn []\n                     (let [pts (data/vessel-profile-points profile)\n                           v2s (into-array\n                                (map (fn [[r y]] (THREE/Vector2. r y)) pts))]\n                       (doto (THREE/LatheGeometry. v2s segments)\n                         (.computeVertexNormals))))\n                   #js [profile segments])]\n  (r3f/use-dispose! lathe-geom)\n  [:mesh {:geometry lathe-geom :cast-shadow true}\n   [:meshStandardMaterial {:color \"#cbd5e1\" :side THREE/DoubleSide}]])"
     :cljs-note
     "WebGL buffers created by new THREE.LatheGeometry live outside JS garbage collection—calling (r3f/use-dispose! lathe-geom) frees VRAM whenever profile or segments changes. Wrap [:instancedMesh {:args [nil nil count]}] in ^{:key count} because instance buffer capacity is fixed at mount."}
    :polya/look-back
    ["Rich Hickey lens: Respect the host honestly—profile points remain pure Clojure vectors, while manual Three.js allocations get explicit lifetime management at the boundary."
     "Rendering 320 separate [:mesh] elements creates 320 React nodes and 320 draw calls; [:instancedMesh] plus r3f/apply-instance! packs all transforms into one Float32Array upload."
     "Pre-packing shard seeds into a flat Float32Array once per parameter change eliminates Clojure map destructuring inside the 60fps loop."]
    :polya/exercises
    [{:title "Design a flared goblet profile"
      :prompt "Add a :goblet profile vector in data/l07_procedural_instancing.cljs keeping all radii >= 0 and inspect its LatheGeometry silhouette."}
     {:title "Animate per-instance colors"
      :prompt "Inside useFrame, pulse shard brightness with r3f/set-instance-color! and r3f/mark-instance-colors-dirty! using the pre-allocated scratch Color."}]}

   :08-cyber-pavilion
   {:polya/summary
    "Unite every lesson in a 100% procedural homage to tcoppex/cljs-r3f-projects/car-show: generalized emissive torus tunnel, scrolling procedural CanvasTexture grid floor, faceted crystal core, and dual colored spotlights."
    :polya/concepts
    [{:concept/term "Textures & UV Mapping"
      :concept/analogy "2D Sticker Wrapped on 3D Mesh"
      :concept/detail "A Texture paints a flat 2D image—here drawn in code onto an offscreen <canvas> via CanvasTexture—onto 3D triangles using (U, V) coordinates running from 0 to 1."}
     {:concept/term "Wrapping & UV Offset Scrolling"
      :concept/analogy "Infinite Treadmill Without Moving Meshes"
      :concept/detail "THREE/RepeatWrapping tiles the grid image seamlessly across the floor, and incrementing texture.offset.y each frame creates endless forward motion on a stationary plane mesh."}
     {:concept/term "Color Space (SRGBColorSpace)"
      :concept/analogy "Accurate Neon Colors"
      :concept/detail "Screens store colors in gamma-encoded sRGB while GPU lighting computes in linear space. Tagging THREE/SRGBColorSpace keeps neon floor lines saturated instead of washed out."}
     {:concept/term "Emissive Glow & Multi-Light Staging"
      :concept/analogy "Self-Lit Rings + Colored Spotlights"
      :concept/detail "Tunnel rings glow directly from self-lit :emissive RGB values without external lamps, while opposing colored SpotLights carve crisp shadows and highlights across the crystal core."}]
    :polya/understand
    ["Unknown: How to construct an atmospheric neon tunnel pavilion completely procedurally—fixing tcoppex car-show's hardcoded 14-ring arithmetic and per-frame Color allocations."
     "Given: :pavilion/ring-count (6-18), :pavilion/speed, :pavilion/palette (:synthwave, :emerald, :solar), :pavilion/core-facets (0-2)."
     "Condition: ring-frame (ring-z, ring-scale, ring-emissive-boost) generalizes cleanly to any ring-count; zero Color allocations in useFrame (r3f/set-emissive-rgb!); offscreen <canvas> grid uses THREE/SRGBColorSpace + RepeatWrapping + r3f/use-dispose!."]
    :polya/plan
    ["Define pure palettes and generalized (ring-z, ring-scale, ring-emissive-boost, ring-frame) math in discovery.lessons.data.l08-cyber-pavilion."
     "Draw a crisp neon tile grid onto an offscreen <canvas>, configure THREE/CanvasTexture with RepeatWrapping and THREE/SRGBColorSpace, and register r3f/use-dispose!."
     "Animate ring Z-positions, scales, emissive RGB values, crystal core rotation, and texture UV scrolling inside useFrame with zero allocations."]
    :polya/carry-out
    {:explanation
     "Pure math maps any ring count into smooth tunnel spacing and alternating palette colors, while pre-allocated Three.js references receive in-place RGB, transform, and UV offset updates."
     :code
     "(dotimes [i ring-count]\n  (when-let [mesh (.-current (nth ring-refs i))]\n    (let [z     (data/ring-z i ring-count sim-t)\n          sc    (data/ring-scale z ring-count)\n          boost (data/ring-emissive-boost z ring-count)]\n      (r3f/set-position! mesh 0.0 0.65 z)\n      (r3f/set-scale! mesh sc)\n      (if (even? i)\n        (r3f/set-emissive-rgb! mesh (* ar boost) (* ag boost) (* ab boost))\n        (r3f/set-emissive-rgb! mesh (* br boost) (* bg boost) (* bb boost))))))"
     :cljs-note
     "Three.js 0.170.0 removed legacy sRGBEncoding in favor of THREE/SRGBColorSpace. Setting colorSpace ensures crisp neon contrast on the CanvasTexture floor, and r3f/set-emissive-rgb! mutates existing Color objects without garbage collection."}
    :polya/look-back
    ["Rich Hickey lens: Every layer stays separated—palettes and ring-frame equations are pure EDN values; useFrame mutates only GPU refs; CanvasTexture disposal runs deterministically."
     "In tcoppex/cljs-r3f-projects/car-show, ring spacing assumed exactly 14 rings and allocated (THREE/Color.) objects inside the render loop; generalizing ring-frame + set-emissive-rgb! works for any count at steady memory."
     "Zero external .glb models or .png textures are loaded—the entire Neon Cyber-Pavilion boots instantaneously from ClojureScript code and data."]
    :polya/exercises
    [{:title "Create a fourth palette"
      :prompt "Add a :bioluminescent palette map in data/l08_cyber_pavilion.cljs with primary/secondary RGB triples and spotlight hex colors."}
     {:title "Pulse tunnel aperture"
      :prompt "Use m/smoothstep inside ring-scale to gently widen rings as they pass near the central crystal core."}]}

   :09-webgl-flex-html
   {:polya/summary
    "Render Flexbox UI layouts in 3D space two ways: pure ClojureScript Flexbox math extruded into WebGL meshes, and live DOM CSS Flexbox projected in 3D via @react-three/drei <Html transform>, written with kebab-case R3F tags."
    :polya/concepts
    [{:concept/term "WebGL Meshes vs. Projected DOM (<Html>)"
      :concept/analogy "Sculpted Signs vs. Holographic Browser Glass"
      :concept/detail "WebGL draws triangles inside <canvas> with real depth, shadows, and CanvasTextures; <Html transform> projects a real HTML/CSS Flexbox container over the canvas with CSS matrix3d() transforms."}
     {:concept/term "CSS Flexbox (Main & Cross Axis)"
      :concept/analogy "Tracks & Slack Distribution in 2D"
      :concept/detail "flex-direction sets the main axis (row horizontal, column vertical). flex-basis, flex-grow, and flex-shrink resolve sizes first, then justify-content and align-items distribute remaining slack."}
     {:concept/term "Coordinate Flip (Y-Down CSS -> Y-Up Three.js)"
      :concept/analogy "Flipping the Screen Origin to Center Stage"
      :concept/detail "CSS places [0, 0] at top-left (+Y down), whereas Three.js centers [0, 0, 0] (+Y up). Pure box-3d-coords translates every card box cleanly into centered 3D space."}
     {:concept/term "Kebab-Case Hiccup Parser (discovery.hiccup)"
      :concept/analogy "Pure Compiler Pass Before R3F Renders"
      :concept/detail "R3F expects camelCase tags like :boxGeometry, while Clojure prefers kebab-case. A tiny recursive pure function normalizes :box-geometry to :boxGeometry while keeping HTML/Reagent tags untouched."}]
    :polya/understand
    ["Unknown: How can we lay out interactive UI cards using Flexbox in Three.js—both directly in WebGL and with live HTML/CSS—while keeping scene data 100% pure EDN?"
     "Given: Container dimensions (3.4 x 2.6u = 340 x 260px at distanceFactor 4), :flex/direction, :flex/justify, :flex/align, :flex/gap, :flex/card-depth, and :flex/preset."
     "Condition: Both boards share identical geometry-to-pixel ratios, boxes never overflow or overlap, all Three.js scene tags use kebab-case parsed by discovery.hiccup, and CanvasTextures dispose on unmount."]
    :polya/plan
    ["Solve CSS Flexbox 1D sizing, overflow shrinking, justify-content, align-items, and Y-up conversion in pure ClojureScript (discovery.lessons.data.l09-webgl-flex)."
     "Write R3F scenes in idiomatic kebab-case (:box-geometry, :mesh-standard-material) and normalize via hiccup/normalize-r3f-tree."
     "Render extruded WebGL boxes with CanvasTextures alongside a pixel-matched [r3f/html {:transform true :distance-factor 4}] live interactive CSS Flexbox board."]
    :polya/carry-out
    {:explanation
     "One pure data specification drives both the extruded 3D WebGL geometry and the projected HTML CSS Flexbox container side by side."
     :code
     "(hiccup/normalize-r3f-tree\n [:group {:position [x 0.20 0.0]}\n  [:mesh {:cast-shadow true :receive-shadow true}\n   [:box-geometry {:args [width height depth]}]\n   [:mesh-standard-material {:color color :roughness 0.34}]]\n  [r3f/html {:transform true :distance-factor 4 :z-index-range [20 1]}\n   (r/as-element [:f> html-flex-panel {:board html-board}])]])"
     :cljs-note
     "Always pass :distance-factor 4 on 3D <Html transform> so 100px = 1.0 world unit (4/400), never set :occlude \"blending\" (which disables OrbitControls pointer events on the canvas), and wrap scene Hiccup in hiccup/normalize-r3f-tree."}
    :polya/look-back
    ["Rich Hickey lens: Flex layout math is a pure value-to-value function completely independent of React or Three.js; you can verify every invariant in Node before mounting a single WebGL quad."
     "Browser trade-offs: @react-three/drei <Html> gives real HTML/CSS Flexbox across every browser today, @react-three/uikit runs Yoga Flexbox directly inside WebGL meshes, and Chromium 157+'s experimental <canvas layoutsubtree> + texElementImage2D uploads live DOM nodes natively to WebGL."]
    :polya/exercises
    [{:title "Activate Hero 2:1:1 flex-grow split"
      :prompt "Switch :flex/preset to :hero-split so cards expand proportionally (grow 2:1:1) to consume remaining main-axis space across both WebGL and HTML boards."}
     {:title "Extruded 3D depth with grazing rim light"
      :prompt "Tilt both boards to 28°, thicken cards to 0.36u in :column :space-evenly mode, and add a warm amber rim light that catches true 3D extrusions."}]}})
