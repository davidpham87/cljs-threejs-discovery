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
- **2-Draw-Call WebGL Graph (`Points` + Instanced Bézier Lines):**
  Every node draws in ONE `[:points]` pass, while all `26,000` curved edges
  evaluate **Quadratic**, **Cubic S-Curve**, or **Holten Cluster-Bundled**
  Bézier splines in ONE `THREE.InstancedBufferGeometry` `[:line-segments]` pass
  with smooth endpoint color gradients and `uMinCos` GPU threshold filtering.
- **3D GPU Bézier Edges & Holten Cluster Bundling (`discovery.bezier`):**
  Every edge computes an orthonormal frame (`dir`, `perp1`, outward `nOut`) so:
  - **Quadratic Bézier:** `C = mid + nOut * len * h * 0.65` lifts arcs
    geodesically above the `3.45u` Cosine Sphere without piercing it.
  - **Cubic S-Curve:** antisymmetric `perp1` offsets gently separate dense
    parallel edges into sinuous curves.
  - **Bundled Bézier (Holten 2006):** pulls cubic handles `c1`/`c2` toward
    each endpoint's topic centroid `uCentroidsTo[cu]`/`[cv]` by bundling
    strength `beta`, weaving cross-cluster edges into clean highways.
- **`EmbeddingGemma 2` `768-d` Hypersphere -> 3D Projections:**
  `google/embeddinggemma-2` maps LoTTE StackExchange questions onto L2-normalized
  `768-d` unit vectors partitioned into `8` Spherical K-Means topics (`RPG &
  Gaming`, `Home & DIY`, `English & Usage`, `Science & Sci-Fi`, `Stats & ML`,
  `Shell & OS`, `Photo & Music`, `Servers & Net`). Spectral + UMAP Manifold
  preserves `27.0%` of `10-NN` high-dimensional neighbors vs. `4.1%` for linear
  `3D PCA` (`7.8%` variance explained).
- **1-Hop Curved Ego Overlay & Raycasting Sync:**
  Hovering or pinning any point reads `e.index` (`threshold = 0.18`), slices
  up to `12` nearest neighbors from `adjacency-index`, and evaluates golden
  1-hop Bézier curves matching the exact active curve mode and curvature.

---

## Pure Pipeline & GPU Instanced Bézier Architecture

```text
+-----------------------------------------------------------------------------+
| 1. OFFLINE REAL EMBEDDINGS -> COMPACT STATIC ASSETS (public/data/)          |
|    google/embeddinggemma-2 LoTTE (10,097 x 768) -> K-Means(8), k-NN(26k)    |
|    -> embeddinggemma2_lotte_10k.bin (291 KB EG2G) + *_meta.json (586 KB)    |
+-----------------------------------------------------------------------------+
                                      |
                                      v  DataView decode + discovery.bezier
+-----------------------------------------------------------------------------+
| 2. TWO GPU SHADER PASSES (InstancedBufferGeometry + Centroids Uniforms)     |
|    [:points]        10,097 nodes  | mix(aFrom, position, uMorph)            |
|    [:line-segments] 26,000 insts  | stencil position.x in [0..24]           |
|      - uCurveMode 0..3: Straight / Quad nOut / Cubic perp1 / Holten Bundled |
|      - setDrawRange(0, 2 * segs) dials smoothness with zero reallocations   |
+-----------------------------------------------------------------------------+
                                      |
                                      v  discovery.bezier/sample-edge-curve
+-----------------------------------------------------------------------------+
| 3. CURVED GOLDEN 1-HOP EGO SUBGRAPH + .viz3d-tooltip (question, 1-NN)       |
+-----------------------------------------------------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How can we render `26,000` interactive **3D Bézier** edges over an
  `O(10k)` embedding graph at `60 FPS`—supporting spherical geodesic arcs, cubic
  S-curves, Holten cluster bundling, and matching curved 1-hop ego highlights?
- **Given:** `10,097` real `google/embeddinggemma-2` `768-d` vectors, `8` topic
  centroids, `26,000` k-NN edges, layout toggles, curve mode (`Straight`,
  `Quadratic`, `Cubic`, `Bundled`), curvature strength, and segment count.
- **Condition:** Coordinates stay finite (`||v|| = 3.45` in Sphere), pure
  `discovery.bezier` satisfies endpoint, convex-hull, arc-length, and zero-curve
  invariants, and vertex shaders compute all curve geometry in one draw call.

## 2. Devise a Plan

1. Implement pure 3D Bézier evaluators, orthonormal frames, cluster centroids,
   and invariants in `src/discovery/bezier.cljs`, paired with EG2G decode &
   graph topology helpers in `src/discovery/graph.cljs`.
2. Precompute per-layout topic centroids and instance stencil buffers (`0..24`
   segments) in `src/discovery/lessons/scenes/l13_graph_geom.cljs`.
3. Evaluate all 4 Bézier curve modes in `edge-vertex-glsl` inside
   `src/discovery/lessons/scenes/l13_graph_shaders.cljs` alongside curved golden
   ego lines in `src/discovery/lessons/scenes/l13_graph_embeddings.cljs`.

## 3. Carry Out the Plan

```glsl
// discovery.lessons.scenes.l13-graph-shaders (Holten Bundled Cubic)
vec3 cSrc = mix(uCentroidsFrom[cu], uCentroidsTo[cu], uMorph);
vec3 cDst = mix(uCentroidsFrom[cv], uCentroidsTo[cv], uMorph);
vec3 c1 = mix(mix(p0, p1, 1.0 / 3.0), cSrc, beta);
vec3 c2 = mix(mix(p0, p1, 2.0 / 3.0), cDst, beta);
curvePos = u*u*u*p0 + 3.0*u*u*t*c1 + 3.0*u*t*t*c2 + t*t*t*p1;
```

- **Host Gotcha:** On `THREE.InstancedBufferGeometry` + `[:line-segments]`, pass
  `:frustumCulled false`, set `:instanceCount ne`, call `.setDrawRange(0, 2*segs)`
  to scale tessellation without reallocating GPU buffers, and compute radial
  `uCentroidsFrom/To` whenever layouts morph.

## 4. Look Back & Extend

- **Rich Hickey Lens:** Expressing Bernstein curves, orthonormal edge frames,
  and cluster-centroid bundling cleanly as pure data transformations in
  `discovery.bezier` lets property tests verify convexity and endpoint exactness
  in Node before any GLSL shader compiles.

### Exercises (Try Clicking Live Solutions in the Studio!)

1. **Explore 10,097 Real EmbeddingGemma 2 Clusters in 3D:** Open the full
   `10,097`-node Manifold graph with subtle `Quadratic Bézier` edges at
   `min-cosine 0.76` and hover nodes to read real StackExchange questions.
2. **Morph 3D PCA to Normalized Cosine Sphere (Geodesic Arcs):** Morph onto the
   `3.45u` Cosine Sphere while isolating cluster `:c4` (`Stats & ML`) so
   radial Quadratic arcs arch outward cleanly over the spherical surface.
3. **Inspect Top-500 Semantic Hubs with Cubic S-Curves:** Switch to `Top Hubs
   (500)` with `Cubic S-Curve` edges (`0.45` curvature) to inspect hub `#0` and
   its matching curved golden 1-hop ego star.
4. **Sweep Cluster-Bundled Cubic Bézier Highways (Holten 2006):** Engage
   `Bundled Bézier` (`0.80` strength, `18` segments) to pull inter-topic edges
   along coherent centroid corridors.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Graph Topology as Immutable Data & Compact Binary:** Decode dense `768-d` EmbeddingGemma 2 k-NN graphs from little-endian `DataView` buffers alongside normalized manifold, PCA, and sphere coords.
- **2-Draw-Call 3D Graphs (`Points` + Instanced Bézier Lines):** Render `10,097` nodes and `26,000` curved Bézier edges at `60fps` with `InstancedBufferGeometry` + `ShaderMaterial` and GPU alpha cluster/threshold filtering.
- **3D GPU Bézier Curves & Holten Edge Bundling:** Evaluate outward spherical Quadratic arcs, antisymmetric Cubic S-Curves, and cluster-centroid Bundled Bézier splines deterministically in `discovery.bezier` and GLSL.
- **GPU Manifold <-> PCA <-> Sphere Layout Morphing:** Interpolate smoothly via `mix(aFrom, position, uMorph)` in vertex shaders while syncing geometry attributes for exact screen picking.
- **Ego-Network Inspection & Curved Overlay Sync:** Tune `raycaster.params.Points.threshold` and render 1-hop golden neighbor subgraphs matching active Bézier mode, curvature, and segments.
