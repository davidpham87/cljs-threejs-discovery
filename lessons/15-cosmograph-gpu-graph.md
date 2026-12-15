# Lesson 15 — Cosmograph & `cosmos.gl`: GPU Force-Directed Graphs

Introduce **[Cosmograph Library](https://cosmograph.app/library/)** and embed its
open-source, MIT-licensed GPU force-layout kernel **`@cosmos.gl/graph`** (`3.6.1`)
live inside the studio on top of our real `10,097`-node **`google/embeddinggemma-2`**
LoTTE StackExchange k-NN graph.

---

## Concepts (Zero Prior GPU Graph Knowledge Needed)

- **Three-Layer Cosmograph Library Stack & Licensing:**
  - **`@cosmos.gl/graph` (`MIT`, OpenJS Foundation, live in this stage):**
    WebGL2 (`luma.gl`) 2D GPU force simulation + rendering engine handling >50k
    simulated nodes and 1M+ rendered elements.
  - **`@cosmograph/cosmos` (`CC-BY-NC-4.0`):** Adds 3D mode (`spaceDimensions: 3`),
    orbit camera, sphere impostor shading, and depth fading.
  - **`@cosmograph/cosmograph` (`CC-BY-NC-4.0`):** Full analytics suite adding
    in-memory **DuckDB-WASM SQL** cross-filtering, Parquet/CSV/Arrow ingest,
    **Timeline**, interactive **Histograms**, Legends, and Mosaic `vgplot`.
- **Ping-Pong GPU Force Physics:**
  Instead of stepping an `O(n^2)` repulsion loop on the CPU, `cosmos.gl` packs
  node coordinates into WebGL2 float framebuffers and runs GPU shader passes
  for Grid-Pyramid/Monte-Carlo **Many-Body Repulsion**, **Link Springs**,
  **Topic Clustering Force** (`setPointClusters` + `setClusterPositions`),
  **Seed Attractors**, and **Spatial-Hash Collision Force**.
- **Rational Conic Bézier Links (`conicParametricCurve`):**
  `@cosmos.gl/graph` tessellates curved edges directly inside WebGL2 vertex
  shaders using a rational quadratic conic Bézier formula parameterized by three
  controls — control-point offset $d = \texttt{curvedLinkControlPointDistance}$
  (`0.0..1.0`), midpoint conic weight $w = \texttt{curvedLinkWeight}$ (`0.0..2.0`,
  where $w=1$ is a standard quadratic parabola and $w<1$ flattens toward the
  chord), and triangle subdivisions $\texttt{curvedLinkSegments}$ (`2..32`).
- **Stride-2 Zero-Copy Typed Arrays & Async Initialization:**
  In `@cosmos.gl/graph` v3, `new Graph(div, config)` returns immediately and
  queues method calls until `graph.ready`. Coordinates upload as flat `Float32Array`
  `[x0, y0, ...]`, RGBA colors as stride-4 `[0..1]`, and links as `[u0, v0, ...]`,
  then draw via `(.render g alpha 0)`.
- **Choosing Three.js vs. Cosmograph vs. Sigma.js vs. `react-force-graph-3d`:**

| Engine | >50k GPU Sim | 1M+ Render | 3D Mode | Cluster & Collision Forces | DuckDB SQL / Charts | License |
|---|---|---|---|---|---|---|
| `@cosmos.gl/graph` (Lesson 15) | Yes | Yes | 2D | Yes | No | MIT |
| `@cosmograph/cosmograph` | Yes | Yes | 2D + 3D | Yes | Yes (Parquet/Timeline) | CC-BY-NC-4.0 |
| Custom Three.js Shaders (Lesson 14) | Static / Precomputed | Yes | 3D | Custom | No | MIT |
| Sigma.js (WebGL) | No | Yes | 2D | No | No | MIT |
| `react-force-graph-3d` | No | No | 3D | Collision only | No | MIT |

---

## Cosmograph Stack & CLJS Architecture (80-Column ASCII Diagram)

```text
+-----------------------------------------------------------------------------+
|  COSMOGRAPH ECOSYSTEM (https://cosmograph.app/library/)                     |
|  1. @cosmos.gl/graph (MIT)    -> WebGL2/luma.gl 2D GPU Force + Conic Curves |
|  2. @cosmograph/cosmos (NC)   -> Adds 3D orbit (spaceDimensions: 3)         |
|  3. @cosmograph/cosmograph    -> DuckDB-WASM SQL, Parquet, Timeline, vgplot |
+-----------------------------------------------------------------------------+
                                      |
          Pure CLJS (0 DOM imports)   |   Host Boundary (scenes/l14_*.cljs)
                                      v
+-------------------------------------+   +-----------------------------------+
| discovery.cosmograph-spec           |   | new Graph(div, config)            |
| discovery.lessons.data.l14_cosmogr  |-->| .setPointPositions(f32, true)     |
|  - project [x y z] -> [0, 4096] 2D  |   | .setPointClusters / Anchors       |
|  - compile GraphConfig + Bézier EDN |   | .setConfigPartial(#js {...})      |
|  - validate anchors & curve bounds  |   | .render(alpha, 0) / .destroy()    |
+-------------------------------------+   +-----------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How do we embed Cosmograph's live GPU force-directed WebGL2
  engine (including its rational conic Bézier link shader) inside our persistent
  React Three Fiber studio without breaking WebGL contexts on R3F lessons
  (`01–14`) or letting Closure `:advanced` rename `@cosmos.gl/graph` API calls?
- **Given:** Real `EmbeddingGemma 2` `10,097`-node / `26,000`-edge topology,
  8 topic anchors, physics force sliders, shapes/links styles (conic distance,
  weight, segments), and pure CLJS data modules.
- **Condition:** Coordinates map cleanly into `[0, 4096]`, force and rational
  Bézier parameters stay bounded, `[r3f/canvas]` stays hidden rather than
  destroyed during Lesson 15, and all `:advanced` builds pass with zero warnings.

## 2. Devise a Plan

1. Implement pure projection, cluster-anchor placement, EDN config + rational
   conic Bézier compilation, and invariant verification in
   `src/discovery/cosmograph_spec.cljs`.
2. Build typed stride-2/stride-4 array builders and exercise presets in
   `src/discovery/lessons/data/l14_cosmograph.cljs`.
3. Update `src/discovery/ui/stage.cljs` to swap cleanly between `[r3f/canvas]`
   and `:cosmos-gl`, and wrap `Graph` lifecycle cleanly in
   `src/discovery/lessons/scenes/l14_cosmograph.cljs`.

## 3. Carry Out the Plan

```clojure
;; src/discovery/lessons/scenes/l14_cosmograph.cljs (thin host boundary)
(.setPointPositions ^js g (:positions bufs) true)
(.setPointAttractors ^js g (:attractors bufs))
(.setPointColors ^js g (:colors bufs))
(.setLinks ^js g (:links bufs))
(.setPointClusters ^js g (:point-clusters bufs))
(.setClusterPositions ^js g (:cluster-positions bufs))
(.render ^js g 1.0 0)
```

- **Host & Closure `:advanced` Discipline:** Pass string-keyed JS objects (`clj->js`
  or `#js {"highlightedPointIndices" ...}`) so Google Closure never renames
  config fields; use `^js` hints on `Graph` calls; prefer `.setConfigPartial` so
  event callbacks are preserved; pass `0` as `transitionDuration` to `render()`
  when uploading new positions so `cosmos.gl` does not auto-pause physics.

## 4. Look Back & Extend

- **Rich Hickey Lens:** Because `cosmograph_spec` and `data/l14_cosmograph`
  never import DOM, React, or `@cosmos.gl/graph`, every config rule, cluster-ring
  geometry check, and typed-buffer invariant can be property-tested directly in
  Node in under a millisecond.

### Exercises (Try Clicking Live Solutions in the Studio!)

1. **Launch 10,097 EmbeddingGemma 2 Nodes with GPU Clustering Force:**
   Switch Dataset Scale to `EmbeddingGemma 2 (10k)` and raise Clustering Force to
   `0.65` to organize all `10,097` LoTTE questions around `8` topic anchors on
   the GPU.
2. **Enable Spatial-Hash Collision, Dashed Curved Links & Hexagons:**
   Start from `PCA (PC1/PC2)`, raise `GPU Collision Force` to `0.85`, turn on
   `Curved Bezier Links` + `Dashed` link style, and set point glyphs to `Hexagon`.
3. **Highlight Stats & ML Stars Around Seed Attractors:**
   Filter to `:c4` (`Stats & ML`) with `Star` glyphs and `Seed Attractor Pull`
   (`0.15`), then click any node to inspect its 1-hop semantic neighborhood.
4. **Tune Rational Conic Bézier Weight & Control Distance:**
   Set `Bézier Control Distance` to `1.05` and `Rational Bézier Weight` to `1.5`
   over `23` segments to switch edges to pronounced hyperbolic conic arcs.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Cosmograph Architecture & License Layers:** Distinguish MIT `@cosmos.gl/graph` (2D WebGL2 GPU force engine) from CC-BY-NC-4.0 `@cosmograph/cosmos` (3D orbit) and `@cosmograph/cosmograph` (DuckDB-WASM SQL, Parquet, Timeline, Histograms, `vgplot`).
- **GPU Force Simulation & Spatial-Hash Tuning:** Configure GPU many-body repulsion, link springs, topic-ring Clustering Force, Seed Attractors, and Spatial-Hash Collision Force via `Float32Array` buffers.
- **Rational Conic Bézier Links (`conicParametricCurve`):** Shape 2D WebGL2 graph edges via `curvedLinkControlPointDistance`, rational conic weight `w` (elliptic vs. hyperbolic), and `curvedLinkSegments`.
- **Honest WebGL2 Library Lifecycle & Closure Safety:** Manage async `Graph(div, cfg)` lifecycle with `setConfigPartial`, transition-safe `render(alpha, 0)`, `.destroy()` cleanup, and string-keyed `^js` interop in `:advanced` builds.
- **Data-Viz Graph Engine Selection:** Decide objectively when to choose custom Three.js shaders (Lesson 14) vs. Cosmograph/`cosmos.gl` (>50k GPU physics, dragging, SQL cross-filtering) vs. `Sigma.js` or `react-force-graph-3d`.
