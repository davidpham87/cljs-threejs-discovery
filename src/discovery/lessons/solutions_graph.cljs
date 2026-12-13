(ns discovery.lessons.solutions-graph
  "Clickable exercise solutions for Lessons 13 and 14 (Graph & Cosmograph).")

(def by-lesson
  "Map from :13-graph-embeddinggemma2 to clickable exercise solutions."
  {:13-graph-embeddinggemma2
   [{:solution/id :l13-ex1-manifold-clusters
     :solution/lesson-id :13-graph-embeddinggemma2
     :solution/exercise-index 0
     :solution/title "Explore 10,097 Real EmbeddingGemma 2 Clusters in 3D"
     :solution/summary
     (str "Projects 10,097 LoTTE StackExchange questions from google/embeddinggemma-2 "
          "(768d) onto the 3D Spectral + UMAP manifold connected by 26,000 high-cosine "
          "k-NN edges in 2 primary WebGL draw calls (Points + LineSegments).")
     :solution/watch-for
     (str "Distinct topic constellations emerge clearly—RPG & Gaming, Home & DIY, "
          "Stats & ML, and Servers & Net form separated semantic galaxies whose "
          "cosine edges fade out sharply past the 0.76 threshold.")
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
                       :graph/cluster-filter :all
                       :graph/point-size 1.15
                       :graph/auto-orbit? true}}

    {:solution/id :l13-ex2-pca-vs-sphere
     :solution/lesson-id :13-graph-embeddinggemma2
     :solution/exercise-index 1
     :solution/title "Morph 3D PCA to Normalized Cosine Sphere (Stats & ML)"
     :solution/summary
     (str "Switches to the unit Cosine Sphere projection while isolating Cluster 4 "
          "(Stats & ML) and dimming unrelated clusters to alpha 0.10 cleanly on the GPU.")
     :solution/watch-for
     (str "Points glide smoothly from 3D linear PCA (4.1% k-NN retention) onto a "
          "3.45u spherical shell where magenta Stats & ML edges trace pure angular "
          "cosine geometry without magnitude bias.")
     :solution/code
     (str ";; Vertex shader morphs aFrom -> position in O(1) CPU work:\n"
          "vec3 p = mix(aFrom, position, uMorph);\n"
          ";; Pure CLJS normalized projection:\n"
          "(graph/project-to-sphere coords 3.45)")
     :solution/params {:graph/dataset :embeddinggemma-10k
                       :graph/layout :sphere
                       :graph/min-cosine 0.80
                       :graph/show-edges? true
                       :graph/cluster-filter :c4
                       :graph/point-size 1.25
                       :graph/auto-orbit? false}}

    {:solution/id :l13-ex3-ego-hubs-topology
     :solution/lesson-id :13-graph-embeddinggemma2
     :solution/exercise-index 2
     :solution/title "Inspect Top-500 Semantic Hubs & 1-Hop Ego Subgraph"
     :solution/summary
     (str "Slices the 500 highest-degree StackExchange anchor nodes, lowers the "
          "edge cutoff to 0.70, and pins Hub #0 so its golden 1-hop semantic "
          "neighbors and cosine scores highlight live.")
     :solution/watch-for
     (str "A bright gold sphere and glowing star of 1-hop ego edges connect "
          "the anchor hub to its nearest EmbeddingGemma 2 neighbors across the "
          "backbone topology.")
     :solution/code
     (str ";; discovery.graph/ego-subgraph\n"
          "(let [adj (graph/adjacency-index n edges)]\n"
          "  (graph/ego-subgraph adj hub-id 12))\n"
          ";; raycaster.params.Points.threshold = 0.18")
     :solution/params {:graph/dataset :ego-hubs-500
                       :graph/layout :manifold
                       :graph/min-cosine 0.70
                       :graph/show-edges? true
                       :graph/cluster-filter :all
                       :graph/point-size 1.35
                       :graph/auto-orbit? false}}]

   :14-cosmograph-gpu-graph
   [{:solution/id :l14-ex1-gpu-clustering-10k
     :solution/lesson-id :14-cosmograph-gpu-graph
     :solution/exercise-index 0
     :solution/title "Launch 10,097 EmbeddingGemma 2 Nodes with GPU Clustering Force"
     :solution/summary
     (str "Streams all 10,097 LoTTE StackExchange nodes and high-cosine links into "
          "@cosmos.gl/graph as stride-2 Float32Arrays, then sets simulationCluster "
          "0.65 so ping-pong GPU fragment shaders orbit each cluster around its anchor.")
     :solution/watch-for
     (str "All 8 EmbeddingGemma 2 topics pull cleanly toward distinct GPU ring anchors "
          "while spring forces preserve bridge links between neighboring domains.")
     :solution/code
     (str ";; discovery.lessons.scenes.l14-cosmograph\n"
          "(.setPointPositions ^js g (:positions bufs) true)\n"
          "(.setPointClusters ^js g (:point-clusters bufs))\n"
          "(.setClusterPositions ^js g (:cluster-positions bufs))\n"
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
                       :cosmos/link-style :solid
                       :cosmos/point-shape :circle
                       :cosmos/min-cosine 0.76
                       :cosmos/cluster-filter :all}}

    {:solution/id :l14-ex2-collision-curved
     :solution/lesson-id :14-cosmograph-gpu-graph
     :solution/exercise-index 1
     :solution/title "Enable Spatial-Hash Collision, Dashed Curved Links & Hexagons"
     :solution/summary
     (str "Initializes hubs from linear PCA (PC1/PC2), switches to Hexagon glyphs "
          "and Dashed Curved Bezier edges, and raises simulationCollision to 0.85 "
          "so spatial-hash GPU buckets keep every node crisp and non-overlapping.")
     :solution/watch-for
     (str "Overlapping PCA hubs push gently apart via spatial-hash collision while "
          "curved dashed links arc smoothly between high-cosine hubs.")
     :solution/code
     (str ";; discovery.cosmograph-spec/compile-graph-config\n"
          "{:simulationCollision 0.85 :simulationCollisionPadding 1.5\n"
          " :curvedLinks true :linkDefaultStyle 1 :pointDefaultShape 5}")
     :solution/params {:cosmos/dataset :ego-hubs-500
                       :cosmos/seed-layout :pca-2d
                       :cosmos/sim-running? true
                       :cosmos/cluster-force 0.20
                       :cosmos/attractor-force 0.35
                       :cosmos/collision 0.85
                       :cosmos/repulsion 1.0
                       :cosmos/link-spring 1.0
                       :cosmos/curved-links? true
                       :cosmos/link-style :dashed
                       :cosmos/point-shape :hexagon
                       :cosmos/min-cosine 0.72
                       :cosmos/cluster-filter :all}}

    {:solution/id :l14-ex3-stats-ml-ego-focus
     :solution/lesson-id :14-cosmograph-gpu-graph
     :solution/exercise-index 2
     :solution/title "Highlight Stats & ML Stars Around Seed Attractors"
     :solution/summary
     (str "Isolates Cluster 4 (Stats & ML) via highlightedPointIndices while turning "
          "non-matching points to alpha 0.12, swapping glyphs to Stars, and engaging "
          "setPointAttractors to tether nodes elastically near EmbeddingGemma XY.")
     :solution/watch-for
     (str "Pink Stats & ML star glyphs illuminate over dimmed context nodes; click "
          "any highlighted star to spotlight its immediate k-NN neighbors.")
     :solution/code
     (str ";; Config-driven highlighting in cosmos.gl v3:\n"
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
                       :cosmos/link-style :solid
                       :cosmos/point-shape :star
                       :cosmos/min-cosine 0.74
                       :cosmos/cluster-filter :c4}}]})
