(ns discovery.lessons.guides-extensions
  "Pure ClojureScript Pólya pedagogical guides for extension lessons (09+),
   kept separate from core guides to stay well within AST file limits.")

(def extension-guides
  {:09-webgl-flex-html
   {:polya/summary
    "Render Flexbox UI layouts in 3D three ways: pure ClojureScript Flexbox extruded into WebGL meshes, live DOM projected via @react-three/drei <Html transform>, and HTML-in-Canvas (<canvas layoutsubtree> + gl.texElementImage2D() with SVG <foreignObject> -> CanvasTexture + ShaderMaterial fallback)."
    :polya/concepts
    [{:concept/term "WebGL Meshes vs. Projected DOM (<Html>)"
      :concept/analogy "Sculpted Signs vs. Holographic Browser Glass"
      :concept/detail "WebGL draws triangles inside <canvas> with real depth, shadows, and CanvasTextures; <Html transform> projects a real HTML/CSS Flexbox container over the canvas with CSS matrix3d() transforms."}
     {:concept/term "HTML-in-Canvas (<canvas layoutsubtree> & texElementImage2D)"
      :concept/analogy "DOM Flexbox Directly Inside a WebGL Texture"
      :concept/detail "Chrome 157+ experiments with <canvas layoutsubtree> + gl.texElementImage2D() to upload live DOM subtrees straight into WebGL textures. Modern Web Guidance treats canvas-html as a volatile single-engine feature, so we pair feature-detection with a progressive SVG <foreignObject> -> CanvasTexture + ShaderMaterial fallback."}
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
    ["Unknown: How can we lay out interactive UI cards using Flexbox in Three.js—in native WebGL meshes, projected HTML/CSS, and inside a WebGL shader texture—while keeping scene data 100% pure EDN?"
     "Given: Container dimensions (3.4 x 2.6u = 340 x 260px at distanceFactor 4), :flex/render-mode (:compare | :webgl | :html | :html-in-canvas), :flex/direction, :flex/justify, :flex/align, :flex/gap, :flex/card-depth, and :flex/preset."
     "Condition: Boxes never overflow or overlap, Three.js scene tags use kebab-case parsed by discovery.hiccup, HTML-in-Canvas feature-detects gl.texElementImage2D safely and falls back via self-contained SVG <foreignObject> (zero external URLs so WebGL never taints), and textures/shaders dispose on unmount."]
    :polya/plan
    ["Solve CSS Flexbox 1D sizing, overflow shrinking, justify-content, align-items, and Y-up conversion plus pure XHTML-in-SVG and wave GLSL shaders in discovery.lessons.data.l09-webgl-flex."
     "Write R3F scenes in idiomatic kebab-case (:box-geometry, :mesh-standard-material) and normalize via hiccup/normalize-r3f-tree."
     "Render extruded WebGL boxes alongside pixel-matched [r3f/html] CSS Flexbox, or switch to l09_html_in_canvas to upload live DOM/SVG Flexbox into a rippling ShaderMaterial texture."]
    :polya/carry-out
    {:explanation
     "One pure data specification drives extruded WebGL geometry, projected <Html transform>, and HTML-in-Canvas WebGL shader textures."
     :code
     "(hiccup/normalize-r3f-tree\n [:group {:position [x 0.20 0.0]}\n  [:mesh {:cast-shadow true :receive-shadow true}\n   [:box-geometry {:args [width height depth]}]\n   [:mesh-standard-material {:color color :roughness 0.34}]]\n  [r3f/html {:transform true :distance-factor 4 :z-index-range [20 1]}\n   (r/as-element [:f> html-flex-panel {:board html-board}])]])"
     :cljs-note
     "Pass :distance-factor 4 on 3D <Html transform> so 100px = 1.0u, never set :occlude \"blending\" (breaks OrbitControls), keep fallback CanvasTextures in linear NoColorSpace for raw ShaderMaterial texture2D sampling, and dispose via r3f/use-dispose!."}
    :polya/look-back
    ["Rich Hickey lens: Flex layout math is a pure value-to-value function completely independent of React or Three.js; you can verify every invariant in Node before mounting a single WebGL quad."
     "Browser trade-offs: @react-three/drei <Html> preserves real DOM Flexbox everywhere today; @react-three/uikit runs Yoga inside WebGL; Chrome 157+ <canvas layoutsubtree> + gl.texElementImage2D() is a volatile canvas-html API per Modern Web Guidance, so pairing it with self-contained SVG <foreignObject> -> CanvasTexture + ShaderMaterial ensures reliable cross-browser WebGL shader effects."]
    :polya/exercises
    [{:title "Activate Hero 2:1:1 flex-grow split"
      :prompt "Switch :flex/preset to :hero-split so cards expand proportionally (grow 2:1:1) to consume remaining main-axis space across both WebGL and HTML boards."}
     {:title "Extruded 3D depth with grazing rim light"
      :prompt "Tilt both boards to 28°, thicken cards to 0.36u in :column :space-evenly mode, and add a warm amber rim light that catches true 3D extrusions."}
     {:title "Render HTML Flexbox inside a WebGL Shader"
      :prompt "Switch Render Mode to HTML-in-Canvas to render live CSS Flexbox into a WebGL texture deformed by a custom wave ShaderMaterial."}]}

   :10-textures-shaders-globe
   {:polya/summary
    "Decode real Natural Earth 110m TopoJSON continents and shared country borders onto a multi-map PBR 3D Globe (Albedo, Bump, Roughness, Clouds), and drop down into four custom GLSL ShaderMaterials."
    :polya/concepts
    [{:concept/term "UV Mapping & Multi-Map PBR Textures"
      :concept/analogy "Gift-Wrapping + Tactile Paint Channels"
      :concept/detail "Equirectangular (u, v) wraps a 2D canvas onto a 3D sphere. One mesh combines an sRGB Albedo :map with linear :bump-map mountain relief and a :roughness-map making oceans glossy (0.18) and land matte (0.86)."}
     {:concept/term "TopoJSON Decoding & Antimeridian Safety"
      :concept/analogy "Delta-Encoded Shared Arcs -> Sphere XYZ"
      :concept/detail "TopoJSON stores country borders once as quantized delta-encoded integer arcs (~idx reverses an arc). lon-lat->sphere-xyz aligns coordinates to Three.js SphereGeometry while skipping segments > 180° longitude to prevent antimeridian chords across the globe."}
     {:concept/term "Vertex Shader (GPU Shape Shifter)"
      :concept/analogy "Moving Mesh Vertices Before Painting"
      :concept/detail "Runs once per 3D vertex to output gl_Position. Used for ocean waves, swaying flags, or undulating hulls by offsetting position + normal * wave directly on the GPU."}
     {:concept/term "Fragment Shader (GPU Pixel Painter)"
      :concept/analogy "Custom Per-Pixel Light & Ink Equation"
      :concept/detail "Runs once per screen pixel inside triangles to set gl_FragColor—ideal for Fresnel rim halos, 3D seam-free noise fields, scanlines, and quantized toon/cel shading."}
     {:concept/term "Uniforms, Attributes & Varyings"
      :concept/analogy "Shared Constants, Vertex Data & Interpolators"
      :concept/detail "Attributes (position, normal, uv) differ per vertex; Uniforms (uTime, uSunDir, uWaveAmp) are shared from ClojureScript; Varyings smoothly blend values from Vertex Shader to Fragment Shader."}]
    :polya/understand
    ["Unknown: How do we decode Natural Earth 110m TopoJSON continents and shared borders onto a seam-free 3D Globe, and when should we switch from MeshStandardMaterial to raw GLSL ShaderMaterial?"
     "Given: Quantized TopoJSON (countries-110m.json + pure sample-topology fallback), equirectangular (u, v) -> unit sphere [nx ny nz], :globe/map-source (:topojson vs :procedural), :globe/show-topojson?, PBR vs 4 GLSL modes, Fresnel power, wave amp, and spin speed."
     "Condition: Delta-encoded arcs decode identically forward and bitwise-reversed, antimeridian jumps (>180° lon) break subpaths without ocean streaks, border :line-segments spin in lockstep inside globe-ref, and Albedo/Clouds use SRGBColorSpace while Bump/Roughness stay linear."]
    :polya/plan
    ["Decode quantized delta-encoded arcs, bitwise-complement reversed refs, stitched land rings, and antimeridian-safe sphere XYZ segments in pure ClojureScript (discovery.topojson)."
     "Paint Natural Earth 110m continents onto Albedo/Bump/Roughness canvases (or procedural fallback) and draw each shared border once via [:line-segments] inside the spinning globe group."
     "Expose five shader families in pure GLSL strings (l10_shaders.cljs), dispose CanvasTextures + BufferGeometries via r3f/use-dispose!, sync uniforms in useEffect, and animate uTime in useFrame."]
    :polya/carry-out
    {:explanation
     "Toggle between Natural Earth TopoJSON + PBR textures and custom GLSL ShaderMaterials while shared country border :line-segments rotate in lockstep inside the globe group."
     :code
     "(let [coords (topo/arcs->segment-coords topology border-r)]\n  (set-position-attr! border-geom coords))\n[:group {:ref globe-ref}\n [:mesh [:sphere-geometry {:args [1.6 64 48]}]\n  [:mesh-standard-material {:map albedo-tex :bump-map bump-tex\n                            :roughness-map rough-tex :roughness 1.0}]]\n [:line-segments {:geometry border-geom}\n  [:line-basic-material {:color \"#7dd3fc\" :transparent true}]]]"
     :cljs-note
     "Align lon-lat->sphere-xyz to Three.js SphereGeometry with phi = deg->rad(lon + 180) and [-r*cos(phi)*cos(lat), r*sin(lat), r*sin(phi)*cos(lat)]. Never redeclare Three.js built-ins in ShaderMaterial, and keep Bump/Roughness linear."}
    :polya/look-back
    ["TopoJSON avoids duplicate border geometry (every shared frontier draws once in one :line-segments buffer) and boots offline with sample-topology before fetching countries-110m.json."
     "Classic reasons shaders exist: (1) GPU vertex wave displacement, (2) view-angle Fresnel rim glow / atmospheres, (3) seam-free 3D procedural noise fields, (4) stylized toon/cel lighting & outlines, and (5) specialized PBR surface blending."
     "Using ring->equirect-subpaths to unwrap/split antimeridian rings (>180°) prevents horizontal fill stripes across the Pacific when painting Natural Earth 110m continents onto CanvasTextures."]
    :polya/exercises
    [{:title "Expose UV Wrapping, Bump Relief & TopoJSON Borders"
      :prompt "Keep :globe/map-source on :topojson with :globe/show-topojson? true, enable :globe/show-uv-grid?, hide clouds, and boost :globe/bump-scale to 0.16 to inspect UV alignment against Natural Earth continents, borders, and glossy oceans."}
     {:title "GPU Vertex Waves + Solar Fresnel Rim"
      :prompt "Switch to :vertex-waves (wave-amp 0.20, fresnel-power 2.0) to watch real-time GPU normal displacement alongside the additive Fresnel atmosphere shader."}]}

   :11-dataviz-vega-gapminder
   {:polya/summary
    "Compile an open Vega-Lite-3D grammar specification into an animated 1952–2024 Gapminder chart across 24 nations, pairing log/cbrt perceptual scales, depth drop-stems, 3D trajectories, and zero-allocation 60fps updates."
    :polya/concepts
    [{:concept/term "Grammar of Graphics & Vega-Lite"
      :concept/analogy "Data Columns -> Visual Channels -> Marks"
      :concept/detail "Instead of hand-placing meshes, a declarative grammar maps columns to channels: X = GDP/capita, Y = Life Expectancy, Z = Fertility or Region lane, Size = Population, and Color = Region, rendered as :sphere bubbles, :bar columns, or :pin lollipops."}
     {:concept/term "3D Visual Encodings & Log/Cbrt Scales"
      :concept/analogy "Fair Perceptual Proportions in 3D"
      :concept/detail "Base-10 log compresses exponential GDP multiples ($1k, $10k, $100k) into equal X spacing. Cube-root (cbrt) scales bubble radius so 3D sphere volume (r^3) stays proportional to population rather than exaggerating mega-nations."}
     {:concept/term "3D WebGL Libraries: SandDance, vega-morphcharts, VRIA, DXR & Counterpoint"
      :concept/analogy "3D Visualization Ecosystem & Trade-offs"
      :concept/detail "Microsoft SandDance + vega-deck.gl / vega-morphcharts pioneered GPU-instanced unit charts; VRIA brought Vega-Lite to WebXR; DXR targeted Unity; Counterpoint tackles zero-alloc transitions. discovery.vegalite3d brings that pure EDN grammar directly to R3F."}
     {:concept/term "Zero-Alloc 60fps State & Depth Drop-Stems"
      :concept/analogy "Smooth Animation + Grounded Spatial Depth"
      :concept/detail "Floating 3D dots lose depth perception! Grounded vertical drop-stems and 3D trails anchor every mark to y = -1.8, while useFrame advances year-ref and mutates mesh transforms via r3f/set-position! with zero React state churn."}]
    :polya/understand
    ["Unknown: How can a pure ClojureScript Vega-Lite-3D grammar drive smooth 1952–2024 Gapminder animations across 3 mark types, 3 Z-axis encodings, 3D trails, and interactive hover tooltips at 60fps?"
     "Given: 24 countries across 5 world regions at keyframes [1952 1965 1980 1995 2010 2024], :viz/year, :viz/auto-play?, :viz/play-speed, :viz/mark (:sphere | :bar | :pin), :viz/z-encoding (:fertility | :region | :flat-2d), :viz/show-trails?, :viz/show-stems?, and :viz/region-filter."
     "Condition: GDP interpolates log-linearly across keyframes, every compiled mark satisfies finite bounded coordinates and positive sizes (:viz/invariant-check), trails and textures dispose cleanly, and .viz3d-tooltip stays non-blocking."]
    :polya/plan
    ["Implement pure scales (scale-linear, scale-log, scale-sqrt, scale-cbrt, scale-nominal), axis-ticks, and compile-spec in discovery.vegalite3d with zero Three.js or DOM imports."
     "Model the 24-country Gapminder dataset, continuous year interpolator, 3D trail polylines, and :viz/invariant-check in discovery.lessons.data.l11-dataviz-gapminder."
     "Render marks, grounded drop-stems, BufferGeometry trails, CanvasTexture axis/year banners, and [r3f/html] .viz3d-tooltip overlays in scenes/l11_dataviz_gapminder.cljs using zero-alloc useFrame updates."]
    :polya/carry-out
    {:explanation
     "Pure grammar compilation turns Gapminder rows into bounded 3D mark descriptors, while useFrame advances year-ref and mutates mesh transforms in place."
     :code
     "(let [{:vl/keys [marks invariant-check]} (vl/compile-spec (vega-lite-3d-spec opts) rows)]\n  (assoc spec :viz/marks marks :viz/invariant-check invariant-check))\n;; Hover/click country detail card without blocking OrbitControls:\n[r3f/html {:position [x (+ y 0.36) z] :z-index-range [20 1]}\n (r/as-element [:div.viz3d-tooltip ...])]"
     :cljs-note
     "Prefer scale-cbrt for 3D bubble radius so volume scales with population. Never pass :occlude \"blending\" on [r3f/html] inside OrbitControls, set pointer-events: none on .viz3d-tooltip, and call r3f/use-dispose! on trail BufferGeometries and CanvasTextures."}
    :polya/look-back
    ["Rich Hickey lens: Separating the Vega-Lite-3D grammar (values) from the 60fps timeline ref (epochal time) lets Node tests assert log-scale decade spacing, cbrt volume invariance, and :flat-2d Z === 0 without WebGL."
     "Encoding choices matter: :fertility Z traces global demographic transitions in 3D, :region lanes separate continents cleanly for bar comparisons, and :flat-2d collapses Z = 0 to recover classic 2D scatter clarity."
     "Drop-stems plus 1952–2024 trails transform ambiguous 3D scatter dots into readable historical trajectories across income, health, and family size."]
    :polya/exercises
    [{:title "Explore 2024 Global Progress & 3D Trails"
      :prompt "Pause auto-play at year 2024 with :sphere bubbles, :fertility Z-encoding, 3D trails, and drop-stems across :all regions to see every nation's 72-year sweep toward higher income, longer life, and smaller families."}
      {:title "Compare Asia Surge in 3D Bars by Region"
       :prompt "Set :viz/region-filter to :asia at year 2024 with :viz/mark :bar and :viz/z-encoding :region to compare East, South, and Southeast Asian countries as grounded 3D columns."}]}

   :12-stat-distributions
   {:polya/summary
    "Visualize and compare up to five statistical distributions simultaneously in 3D using extruded Gaussian KDE ridges, InstancedMesh histograms, Tukey 1.5*IQR box plots, rainclouds, 3D small-multiple facets (:none, :cols, :grid), and 60fps keyframe transitions."
    :polya/concepts
    [{:concept/term "Gaussian KDE & Silverman's Rule-of-Thumb"
      :concept/analogy "Replacing Jagged Buckets with a Smooth Sum of Bells"
      :concept/detail "Each sample drops a smooth Gaussian bell of width h (0.9 * min(SD, IQR/1.34) * n^(-0.2)). Lower bandwidth reveals subtle bimodal humps; higher bandwidth smooths noise—all morphed in beveled ribbon BufferGeometries."}
     {:concept/term "Density-Normalized 3D Histograms"
      :concept/analogy "Comparing Groups Fairly Regardless of Bin Count"
      :concept/detail "Instead of raw bar counts that shrink as bins narrow, divide each bucket by (n * binWidth) so total bar area equals 1.0 under every setting, matching KDE height along the shared Y axis in 1 damped InstancedMesh."}
     {:concept/term "3D Tukey Box Plot Anatomy (IQR, Fences & Outliers)"
      :concept/analogy "Quartiles Inside a Glass Block + Mean Diamond + Outlier Pearls"
      :concept/detail "Hyndman-Fan type-7 quartiles form a translucent Q1–Q3 box split by a bright Median divider, flanked by 1.5*IQR fences, a golden Mean octahedron (tracking skewness), and crimson outlier spheres beyond whiskers."}
     {:concept/term "Rainclouds (Fixing Boxplot Blindness)"
      :concept/analogy "A Smooth Cloud Rising Above Its Box-and-Whisker Shadow"
      :concept/detail "Identical IQRs and medians can hide twin peaks or skewed holes. Pairing the translucent KDE ridge behind its compact front Tukey boxplot + raw floor rug lets you spot both summary quantiles and true shape at a glance."}
     {:concept/term "3D Small-Multiple Faceting (Shared Global Y Scale)"
      :concept/analogy "Putting Subgroups on Separate Pedestals Under One Shared Ceiling"
      :concept/detail "Splitting distributions across Split Columns (1x2) or a Grid (2x2) partitions world X and Z into disjoint pedestal trays while sharing one global peak density ceiling so flatter, wider panels shrink honestly in height."}
     {:concept/term "Zero-Allocation Keyframe Transitions (useFrame)"
      :concept/analogy "Precompiling Keyframes Once, Streaming Typed Buffers at 60 FPS"
      :concept/detail "Compile 3 regime keyframes (t = 0.0 -> 0.5 -> 1.0) once in useMemo, flatten into Float32Arrays, and smoothly damp vertex buffers and InstancedMesh matrices inside useFrame without allocating a single ClojureScript map per frame."}]
    :polya/understand
    ["Unknown: How can we compute accurate order statistics, KDE curves, and density histograms purely in ClojureScript, then facet and morph them smoothly in Three.js at 60fps without React allocation churn?"
     "Given: Five deterministic sample groups across ML Inference Latency (ms), Alpine Elevation Temps (°C), and Checkout Session Value ($) with configurable plot type, 1x1/1x2/2x2 facets, and continuous epoch transitions."
     "Condition: Shared global Y density ceiling across all facets, strictly disjoint facet pedestal bounds, monotone quartile/order conservation across every interpolated epoch t in [0, 1], and full GPU BufferGeometry/texture disposal."]
    :polya/plan
    ["Implement pure KDE, quantiles, and conservation checks in discovery.distributions and small-multiple facet projections + keyframe interpolation in discovery.distributions-facet."
     "Compile fixed-topology BufferGeometries & typed keyframe Float32Arrays in stat_morph.cljs alongside pedestal trays in stat_stage.cljs and scene bindings in stat_distributions.cljs."]
    :polya/carry-out
    {:explanation
     "Pure keyframe compilation projects 3 regime frames under one global peak density, then Float32Array buffers smoothly morph fixed-topology KDE ribbons, instanced histograms, Tukey boxes, and sorted rug ticks across every facet."
     :code
     ";; discovery.lessons.scenes.stat-morph (zero-alloc useFrame loop):\n(morph/sample-pack-into! pack t (:targ bufs))\n(morph/damp-all-bufs! pack bufs 18.0 dt false)\n(morph/update-morph-ridge! geom wx wy off z hd)"
     :cljs-note
     "Preallocate fixed-topology ridge BufferGeometries and capped InstancedMeshes with :frustumCulled false, initialize full instanceColor attributes on mount, and mutate Float32Arrays in useFrame with zero allocations."}
    :polya/look-back
    ["Rich Hickey lens: Keeping facet geometry, quantile math, and convex keyframe interpolation pure in discovery.distributions-facet allows property tests across 1x1, 1x2, and 2x2 grids and continuous epochs before touching WebGL."]
    :polya/exercises
    [{:title "Reveal Bimodal & Skewed KDE Ridges with Sharp Bandwidth"
      :prompt "Set KDE Bandwidth Scale to 0.75 across ML Latency to resolve the double peaks in Bimodal Cache alongside right-skewed Batch Queue."}
     {:title "Compare 24-Bin Density Histograms on Alpine Temperatures"
      :prompt "Switch Plot Type to Histogram (24 bins) on Alpine Elevation Temps to verify mirrored skew and uniform unit-area Y scaling."}
     {:title "Inspect 3D Tukey Box Plots, Whiskers & Outliers"
      :prompt "Inspect Checkout Session Value ($) in Box Plot mode to observe golden Mean diamonds pulling ahead of white Median bars under positive skew."}
     {:title "Combine Density + Box Plot + Rug into a 3D Raincloud"
      :prompt "Activate Raincloud mode on ML Latency and hover Bimodal Cache to see why boxplots alone miss twin modes revealed by the KDE cloud."}
     {:title "Facet 5 Distributions Across a 2×2 Small-Multiple Grid"
      :prompt "Set Facet Mode to Grid (2x2) on ML Latency to inspect 20 simultaneous KDE ridges across Q1 Cold Start through Q4 Saturated under one shared Y density scale."}
     {:title "Animate Continuous Keyframe Transitions Across Split Cols"
      :prompt "Enable Animate Transitions on Split Cols (1x2) Alpine Rainclouds to watch clouds, Tukey boxes, and sorted floor rug ticks morph continuously between Winter Freeze and Summer Heat."}
     {:title "Animate Random Observation Draws & Live Stats Across Plots"
      :prompt "Set Random Draw Animation to Leaf Towers or Fill Histograms on ANY plot type (Density, Histogram, Box Plot, Raincloud) to watch live O(log N) BIT quartiles, O(1) Pebay moments, local KDE ridges, and leaf towers evolve in real time."}]}

   :13-unit-aggregation
   {:polya/summary
    "Compile discrete observations into stacked equal-footprint shapes (:disc, :square, :octagon) or unstacked radial color clusters inside each cell—scaling cleanly from 180 InstancedMesh coins up to 4,000 and 1,000,000 (1e6) GPU shader points."
    :polya/concepts
    [{:concept/term "Single-Draw-Call InstancedMesh vs. 1e6 GPU Points"
      :concept/analogy "From 180 Sculpted Coins to One Million Shader Fireflies"
      :concept/detail "Up to 180 individual items render as full lit 3D meshes via [:instanced-mesh]; at 4,000 and 1,000,000 (1e6) points, static plastic-sequence BufferAttributes pair with 64 uSegBox[64] uniforms in a custom SDF ShaderMaterial so all 1M points morph at 60fps in 1 draw call."}
     {:concept/term "Unstacked Radial Color Dispersion (Center = Max)"
      :concept/analogy "Keeping Colors Separate Inside Every Cell Crown"
      :concept/detail "In :radial-cluster mode, colors never mix in one vertical column: the largest color stack stands at the exact cell center [cx cz] while sibling colors orbit cleanly around it, maintaining :center-is-max? and :same-color-stacks?."}
     {:concept/term "Hamilton Apportionment for High-Scale Conservation"
      :concept/analogy "Zero Floating-Point Leak at 4,000 and 1,000,000 Points"
      :concept/detail "discovery.aggregation-scale distributes exact integer counts across 192 joint categorical buckets using largest-remainder apportionment so sum(counts) === 4,000 or 1,000,000 identically without allocating 1M EDN maps."}
     {:concept/term "Prefix-Sum Vertical Stacking & Marginal Collapse"
      :concept/analogy "Cross-Tabulating Any Two Dimensions or Collapsing via :none"
      :concept/detail "Observations sort stably and accumulate y-min -> y-max + gap along +Y, while setting Column or Row facet to :none sums marginally into fewer, height-bounded towers."}
     {:concept/term "Adaptive Grid vs. Size-Ranked Radial Faceting"
      :concept/analogy "Matrix Table -> Concentric Size-Ranked Rings Past Threshold"
      :concept/detail "In :auto layout, totals <= 120 MWh stay on an aligned Col x Row grid; past threshold (including 4k and 1e6 tiers), top cell sums claim the inner crown and remaining facets spread around outer rings."}]
    :polya/understand
    ["Unknown: How can we support both mixed stacks and unstacked center-max radial color clusters inside each cell, and scale seamlessly from 180 coins to 4,000 and 1,000,000 (1e6) WebGL observations?"
     "Given: :agg/shape, :agg/stack-mode (:stacked | :radial-cluster), :agg/scale-tier (:unit-180 | :dense-4k | :mega-1m), Col/Row/Color dims, :agg/metric, and :agg/layout-mode."
     "Condition: Exact count/sum conservation at 180, 4,000, and 1,000,000 points; :center-is-max? and :same-color-stacks? in :radial-cluster; uniform buffer vectors <= 72 so every WebGL shader compiles cleanly."]
    :polya/plan
    ["Extend discovery.aggregation with :radial-cluster sub-stack offsets and invariants, and build discovery.aggregation-scale using Hamilton-apportioned <= 64 segment descriptors."
     "Render 180 coins with stride-5 InstancedMesh (damping footprint scale 1.0 <-> 0.50) and render 4,000 / 1,000,000 points via custom GLSL SDF ShaderMaterial in l12_point_cloud.cljs."]
    :polya/carry-out
    {:explanation
     "Pure compilation selects either exact unit tokens or <= 64 GPU segment boxes; the vertex shader positions every point using only 64 damped uSegBox uniforms."
     :code
     ";; Shader places 1,000,000 points using static offsets + 64 damped boxes:\nvec4 box = uSegBox[int(clamp(floor(aSegCol.x + 0.5), 0.0, 63.0))];\nvec3 worldPos = vec3(box.x + ox, box.y + position.x * box.w, box.z + oz);"
     :cljs-note
     "Keep custom vertex uniforms compact (uSegBox[64] + uPalette[4] + scalars = 72 vectors < 128 WebGL limit), pass normalized=false on Uint8 BufferAttribute so segment IDs reach GLSL unscaled, and update pedestal hitboxes for 4k/1e6 tooltips."}
    :polya/look-back
    ["Rich Hickey lens: Splitting pure statistical segment compilation (aggregation-scale) from BufferAttribute/GLSL mechanics lets Node tests verify 1,000,000-point conservation and center-max invariants in < 1 ms."]
    :polya/exercises
    [{:title "Octagon Stacks & 3-Dim Sum (Region x Sector x Tier)"
      :prompt "Switch shape to :octagon across Region x Sector (96 obs) colored by :tier."}
     {:title "Cross the 120 MWh Threshold into Auto Radial Facets"
      :prompt "Raise sample size to 168 with Squares in :auto layout to watch size-ranked concentric radial rings form."}
     {:title "Marginal Collapse Across Dimensions"
      :prompt "Collapse Row Facet to :none across Sectors colored by :region (120 obs) in Radial mode."}
     {:title "Unstacked Radial Color Dispersion (Center = Max)"
      :prompt "Switch Group/Stack Mode to :radial-cluster so the largest color tower stands at cell center with other colors radially next to it."}
     {:title "4,000 Observations as Radial Octagon Clusters"
      :prompt "Select :dense-4k (4,000 pts) with Octagon + :radial-cluster in Radial layout to inspect high-density facets."}
     {:title "1,000,000 (1e6) Observations in 1 WebGL Points Draw Call"
      :prompt "Activate :mega-1m (1,000,000 pts) in :radial-cluster to render one million SDF-clipped unit points at 60fps."}]}

   :14-graph-embeddinggemma2
   {:polya/summary
    "Visualize a real 10,097-node, 26,000-edge k-NN cosine similarity graph built from google/embeddinggemma-2 (768-d) embeddings with GPU-instanced 3D Bézier curves (Quadratic, Cubic S-Curve, Holten Cluster-Bundled) across Manifold, PCA, and Cosine Sphere projections."
    :polya/concepts
    [{:concept/term "Graph as Data + Quantized EG2G Binary Stream"
      :concept/analogy "Typed Matrices Over Bloated JSON Node Maps"
      :concept/detail "Instead of parsing 10,097 nested CLJS maps on boot, a 291 KB little-endian DataView stream packs quantized Manifold + PCA int16 coordinates, Spherical K-Means topic IDs, and 26,000 k-NN cosine edges ready for GPU upload."}
     {:concept/term "2-Draw-Call WebGL Graph (Points + Instanced Bézier Lines)"
      :concept/analogy "Constellations Drawn with Two GPU Pens"
      :concept/detail "All 10,097 nodes draw inside ONE THREE.Points shader pass while all 26,000 curved edges evaluate Quadratic, Cubic S-Curve, or Holten Bundled Bézier splines inside ONE InstancedBufferGeometry [:line-segments] draw call filtered by uMinCos."}
     {:concept/term "3D GPU Bézier Edges & Holten Cluster Bundling"
      :concept/analogy "Geodesic Spherical Arcs & Inter-Topic Highways"
      :concept/detail "Pure discovery.bezier and GLSL evaluate outward radial Quadratic arcs over the Cosine Sphere, antisymmetric Cubic S-Curves around perp1, and Holten centroid bundling (c1/c2 pulled by beta toward source/target cluster centroids)."}
     {:concept/term "EmbeddingGemma 2 (768-d Hypersphere) -> 3D Projections"
      :concept/analogy "Preserving Local Neighbors vs. Linear Variance"
      :concept/detail "google/embeddinggemma-2 encodes LoTTE StackExchange questions onto L2-normalized 768-d unit vectors. Spectral + UMAP Manifold preserves 27.0% of 10-NN neighborhoods vs. 4.1% for linear 3D PCA (7.8% variance)."}
     {:concept/term "1-Hop Curved Ego Overlay & Raycast Sync"
      :concept/analogy "Shining a Flashlight on One Question's Semantic Neighbors"
      :concept/detail "Hovering or pinning any point reads e.index after computeBoundingSphere, slices up to 12 top neighbors from adjacency, and renders golden 1-hop ego arcs matching the exact active Bézier mode and curvature."}]
    :polya/understand
    ["Unknown: How can we render and interact with 26,000 3D curved Bézier edges over an O(10k) neural embedding graph at 60fps—supporting geodesic sphere arcs, cubic S-curves, Holten cluster bundling, and matching 1-hop ego highlights?"
     "Given: Real google/embeddinggemma-2 embeddings for 10,097 LoTTE StackExchange questions, 8 Spherical K-Means topic centroids, 26,000 undirected k-NN edges, and interactive curve mode, curvature, and segment controls."
     "Condition: Binary decode via DataView, convex hull/endpoint/zero-curvature Bézier invariants in discovery.bezier, single InstancedBufferGeometry draw call for all curved edges, exact Points picking, and full GPU disposal."]
    :polya/plan
    ["Implement pure 3D Quadratic, Rational Conic, Cubic, Holten Bundled curves, orthonormal frames, centroids, and invariants in discovery.bezier."
     "Upgrade edge-vertex-glsl for InstancedBufferGeometry line stencils (position.x in 0..24) + uCentroidsFrom/uCentroidsTo bundling in l13_graph_shaders.cljs and l13_graph_geom.cljs."
     "Expose :graph/edge-curve, :graph/curve-strength, and :graph/curve-segments controls paired with curved golden 1-hop ego lines and CanvasTexture HUD."]
    :polya/carry-out
    {:explanation
     "One vertex stencil (48 verts = 24 segments) instances across all edges via aSrc/aDst and uCentroidsFrom/To, adjusting curve detail smoothly with setDrawRange."
     :code
     ";; discovery.lessons.scenes.l13-graph-shaders (Holten Bundled Cubic):\nvec3 cSrc = mix(uCentroidsFrom[cu], uCentroidsTo[cu], uMorph);\nvec3 c1 = mix(mix(p0, p1, 1.0/3.0), cSrc, beta);\ncurvePos = u*u*u*p0 + 3.0*u*u*t*c1 + 3.0*u*t*t*c2 + t*t*t*p1;"
     :cljs-note
     "Use THREE.InstancedBufferGeometry + InstancedBufferAttribute with :frustumCulled false for 26k multi-segment Bézier curves in one draw call, and share discovery.bezier formulas across CPU ego lines and GPU shaders."}
    :polya/look-back
    ["Rich Hickey lens: Isolating Bézier Bernstein evaluation, orthonormal frames, cluster centroids, and convex-hull checks in pure discovery.bezier lets property tests verify all curve math in Node before touching WebGL."]
    :polya/exercises
    [{:title "Explore 10,097 Real EmbeddingGemma 2 Clusters in 3D"
      :prompt "Inspect the 8 StackExchange semantic galaxies on the 3D Manifold with Quadratic Bézier edges at cosine threshold 0.76."}
     {:title "Morph 3D PCA to Normalized Cosine Sphere (Geodesic Arcs)"
      :prompt "Isolate Stats & ML (:c4) on the 3.45u Cosine Sphere so Quadratic radial arcs lift cleanly over the surface along nOut."}
     {:title "Inspect Top-500 Semantic Hubs with Cubic S-Curves"
      :prompt "Switch Dataset View to Top Hubs (500) and Edge Curve Mode to Cubic S-Curve to inspect hub #0 with matching curved golden ego rays."}
     {:title "Sweep Cluster-Bundled Cubic Bézier Highways (Holten 2006)"
      :prompt "Enable Bundled Bézier (strength 0.80, 18 segments) on Top Hubs (500) to watch inter-topic links weave cleanly through cluster centroids."}]}

   :15-cosmograph-gpu-graph
   {:polya/summary
    "Embed Cosmograph (@cosmograph/cosmos@2.6.1, CC-BY-NC-4.0) with runtime 2D and 3D GPU force simulation, orbit camera, lit sphere impostors, depth cueing, spatial-hash collision, and rational conic Bézier links."
    :polya/concepts
    [{:concept/term "Three-Layer Cosmograph Stack & Licensing"
      :concept/analogy "2D MIT Kernel -> 2D/3D Orbit Engine -> DuckDB Analytics"
      :concept/detail "MIT @cosmos.gl/graph provides 2D WebGL2/luma.gl GPU force layout; @cosmograph/cosmos (CC-BY-NC-4.0, live on this stage) adds optional 3D mode (spaceDimensions: 3), orbit camera, sphere impostors, and depth fade; @cosmograph/cosmograph adds DuckDB-WASM SQL, Parquet, Timeline, Histograms, and Mosaic vgplot."}
     {:concept/term "Runtime 2D <-> 3D GPU Force Passes & Orbit Camera"
      :concept/analogy "Same Stride-3 Data, Switching Flat Pan/Zoom to 3D Orbit"
      :concept/detail "With stride-3 [x, y, z] Float32Arrays centered at [2048, 2048, 2048], toggling spaceDimensions between 2 and 3 switches GPU repulsion, clustering, collision, and attractors between 2D and 3D without reloading buffers, while pointSphereShading and pointDepthFade add volumetric cueing."}
     {:concept/term "Rational Conic Bézier Links (conicParametricCurve)"
      :concept/analogy "Normal Apex Height + Conic Weight Shaping Every Arc on GPU"
      :concept/detail "Cosmos computes perpendicular control apex C = mid + n * dist * h via curvedLinkControlPointDistance, then evaluates rational conic Bézier ((1-t)^2*A + 2*(1-t)*t*w*C + t^2*B) / ((1-t)^2 + 2*(1-t)*t*w + t^2) over curvedLinkSegments."}
     {:concept/term "Zero-Copy Stride-3 Float32Array Streams & Async Ready"
      :concept/analogy "Typed 3D Buffers + Ready-Gated Camera Control"
      :concept/detail "Pass #js {\"dimensions\" 3 \"dontRescale\" true} to setPointPositions(pos, opts), setPointAttractors(attr, opts), and setClusterPositions(anchors, opts). Call setCameraState only after graph.ready resolves and graph.is3D is true."}
     {:concept/term "Cosmograph vs. Three.js/R3F vs. Sigma.js vs. react-force-graph-3d"
      :concept/analogy "Choosing Interactive GPU Physics vs. Custom 3D Shaders"
      :concept/detail "Custom Three.js (Lesson 14) excels at tailored 3D Bézier/bundled shaders and Manifold/PCA/Sphere morphs, whereas @cosmograph/cosmos shines at >50k live 2D/3D GPU force layout, rational conic arcs, clustering/collision forces, and point dragging."}]
    :polya/understand
    ["Unknown: How do we enable optional 3D GPU force layout, orbit camera, sphere shading, and depth fade in Lesson 15 while keeping 2D as the default and Closure :advanced builds safe?"
     "Given: EmbeddingGemma 2 LoTTE [x y z] positions (500 hubs or 10,097 nodes), 26,000 cosine edges, 8 alternating-Z 3D cluster anchors, force sliders, 2D/3D space mode, sphere shading, depth fade, and FOV controls."
     "Condition: Pure CLJS compiles valid GraphConfigInterface maps and [0, 4096]^3 stride-3 Float32Array buffers verified in Node; spaceMode toggles cleanly without re-uploading buffers; setCameraState waits on graph.ready."]
    :polya/plan
    ["Compile 3D projections, 8 antiprism 3D cluster anchors, spaceDimensions/sphere/depth/FOV config keys, and camera-3d invariants purely in discovery.cosmograph-spec and data/l14_cosmograph (0 host imports)."
     "Upgrade scenes/l14_cosmograph to @cosmograph/cosmos@2.6.1 passing string-keyed #js {\"dimensions\" 3 \"dontRescale\" true} options and gating 3D orbit tilt behind graph.ready + graph.is3D."
     "Default to 2D Flat and expose Space Mode (2D Flat / 3D Orbit), 3D Sphere Shading, 3D Depth Fade, 3D Camera FOV, and a 3D Orbit exercise preset."]
    :polya/carry-out
    {:explanation
     "Pure CLJS projects [x y z] coords into [0, 4096]^3, compiles 2D/3D GraphConfigInterface EDN, uploads stride-3 buffers once, and toggles spaceDimensions at runtime."
     :code
     ";; discovery.lessons.scenes.l14-cosmograph (stride-3 + runtime 3D):\n(.setPointPositions ^js g (:positions bufs)\n  #js {\"dimensions\" 3 \"dontRescale\" true})\n(.setConfigPartial ^js g\n  #js {\"spaceDimensions\" 3 \"pointSphereShading\" true\n       \"pointDepthFade\" 0.40 \"cameraFov\" 50})"
     :cljs-note
     "In @cosmograph/cosmos v2.6.1, setPointPositions expects an options object #js {\"dimensions\" 3 \"dontRescale\" true} (never a bare boolean), and setCameraState must run after graph.ready resolves and is3D is true."}
    :polya/look-back
    ["Rich Hickey lens: Keeping @cosmograph/cosmos DOM/camera lifecycle isolated inside scenes/l14_cosmograph.cljs lets all 2D/3D config rules, stride-3 projection math, and antiprism cluster bounds stay pure and testable in Node."]
    :polya/exercises
    [{:title "Launch 10,097 EmbeddingGemma 2 Nodes with GPU Clustering"
      :prompt "Switch Dataset Scale to EmbeddingGemma 2 (10k) and boost Clustering Force to 0.65 to watch 10,097 real LoTTE questions self-organize around 8 GPU cluster anchors."}
     {:title "Spatial-Hash Collision, Dashed Curved Links & Hexagons"
      :prompt "Start from PCA (PC1–PC3), raise GPU Collision Force to 0.85, enable Curved Bezier Links + Dashed strokes, and switch glyphs to Hexagon."}
     {:title "Highlight Stats & ML Stars Around Seed Attractors"
      :prompt "Isolate Stats & ML (:c4) with Star glyphs, toggle Seed Attractor Pull (0.15) to keep points anchored near EmbeddingGemma 2 coordinates, and click a node to spotlight its 1-hop neighbors."}
     {:title "Tune Rational Conic Bézier Weight & Control Distance"
      :prompt "Raise Bézier Control Distance to 1.05 and Rational Bézier Weight to 1.5 across 23 segments to observe elliptic vs. hyperbolic conic arcs with Diamond glyphs."}
     {:title "Orbit 3D GPU Force Layout with Sphere Shading & Depth Fade"
      :prompt "Switch Space Mode to 3D Orbit, enable 3D Sphere Shading with Depth Fade 0.40 and FOV 50°, then drag to orbit, scroll to dolly, and Shift+drag to pan the 3D force layout."}]}})
