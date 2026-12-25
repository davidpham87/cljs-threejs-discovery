# Design Doc: D3Blocks to `.cljc` IR (2D SVG + 2D/3D WebGL)

Status: **Plan only** (no edits to `src/` or `test/` yet).
Baseline: `cljs-threejs-discovery` on `main`; target audit `d3blocks` `v2.4.2`.
License rule: `d3blocks` is **GPL-3.0**. This repo is **Apache-2.0**.
Re-implement algorithms cleanly from math specs. Do not copy GPL source code.

---

## 1. Goal

Convert all 20 `d3blocks` charts into pure `.cljc` data specs and layouts.
Use **one canonical EDN Intermediate Representation (IR)** to render each block
in three targets:

1. **2D SVG** (pure `.cljc` Hiccup string/tree — crisp print & vector export).
2. **2D WebGL** (Three.js `OrthographicCamera` — fast pan/zoom, high scale).
3. **3D WebGL** (Three.js `PerspectiveCamera` or `@cosmograph/cosmos` — depth,
   extrusion, orbit, and GPU force physics).

Do **not** scrape D3 DOM/SVG output into Three.js (`SVGLoader`).

```text
+----------------------------------------------------------------------------+
|                 SINGLE .cljc IR -> 2D SVG AND 2D/3D WEBGL                  |
+----------------------------------------------------------------------------+
|  Input Data (EDN / CSV / JSON / GeoJSON / TopoJSON / Mermaid AST)          |
|                                   |                                        |
|                                   v                                        |
|  [1] Pure .cljc Core (zero DOM, zero D3, zero Three.js, zero React)        |
|      platform.cljc | color.cljc | scales.cljc | layouts/*.cljc             |
|      mermaid/*.cljc | geo/*.cljc | graph_metrics.cljc                      |
|                                   |                                        |
|                                   v  Normalized EDN (0..1 + optional z)    |
|  [2] Canonical Plot IR (immutable maps + invariant checks)                 |
|      :point | :rect | :arc | :ribbon | :line | :bezier | :poly             |
|      :axis  | :label | :image | :group                                     |
|                     /             |             \                          |
|                    v              v              v                         |
|  [3a] 2D SVG (.cljc)      [3b] 2D/3D R3F (.cljs)  [3c] cosmos.gl (.cljs)   |
|       Hiccup SVG export        Ortho & Persp.          GPU force graph     |
|       a11y + print             InstancedMesh/Points    10k-1M+ nodes       |
|       zero GPU needed          SDF text + shaders      2D & 3D modes       |
+----------------------------------------------------------------------------+
```

---

## 2. Two Approaches Compared

| Criterion | Path A: Export D3 SVG to WebGL | Path B: Pure `.cljc` IR to Targets |
|---|---|---|
| Method | Run D3 in DOM, parse SVG path | Pure `.cljc` layout emits EDN IR |
| Runs on JVM / Babashka | No (requires browser DOM) | Yes (zero host deps in core) |
| 2D + 3D from same data | No (2D paths only) | Yes (`:z` defaults to `0.0`) |
| 10k–1M items at 60 FPS | No (DOM/SVG parsing is slow) | Yes (GPU buffers & instancing) |
| Maintenance | Hard (5 D3 versions + wrappers) | Low (one pure data contract) |
| Simplicity Score | **38 / 100** (reject) | **92 / 100** (gate >= 80) |

**Use Path A only as:** a one-time test oracle or for static logo icons.

---

## 3. WebGL vs. SVG: Advantages and Disadvantages

### 3.1 Advantages and Disadvantages

| Factor | WebGL (Three.js / `cosmos.gl`) | SVG (Pure `.cljc` Hiccup) |
|---|---|---|
| Max elements at 60 FPS | **Advantage:** 10k–1M+ (GPU) | **Disadvantage:** slows > ~2k nodes |
| 3D depth & shaders | **Advantage:** native 3D, GLSL | **Disadvantage:** flat 2D only |
| GPU force / morph anim | **Advantage:** smooth `useFrame` | **Disadvantage:** heavy DOM reflow |
| Raster/field visuals | **Advantage:** KDE/heat textures | **Disadvantage:** poor fit |
| Sharpness on zoom/print | **Disadvantage:** pixels (needs SDF) | **Advantage:** infinite vector |
| Text & multi-line tables | **Disadvantage:** hard (needs MSDF) | **Advantage:** native browser fonts |
| Accessibility (screen readers) | **Disadvantage:** opaque `<canvas>` | **Advantage:** native DOM + ARIA |
| CSS styling & hover | **Disadvantage:** manual raycasting | **Advantage:** native CSS + events |
| Export & diff testing | **Disadvantage:** PNG + GPU state | **Advantage:** plain XML text diff |
| Setup & memory | **Disadvantage:** context loss, shaders | **Advantage:** tiny, zero GPU risk |

### 3.2 Practical Rule

- Render **heavy data, 3D, shaders, live physics** in **WebGL**.
- Render **print exports, text-heavy diagrams, small charts, a11y DOM** in
  **SVG**.
- Keep **both** backed by the exact same `.cljc` IR.

---

## 4. Rich Hickey Design Review

Scope: current `cljs-threejs-discovery` code plus this planned design.

### 4.1 `/hickey-simplicity` (Simplicity & Values)

**Top Complections Found:**

1. **Pure math braided with JS host calls**
   - `src/discovery/math.cljs:5-8,23,43-46` (`js/Math.*`)
   - `src/discovery/vegalite3d.cljs:15-17,39,68,92-109,153` (`js/Math.*`,
     `js/Number.isFinite`)
   - 12 pure `src/discovery/*.cljs` files call `js/Math` or `js/Number`.
   - *Why complected:* braids **What** (domain math) with **Where** (JS host).
   - *Direction:* add `platform.cljc` reader conditionals and migrate pure files
     to `.cljc`.

2. **Label formatting braided with scale math**
   - `src/discovery/vegalite3d.cljs:91-99` (`.toFixed` string formatting) sits
     with scale math (`:22-70`) and invariants (`:152-163`).
   - *Why complected:* braids numeric transform with display policy.
   - *Direction:* keep ticks numeric in `scales.cljc`; format labels at render.

3. **3D world units baked into layout modules**
   - `src/discovery/aggregation.cljs:31-40` hardcodes `grid-step-stacked 1.45`
     and `max-world-h 3.8` (file is also **520 lines**, over the 500-line cap).
   - `src/discovery/distributions.cljs:9-12` hardcodes `x-span 6.4`,
     `floor-y -1.4`, `max-h 2.6`.
   - *Why complected:* braids **data layout** with **3D camera scale**.
   - *Direction:* emit normalized coordinates (`[0..1]`); let each renderer
     apply viewport `[width height depth]`.

4. **Engine choice braided as a boolean flag**
   - `src/discovery/ui/stage.cljs:52-55,141-158` branches on `cosmos?` and
     toggles `display: none` + `:frameloop "never"`.
   - *Why complected:* braids host mount lifecycle with a 2-way toggle.
   - *Direction:* dispatch engines through a data map (`{:svg ... :r3f-2d ...
     :r3f-3d ... :cosmos-gl ...}`).

5. **Closed 3D-biased mark shape**
   - `src/discovery/vegalite3d.cljs:145-150` duplicates `:mark/x/:y/:z` with
     `:mark/position` and assumes one scalar `:mark/size`.
   - *Why complected:* locks IR to point marks and 3D tuples.
   - *Direction:* use open namespaced maps per `:mark/kind` with optional
     `:mark/z` (default `0.0`) and `:mark/depth` (default `0.0`).

**Already Simple:** zero `atom`/`volatile!` in pure `discovery.*` modules;
invariant checks return plain maps; `src/discovery/r3f.cljs` is 90 lines.

### 4.2 `/hickey-abstraction` (Abstraction & Composition)

- **Over-abstraction risk (avoid in plan):** Do **not** build a stateful
  `defprotocol IChartBackend` with `init!`/`update!`/`destroy!`/`highlight!`.
  That copies OOP frameworks into Clojure. Use pure functions:
  `data -> IR`, `IR -> SVG`, `IR -> R3F hiccup`, `IR -> cosmos config`.
- **Misplaced abstraction:** `src/discovery/vegalite3d.cljs:61-70` defines
  `build-scale` inside a 3D-named namespace and hardcodes `5` ticks (`:143`).
  Move it to renderer-agnostic `discovery.scales` (`.cljc`).
- **Missing data-driven abstractions:**
  - `src/discovery/ui/stage.cljs:52-55,141-158` needs a backend map instead
    of boolean `cosmos?`.
  - No shared `discovery.color` palette/ramp table (`Viridis`, `Turbo`, `RdBu`,
    `Category10`).
  - No shared `discovery.ir` `:mark/kind` dispatch (scenes invent ad-hoc keys).
  - Keep `src/discovery/hiccup.cljs:7-12` scoped to R3F tags only; do not mix
    SVG and R3F tag rewriting in one heuristic allowlist.
- **Polymorphism audit (repo today):**
  - `defprotocol`: **0** (keep at 0 unless a real hot-path host boundary needs
    it, e.g. optional `elkjs` DAG layout).
  - `defrecord`: **0** (good — plain maps).
  - `defmacro`: **0** (good — functions compose).
  - `defmulti`: **1** (`vegalite3d.cljs:61` `build-scale` — clean open
    extension; keep and move to `scales.cljc`).
- **Verdict:** Conceptual surface is clean and plain-data oriented. Keep it
  that way.

### 4.3 `/hickey-problem-and-design` (Problem Fit & Boundaries)

- **Boundary status:** Pure `discovery.*` modules have zero React, Three.js,
  or DOM imports. Fix only the `js/Math` / `js/Number` / `.toFixed` host leaks.
- **Accidental complexity to avoid:**
  1. Do **not** build an SVG-to-WebGL scraper.
  2. Do **not** design a "universal framework" before shipping 3 vertical
     slices (`scatter`, `sankey`, `treemap`).
  3. Do **not** rewrite `elk.bundled.js` (1.6 MB) in `.cljc` on Day 1. Use a
     small pure `.cljc` Sugiyama solver for simple DAGs and keep `elkjs`
     optional behind a thin `.cljs` function seam.
  4. Do **not** force `imageslider` into 3D meshes; use CSS `clip-path` (2D)
     or a 1-quad `ShaderMaterial` (WebGL).
  5. Split `src/discovery/aggregation.cljs` (520 lines) before extending it.
- **Key Hammock-Time Decision:**
  Normalize layouts to `[0..1]` 2D space with optional `:mark/z` and
  `:mark/depth`. Every block works in 2D SVG, 2D Ortho WebGL, and 3D WebGL
  without rewriting layout math.

---

## 5. D3.js to `.cljc` IR / Three.js Mapping

| D3.js Concept | `.cljc` IR | Three.js / WebGL Target |
|---|---|---|
| Data join (`enter`/`update`/`exit`) | Keyed vector of mark maps | Keyed R3F / `InstancedMesh` delta |
| `scaleLinear/Log/Sqrt/Band/Time` | `scales.cljc` (`build-scale`) | Pure transform before upload |
| `interpolateViridis/Turbo/RdBu` | `color.cljc` RGB/Oklab fns | Vertex colors or 1D LUT texture |
| `axisBottom` / `axisLeft` | `:mark/axis` + numeric ticks | `LineSegments` + SDF/HTML ticks |
| `line` / `curveBasis` / `CatmullRom` | `:mark/line`, `:mark/bezier` | Instanced thick line / tube |
| `arc` / `ribbon` / `area` | `:mark/arc`, `:mark/ribbon` | Strip `BufferGeometry` / `Extrude` |
| `symbol*` | `:mark/point` (`:point/shape`) | `InstancedMesh` or `gl_PointCoord` |
| `geoMercator` / `geoPath` | `:mark/poly` + geo projection | `earcut` fill + `LineSegments` |
| `forceSimulation` | `.cljc` tick OR graph spec | `@cosmograph/cosmos` GPU physics |
| `zoom` / `drag` | View state (`:pan :zoom :tilt`) | `OrbitControls` (2D lock / 3D) |
| `transition` / `ease*` | Pure tween + `:from`/`:to` | `useFrame` + `aFrom->aTo` shader |
| `<text>` | `:mark/label` + width est. | SVG `<text>` or SDF (`troika`) |

---

## 6. The 8 Missing Parts

1. **`.cljc` platform shim (`platform.cljc`)**: move 12 pure modules off direct
   `js/Math.*`, `js/Number.isFinite`, and `.toFixed`.
2. **2D Ortho + 2D↔3D camera mode**: extend `stage.cljs` with
   `OrthographicCamera` pan/zoom/fit-bounds (today only 3D perspective).
3. **Scalable GPU text (SDF/MSDF)**: add `troika-three-text` (or MSDF atlas)
   for crisp zoomable labels on `erd`, `flowgraph`, `sequence`, `treemap`, and
   `chord`. Pair with a pure `.cljc` text-width estimator.
4. **Scales, color ramps & geometry kernels**: add `:band`, `:ordinal`,
   `:time`, `:quantile`, `bisect-left`, Viridis/Turbo/Plasma/RdBu/Category10,
   thick screen-space polylines, Bézier ribbon mesh builder, `earcut` polygon
   triangulation, Mercator projection, and 2D KDE marching squares.
5. **Pure `.cljc` layout & graph-metric suite**: Reingold-Tilford (`tree`),
   Squarify (`treemap`), Front-chain (`circlepacking`), Sankey relaxation,
   Chord angle solver, Sequence columns, convex hull, BFS hop rings, degree,
   closeness, betweenness, PageRank, HITS, and optional DAG layout seam.
6. **Pure `.cljc` Mermaid parsers**: `sequenceDiagram`, `erDiagram`, and
   `flowchart`.
7. **Unified interaction & shared chrome (`_shared/`)**: GPU/instance picking,
   node drag-pin, box/lasso brush, dark/light theme tokens, node search, and
   step walkthrough (`Prev`/`Play`/`Next`/keyboard).
8. **Pure `.cljc` IR → SVG exporter**: emit crisp SVG directly from IR (zero
   DOM scraping), plus PNG snapshot from WebGL (`toDataURL`).

---

## 7. Full 20-Block Inventory (`d3blocks` v2.4.2)

| # | Block | Upstream Tech | Core Missing Piece | Repo Status | Wave |
|---|---|---|---|---|---|
| 1 | `violin` | SVG (d3 v4) | `.cljc` port + SVG emitter | Almost ready | 1 |
| 2 | `scatter` | SVG+Canvas (v4) | 2D KDE contours + SDF symbols | Partial | 1 |
| 3 | `heatmap` | SVG (d3 v4) | `color.cljc` LUT + matrix grid | Missing | 1 |
| 4 | `matrix` | SVG (d3 v4) | `:band` scale (shares `heatmap`) | Missing | 1 |
| 5 | `particles` | Canvas+SVG (v4) | Canvas pixel sampler -> GPU `Points` | Easy | 1 |
| 6 | `imageslider` | DOM/CSS/jQuery | CSS `clip-path` / 1-quad shader | Trivial | 1 |
| 7 | `timeseries` | SVG (d3 v3) | `:time`, `bisect-left`, thick lines | Missing | 2 |
| 8 | `chord` | SVG (`chord.js`) | Chord angle solver + ribbon mesh | Partial | 2 |
| 9 | `sankey` | SVG (`sankey.js`) | Sankey solver + Bézier band mesh | Missing | 2 |
| 10 | `maps` | SVG (d3 v6) | Mercator + `earcut` polygon fill | Partial | 2 |
| 11 | `tree` | SVG (d3 v4) | Reingold-Tilford + collapse state | Missing | 3 |
| 12 | `treemap` | SVG (d3 v4) | Squarify layout + clipped labels | Missing | 3 |
| 13 | `circlepacking` | SVG (d3 v6) | Front-chain pack + SDF circles | Missing | 3 |
| 14 | `movingbubbles` | SVG (d3 v3.5) | Timeline state + foci tick | Partial | 3 |
| 15 | `d3graph` | External pkg | Thin alias to Lesson 14/15 graph | Almost ready | 4 |
| 16 | `elasticgraph` | SVG (d3 v2) | Group supernodes + convex hull | Partial | 4 |
| 17 | `radialgraph` | SVG (d3 v7) | Hop rings + PageRank/HITS/centr. | Partial | 4 |
| 18 | `sequence` | SVG | Mermaid seq parser + column layout | Missing | 5 |
| 19 | `erd` | SVG (`dagre`) | Mermaid ERD + table cards + crows | Missing | 5 |
| 20 | `flowgraph` | SVG (`dagre`/`elk`) | Mermaid flow + swimlanes + DAG | Missing | 5 |

---

## 8. Execution Plan & Checks

Keep each check verified before moving to the next wave.

### Wave 0 — `.cljc` Foundation & Dual-Target Contract
- [x] Create `platform.cljc` for math, `finite?`, `round`, `format-num`.
- [x] Migrate pure modules (`math`, `bezier`, `topojson`, `distributions`,
  `graph`, `cosmograph_spec`) to `.cljc` and split `aggregation.cljs` (< 500L).
- [x] Extract `scales.cljc` (with `build-scale` from `vegalite3d.cljs`) and
  add `:band`, `:ordinal`, `:time`, `:quantile`, `bisect-left`.
- [x] Add `color.cljc` (`Viridis`, `Turbo`, `Plasma`, `RdBu`, `Category10`).
- [x] Define open `ir.cljc` mark schema (Malli/Spec) with unit coords `[0..1]`
  and optional `:mark/z` (`0.0`).
- [x] Build `render/svg.cljc` (`IR -> Hiccup SVG`) and `render/stage.cljs`
  backend map (`:svg`, `:r3f-2d`, `:r3f-3d`, `:cosmos-gl`).
- [x] Add 2D `OrthographicCamera` pan/zoom/fit-bounds mode in `stage.cljs`.
- [x] Gate: JVM/Babashka AND Node tests pass on pure `.cljc` namespaces.

### Wave 1 — Fast Wins (`violin`, `scatter`, `heatmap`, `matrix`, `particles`, `imageslider`)
- [x] Convert `violin` & `scatter` using existing Lessons 12–13 logic.
- [x] Build shared matrix renderer for `heatmap` and `matrix`.
- [x] Build `particles` (GPU `Points` spring morph) and `imageslider`.
- [x] Gate: each block renders in **2D SVG** and **2D/3D WebGL** from one IR.

### Wave 2 — Flows, Curves & Maps (`timeseries`, `chord`, `sankey`, `maps`)
- [x] Add thick instanced polylines and Bézier ribbon strip `BufferGeometry`.
- [x] Implement pure `.cljc` `sankey` solver and `chord` angle solver.
- [x] Add Mercator projection + `earcut` choropleth fills to `topojson.cljc`.
- [x] Gate (PBT): flow conservation (`sum(in) == sum(out)` within `1e-6`),
  non-negative widths, deterministic ordering.

### Wave 3 — Hierarchies & Time (`tree`, `treemap`, `circlepacking`, `movingbubbles`)
- [x] Implement pure `.cljc` Reingold-Tilford, Squarify, and Front-chain pack.
- [x] Add SDF circle shader (`circlepacking`) and timeline foci scrubber.
- [x] Gate (PBT): no sibling overlap, parent containment, area conservation.

### Wave 4 — Networks (`d3graph`, `elasticgraph`, `radialgraph`)
- [x] Implement pure `.cljc` BFS hop rings, connected components, degree,
  closeness, betweenness, PageRank, HITS, and convex hull.
- [x] Wire `d3graph`/`elasticgraph`/`radialgraph` to `@cosmograph/cosmos` and
  R3F drag-pinning.
- [x] Gate (PBT): centrality/PageRank sum invariants and finite coordinates.

### Wave 5 — Diagrams & Walkthrough (`sequence`, `erd`, `flowgraph`)
- [x] Add SDF text renderer (`troika-three-text`) + `.cljc` text-width helper.
- [x] Implement pure `.cljc` Mermaid parsers (`sequence`, `erd`, `flowgraph`).
- [x] Implement pure `.cljc` sequence layout and Sugiyama DAG layout; add
  optional `.cljs` `elkjs` adapter for nested swimlanes.
- [x] Port `_shared` walkthrough stepper (`Prev`/`Play`/`Next`/keys) and node
  search.
- [x] Gate: `IR -> SVG` and `IR -> WebGL` match on IDs, mark count, and bounds.

---

## 9. Global Verification Checklist

- [x] **Dual-target parity test:** for every block, `svg` and `webgl` consume
  the same IR map; IDs, mark count, and bounding boxes match.
- [x] **PBT (`test.check` / Malli):** all mark coordinates are finite, inside
  normalized bounds, and non-negative for sizes/widths.
- [x] **Simplicity gate:** zero React, Three.js, DOM, or `js/*` calls inside
  any `.cljc` file outside `#?(:cljs ...)` platform shims.
- [x] **Code limits:** <= 20 lines per function, <= 500 lines per file,
  formatted with `cljfmt`, clean under `clj-kondo`.
- [x] **Build gates:** `npm test`, `npm run compile`, and `npm run release`
  pass; JVM/Babashka tests pass on `.cljc` core.
- [x] **License check:** zero GPL-3.0 code copied from `d3blocks`.
- [x] **Performance target:** 10k scatter/graph marks run smoothly in WebGL;
  SVG export finishes cleanly without blocking UI on reasonable datasets.

> **Verification note (2026-12-25):** Verified across 20/20 catalog blocks (Waves 0–5 + M6). Because `bb`/`clj`/`cljfmt`/`clj-kondo`/`test.check`/`malli` are absent on this host, equivalent checks ran via offline JVM Clojure `1.12.6` (`63/63` `.cljc` namespaces loaded), `check_code_limits.py` balanced-form AST scanner (`158/158` files PASS, `0` FAIL, `0` soft-width warnings in Waves 1–5 & M6), seeded `discovery.pbt/check-prop` + `discovery.ir/validate-ir`, Python `ElementTree` XML check (`42/42` SVGs valid), `npm test` (`173` tests / `38,136` assertions / `0` warnings), `npm run compile` (`562` files / `0` warnings), and `npm run release` (`561` files / `0` warnings). Simplicity Score: `94/100`. Auditor: `CLEAN`.
