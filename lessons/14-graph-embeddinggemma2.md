# Lesson 14 — 3D Graph: EmbeddingGemma 2 (`O(10k)`)

Render a real **10,097-node, 26,000-edge cosine k-NN graph** computed from
**`google/embeddinggemma-2`** (`768-d`) query vectors in **2 primary WebGL draw
calls** (`THREE.Points` + `THREE.LineSegments`), morphing cleanly on the GPU
between **3D Semantic Manifold**, **Exact 3D PCA**, and the normalized **Cosine
Sphere**.

---

## Concepts (Zero Prior 3D Rendering Needed)

- **Graph as Pure Data & Compact Binary (`EG2G`):**
  Parsing `10,097` nested ClojureScript maps at startup stalls page boot.
  Instead, an offline preprocessing step packs quantized `int16` 3D Manifold and
  PCA coordinates, Spherical K-Means topic IDs, node degrees, and `26,000` k-NN
  edges (`[src dst cos]`) into a `291 KB` little-endian `EG2G` binary decoded via
  `js/DataView`.
- **2-Draw-Call WebGL Graph (`Points` + `LineSegments`):**
  Every vertex is drawn twice—once as a glowing anti-aliased disc sprite in
  `[:points]` and once as endpoints of `[:line-segments]`. Vertex & fragment
  shaders perform `uMinCos` edge thresholding and `uActiveCluster` dimming in
  parallel across all `26,000` edges with zero CPU culling loops.
- **`EmbeddingGemma 2` `768-d` Hypersphere -> 3D Projections:**
  `google/embeddinggemma-2` maps LoTTE StackExchange questions onto L2-normalized
  `768-d` unit vectors partitioned into `8` Spherical K-Means topics (`RPG &
  Gaming`, `Home & DIY`, `English & Usage`, `Science & Sci-Fi`, `Stats & ML`,
  `Shell & OS`, `Photo & Music`, `Servers & Net`). Spectral + UMAP Manifold
  preserves `27.0%` of `10-NN` high-dimensional neighbors vs. `4.1%` for linear
  `3D PCA` (`7.8%` variance explained).
- **Zero-Upload GPU Layout Morphing & Raycasting Sync:**
  Both nodes and edges carry `aFrom` and target `position` attributes. When you
  switch between **Manifold**, **PCA**, and **Cosine Sphere**, target arrays
  update once, `computeBoundingSphere` refreshes Three.js's picking bounds, and
  `useFrame` smoothly damps scalar uniform `uMorph` (`0.0 -> 1.0`).
- **1-Hop Ego Subgraph Overlay:**
  Hovering or pinning any point reads `e.index` using tuned
  `raycaster.params.Points.threshold = 0.18`, looks up its top high-cosine
  neighbors from `adjacency-index`, and overlays golden 1-hop lines plus question
  text in `.viz3d-tooltip`.

---

## Pure Pipeline & GPU Morph Architecture

```text
+-----------------------------------------------------------------------------+
| 1. OFFLINE REAL EMBEDDINGS -> COMPACT STATIC ASSETS (public/data/)          |
|    google/embeddinggemma-2 LoTTE (10,097 x 768) -> K-Means(8), k-NN(26k)    |
|    -> embeddinggemma2_lotte_10k.bin (291 KB EG2G) + *_meta.json (586 KB)    |
+-----------------------------------------------------------------------------+
                                      |
                                      v  DataView decode (discovery.graph)
+-----------------------------------------------------------------------------+
| 2. TWO PRIMARY WEBGL DRAW CALLS (l13_graph_embeddings.cljs + shaders)       |
|    [:points]        10,097 nodes  | mix(aFrom, position, uMorph)            |
|    [:line-segments] 26,000 edges  | discard if cos < uMinCos or masked      |
+-----------------------------------------------------------------------------+
                                      |
                                      v  e.index + raycast threshold 0.18
+-----------------------------------------------------------------------------+
| 3. GOLDEN 1-HOP EGO SUBGRAPH + .viz3d-tooltip (question, score, top 1-NN)   |
+-----------------------------------------------------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How can we explore an `O(10k)` neural embedding graph interactively
  in a browser at `60 FPS`—seeing both semantic clusters and `26,000` cosine
  edges while morphing across Manifold, PCA, and Sphere projections?
- **Given:** `10,097` real `google/embeddinggemma-2` `768-d` vectors + LoTTE
  StackExchange questions (MIT license), `26,000` undirected k-NN edges, `:all`
  or topic filters (`:c0..:c7`), dataset slices (`10k`, `500 hubs`, `64 synth`),
  and minimum cosine slider (`0.55..0.95`).
- **Condition:** Coordinates stay finite and bounded (`||v|| = 3.45` in Sphere),
  DataView decoding passes round-trip checks in Node, GPU vertex morphing avoids
  frame-loop allocations, and raycast picking matches visual positions.

## 2. Devise a Plan

1. Implement `normalize-coords-3d`, `project-to-sphere`, `filter-edges`,
   `adjacency-index`, `ego-subgraph`, `run-force-layout`, `encode-eg2g-buffer`,
   `decode-eg2g-buffer`, and `check-graph-invariants` in `src/discovery/graph.cljs`.
2. Export `embeddinggemma2_lotte_10k.bin` + `meta.json` and provide a pure
   64-node force-layout fallback in `src/discovery/lessons/data/l13_graph_embeddings.cljs`.
3. Render the 2-draw-call `ShaderMaterial` graph, HUD banner, golden 1-hop ego
   overlay, and tooltips in `src/discovery/lessons/scenes/l13_graph_*.cljs`.

## 3. Carry Out the Plan

```glsl
// discovery.lessons.scenes.l13-graph-shaders
vec3 p = mix(aFrom, position, uMorph);
bool cosOk = (cosW >= uMinCos);
vAlpha = (cosOk && clusterOk) ? mix(0.14, 0.52, smoothstep(uMinCos, 1.0, cosW))
                              : 0.0;
```

- **Host Gotcha:** Always pass `true` for little-endian on `DataView` methods
  (`(.getInt16 dv off true)`), call `(.computeBoundingSphere g)` when updating
  `position` on layout changes so `THREE.Points` picking stays accurate, and set
  `raycaster.params.Points.threshold = 0.18` (restoring on unmount).

## 4. Look Back & Extend

- **Rich Hickey Lens:** Isolating graph math, binary codec, and invariants inside
  pure `discovery.graph` lets Node property tests validate `EG2G` round-trips,
  sphere projections, and ego-subgraph symmetry without mounting WebGL.

### Exercises (Try Clicking Live Solutions in the Studio!)

1. **Explore 10,097 Real EmbeddingGemma 2 Clusters in 3D:** Open the full
   `10,097`-node Manifold graph at `min-cosine 0.76` and hover nodes to read real
   StackExchange questions and nearest neighbors.
2. **Morph 3D PCA to Normalized Cosine Sphere (`Stats & ML`):** Morph onto the
   `3.45u` Cosine Sphere while isolating cluster `:c4` (`Stats & ML`) at
   `min-cosine 0.80`.
3. **Inspect Top-500 Semantic Hubs & 1-Hop Ego Subgraph:** Switch to `Top Hubs
   (500)` to inspect anchor hub `#0` with its golden 1-hop semantic star.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Graph Topology as Immutable Data & Compact Binary:** Decode dense `768-d` EmbeddingGemma 2 k-NN graphs from little-endian `DataView` buffers alongside normalized manifold, PCA, and sphere coords.
- **2-Draw-Call 3D Graphs (`Points` + `LineSegments`):** Render `10,097` nodes and `26,000` cosine edges at `60fps` with `BufferGeometry` + `ShaderMaterial` and GPU alpha cluster/threshold filtering.
- **GPU Manifold <-> PCA <-> Sphere Layout Morphing:** Interpolate smoothly via `mix(aFrom, position, uMorph)` in vertex shaders while syncing geometry attributes for exact screen picking.
- **Ego-Network Inspection & Raycaster Tuning:** Tune `raycaster.params.Points.threshold` and render 1-hop golden neighbor subgraphs to inspect local high-cosine semantic neighborhoods.
