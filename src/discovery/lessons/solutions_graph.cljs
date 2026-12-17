(ns discovery.lessons.solutions-graph
  "Clickable exercise solutions for Lessons 14 and 15 (Graph & Cosmograph).")

(def by-lesson
  "Map from :14-graph-embeddinggemma2 and :15-cosmograph-gpu-graph."
  {:14-graph-embeddinggemma2
   [{:solution/id :l13-ex1-manifold-clusters
     :solution/lesson-id :14-graph-embeddinggemma2
     :solution/exercise-index 0
     :solution/title "Explore 10,097 Real EmbeddingGemma 2 Clusters in 3D"
     :solution/summary
     (str "Projects 10,097 LoTTE StackExchange questions onto 3D Manifold "
          "connected by 26,000 k-NN edges in 2 WebGL draw calls (Points + "
          "instanced Quadratic Bézier LineSegments).")
     :solution/watch-for
     (str "Topic constellations separate cleanly while subtle curved Bézier "
          "edges fade out smoothly past cosine 0.76.")
     :solution/code
     (str ";; discovery.lessons.scenes.l13-graph-embeddings\n"
          "[:group\n"
          " [:line-segments {:geometry edge-geom :material edge-mat}]\n"
          " [:points {:geometry pts-geom :material pts-mat\n"
          "          :onClick #(pin-node! (j/get % :index))}]]")
     :solution/params {:graph/dataset :embeddinggemma-10k
                       :graph/layout :manifold
                       :graph/min-cosine 0.76
                       :graph/show-edges? true
                       :graph/edge-curve :quadratic
                       :graph/curve-strength 0.30
                       :graph/curve-segments 12
                       :graph/cluster-filter :all
                       :graph/point-size 1.15
                       :graph/auto-orbit? true}}

    {:solution/id :l13-ex2-pca-vs-sphere
     :solution/lesson-id :14-graph-embeddinggemma2
     :solution/exercise-index 1
     :solution/title "Morph 3D PCA to Normalized Cosine Sphere (Geodesic Arcs)"
     :solution/summary
     (str "Morphs onto the 3.45u unit Cosine Sphere while isolating Stats & ML "
          "(:c4) with outward Quadratic Bézier arcs arching over the sphere.")
     :solution/watch-for
     (str "Magenta Stats & ML edges lift along radial outward normals nOut "
          "above the spherical shell without piercing the interior.")
     :solution/code
     (str ";; Radial outward geodesic control point in GLSL & CLJS:\n"
          "vec3 nOut = normalize(mid - dir * dot(mid, dir));\n"
          "vec3 ctrl = mid + nOut * (len * uCurvature * 0.65);\n"
          "curvePos = u*u*p0 + 2.0*u*t*ctrl + t*t*p1;")
     :solution/params {:graph/dataset :embeddinggemma-10k
                       :graph/layout :sphere
                       :graph/min-cosine 0.80
                       :graph/show-edges? true
                       :graph/edge-curve :quadratic
                       :graph/curve-strength 0.48
                       :graph/curve-segments 16
                       :graph/cluster-filter :c4
                       :graph/point-size 1.25
                       :graph/auto-orbit? false}}

    {:solution/id :l13-ex3-ego-hubs-topology
     :solution/lesson-id :14-graph-embeddinggemma2
     :solution/exercise-index 2
     :solution/title "Inspect Top-500 Semantic Hubs with Cubic S-Curves"
     :solution/summary
     (str "Slices 500 hub nodes, engages antisymmetric Cubic S-Curve edges, "
          "and pins Hub #0 so its golden 1-hop ego overlay traces matching "
          "cubic Bézier arcs.")
     :solution/watch-for
     (str "Both background edges and the bright golden 1-hop ego fan bend "
          "identically via antisymmetric perp1 inflection handles.")
     :solution/code
     (str ";; discovery.bezier/eval-cubic + build-ego-curve-geom\n"
          "(bezier/sample-edge-curve :cubic p0 p1\n"
          "  {:curvature 0.45 :segments 16})\n"
          ";; Gold overlay shares exact curve mode & curvature.")
     :solution/params {:graph/dataset :ego-hubs-500
                       :graph/layout :manifold
                       :graph/min-cosine 0.70
                       :graph/show-edges? true
                       :graph/edge-curve :cubic
                       :graph/curve-strength 0.45
                       :graph/curve-segments 16
                       :graph/cluster-filter :all
                       :graph/point-size 1.35
                       :graph/auto-orbit? false}}

    {:solution/id :l13-ex4-bezier-bundled-arcs
     :solution/lesson-id :14-graph-embeddinggemma2
     :solution/exercise-index 3
     :solution/title "Sweep Cluster-Bundled Cubic Bézier Highways (Holten 2006)"
     :solution/summary
     (str "Pulls cubic Bézier control handles c1/c2 toward each endpoint's "
          "topic centroid (beta = 0.88) via Holten hierarchical edge bundling "
          "across all GPU edge instances.")
     :solution/watch-for
     (str "Cross-topic edges weave into cohesive inter-cluster highways with "
          "smooth endpoint color gradients and zero CPU culling.")
     :solution/code
     (str ";; Holten cluster-centroid bundling in GLSL:\n"
          "vec3 c1 = mix(mix(p0, p1, 1.0/3.0), cSrc, beta);\n"
          "vec3 c2 = mix(mix(p0, p1, 2.0/3.0), cDst, beta);\n"
          "curvePos = cubicBezier(p0, c1, c2, p1, t);")
     :solution/params {:graph/dataset :ego-hubs-500
                       :graph/layout :manifold
                       :graph/min-cosine 0.68
                       :graph/show-edges? true
                       :graph/edge-curve :bundled
                       :graph/curve-strength 0.80
                       :graph/curve-segments 18
                       :graph/cluster-filter :all
                       :graph/point-size 1.20
                       :graph/auto-orbit? false}}]

   :15-cosmograph-gpu-graph
   [{:solution/id :l14-ex1-gpu-clustering-10k
     :solution/lesson-id :15-cosmograph-gpu-graph
     :solution/exercise-index 0
     :solution/title "Launch 10,097 EmbeddingGemma 2 Nodes with GPU Clustering"
     :solution/summary
     (str "Streams 10,097 LoTTE questions into @cosmograph/cosmos as stride-3 "
          "Float32Arrays, engaging simulationCluster 0.65 so ping-pong GPU "
          "shaders pull clusters cleanly around topic anchors.")
     :solution/watch-for
     (str "All 8 EmbeddingGemma 2 topics orbit cleanly around distinct GPU "
          "anchors while high-cosine bridges tie neighbors together.")
     :solution/code
     (str ";; discovery.lessons.scenes.l14-cosmograph\n"
          "(.setPointPositions ^js g (:positions bufs)\n"
          "  #js {\"dimensions\" 3 \"dontRescale\" true})\n"
          "(.setPointClusters ^js g (:point-clusters bufs))\n"
          "(.render ^js g 1.0 0) (.start ^js g 1.0)")
     :solution/params {:cosmos/dataset :embeddinggemma-10k
                       :cosmos/seed-layout :manifold-xy
                       :cosmos/sim-running? true
                       :cosmos/cluster-force 0.65
                       :cosmos/attractor-force 0.0
                       :cosmos/collision 0.0
                       :cosmos/repulsion 1.4
                       :cosmos/link-spring 1.0
                       :cosmos/curved-links? false
                       :cosmos/curve-distance 0.5
                       :cosmos/curve-weight 0.8
                       :cosmos/curve-segments 19
                       :cosmos/link-style :solid
                       :cosmos/point-shape :circle
                       :cosmos/min-cosine 0.76
                       :cosmos/cluster-filter :all}}

    {:solution/id :l14-ex2-collision-curved
     :solution/lesson-id :15-cosmograph-gpu-graph
     :solution/exercise-index 1
     :solution/title "Spatial-Hash Collision, Dashed Curved Links & Hexagons"
     :solution/summary
     (str "Seeds 500 hubs from linear PCA (PC1/PC2), switches glyphs to "
          "Hexagons and links to Dashed Curved Bézier strokes, and boosts "
          "simulationCollision to 0.85.")
     :solution/watch-for
     (str "Crowded PCA hubs separate smoothly via spatial-hash collision "
          "while dashed conic Bézier arcs trace links between clusters.")
     :solution/code
     (str ";; discovery.cosmograph-spec/compile-graph-config\n"
          "{:simulationCollision 0.85 :curvedLinks true\n"
          " :curvedLinkControlPointDistance 0.65 :curvedLinkWeight 0.9\n"
          " :linkDefaultStyle 1 :pointDefaultShape 5}")
     :solution/params {:cosmos/dataset :ego-hubs-500
                       :cosmos/seed-layout :pca-2d
                       :cosmos/sim-running? true
                       :cosmos/cluster-force 0.20
                       :cosmos/attractor-force 0.35
                       :cosmos/collision 0.85
                       :cosmos/repulsion 1.0
                       :cosmos/link-spring 1.0
                       :cosmos/curved-links? true
                       :cosmos/curve-distance 0.65
                       :cosmos/curve-weight 0.9
                       :cosmos/curve-segments 19
                       :cosmos/link-style :dashed
                       :cosmos/point-shape :hexagon
                       :cosmos/min-cosine 0.72
                       :cosmos/cluster-filter :all}}

    {:solution/id :l14-ex3-stats-ml-ego-focus
     :solution/lesson-id :15-cosmograph-gpu-graph
     :solution/exercise-index 2
     :solution/title "Highlight Stats & ML Stars Around Seed Attractors"
     :solution/summary
     (str "Isolates Stats & ML (:c4) Stars with elastic Seed Attractors and "
          "Curved Bézier links while dimming non-matching context nodes.")
     :solution/watch-for
     (str "Pink Stats & ML stars stand out against dimmed clusters; click any "
          "star to spotlight its curved 1-hop k-NN neighborhood.")
     :solution/code
     (str ";; Config-driven highlighting in cosmos v2/v3:\n"
          "(.setConfigPartial ^js g\n"
          "  #js {\"highlightedPointIndices\" c4-ids\n"
          "       \"focusedPointIndex\" hub0 \"pointGreyoutOpacity\" 0.12})")
     :solution/params {:cosmos/dataset :ego-hubs-500
                       :cosmos/seed-layout :manifold-xy
                       :cosmos/sim-running? true
                       :cosmos/cluster-force 0.45
                       :cosmos/attractor-force 0.15
                       :cosmos/collision 0.25
                       :cosmos/repulsion 1.1
                       :cosmos/link-spring 1.0
                       :cosmos/curved-links? true
                       :cosmos/curve-distance 0.55
                       :cosmos/curve-weight 0.85
                       :cosmos/curve-segments 19
                       :cosmos/link-style :solid
                       :cosmos/point-shape :star
                       :cosmos/min-cosine 0.74
                       :cosmos/cluster-filter :c4}}

    {:solution/id :l14-ex4-rational-bezier-arcs
     :solution/lesson-id :15-cosmograph-gpu-graph
     :solution/exercise-index 3
     :solution/title "Tune Rational Conic Bézier Weight & Control Distance"
     :solution/summary
     (str "Maximizes curvedLinkControlPointDistance (1.05) and raises conic "
          "weight w to 1.5 across 23 tessellated segments so cosmos "
          "conicParametricCurve pulls every arc cleanly toward its apex.")
     :solution/watch-for
     (str "Sweep-like curved ribbons arch boldly across communities with "
          "smooth 23-segment anti-aliased tessellation and diamond nodes.")
     :solution/code
     (str ";; @cosmograph/cosmos rational conic Bézier:\n"
          "{:curvedLinks true :curvedLinkControlPointDistance 1.05\n"
          " :curvedLinkWeight 1.5 :curvedLinkSegments 23}")
     :solution/params {:cosmos/dataset :ego-hubs-500
                       :cosmos/seed-layout :manifold-xy
                       :cosmos/sim-running? true
                       :cosmos/cluster-force 0.20
                       :cosmos/attractor-force 0.35
                       :cosmos/collision 0.35
                       :cosmos/repulsion 0.9
                       :cosmos/link-spring 1.0
                       :cosmos/curved-links? true
                       :cosmos/curve-distance 1.05
                       :cosmos/curve-weight 1.5
                       :cosmos/curve-segments 23
                       :cosmos/link-style :solid
                       :cosmos/point-shape :diamond
                       :cosmos/min-cosine 0.72
                       :cosmos/cluster-filter :all}}

    {:solution/id :l14-ex5-3d-orbit-cosmos
     :solution/lesson-id :15-cosmograph-gpu-graph
     :solution/exercise-index 4
     :solution/title "Orbit 3D GPU Force Layout with Sphere Shading & Depth Fade"
     :solution/summary
     (str "Switches spaceDimensions to 3 with stride-3 EmbeddingGemma 2 "
          "coordinates, alternating-Z antiprism cluster anchors, lit sphere "
          "impostor shading, and depth-based fog cueing.")
     :solution/watch-for
     (str "The camera tilts into 3D orbit while shaded node spheres separate "
          "volumetrically in depth; drag to orbit, scroll to dolly, Shift+drag to pan.")
     :solution/code
     (str ";; @cosmograph/cosmos 3D runtime config & orbit tilt:\n"
          "(.setConfigPartial ^js g\n"
          "  #js {\"spaceDimensions\" 3 \"pointSphereShading\" true\n"
          "       \"pointDepthFade\" 0.40 \"cameraFov\" 50})\n"
          "(.setCameraState ^js g #js {\"azimuth\" 0.45 \"polar\" 1.15} 550)")
     :solution/params {:cosmos/dataset :ego-hubs-500
                       :cosmos/space-mode :3d
                       :cosmos/seed-layout :manifold-xy
                       :cosmos/sim-running? true
                       :cosmos/sphere-shading? true
                       :cosmos/depth-fade 0.40
                       :cosmos/camera-fov 50
                       :cosmos/cluster-force 0.15
                       :cosmos/attractor-force 0.20
                       :cosmos/collision 0.35
                       :cosmos/repulsion 2.2
                       :cosmos/link-spring 1.0
                       :cosmos/curved-links? true
                       :cosmos/curve-distance 0.45
                       :cosmos/curve-weight 0.85
                       :cosmos/curve-segments 15
                       :cosmos/link-style :solid
                       :cosmos/point-shape :circle
                       :cosmos/point-opacity 0.95
                       :cosmos/link-opacity 0.45
                       :cosmos/min-cosine 0.72
                       :cosmos/cluster-filter :all}}]})
