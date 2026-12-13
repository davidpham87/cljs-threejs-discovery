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

   :12-unit-aggregation
   {:polya/summary
    "Compile individual observations into stacked equal-footprint shape tokens (:disc, :square, :octagon) across multi-dimensional spatial facets, automatically adapting from a Col x Row Grid to size-ranked concentric Radial rings as aggregate volume grows."
    :polya/concepts
    [{:concept/term "Single-Draw-Call InstancedMesh"
      :concept/analogy "One Stamp, 180 Painted Bricks on the GPU"
      :concept/detail "Instead of mounting 180 React Mesh nodes, [:instanced-mesh] uploads one shared Geometry (Disc, Square, or Octagon) and updates 180 lightweight transformation matrices inside a Float32Array in one GPU draw call."}
     {:concept/term "Per-Instance Matrix & Color Attribute"
      :concept/analogy "Stretching Y-Thickness & Painting Categorical Bands"
      :concept/detail "Each unit shape has unit height 1.0 and equal ~0.23 u^2 footprint. Matrix scaling sets token thickness h along Y without touching X/Z size, while r3f/set-instance-hex-color! writes an sRGB hex color per observation into instanceColor."}
     {:concept/term "Prefix-Sum Vertical Stacking"
      :concept/analogy "Stacking Coin Rolls Bottom-to-Top Without Gaps or Overlap"
      :concept/detail "Observations inside each spatial cell sort by :agg/color-dim and accumulate vertical heights y-min -> y-max + gap via a pure prefix-sum loop. Every single token retains its identity while its stack visibly builds the cell sum."}
     {:concept/term "Multi-Dimensional Spatial Sum & Marginal Collapse"
      :concept/analogy "Cross-Tabulating Any Two Dimensions or Collapsing One"
      :concept/detail "group-observations bins items by (:agg/facet-col, :agg/facet-row), supporting :none to sum marginally across columns/rows (e.g. summing all quarters & regions into 4 sector towers)."}
     {:concept/term "Adaptive Grid vs. Size-Ranked Radial Faceting"
      :concept/analogy "Matrix Table for Small Totals -> Concentric Crown for Scale"
      :concept/detail "In :auto layout, totals <= 120 MWh stay in an aligned Col x Row grid; once total size crosses 120 MWh (or >= 17 occupied cells), place-radial-cells promotes top-sum stacks onto an inner crown and smaller stacks onto an outer ring."}
     {:concept/term "GPU Instance Raycasting (event.instanceId)"
      :concept/analogy "Picking One Individual Coin Out of 180 via Index"
      :concept/detail "Three.js raycaster writes the hit index into event.instanceId. Invalidating boundingSphere after Grid <-> Radial morphs ensures hovering or clicking any stacked shape pinpoints both the individual unit and its cell aggregate."}]
    :polya/understand
    ["Unknown: How can we inspect individual multi-dimensional observations while simultaneously seeing spatial sums across facets, sorting color bands, and smoothly adapting between Grid and Radial layouts in one WebGL draw call?"
     "Given: Up to 180 deterministic microgrid deployment records (:region, :sector, :quarter, :tier, :obs/units MWh), shape (:disc | :square | :octagon), :agg/facet-col, :agg/facet-row, :agg/color-dim, :agg/metric (:sum | :count), :agg/layout-mode (:auto | :grid | :radial), and :agg/sort-by-color?."
     "Condition: Sum and count are strictly conserved across every split/merge, tokens in a stack never intersect (y-min(k) > y-max(k-1)), occupied cell pads maintain pairwise separation >= 1.35 * shape-diameter, and Mesh transforms damp via Float32Array at 60fps."]
    :polya/plan
    ["Implement pure shape descriptors, group-observations, prefix-sum stack-cell-tokens, Grid/Radial placers, and check-invariants in discovery.aggregation."
     "Provide 180 multi-dimensional observations, sRGB dimension palettes, and 3 clickable exercise presets in discovery.lessons.data.l12-unit-aggregation."
     "Render one keyed [:instanced-mesh] with zero-alloc Float32Array damping, Grid/Radial pedestals, concentric polar guide rings, live CanvasTexture HUD/axis legends, and instanceId tooltips in scenes/l12_unit_aggregation.cljs."]
    :polya/carry-out
    {:explanation
     "Pure compilation turns discrete records into stacked token coordinates and invariants, while useFrame smoothly damps each token between Grid and Radial cells."
     :code
     "(agg/compile-aggregation obs\n  {:shape :octagon :col-dim :region :row-dim :sector\n   :color-dim :tier :metric :sum :layout-mode :auto})\n;; One draw call renders all tokens with per-instance color:\n[:instanced-mesh {:args [nil nil max-observations]\n                  :on-click #(pin! (j/get % :instanceId))}\n (unit-shape-geometry shape)\n [:mesh-standard-material {:roughness 0.28 :metalness 0.20}]]"
     :cljs-note
     "Omit :color on [:mesh-standard-material] when using per-instance instanceColor (white default multiplies cleanly), call (.set scratch hex) for sRGB->linear conversion, and invalidate inst.boundingSphere after morphing so raycasting matches new positions."}
    :polya/look-back
    ["Rich Hickey lens: Keeping grouping, prefix-sum stacking, and Grid/Radial spatial placement in pure discovery.aggregation lets property tests verify conservation, height bounds, and non-overlap over randomized specs without mounting WebGL."
     "Spatial intuition: Unit charts bridge micro and macro—hovering a single coin still reveals MG-42's exact MWh contribution while stack height encodes cell total and Radial mode pulls outliers to the center."]
    :polya/exercises
    [{:title "Octagon Stacks & 3-Dim Sum (Region x Sector x Tier)"
      :prompt "Switch shape to :octagon, grid facets to Region x Sector across 96 observations, and color by :tier to inspect summed MWh totals by tier band."}
     {:title "Cross the 120 MWh Threshold into Auto Radial Facets"
      :prompt "Keep :agg/layout-mode on :auto, switch shape to :square, and raise observations to 168 (> 120 MWh) so stacks morph automatically into size-ranked concentric radial rings."}
     {:title "Marginal Collapse Across Dimensions"
      :prompt "Set Row Facet to :none (:all), Col Facet to :sector, Color to :region, Metric to :count, and Layout to :radial to collapse 120 units into four marginal sector towers."}]}})
