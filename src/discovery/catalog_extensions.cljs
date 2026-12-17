(ns discovery.catalog-extensions
  "Extension lesson descriptors (09+) kept in a separate namespace so every
   catalog file stays well under the 500-line AST limit."
  (:require [discovery.catalog-stat :as cat-stat]
            [discovery.lessons.data.l09-webgl-flex :as d09]
            [discovery.lessons.data.l10-textures-shaders :as d10]
            [discovery.lessons.data.l11-dataviz-gapminder :as d11]
            [discovery.lessons.data.l12-unit-aggregation :as d12]
            [discovery.lessons.data.l13-graph-embeddings :as d13]
            [discovery.lessons.data.l14-cosmograph :as d14]
            [discovery.lessons.guides :as guides]
            [discovery.lessons.scenes.l09-webgl-flex :as s09]
            [discovery.lessons.scenes.l10-textures-shaders :as s10]
            [discovery.lessons.scenes.l11-dataviz-gapminder :as s11]
            [discovery.lessons.scenes.l12-unit-aggregation :as s12]
            [discovery.lessons.scenes.l13-graph-embeddings :as s13]
            [discovery.lessons.scenes.l14-cosmograph :as s14]
            [discovery.lessons.solutions :as solutions]))

(def extension-lessons
  "Ordered vector of extension lesson maps appended to catalog/lessons."
  [{:lesson/id :09-webgl-flex-html
    :lesson/number "09"
    :lesson/title "WebGL Flexbox & 3D HTML Layout"
    :lesson/level "Extension"
    :lesson/concept
    (str "Compare pure WebGL Flexbox meshes, projected 3D DOM Flexbox "
         "(<Html transform>), and HTML-in-Canvas WebGL shader textures.")
    :lesson/camera {:position [0 1.4 9.6] :fov 48}
    :lesson/target [0 0.15 0]
    :lesson/background "#080d18"
    :lesson/aria-description
    (str "Interactive 3D stage comparing extruded pure WebGL Flexbox, "
         "projected HTML CSS Flexbox, and HTML-in-Canvas WebGL shader cards.")
    :lesson/defaults d09/defaults
    :lesson/controls
    [{:control/key :flex/render-mode :control/label "Render Mode"
      :control/type :choice
      :control/options [{:value :compare :label "Compare Both"}
                        {:value :webgl :label "WebGL Only"}
                        {:value :html :label "3D <Html> Only"}
                        {:value :html-in-canvas :label "HTML-in-Canvas"}]}
     {:control/key :flex/preset :control/label "Card Preset"
      :control/type :choice
      :control/options [{:value :balanced :label "Balanced (Slack)"}
                        {:value :hero-split :label "Hero 2:1:1"}]}
     {:control/key :flex/direction :control/label "flex-direction"
      :control/type :choice
      :control/options [{:value :row :label "Row"}
                        {:value :column :label "Column"}]}
     {:control/key :flex/justify :control/label "justify-content"
      :control/type :choice
      :control/options [{:value :flex-start :label "Start"}
                        {:value :center :label "Center"}
                        {:value :space-between :label "Between"}
                        {:value :space-around :label "Around"}
                        {:value :space-evenly :label "Evenly"}]}
     {:control/key :flex/align :control/label "align-items"
      :control/type :choice
      :control/options [{:value :stretch :label "Stretch"}
                        {:value :flex-start :label "Start"}
                        {:value :center :label "Center"}
                        {:value :flex-end :label "End"}]}
     {:control/key :flex/gap :control/label "Flex Gap" :control/type :range
      :control/min 0.04 :control/max 0.40 :control/step 0.04 :control/unit " u"}
     {:control/key :flex/card-depth :control/label "WebGL Extrusion Depth"
      :control/type :range :control/min 0.04 :control/max 0.42
      :control/step 0.02 :control/unit " u"}
     {:control/key :flex/tilt-deg :control/label "Board Tilt Angle"
      :control/type :range :control/min -35 :control/max 35
      :control/step 1 :control/unit "°"}]
    :lesson/data-fn d09/scene-spec
    :lesson/scene s09/scene
    :lesson/guide (get guides/guides :09-webgl-flex-html)
    :lesson/solutions (get solutions/by-lesson :09-webgl-flex-html)}

   {:lesson/id :10-textures-shaders-globe
    :lesson/number "10"
    :lesson/title "Textures, Shaders & The Living Globe"
    :lesson/level "Extension"
    :lesson/concept
    (str "Natural Earth TopoJSON borders & continents, multi-map PBR UV "
         "textures (Albedo, Bump, Roughness, Clouds), and custom GLSL shaders.")
    :lesson/camera {:position [0 0.85 5.1] :fov 44}
    :lesson/target [0 0 0]
    :lesson/background "#040814"
    :lesson/aria-description
    (str "Interactive 3D Globe rendering Natural Earth TopoJSON continents and "
         "borders over multi-map PBR textures and four custom GLSL shaders.")
    :lesson/defaults d10/defaults
    :lesson/controls
    [{:control/key :globe/shader-mode :control/label "Surface Shader / Mode"
      :control/type :choice
      :control/options [{:value :textured-pbr :label "Textured Globe"}
                        {:value :vertex-waves :label "Vertex Waves"}
                        {:value :fresnel-holo :label "Fresnel Hologram"}
                        {:value :procedural-noise :label "3D Noise Heatmap"}
                        {:value :toon-cel :label "Toon / Cel"}]}
     {:control/key :globe/map-source :control/label "Globe Map Source"
      :control/type :choice
      :control/options [{:value :topojson :label "Earth (TopoJSON)"}
                        {:value :procedural :label "Procedural"}]}
     {:control/key :globe/show-topojson? :control/label "TopoJSON Borders"
      :control/type :toggle}
     {:control/key :globe/show-atmosphere? :control/label "Atmosphere Shader"
      :control/type :toggle}
     {:control/key :globe/show-clouds? :control/label "Cloud Texture Layer"
      :control/type :toggle}
     {:control/key :globe/show-uv-grid? :control/label "UV Lat/Lon Grid"
      :control/type :toggle}
     {:control/key :globe/bump-scale :control/label "Mountain Bump"
      :control/type :range
      :control/min 0.0 :control/max 0.18 :control/step 0.02}
     {:control/key :globe/wave-amp :control/label "Wave Displacement"
      :control/type :range
      :control/min 0.0 :control/max 0.26 :control/step 0.02}
     {:control/key :globe/fresnel-power :control/label "Fresnel Rim Power"
      :control/type :range :control/min 1.2 :control/max 5.0 :control/step 0.2}
     {:control/key :globe/spin-speed :control/label "Spin Speed"
      :control/type :range :control/min 0.0 :control/max 1.5
      :control/step 0.1 :control/unit "×"}]
    :lesson/data-fn d10/scene-spec
    :lesson/scene s10/scene
    :lesson/guide (get guides/guides :10-textures-shaders-globe)
    :lesson/solutions (get solutions/by-lesson :10-textures-shaders-globe)}

   {:lesson/id :11-dataviz-vega-gapminder
    :lesson/number "11"
    :lesson/title "3D Data Visualization: Vega-Lite & Gapminder"
    :lesson/level "Extension"
    :lesson/concept
    (str "Pure ClojureScript Vega-Lite-3D grammar compiling 1952–2024 "
         "Gapminder metrics into 3D marks, log/cbrt scales, trails & tooltips.")
    :lesson/camera {:position [5.2 3.2 7.2] :fov 45}
    :lesson/target [0 -0.1 0]
    :lesson/background "#060b16"
    :lesson/aria-description
    (str "Interactive 3D Vega-Lite Gapminder timeline plotting 24 countries "
         "from 1952 to 2024 across log GDP, life expectancy, fertility/region, "
         "and population with trails, drop-stems, and hover country tooltips.")
    :lesson/defaults d11/defaults
    :lesson/controls
    [{:control/key :viz/year :control/label "Timeline Year"
      :control/type :range :control/min 1952 :control/max 2024 :control/step 1}
     {:control/key :viz/auto-play? :control/label "Auto-Play Timeline"
      :control/type :toggle}
     {:control/key :viz/play-speed :control/label "Playback Speed"
      :control/type :range :control/min 0.2 :control/max 3.0
      :control/step 0.2 :control/unit "×"}
     {:control/key :viz/mark :control/label "3D Mark Type"
      :control/type :choice
      :control/options [{:value :sphere :label "Bubbles"}
                        {:value :bar :label "3D Bars"}
                        {:value :pin :label "Lollipops"}]}
     {:control/key :viz/z-encoding :control/label "Z-Axis Encoding"
      :control/type :choice
      :control/options [{:value :fertility :label "Fertility (Z)"}
                        {:value :region :label "Region Lanes"}
                        {:value :flat-2d :label "Flat 2D"}]}
     {:control/key :viz/show-trails? :control/label "3D Country Trails"
      :control/type :toggle}
     {:control/key :viz/show-stems? :control/label "Depth Drop-Stems"
      :control/type :toggle}
     {:control/key :viz/region-filter :control/label "Region Filter"
      :control/type :choice
      :control/options [{:value :all :label "All"}
                        {:value :europe :label "Europe"}
                        {:value :americas :label "Americas"}
                        {:value :asia :label "Asia"}
                        {:value :africa :label "Africa"}
                        {:value :oceania :label "Oceania"}]}]
    :lesson/data-fn d11/scene-spec
    :lesson/scene s11/scene
    :lesson/guide (get guides/guides :11-dataviz-vega-gapminder)
    :lesson/solutions (get solutions/by-lesson :11-dataviz-vega-gapminder)}

   cat-stat/lesson

   {:lesson/id :13-unit-aggregation
    :lesson/number "13"
    :lesson/title "Unit Aggregation: Stacked Tokens & Adaptive Facets"
    :lesson/level "Extension"
    :lesson/concept
    (str "Stack equal-footprint unit tokens (Disc, Square, Octagon) into "
         "multi-dimensional spatial sums that adapt from Grid to size-ranked "
         "concentric Radial facets.")
    :lesson/camera {:position [6.6 6.2 8.7] :fov 44}
    :lesson/target [0 0.85 0]
    :lesson/background "#060b16"
    :lesson/aria-description
    (str "Interactive 3D unit aggregation stage stacking up to 180 Disc, "
         "Square, or Octagon observations into spatial sums faceted across "
         "Grid columns/rows or size-ranked concentric Radial rings.")
    :lesson/defaults d12/defaults
    :lesson/controls
    [{:control/key :agg/shape :control/label "Observation Shape"
      :control/type :choice
      :control/options [{:value :disc :label "Disc"}
                        {:value :square :label "Square"}
                        {:value :octagon :label "Octagon"}]}
     {:control/key :agg/stack-mode :control/label "Group / Stack Mode"
      :control/type :choice
      :control/options [{:value :stacked :label "Stacked (Mixed Colors)"}
                        {:value :radial-cluster :label "Radial Cluster (By Color)"}]}
     {:control/key :agg/scale-tier :control/label "Point Scale Tier"
      :control/type :choice
      :control/options [{:value :unit-180 :label "Unit Coins (24–180)"}
                        {:value :dense-4k :label "4,000 Points (1000s)"}
                        {:value :mega-1m :label "1,000,000 Points (1e6)"}]}
     {:control/key :agg/layout-mode :control/label "Facet Layout"
      :control/type :choice
      :control/options [{:value :auto :label "Auto (By Size)"}
                        {:value :grid :label "Grid (Col×Row)"}
                        {:value :radial :label "Radial (By Size)"}]}
     {:control/key :agg/sample-size :control/label "Total Observations"
      :control/type :range :control/min 24 :control/max 180
      :control/step 12 :control/unit " obs"}
     {:control/key :agg/metric :control/label "Stack Height Metric"
      :control/type :choice
      :control/options [{:value :sum :label "Weighted Sum (MWh)"}
                        {:value :count :label "Count (1s)"}]}
     {:control/key :agg/facet-col :control/label "Column Facet (X)"
      :control/type :choice
      :control/options [{:value :region :label "Region"}
                        {:value :sector :label "Sector"}
                        {:value :quarter :label "Quarter"}
                        {:value :tier :label "Tier"}
                        {:value :none :label "None"}]}
     {:control/key :agg/facet-row :control/label "Row Facet (Z)"
      :control/type :choice
      :control/options [{:value :quarter :label "Quarter"}
                        {:value :sector :label "Sector"}
                        {:value :region :label "Region"}
                        {:value :tier :label "Tier"}
                        {:value :none :label "None"}]}
     {:control/key :agg/color-dim :control/label "Token Color Dimension"
      :control/type :choice
      :control/options [{:value :sector :label "Sector"}
                        {:value :region :label "Region"}
                        {:value :quarter :label "Quarter"}
                        {:value :tier :label "Tier"}]}
     {:control/key :agg/sort-by-color? :control/label "Sort Stacks by Color"
      :control/type :toggle}]
    :lesson/data-fn d12/scene-spec
    :lesson/scene s12/scene
    :lesson/guide (get guides/guides :13-unit-aggregation)
    :lesson/solutions (get solutions/by-lesson :13-unit-aggregation)}

   {:lesson/id :14-graph-embeddinggemma2
    :lesson/number "14"
    :lesson/title "3D Graph: EmbeddingGemma 2 (O(10k))"
    :lesson/level "Extension"
    :lesson/concept
    (str "Explore 10,097 real google/embeddinggemma-2 768-d query vectors "
         "and 26,000 cosine k-NN edges in 3D via GPU Manifold <-> PCA <-> "
         "Cosine Sphere morphing and 1-hop ego highlighting.")
    :lesson/camera {:position [0.0 3.2 10.6] :fov 46}
    :lesson/target [0 0 0]
    :lesson/background "#050814"
    :lesson/aria-description
    (str "Interactive 3D semantic graph of 10,097 google/embeddinggemma-2 "
         "StackExchange questions with 26,000 k-NN cosine edges and "
         "GPU layout morphing between Semantic Manifold, exact PCA, and Cosine Sphere.")
    :lesson/defaults d13/defaults
    :lesson/controls
    [{:control/key :graph/dataset :control/label "Dataset View"
      :control/type :choice
      :control/options [{:value :embeddinggemma-10k :label "EmbeddingGemma 2 (10k)"}
                        {:value :ego-hubs-500 :label "Top Hubs (500)"}
                        {:value :synthetic-small :label "Concept Sample (64)"}]}
     {:control/key :graph/layout :control/label "3D Projection"
      :control/type :choice
      :control/options [{:value :manifold :label "3D Semantic Manifold"}
                        {:value :pca :label "Exact 3D PCA"}
                        {:value :sphere :label "Cosine Sphere"}]}
     {:control/key :graph/min-cosine :control/label "Cosine Edge Threshold"
      :control/type :range :control/min 0.55 :control/max 0.95
      :control/step 0.02 :control/unit ""}
     {:control/key :graph/cluster-filter :control/label "Topic Filter"
      :control/type :choice
      :control/options [{:value :all :label "All 8 Topics"}
                        {:value :c0 :label "RPG"}
                        {:value :c1 :label "Home/DIY"}
                        {:value :c2 :label "English"}
                        {:value :c3 :label "Sci-Fi/Sci"}
                        {:value :c4 :label "Stats/ML"}
                        {:value :c5 :label "Shell/OS"}
                        {:value :c6 :label "Photo/Music"}
                        {:value :c7 :label "Servers"}]}
     {:control/key :graph/point-size :control/label "Node Point Scale"
      :control/type :range :control/min 0.6 :control/max 2.2
      :control/step 0.1 :control/unit "x"}
     {:control/key :graph/node-opacity :control/label "Node Opacity"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :graph/show-edges? :control/label "Show k-NN Cosine Edges"
      :control/type :toggle}
     {:control/key :graph/edge-opacity :control/label "Edge Opacity"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :graph/edge-curve :control/label "Edge Curve Mode"
      :control/type :choice
      :control/options [{:value :straight :label "Straight"}
                        {:value :quadratic :label "Quadratic Bézier"}
                        {:value :cubic :label "Cubic S-Curve"}
                        {:value :bundled :label "Bundled Bézier"}]}
     {:control/key :graph/curve-strength :control/label "Curve Curvature"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :graph/curve-segments :control/label "Curve Segments"
      :control/type :range :control/min 4 :control/max 24
      :control/step 2 :control/unit " seg"}
     {:control/key :graph/auto-orbit? :control/label "Gentle Orbital Drift"
      :control/type :toggle}]
    :lesson/data-fn d13/scene-spec
    :lesson/scene s13/scene
    :lesson/guide (get guides/guides :14-graph-embeddinggemma2)
    :lesson/solutions (get solutions/by-lesson :14-graph-embeddinggemma2)}

   {:lesson/id :15-cosmograph-gpu-graph
    :lesson/number "15"
    :lesson/title "Cosmograph & cosmos.gl: GPU Force-Directed Graphs"
    :lesson/level "Extension"
    :lesson/stage-engine :cosmos-gl
    :lesson/concept
    (str "Run live 2D and 3D WebGL2 GPU force-directed layout, clustering, and "
         "collision forces on EmbeddingGemma 2 via @cosmograph/cosmos "
         "(CC-BY-NC-4.0) with orbit camera, sphere shading, and depth cueing.")
    :lesson/camera {:position [0 0 1] :fov 45}
    :lesson/target [0 0 0]
    :lesson/background "#050814"
    :lesson/aria-description
    (str "Interactive Cosmograph and @cosmograph/cosmos WebGL2 stage running "
         "2D and 3D GPU many-body repulsion, clustering, attractor, and "
         "collision forces over EmbeddingGemma 2 StackExchange embeddings.")
    :lesson/defaults d14/defaults
    :lesson/controls
    [{:control/key :cosmos/dataset :control/label "Dataset Scale"
      :control/type :choice
      :control/options [{:value :ego-hubs-500 :label "Top Hubs (500)"}
                        {:value :embeddinggemma-10k :label "EmbeddingGemma 2 (10k)"}
                        {:value :synthetic-small :label "Concept Sample (64)"}]}
     {:control/key :cosmos/space-mode :control/label "Space Mode (2D / 3D)"
      :control/type :choice
      :control/options [{:value :2d :label "2D Flat"}
                        {:value :3d :label "3D Orbit"}]}
     {:control/key :cosmos/seed-layout :control/label "Initial Coordinates"
      :control/type :choice
      :control/options [{:value :manifold-xy :label "Manifold (XYZ)"}
                        {:value :pca-2d :label "PCA (PC1–PC3)"}]}
     {:control/key :cosmos/sim-running? :control/label "GPU Force Simulation"
      :control/type :toggle}
     {:control/key :cosmos/sphere-shading? :control/label "3D Sphere Shading"
      :control/type :toggle}
     {:control/key :cosmos/depth-fade :control/label "3D Depth Fade"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :cosmos/camera-fov :control/label "3D Camera FOV"
      :control/type :range :control/min 25 :control/max 85
      :control/step 5 :control/unit "°"}
     {:control/key :cosmos/cluster-force :control/label "GPU Clustering Force"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :cosmos/attractor-force :control/label "Seed Attractor Pull"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :cosmos/collision :control/label "GPU Collision Force"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :cosmos/repulsion :control/label "Many-Body Repulsion"
      :control/type :range :control/min 0.2 :control/max 3.0
      :control/step 0.1 :control/unit ""}
     {:control/key :cosmos/link-spring :control/label "Link Spring Strength"
      :control/type :range :control/min 0.2 :control/max 2.5
      :control/step 0.1 :control/unit ""}
     {:control/key :cosmos/curved-links? :control/label "Curved Bezier Links"
      :control/type :toggle}
     {:control/key :cosmos/curve-distance
      :control/label "Bézier Control Distance"
      :control/type :range :control/min 0.0 :control/max 1.5
      :control/step 0.05 :control/unit ""}
     {:control/key :cosmos/curve-weight
      :control/label "Rational Bézier Weight"
      :control/type :range :control/min 0.1 :control/max 2.0
      :control/step 0.1 :control/unit ""}
     {:control/key :cosmos/curve-segments :control/label "Curve Segments"
      :control/type :range :control/min 5 :control/max 25
      :control/step 2 :control/unit " seg"}
     {:control/key :cosmos/link-style :control/label "Link Stroke Style"
      :control/type :choice
      :control/options [{:value :solid :label "Solid"}
                        {:value :dashed :label "Dashed"}
                        {:value :dotted :label "Dotted"}]}
     {:control/key :cosmos/point-shape :control/label "Point Glyph Shape"
      :control/type :choice
      :control/options [{:value :circle :label "Circle"}
                        {:value :square :label "Square"}
                        {:value :diamond :label "Diamond"}
                        {:value :hexagon :label "Hexagon"}
                        {:value :star :label "Star"}]}
     {:control/key :cosmos/point-opacity :control/label "Node Opacity"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :cosmos/link-opacity :control/label "Link Opacity"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit ""}
     {:control/key :cosmos/min-cosine :control/label "Cosine Edge Cutoff"
      :control/type :range :control/min 0.58 :control/max 0.92
      :control/step 0.02 :control/unit ""}
     {:control/key :cosmos/cluster-filter :control/label "Highlight Topic"
      :control/type :choice
      :control/options [{:value :all :label "All 8 Topics"}
                        {:value :c0 :label "RPG"}
                        {:value :c1 :label "Home/DIY"}
                        {:value :c2 :label "English"}
                        {:value :c3 :label "Sci-Fi/Sci"}
                        {:value :c4 :label "Stats/ML"}
                        {:value :c5 :label "Shell/OS"}
                        {:value :c6 :label "Photo/Music"}
                        {:value :c7 :label "Servers"}]}]
    :lesson/data-fn d14/scene-spec
    :lesson/scene s14/scene
    :lesson/guide (get guides/guides :15-cosmograph-gpu-graph)
    :lesson/solutions (get solutions/by-lesson :15-cosmograph-gpu-graph)}])
