(ns discovery.lessons.outcomes
  "Pure ClojureScript end-of-lesson mastery checklists across all 15 lessons,
   stating concrete concepts and skills every student should know at the end.
   Zero Three.js, React, Reagent, or DOM imports.")

(def by-lesson
  "Map from :lesson/id to vector of {:outcome/skill :outcome/check} outcomes."
  {:01-minimal-stage
   [{:outcome/skill "The 3D Rendering Pipeline"
     :outcome/check "Explain how Scene, Camera, Light, Mesh (Geometry + Material), and WebGL Renderer combine to paint each frame."}
    {:outcome/skill "Right-Handed Y-Up Coordinates"
     :outcome/check "Locate objects along +X (right), +Y (up), and +Z (toward the viewer) around origin [0 0 0]."}
    {:outcome/skill "Camera FOV & Projection Matrix"
     :outcome/check "Predict narrow telephoto (25 deg) vs. wide-angle (85 deg) lens distortion and sync cam.fov without resetting OrbitControls."}
    {:outcome/skill "Data-Driven Hiccup in One Persistent Canvas"
     :outcome/check "Keep WebGL context alive across parameter changes while driving geometries and light modes from pure EDN."}]

   :02-transforms-hierarchy
   [{:outcome/skill "Translation, Rotation & Scale in Radians"
     :outcome/check "Convert degree sliders once via deg->rad and apply Euler angles following Three.js right-hand rotation conventions."}
    {:outcome/skill "Nested [:group] Transform Hierarchies"
     :outcome/check "Compose parent/child [:group] nodes so planetary orbit, radial offset, axial tilt, and moons propagate cleanly."}
    {:outcome/skill "Local Origin Pivots vs. World Motion"
     :outcome/check "Create orbital motion by offsetting a mesh inside a rotating parent group instead of computing world trig manually."}
    {:outcome/skill "PointLight vs. Emissive Self-Glow"
     :outcome/check "Distinguish lights that illuminate neighbors (:pointLight) from material :emissive surfaces like the Sun."}]

   :03-time-and-motion
   [{:outcome/skill "Epochal Time Model (State vs. Render Loop)"
     :outcome/check "Separate discrete React atom changes from continuous 60-120 fps GPU transforms inside useFrame."}
    {:outcome/skill "Delta Time & Tab-Switch Clamping"
     :outcome/check "Scale velocities by clamped (min delta 0.05) so motion stays identical on 60 Hz and 144 Hz monitors."}
    {:outcome/skill "Zero-Allocation Frame Loops"
     :outcome/check "Mutate existing Euler handles via useRef and r3f/set-rotation! with zero per-frame vector or map allocations."}
    {:outcome/skill "Monotonic Pause & Resume"
     :outcome/check "Accumulate elapsed-ref cleanly so pausing freezes phase without timeline jumps upon resuming."}]

   :04-lighting-pbr
   [{:outcome/skill "PBR Surface Calibration (Roughness & Metalness)"
     :outcome/check "Control mirror vs. chalk highlights via :roughness and dielectric vs. metallic reflectance via :metalness."}
    {:outcome/skill "Environment Reflections (envMap)"
     :outcome/check "Supply a studio reflection CanvasTexture so smooth metals gleam even in dark studio backdrops."}
    {:outcome/skill "Spherical Coordinates & Three.js r170 Decay"
     :outcome/check "Place spot/point lights with spherical->cartesian and pass :decay 0 so physical falloff does not dim studio rigs."}
    {:outcome/skill "Shadow Maps & Reagent Dash-Piercing"
     :outcome/check "Enable shadows with string keys (\"shadow-mapSize-width\", \"shadow-bias\") and dispose procedural textures deterministically."}]

   :05-interaction-damping
   [{:outcome/skill "Screen-to-3D Pointer Raycasting"
     :outcome/check "Explain how Three.js casts a camera ray through 2D mouse pixels to detect clicked and hovered meshes."}
    {:outcome/skill "Occlusion Control via .stopPropagation"
     :outcome/check "Halt raycast bubbling at the frontmost intersected mesh so occluded meshes behind it do not trigger."}
    {:outcome/skill "Exponential Frame-Rate Damping (m/damp)"
     :outcome/check "Smoothly converge positions and scales with lerp(cur, target, 1 - exp(-lambda * dt)) without spring libraries."}
    {:outcome/skill "Ref-Safe Component Composition"
     :outcome/check "Keep animated transforms off Hiccup props on the inner mesh so React state toggles never snap animated tiles back."}]

   :06-data-artefact
   [{:outcome/skill "Parametric Primitives & Polygon Budgets"
     :outcome/check "Combine cylinder, box, and torus primitives with tuned radial segments for balanced silhouette quality."}
    {:outcome/skill "Polar Coordinates & Helical Stacking"
     :outcome/check "Distribute columns symmetrically around 2*pi radii and apply progressive per-tier yaw twists."}
    {:outcome/skill "Data-First World Blueprints"
     :outcome/check "Represent an entire multi-part 3D sculpture as open namespaced EDN testable in Node before WebGL mounts."}
    {:outcome/skill "Eager Hiccup Realization & Keying"
     :outcome/check "Translate pure part maps via a minimal interpreter using mapv and ^{:key id} without lazy-seq bugs."}]

   :07-procedural-instancing
   [{:outcome/skill "Custom BufferGeometry & Vertex Normals"
     :outcome/check "Revolve 2D [r y] profiles into THREE.LatheGeometry, recompute vertex normals, and enable THREE/DoubleSide."}
    {:outcome/skill "Single-Draw-Call InstancedMesh"
     :outcome/check "Render up to 320 animated shards in 1 GPU draw call using typed Float32Array seeds and scratch Object3D/Color."}
    {:outcome/skill "Deterministic GPU VRAM Cleanup"
     :outcome/check "Pair procedural geometries and textures with r3f/use-dispose! so GPU buffers never leak across swaps."}
    {:outcome/skill "Keying Fixed-Capacity Instance Buffers"
     :outcome/check "Re-mount [:instancedMesh] cleanly with ^{:key count} when total buffer capacity increases."}]

   :08-cyber-pavilion
   [{:outcome/skill "Procedural CanvasTextures & UV Scrolling"
     :outcome/check "Draw tile grids onto offscreen <canvas> elements with RepeatWrapping and animate texture.offset.y in useFrame."}
    {:outcome/skill "Linear Workflow & SRGBColorSpace"
     :outcome/check "Tag color CanvasTextures as THREE/SRGBColorSpace in Three.js r170 so neon emissive hues stay saturated."}
    {:outcome/skill "Parametric Generalization"
     :outcome/check "Derive normalized tunnel depth/scale/emissive curves for any ring count instead of hardcoding fixed counts."}
    {:outcome/skill "In-Place Emissive Mutation & Dual Spots"
     :outcome/check "Update material emissive colors cleanly via r3f/set-emissive-rgb! alongside opposing colored spotlights."}]

   :09-webgl-flex-html
   [{:outcome/skill "WebGL Meshes vs. <Html> vs. HTML-in-Canvas"
     :outcome/check "Compare extruded 3D WebGL UI meshes, projected Drei <Html transform> DOM panels, and shader-sampled textures."}
    {:outcome/skill "1D Flexbox Solving & Y-Up Conversion"
     :outcome/check "Compute flex-basis, flex-grow/shrink, justify-content, align-items, and CSS-to-Three.js Y-up coordinates purely."}
    {:outcome/skill "Kebab-Case Hiccup Normalization"
     :outcome/check "Normalize Clojure kebab-case tags (:box-geometry) into R3F camelCase while preserving DOM/Reagent keywords."}
    {:outcome/skill "Progressive HTML-in-Canvas & Security"
     :outcome/check "Feature-detect volatile gl.texElementImage2D() and fall back safely to untainted SVG <foreignObject> + ShaderMaterial."}]

   :10-textures-shaders-globe
   [{:outcome/skill "Multi-Map PBR Spherical UV Alignment"
     :outcome/check "Combine sRGB albedo/clouds with linear bump and roughness maps wrapped seamlessly across date-line UVs."}
    {:outcome/skill "Pure TopoJSON Decoding & Antimeridian Safety"
     :outcome/check "Decode delta-encoded quantized arcs (~idx reversal) and split >180 deg jumps so Earth borders align without streaks."}
    {:outcome/skill "Vertex vs. Fragment GLSL Shaders"
     :outcome/check "Displace surface normals in vertex shaders (gl_Position) and craft Fresnel/noise/toon lighting in fragment shaders."}
    {:outcome/skill "Uniforms, Varyings & Shader Contracts"
     :outcome/check "Sync animated uTime and uWaveAmp uniforms from ClojureScript without redeclaring Three.js built-ins."}]

   :11-dataviz-vega-gapminder
   [{:outcome/skill "Declarative Vega-Lite-3D Grammar"
     :outcome/check "Compile open EDN data, encodings, and mark types (:sphere, :bar, :pin) independently of Three.js scene wiring."}
    {:outcome/skill "Logarithmic & Volume-Preserving Scales"
     :outcome/check "Use base-10 log scales for exponential GDP spans and cube-root (cbrt) scales so 3D sphere volume tracks population."}
    {:outcome/skill "Resolving 3D Depth Ambiguity"
     :outcome/check "Anchor floating 3D points with grounded drop-stems, 3D trails, and non-blocking .viz3d-tooltip overlays."}
    {:outcome/skill "Zero-Alloc Timeline Interpolation"
     :outcome/check "Precompute Float32Array keyframe tables and advance multi-decade Gapminder sweeps at 60fps without React churn."}]

   :12-stat-distributions
   [{:outcome/skill "Gaussian KDE & Silverman Bandwidth"
     :outcome/check "Compute Silverman rule-of-thumb bandwidths and evaluate extruded 3D kernel density ridges that stay non-negative and integrate near 1.0."}
    {:outcome/skill "Density-Normalized 3D Histograms"
     :outcome/check "Partition continuous intervals into equal-width bins weighted by count / (n * binWidth) across shared Y scales rendered in 1 InstancedMesh call."}
    {:outcome/skill "Tukey 1.5xIQR Box Plots & Rainclouds"
     :outcome/check "Assemble Hyndman-Fan Q1/Median/Q3 boxes, 1.5*IQR whiskers, Mean diamonds, and outlier spheres paired with KDE clouds to catch multimodality."}
    {:outcome/skill "Multi-Distribution Comparison in Z-Lanes"
     :outcome/check "Separate up to 5 statistical groups cleanly along front-to-back Z ridgeline lanes paired with floor rug ticks and exact invariant checks."}
    {:outcome/skill "Small-Multiple 3D Facets & 60 FPS Morphing"
     :outcome/check "Partition disjoint 1x2 and 2x2 pedestal trays under one shared density scale and morph ridges, histograms, Tukey boxes, and sorted rug points across epoch keyframes."}]

   :13-unit-aggregation
   [{:outcome/skill "Equal-Footprint Marks & Unstacked Radial Dispersion"
     :outcome/check "Render Disc, Square, and Octagon marks via keyed [:instanced-mesh] and switch cleanly between mixed stacks and center-max radial color clusters."}
    {:outcome/skill "Prefix-Sum Stacking & Conservation Invariants"
     :outcome/check "Conserve sum and count across every facet split/collapse while proving :center-is-max?, :same-color-stacks?, and strictly ordered Y bounds."}
    {:outcome/skill "1,000,000 (1e6) Points in 1 WebGL Shader Draw Call"
     :outcome/check "Partition exact Hamilton-apportioned buckets across <= 64 uSegBox uniforms and stream 1e6 SDF-clipped point sprites via THREE.Points."}
    {:outcome/skill "Adaptive Grid/Radial Layouts & Instance Picking"
     :outcome/check "Morph smoothly from Grid to size-ranked Radial rings past threshold and inspect tokens/cells accurately via event.instanceId or pedestal picking."}]

   :14-graph-embeddinggemma2
   [{:outcome/skill "Graph Topology as Immutable Data & Compact Binary"
     :outcome/check "Decode dense 768-d EmbeddingGemma 2 k-NN graphs from little-endian DataView buffers alongside normalized manifold, PCA, and sphere coords."}
    {:outcome/skill "2-Draw-Call 3D Graphs (Points + Instanced Bézier Lines)"
     :outcome/check "Render 10,097 nodes and 26,000 curved Bézier edges at 60fps with InstancedBufferGeometry + ShaderMaterial and GPU alpha cluster/threshold filtering."}
    {:outcome/skill "3D GPU Bézier Curves & Holten Edge Bundling"
     :outcome/check "Evaluate outward spherical Quadratic arcs, antisymmetric Cubic S-Curves, and cluster-centroid Bundled Bézier splines deterministically in discovery.bezier and GLSL."}
    {:outcome/skill "GPU Manifold <-> PCA <-> Sphere Layout Morphing"
     :outcome/check "Interpolate smoothly via mix(aFrom, position, uMorph) in vertex shaders while syncing geometry attributes for exact screen picking."}
    {:outcome/skill "Ego-Network Inspection & Curved Overlay Sync"
     :outcome/check "Tune raycaster.params.Points.threshold and render 1-hop golden neighbor subgraphs matching active Bézier mode, curvature, and segments."}]

   :15-cosmograph-gpu-graph
   [{:outcome/skill "Cosmograph Architecture & License Layers"
     :outcome/check "Distinguish MIT @cosmos.gl/graph (2D-only GPU kernel) from CC-BY-NC-4.0 @cosmograph/cosmos (live 2D+3D orbit & depth cueing) and @cosmograph/cosmograph (DuckDB-WASM SQL, Parquet, Timeline, vgplot)."}
    {:outcome/skill "Runtime 2D/3D GPU Forces & Orbit Camera"
     :outcome/check "Toggle spaceDimensions (2 vs. 3) at runtime without reloading data, and pair pointSphereShading, pointDepthFade, and cameraFov with ready-gated setCameraState."}
    {:outcome/skill "GPU Force Simulation & Spatial-Hash Tuning"
     :outcome/check "Configure GPU many-body repulsion, link springs, antiprism Clustering Force, Seed Attractors, and Spatial-Hash Collision Force via stride-3 Float32Array buffers."}
    {:outcome/skill "Rational Conic Bézier Links (conicParametricCurve)"
     :outcome/check "Shape 2D/3D WebGL2 graph edges via curvedLinkControlPointDistance, rational conic weight w (elliptic vs. hyperbolic), and curvedLinkSegments."}
    {:outcome/skill "Honest WebGL2 Library Lifecycle & Closure Safety"
     :outcome/check "Manage async Graph(div, cfg) lifecycle with #js {\"dimensions\" 3 \"dontRescale\" true}, setConfigPartial, transition-safe render(alpha, 0), and string-keyed ^js interop in :advanced builds."}
    {:outcome/skill "Data-Viz Graph Engine Selection"
     :outcome/check "Decide objectively when to choose custom Three.js shaders (Lesson 14) vs. Cosmograph (@cosmograph/cosmos for >50k 2D/3D GPU physics) vs. Sigma.js or react-force-graph-3d."}]})
