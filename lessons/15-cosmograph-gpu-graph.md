# Lesson 15 — Cosmograph & `cosmos.gl`: GPU Force-Directed Graphs

Introduce **[Cosmograph Library](https://cosmograph.app/library/)** and embed its
GPU force-layout engine **`@cosmograph/cosmos`** (`2.6.1`, `CC-BY-NC-4.0`)
live inside the studio on top of our real `10,097`-node **`google/embeddinggemma-2`**
LoTTE StackExchange k-NN graph—supporting both **2D Flat** (default) and
optional **3D Orbit** (`spaceDimensions: 3`) simulation on the GPU.

---

## Concepts (Zero Prior GPU Graph Knowledge Needed)

- **Three-Layer Cosmograph Library Stack & Licensing:**
  - **`@cosmos.gl/graph` (`MIT`, OpenJS Foundation):**
    WebGL2 (`luma.gl`) 2D-only GPU force simulation + rendering subset handling
    >50k simulated nodes and 1M+ rendered elements.
  - **`@cosmograph/cosmos` (`CC-BY-NC-4.0`, live in this stage):**
    Adds optional **3D mode** (`spaceDimensions: 3`), perspective orbit camera,
    sphere impostor shading (`pointSphereShading`), and depth fading
    (`pointDepthFade`).
  - **`@cosmograph/cosmograph` (`CC-BY-NC-4.0`):** Full analytics suite adding
    in-memory **DuckDB-WASM SQL** cross-filtering, Parquet/CSV/Arrow ingest,
    **Timeline**, interactive **Histograms**, Legends, and Mosaic `vgplot`.
- **Runtime 2D ↔ 3D Ping-Pong GPU Force Physics:**
  Instead of stepping an `O(n^2)` repulsion loop on the CPU, Cosmos packs
  stride-3 `[x, y, z]` coordinates centered at `[2048, 2048, 2048]` into WebGL2
  float framebuffers and runs GPU shader passes for **Many-Body Repulsion**,
  **Link Springs**, **Topic Clustering Force** (`setPointClusters` +
  alternating-Z antiprism `setClusterPositions`), **Seed Attractors**, and
  **Spatial-Hash Collision Force** in either 2D or 3D without reloading data.
- **Rational Conic Bézier Links (`conicParametricCurve`):**
  Cosmos tessellates curved edges directly inside WebGL2 vertex shaders using a
  rational quadratic conic Bézier formula parameterized by three controls —
  control-point offset $d = \texttt{curvedLinkControlPointDistance}$ (`0.0..1.5`),
  midpoint conic weight $w = \texttt{curvedLinkWeight}$ (`0.1..2.0`, where $w=1$
  is a standard quadratic parabola), and segments $\texttt{curvedLinkSegments}$
  (`5..25`).
- **Stride-3 Zero-Copy Typed Arrays & Ready-Gated Camera:**
  In `@cosmograph/cosmos` v2.6.1, `new Graph(div, config)` initializes
  asynchronously. Coordinates upload as flat stride-3 `Float32Array`
  `[x0, y0, z0, ...]` via `setPointPositions(pos, {dimensions: 3, dontRescale: true})`,
  and 3D camera commands like `setCameraState` run only after `graph.ready`
  resolves and `graph.is3D` is true.
- **Choosing Three.js vs. Cosmograph vs. Sigma.js vs. `react-force-graph-3d`:**

| Engine | >50k GPU Sim | 1M+ Render | 3D Mode | Cluster & Collision Forces | DuckDB SQL / Charts | License |
|---|---|---|---|---|---|---|
| `@cosmos.gl/graph` | Yes | Yes | 2D only | Yes | No | MIT |
| `@cosmograph/cosmos` (Lesson 15) | Yes | Yes | 2D + 3D | Yes | No | CC-BY-NC-4.0 |
| `@cosmograph/cosmograph` | Yes | Yes | 2D + 3D | Yes | Yes (Parquet/Timeline) | CC-BY-NC-4.0 |
| Custom Three.js Shaders (Lesson 14) | Static / Precomputed | Yes | 3D | Custom | No | MIT |
| Sigma.js (WebGL) | No | Yes | 2D | No | No | MIT |
| `react-force-graph-3d` | No | No | 3D | Collision only | No | MIT |

---

## Cosmograph Stack & CLJS Architecture (80-Column ASCII Diagram)

```text
+-----------------------------------------------------------------------------+
|  COSMOGRAPH ECOSYSTEM (https://cosmograph.app/library/)                     |
|  1. @cosmos.gl/graph (MIT)    -> 2D-only WebGL2/luma.gl GPU force kernel    |
|  2. @cosmograph/cosmos (NC)   -> Live here: 2D + 3D orbit, spheres & depth  |
|  3. @cosmograph/cosmograph    -> DuckDB-WASM SQL, Parquet, Timeline, vgplot |
+-----------------------------------------------------------------------------+
                                      |
          Pure CLJS (0 DOM imports)   |   Host Boundary (scenes/l14_*.cljs)
                                      v
+-------------------------------------+   +-----------------------------------+
| discovery.cosmograph-spec           |   | new Graph(div, config)            |
| discovery.lessons.data.l14_cosmogr  |-->| .setPointPositions(f32, {dim: 3}) |
|  - project [x y z] -> [0, 4096]^3   |   | .setPointClusters / 3D Anchors    |
|  - compile 2D/3D GraphConfig + Bz   |   | .setConfigPartial(#js {...})      |
|  - validate 3D camera, bounds & Bz  |   | .ready -> .setCameraState(...)    |
+-------------------------------------+   +-----------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How do we enable optional 3D GPU force simulation, orbit camera,
  lit sphere shading, and depth fade in Cosmograph inside our persistent React
  Three Fiber studio—while keeping 2D as the default, preserving R3F contexts on
  Lessons `01–14`, and keeping Closure `:advanced` builds safe?
- **Given:** Real `EmbeddingGemma 2` `10,097`-node / `26,000`-edge `[x y z]`
  topology, 8 alternating-Z antiprism topic anchors, physics force sliders,
  2D/3D space mode, sphere shading, depth fade, camera FOV, and pure CLJS data
  modules.
- **Condition:** Coordinates map cleanly into `[0, 4096]^3`, force, rational
  Bézier, and 3D camera bounds stay verified (`:camera-3d-bounded?`), switching
  2D ↔ 3D toggles `spaceDimensions` at runtime without re-uploading buffers, and
  all `:advanced` builds pass with zero warnings.

## 2. Devise a Plan

1. Implement pure 2D/3D projection, antiprism 3D cluster anchors, EDN config
   (`spaceDimensions`, `pointSphereShading`, `pointDepthFade`, `cameraFov`) +
   rational Bézier compilation, and invariant checks in
   `src/discovery/cosmograph_spec.cljs`.
2. Build typed stride-3/stride-4 array builders and exercise presets (including
   Exercise 5 3D Orbit) in `src/discovery/lessons/data/l14_cosmograph.cljs`.
3. Update `src/discovery/lessons/scenes/l14_cosmograph.cljs` to embed
   `@cosmograph/cosmos@2.6.1`, pass string-keyed `{"dimensions" 3 ...}` options,
   and gate 3D camera tilt transitions behind `graph.ready` + `graph.is3D`.

## 3. Carry Out the Plan

```clojure
;; src/discovery/lessons/scenes/l14_cosmograph.cljs (thin host boundary)
(.setPointPositions ^js g (:positions bufs)
                    #js {"dimensions" 3 "dontRescale" true})
(.setPointAttractors ^js g (:attractors bufs) #js {"dimensions" 3})
(.setClusterPositions ^js g (:cluster-positions bufs) #js {"dimensions" 3})
(.render ^js g 1.0 0)
```

- **Host & Closure `:advanced` Discipline:** Pass string-keyed JS objects (`clj->js`
  or `#js {"dimensions" 3 "dontRescale" true}`) so Google Closure never renames
  options or config fields; use `^js` hints on `Graph` calls; wait for
  `graph.ready` before calling `setCameraState` (which does not auto-queue); and
  pass `0` as `transitionDuration` to `render()` when uploading new positions so
  Cosmos does not auto-pause physics.

## 4. Look Back & Extend

- **Rich Hickey Lens:** Because `cosmograph_spec` and `data/l14_cosmograph`
  never import DOM, React, or `@cosmograph/cosmos`, every 2D/3D config rule,
  antiprism cluster check, and stride-3 typed-buffer invariant can be
  property-tested directly in Node in under a millisecond.

### Exercises (Try Clicking Live Solutions in the Studio!)

1. **Launch 10,097 EmbeddingGemma 2 Nodes with GPU Clustering Force:**
   Switch Dataset Scale to `EmbeddingGemma 2 (10k)` and raise Clustering Force to
   `0.65` to organize all `10,097` LoTTE questions around `8` topic anchors on
   the GPU.
2. **Enable Spatial-Hash Collision, Dashed Curved Links & Hexagons:**
   Start from `PCA (PC1–PC3)`, raise `GPU Collision Force` to `0.85`, turn on
   `Curved Bezier Links` + `Dashed` link style, and set point glyphs to `Hexagon`.
3. **Highlight Stats & ML Stars Around Seed Attractors:**
   Filter to `:c4` (`Stats & ML`) with `Star` glyphs and `Seed Attractor Pull`
   (`0.15`), then click any node to inspect its 1-hop semantic neighborhood.
4. **Tune Rational Conic Bézier Weight & Control Distance:**
   Set `Bézier Control Distance` to `1.05` and `Rational Bézier Weight` to `1.5`
   over `23` segments to switch edges to pronounced hyperbolic conic arcs.
5. **Orbit 3D GPU Force Layout with Sphere Shading & Depth Fade:**
   Switch `Space Mode` to `3D Orbit`, enable `3D Sphere Shading`, set `3D Depth Fade`
   to `0.40` and `3D Camera FOV` to `50°`, then drag to orbit, scroll to dolly,
   and `Shift+drag` to pan the 3D GPU force simulation.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Cosmograph Architecture & License Layers:** Distinguish MIT `@cosmos.gl/graph` (2D-only GPU kernel) from CC-BY-NC-4.0 `@cosmograph/cosmos` (live 2D+3D orbit & depth cueing) and `@cosmograph/cosmograph` (DuckDB-WASM SQL, Parquet, Timeline, vgplot).
- **Runtime 2D/3D GPU Forces & Orbit Camera:** Toggle `spaceDimensions` (`2` vs. `3`) at runtime without reloading data, and pair `pointSphereShading`, `pointDepthFade`, and `cameraFov` with ready-gated `setCameraState`.
- **GPU Force Simulation & Spatial-Hash Tuning:** Configure GPU many-body repulsion, link springs, antiprism Clustering Force, Seed Attractors, and Spatial-Hash Collision Force via stride-3 `Float32Array` buffers.
- **Rational Conic Bézier Links (`conicParametricCurve`):** Shape 2D/3D WebGL2 graph edges via `curvedLinkControlPointDistance`, rational conic weight `w` (elliptic vs. hyperbolic), and `curvedLinkSegments`.
- **Honest WebGL2 Library Lifecycle & Closure Safety:** Manage async `Graph(div, cfg)` lifecycle with `#js {"dimensions" 3 "dontRescale" true}`, `setConfigPartial`, transition-safe `render(alpha, 0)`, and string-keyed `^js` interop in `:advanced` builds.
- **Data-Viz Graph Engine Selection:** Decide objectively when to choose custom Three.js shaders (Lesson 14) vs. Cosmograph (`@cosmograph/cosmos` for >50k 2D/3D GPU physics) vs. `Sigma.js` or `react-force-graph-3d`.
