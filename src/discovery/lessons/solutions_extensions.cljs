(ns discovery.lessons.solutions-extensions
  "Exercise solutions for extension lessons (09+), separated from core lessons
   so every namespace stays cleanly within AST file-length limits.")

(def by-lesson
  "Map from extension :lesson/id to clickable exercise solution vectors."
  {:09-webgl-flex-html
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
                       :flex/tilt-deg 28}}

    {:solution/id :l09-ex3-html-in-canvas
     :solution/lesson-id :09-webgl-flex-html
     :solution/exercise-index 2
     :solution/title "Render HTML Flexbox inside a WebGL Shader"
     :solution/summary
     (str "Feature-detects Chrome 157+ <canvas layoutsubtree> + "
          "gl.texElementImage2D() and falls back cross-browser via a "
          "self-contained SVG <foreignObject> into a linear CanvasTexture "
          "sampled by a custom wave & specular ShaderMaterial.")
     :solution/watch-for
     (str "The Hero 2:1:1 Flexbox layout renders directly onto a gently "
          "rippling 3D mesh plane tilted at 18° with a sweeping glass "
          "highlight under the HTML-IN-CANVAS (WEBGL TEX) banner.")
     :solution/code
     (str ";; Native Chrome 157+ canvas-html vs cross-browser fallback\n"
          "(if (fn? (j/get gl :texElementImage2D))\n"
          "  (.texElementImage2D gl (.-TEXTURE_2D gl) 0 (.-RGBA gl)\n"
          "                      (.-RGBA gl) (.-UNSIGNED_BYTE gl) dom-el)\n"
          "  (draw-svg-foreign-object! canvas (html-in-canvas-svg-str board)))\n"
          ";; Deformed by hic-vertex-glsl + hic-fragment-glsl ShaderMaterial:\n"
          "[:mesh {:material hic-mat}\n"
          " [:plane-geometry {:args [width height 32 24]}]]")
     :solution/params {:flex/render-mode :html-in-canvas
                       :flex/preset :hero-split
                       :flex/direction :row
                       :flex/align :stretch
                       :flex/tilt-deg 18}}]

   :10-textures-shaders-globe
   [{:solution/id :l10-ex1-uv-seam-and-relief
     :solution/lesson-id :10-textures-shaders-globe
     :solution/exercise-index 0
     :solution/title "Expose UV Wrapping, Bump Relief & Specular Oceans"
     :solution/summary
     (str "Overlays the equirectangular UV lat/lon grid, hides clouds, and "
          "boosts bump-scale to 0.16 so you can see how 2D (u, v) textures "
          "wrap a 3D sphere seamlessly while oceans stay glossy and land matte.")
     :solution/watch-for
     (str "Crisp cyan meridians converge at both poles without a date-line "
          "seam, mountain ridges catch grazing sunlight, and ocean highlights "
          "glisten brightly compared to matte continents.")
     :solution/code
     (str ";; discovery.lessons.scenes.l10-textures-shaders\n"
          "[:mesh-standard-material\n"
          " {:map albedo-tex           ;; SRGBColorSpace color map\n"
          "  :bump-map bump-tex        ;; linear mountain height map\n"
          "  :bump-scale 0.16\n"
          "  :roughness-map rough-tex  ;; 0.18 ocean vs 0.86 land\n"
          "  :roughness 1.0}]")
     :solution/params {:globe/shader-mode :textured-pbr
                       :globe/map-source :topojson
                       :globe/show-topojson? true
                       :globe/show-uv-grid? true
                       :globe/show-clouds? false
                       :globe/bump-scale 0.16
                       :globe/show-atmosphere? true
                       :globe/spin-speed 0.25}}

    {:solution/id :l10-ex2-shader-showcase-storm
     :solution/lesson-id :10-textures-shaders-globe
     :solution/exercise-index 1
     :solution/title "GPU Vertex Waves + Solar Fresnel Rim"
     :solution/summary
     (str "Replaces Standard PBR with a custom THREE.ShaderMaterial whose "
          "vertex shader displaces every vertex along normal * wave on the GPU "
          "while a second Fresnel atmosphere shader plus orbital ring highlights "
          "the animated silhouette.")
     :solution/watch-for
     (str "The sphere ripples continuously in real time without touching CPU "
          "geometry buffers, ringed by an ionized violet Fresnel halo and "
          "equatorial sensor probe.")
     :solution/code
     (str ";; discovery.lessons.data.l10-shaders/globe-vertex-glsl\n"
          "float disp = (sin(position.y * 5.0 + uTime * 2.4) *\n"
          "              cos(position.x * 3.8 - uTime * 1.7)) * uWaveAmp;\n"
          "vec3 displaced = position + normal * disp;\n"
          "gl_Position = projectionMatrix * modelViewMatrix * vec4(displaced, 1.0);")
     :solution/params {:globe/shader-mode :vertex-waves
                       :globe/wave-amp 0.20
                       :globe/fresnel-power 2.0
                       :globe/show-atmosphere? true
                       :globe/spin-speed 0.45}}]

   :11-dataviz-vega-gapminder
   [{:solution/id :l11-ex1-2024-3d-trails
     :solution/lesson-id :11-dataviz-vega-gapminder
     :solution/exercise-index 0
     :solution/title "Explore 2024 Global Progress & 3D Trails"
     :solution/summary
     (str "Snaps the Gapminder timeline to 2024 across all 24 countries with "
          "cube-root-scaled :sphere bubbles, :fertility Z-depth, vertical "
          "drop-stems, and 1952–2024 3D trajectories enabled.")
     :solution/watch-for
     (str "Curved 3D trails sweep rightward (higher log GDP), upward (longer "
          "life expectancy), and inward along Z (lower fertility) to the 2024 "
          "bubbles grounded by crisp drop-stems.")
     :solution/code
     (str ";; discovery.lessons.data.l11-dataviz-gapminder/vega-lite-3d-spec\n"
          "{:vl/mark :sphere\n"
          " :vl/encoding {:x {:field :gdp :scale :log :range [-2.8 2.8]}\n"
          "               :y {:field :life-exp :scale :linear\n"
          "                   :range [-1.75 1.95]}\n"
          "               :z {:field :fertility :scale :linear\n"
          "                   :range [-2.2 2.2]}\n"
          "               :size {:field :pop :scale :cbrt :range [0.06 0.34]}\n"
          "               :color {:field :region :scale :nominal}}}")
     :solution/params {:viz/year 2024
                       :viz/auto-play? false
                       :viz/mark :sphere
                       :viz/z-encoding :fertility
                       :viz/show-trails? true
                       :viz/show-stems? true
                       :viz/region-filter :all}}

    {:solution/id :l11-ex2-asia-bar-surge
     :solution/lesson-id :11-dataviz-vega-gapminder
     :solution/exercise-index 1
     :solution/title "Compare Asia Surge in 3D Bars by Region"
     :solution/summary
     (str "Filters :viz/region-filter to :asia at year 2024, switches marks "
          "from :sphere to grounded :bar columns, and maps Z to :region "
          "lanes to compare Asian development trajectories cleanly.")
     :solution/watch-for
     (str "Amber 3D columns rise from the y = -1.8 floor along the Asia lane "
          "while historical trails trace rapid 1952–2024 gains in GDP and "
          "life expectancy across China, India, Japan, Singapore, and peers.")
     :solution/code
     (str ";; discovery.lessons.data.l11-dataviz-gapminder/rows-for-year\n"
          "(vl/compile-spec\n"
          " (vega-lite-3d-spec {:viz/mark :bar :viz/z-encoding :region})\n"
          " (rows-for-year 2024 :asia))\n"
          ";; Live :viz/invariant-check verifies bounds and positive sizes.")
     :solution/params {:viz/year 2024
                       :viz/auto-play? false
                       :viz/mark :bar
                       :viz/z-encoding :region
                       :viz/show-trails? true
                       :viz/show-stems? true
                       :viz/region-filter :asia}}]

   :13-unit-aggregation
   [{:solution/id :l12-ex1-octagon-grid-sum
     :solution/lesson-id :13-unit-aggregation
     :solution/exercise-index 0
     :solution/title "Octagon Stacks & 3-Dim Sum (Region x Sector x Tier)"
     :solution/summary
     (str "Renders 96 weighted MWh observations as stacked Octagons faceted "
          "across Region columns and Sector rows, with vertical color bands "
          "sorted by Tier (Core -> Pro -> Enterprise).")
     :solution/watch-for
     (str "Each octagon's flat edge aligns along X/Z via yaw pi/8, taller "
          "Asia & Solar cells stand noticeably higher than Africa & Grid, and "
          "clicking any slice reveals both unit MWh and stacked cell sum.")
     :solution/code
     (str ";; discovery.lessons.data.l12-unit-aggregation/scene-spec\n"
          "{:agg/shape :octagon\n"
          " :agg/facet-col :region :agg/facet-row :sector\n"
          " :agg/color-dim :tier :agg/metric :sum\n"
          " :agg/layout-mode :grid :agg/sample-size 96}")
     :solution/params {:agg/shape :octagon
                       :agg/facet-col :region
                       :agg/facet-row :sector
                       :agg/color-dim :tier
                       :agg/metric :sum
                       :agg/layout-mode :grid
                       :agg/sample-size 96
                       :agg/sort-by-color? true}}

    {:solution/id :l12-ex2-auto-radial-scale
     :solution/lesson-id :13-unit-aggregation
     :solution/exercise-index 1
     :solution/title "Cross the 120 MWh Threshold into Auto Radial Facets"
     :solution/summary
     (str "Raising sample size to 168 pushes grand total MWh past the 120.0 "
          "MWh policy threshold in :auto mode, automatically morphing Square "
          "stacks into two concentric size-ranked radial rings.")
     :solution/watch-for
     (str "The top 6 Region x Sector sums move onto the cyan inner ring while "
          "the remaining 10 smaller cells spread smoothly around the violet "
          "outer ring, confirmed by :resolved-layout :radial below.")
     :solution/code
     (str ";; discovery.aggregation/resolve-layout-mode\n"
          "(resolve-layout-mode :auto grand-total cell-count)\n"
          ";; => :radial when grand-total > 120.0 MWh\n"
          ";; Inner crown: top 6 sums, Outer ring: remaining 10 cells")
     :solution/params {:agg/shape :square
                       :agg/facet-col :region
                       :agg/facet-row :sector
                       :agg/color-dim :quarter
                       :agg/metric :sum
                       :agg/layout-mode :auto
                       :agg/sample-size 168
                       :agg/sort-by-color? true}}

    {:solution/id :l12-ex3-marginal-collapse
     :solution/lesson-id :13-unit-aggregation
     :solution/exercise-index 2
     :solution/title "Marginal Collapse Across Dimensions"
     :solution/summary
     (str "Setting Row Facet to :none collapses every row category into one "
          "combined axis (:all), summing 120 equal-height Disc counts across "
          "the four Sectors arranged radially and colored by Region.")
     :solution/watch-for
     (str "All 120 discs merge cleanly into just four tall sector columns "
          "bounded under 3.8u while :count-conserved? and :strictly-stacked? "
          "remain true in the live invariant check.")
     :solution/code
     (str ";; Marginal sum collapsing Row dimension with :none\n"
          "(agg/compile-aggregation (subvec all-observations 0 120)\n"
          "  {:shape :disc :col-dim :sector :row-dim :none\n"
          "   :color-dim :region :metric :count :layout-mode :radial})")
     :solution/params {:agg/shape :disc
                       :agg/stack-mode :stacked
                       :agg/scale-tier :unit-180
                       :agg/facet-col :sector
                       :agg/facet-row :none
                       :agg/color-dim :region
                       :agg/metric :count
                       :agg/layout-mode :radial
                       :agg/sample-size 120
                       :agg/sort-by-color? true}}

    {:solution/id :l12-ex4-radial-color-cluster
     :solution/lesson-id :13-unit-aggregation
     :solution/exercise-index 3
     :solution/title "Unstacked Radial Color Dispersion (Center = Max)"
     :solution/summary
     (str "Sets :agg/stack-mode to :radial-cluster so colors no longer stack "
          "mixed-color vertically; instead each cell places its largest color "
          "stack at the exact cell center with sibling colors radially next to it.")
     :solution/watch-for
     (str "Each cell displays a cyan sub-cluster ring with Solar gold at center "
          "and Wind, Storage, and Grid stacked unmixed radially around it; "
          ":center-is-max? and :same-color-stacks? stay true.")
     :solution/code
     (str ";; discovery.aggregation/stack-cell-tokens (:radial-cluster)\n"
          "{:agg/stack-mode :radial-cluster :agg/scale-tier :unit-180\n"
          " :agg/facet-col :region :agg/facet-row :quarter :agg/color-dim :sector}\n"
          ";; sub-rank 0 -> [cell-x cell-z]; 1..k-1 -> polar radius r >= 0.41u")
     :solution/params {:agg/shape :disc
                       :agg/stack-mode :radial-cluster
                       :agg/scale-tier :unit-180
                       :agg/facet-col :region
                       :agg/facet-row :quarter
                       :agg/color-dim :sector
                       :agg/metric :sum
                       :agg/layout-mode :grid
                       :agg/sample-size 144
                       :agg/sort-by-color? true}}

    {:solution/id :l12-ex5-dense-4k-radial
     :solution/lesson-id :13-unit-aggregation
     :solution/exercise-index 4
     :solution/title "4,000 Observations as Radial Octagon Clusters"
     :solution/summary
     (str "Switches to the :dense-4k (4,000 points) GPU Points tier powered by "
          "exact Hamilton-apportioned buckets and an SDF octagon ShaderMaterial "
          "in concentric size-ranked Radial rings.")
     :solution/watch-for
     (str "Crisp 8-sided octagon particle towers form across Region x Sector "
          "facets while keeping every integer point conserved (:point-count 4000).")
     :solution/code
     (str ";; discovery.aggregation-scale/compile-scale-aggregation\n"
          "(agg-scale/compile-scale-aggregation 4000\n"
          "  {:shape :octagon :stack-mode :radial-cluster :layout-mode :radial})\n"
          ";; Hover any pedestal to inspect exact 4,000-point cell totals.")
     :solution/params {:agg/shape :octagon
                       :agg/stack-mode :radial-cluster
                       :agg/scale-tier :dense-4k
                       :agg/facet-col :region
                       :agg/facet-row :sector
                       :agg/color-dim :quarter
                       :agg/metric :sum
                       :agg/layout-mode :radial
                       :agg/sort-by-color? true}}

    {:solution/id :l12-ex6-mega-1m-webgl
     :solution/lesson-id :13-unit-aggregation
     :solution/exercise-index 5
     :solution/title "1,000,000 (1e6) Observations in 1 WebGL Points Draw Call"
     :solution/summary
     (str "Streams 1,000,000 distinct colored point sprites in a single Three.js "
          "Points draw call using static plastic-sequence offsets plus 64 "
          "CPU-damped uSegBox uniforms (15 KB) morphing at 60fps.")
     :solution/watch-for
     (str "One million discs swarm inside radially dispersed Sector clusters on "
          "size-ranked polar rings with :point-count 1000000 and 0 VDOM churn.")
     :solution/code
     (str ";; discovery.lessons.scenes.l12-point-cloud vertex shader:\n"
          "vec4 box = uSegBox[int(aSegCol.x)]; // 64 segments total!\n"
          "vec3 worldPos = vec3(box.x + ox, box.y + position.x * box.w, box.z + oz);\n"
          ";; 1,000,000 pts morph live in 1 Points call with 0 per-frame uploads.")
     :solution/params {:agg/shape :disc
                       :agg/stack-mode :radial-cluster
                       :agg/scale-tier :mega-1m
                       :agg/facet-col :region
                       :agg/facet-row :quarter
                       :agg/color-dim :sector
                       :agg/metric :sum
                       :agg/layout-mode :auto
                       :agg/sort-by-color? true}}]})
