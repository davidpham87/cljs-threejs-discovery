(ns discovery.lessons.solutions-graph
  "Clickable exercise solutions for Lesson 13: 3D Graph & EmbeddingGemma 2.")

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
                       :graph/auto-orbit? false}}]})
