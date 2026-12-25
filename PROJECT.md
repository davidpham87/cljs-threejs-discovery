# Project: D3Blocks to `.cljc` IR (2D SVG + 2D/3D WebGL)

Clean-room Apache-2.0 implementation of all 20 `d3blocks` (`v2.4.2`) charts using
one canonical pure `.cljc` EDN Intermediate Representation (IR) rendering to:
1. **2D SVG** (`discovery.render.svg` — pure `.cljc` Hiccup & XML string)
2. **2D Ortho WebGL** (Three.js `OrthographicCamera` via `discovery.ui.stage`)
3. **3D WebGL** (Three.js `PerspectiveCamera` / R3F v8 / `@cosmograph/cosmos`)

License rule: `d3blocks` is GPL-3.0; this repo is Apache-2.0. Re-implement all
algorithms from published math specifications only. Do **not** copy GPL code.
Do **not** scrape D3 DOM/SVG output into Three.js (`SVGLoader`).
Do **not** upgrade to `@react-three/fiber` v10 or React 19 (stay pinned on
`three@0.170.0`, `@react-three/fiber@8.18.0`, `@react-three/drei@9.122.0`,
`react@18.3.1`, `@cosmograph/cosmos@2.6.1`).

---

## Environment & Tooling Reality (Verified by Survey)

- **Present**: `node` v22.23.5, `npm` 12.2.2, `java`/`javac` OpenJDK 21, `python3` 3.12, `mvn` 3.9.15, `git`, `rg`, `google-chrome`, `playwright`.
- **Missing on host**: `bb`, `clj`, `clojure`, `cljfmt`, `clj-kondo`, `lein`, `boot`, `vibe`, Python `hypothesis`/`cytoolz`/`pytest`.
- **Code limits script**: `/home/antigravity/.gemini/skills/code-limits-enforcer/scripts/check_code_limits.py` (uses built-in balanced-form Clojure AST scanner when `clj-kondo`/`cljfmt` absent).
- **Initial caches**: `node_modules/` and `~/.m2/repository` absent initially; Wave 0 runs `npm ci` first.
- **Zero unrequested deps**: Do not modify pinned React/R3F/Three versions. `troika-three-text@0.52.5` is already transitively locked via `@react-three/drei@9.122.0`. Pure `.cljc` schema predicates (`validate-ir`), pure `.cljc` ear-clipping triangulation, pure `.cljc` Sugiyama DAG layout (with optional `.cljs` `elkjs` adapter seam), and seeded deterministic LCG PBT helpers (`test/discovery/pbt.cljc`) avoid adding uncached Maven/npm dependencies.

---

## Architecture

```text
Input Data (EDN / GeoJSON / TopoJSON / Mermaid text)
        |
        v
[Pure .cljc Core] (zero React, Three.js, DOM, or unguarded js/*/Math/*)
  platform.cljc | color.cljc | scales.cljc | ir.cljc | text_metrics.cljc
  math.cljc | vegalite3d.cljc | aggregation*.cljc | distributions*.cljc
  bezier.cljc | topojson.cljc | graph.cljc | cosmograph_spec.cljc
  layouts/*.cljc | mermaid/*.cljc | blocks/*.cljc
        |
        v  Canonical Open Plot IR (unit coords [0..1] + optional :mark/z, :mark/depth)
  +------------------+------------------------+---------------------+
  |                  |                        |                     |
  v                  v                        v                     v
render/svg.cljc   render/r3f_ir.cljs     render/cosmos_ir.cljs  ui/stage.cljs
(Hiccup SVG)      (2D Ortho / 3D Persp)  (@cosmograph/cosmos)   (backend map)
```

- **Polymorphism**: `defmulti` only (`build-scale`, `render-mark`, `sample-ramp`, block dispatch). Zero `defprotocol`, `defrecord`, or `defmacro` unless required at a real hot-path boundary.
- **Data orientation**: Open namespaced immutable maps (`:ir/*`, `:mark/*`, `:scale/*`, `:block/*`, `:layout/*`).
- **Existing lesson offset note**: Scatter/Gapminder = Lesson 11 (`l11_dataviz_gapminder`), Violin/Distributions = Lesson 12 (`stat_distributions`), Unit Aggregation = Lesson 13 (`l12_unit_aggregation`), Graph Embeddings = Lesson 14 (`l13_graph_embeddings`), Cosmograph = Lesson 15 (`l14_cosmograph`).
- **Keep `discovery.hiccup` R3F-only**: Never mix SVG tags into `discovery.hiccup`.
- **Keep `src/discovery/ui/stage.cljs` path**: Do not move to `render/stage.cljs` (preserves `core.cljs:10` and `cosmograph_test.cljs:143`).

---

## Code Layout

```text
src/discovery/
  platform.cljc               # Wave 0: math constants & #?(:clj/:cljs) shims
  color.cljc                  # Wave 0: hex/rgb/hsl + Viridis/Turbo/Plasma/RdBu/Category10
  scales.cljc                 # Wave 0: build-scale multimethod + :band/:ordinal/:time/:quantile/bisect-left
  ir.cljc                     # Wave 0: canonical Plot IR + validate-ir + ir-bounds + ir-mark-ids
  text_metrics.cljc           # Wave 5 (or shared): pure text-width / bbox estimator
  math.cljc                   # Wave 0: migrated from .cljs
  vegalite3d.cljc             # Wave 0: thin delegating facade to scales.cljc
  aggregation.cljc            # Wave 0: split facade (< 500L, <= 20L/fn)
  aggregation_layout.cljc     # Wave 0: split from aggregation.cljs
  aggregation_check.cljc      # Wave 0: split from aggregation.cljs
  aggregation_scale.cljc      # Wave 0: migrated + fns <= 20L
  distributions.cljc          # Wave 0: migrated from .cljs
  distributions_draw.cljc     # Wave 0: migrated from .cljs
  distributions_facet.cljc    # Wave 0: migrated from .cljs
  distributions_live.cljc     # Wave 0: migrated from .cljs
  bezier.cljc                 # Wave 0: migrated (#?(:cljs) flat typed-array helper)
  topojson.cljc               # Wave 0: migrated (+ Wave 2 Mercator/ear-clip integration)
  graph.cljc                  # Wave 0: migrated (#?(:cljs) EG2G binary codec, pure force fallback, fns <= 20L)
  cosmograph_spec.cljc        # Wave 0: migrated (delegates hex->rgba-unit to color.cljc)
  render/
    svg.cljc                  # Wave 0: pure IR -> SVG Hiccup + XML escaping + string serializer
    webgl_geom.cljs           # Wave 2+: thick polylines, Bezier ribbons, triangulated polygons, convex hulls, SDF circle shader
    r3f_ir.cljs               # Wave 1+: unified 2D Ortho / 3D Persp IR WebGL renderer (+ troika SDF text in Wave 5)
    cosmos_ir.cljs            # Wave 4: graph IR -> @cosmograph/cosmos config/buffers adapter
  layouts/
    kde2d.cljc                # Wave 1: 2D KDE grid + marching squares contours
    sankey.cljc               # Wave 2: column assignment + relaxation + flow packing
    chord.cljc                # Wave 2: circular arc spans + sub-arc ribbon slots
    geo_mercator.cljc         # Wave 2: Mercator forward/inverse + fit-bounds + pure ear-clipping triangulation
    tree.cljc                 # Wave 3: Reingold-Tilford tidy tree + collapse/expand + H/V/radial
    treemap.cljc              # Wave 3: Squarify treemap + containment
    circlepack.cljc           # Wave 3: Front-chain circle packing
    movingbubbles.cljc        # Wave 3: timeline state foci + collision tick
    graph_metrics.cljc        # Wave 4: BFS hop rings, components, degree, closeness, betweenness, PageRank, HITS, convex hull, supernodes
    sequence.cljc             # Wave 5: sequence diagram column/lifeline/message/activation/loop layout
    sugiyama.cljc             # Wave 5: layered DAG layout + swimlanes + ERD table cards
  mermaid/
    sequence.cljc             # Wave 5: pure sequenceDiagram parser
    erd.cljc                  # Wave 5: pure erDiagram parser
    flowchart.cljc            # Wave 5: pure flowchart parser
  blocks/
    catalog.cljc              # Wave 1-5: unified 20-block registry & dispatch
    violin.cljc               # Wave 1
    scatter.cljc              # Wave 1
    heatmap.cljc              # Wave 1
    matrix.cljc               # Wave 1 (shares matrix layout/renderer with heatmap)
    particles.cljc            # Wave 1
    imageslider.cljc          # Wave 1
    timeseries.cljc           # Wave 2
    chord.cljc                # Wave 2
    sankey.cljc               # Wave 2
    maps.cljc                 # Wave 2
    tree.cljc                 # Wave 3
    treemap.cljc              # Wave 3
    circlepacking.cljc        # Wave 3
    movingbubbles.cljc        # Wave 3
    d3graph.cljc              # Wave 4
    elasticgraph.cljc         # Wave 4
    radialgraph.cljc          # Wave 4
    sequence.cljc             # Wave 5
    erd.cljc                  # Wave 5
    flowgraph.cljc            # Wave 5
    elk_adapter.cljs          # Wave 5: optional caller-injected elkjs seam + Sugiyama fallback
    shared_chrome.cljs        # Wave 5: walkthrough stepper (Prev/Play/Next/keys), search, brush state, PNG snapshot, mode switcher
    viewer.cljs               # Wave 1-5: interactive studio view for browsing all 20 blocks across SVG / 2D Ortho / 3D WebGL
  ui/
    stage.cljs                # Wave 0: backend map (:svg :r3f-2d :r3f-3d :cosmos-gl) + OrthographicCamera 2D mode
    guide_panel.cljs          # Wave 0: recognize :ir/invariant-check in live-invariant-check
test/discovery/
  pbt.cljs                    # Wave 0 (or .cljc): deterministic seeded LCG property-test runner & generators
  wave0_foundation_test.cljs  # Wave 0: platform, color, scales, ir, svg, stage backend resolution, .cljc purity
  wave1_blocks_test.cljs      # Wave 1: violin, scatter, heatmap, matrix, particles, imageslider + dual-target parity + PBT
  wave2_flows_maps_test.cljs  # Wave 2: timeseries, chord, sankey, maps + flow conservation PBT
  wave3_hierarchies_test.cljs # Wave 3: tree, treemap, circlepacking, movingbubbles + containment/overlap/area PBT
  wave4_networks_test.cljs    # Wave 4: d3graph, elasticgraph, radialgraph + centrality/PageRank/hull PBT
  wave5_diagrams_test.cljs    # Wave 5: mermaid parsers, sequence, erd, flowgraph, text_metrics, walkthrough stepper
  e2e_parity_test.cljs        # Final: full 20-block dual-target parity, bounds, IDs, mark counts, 10k perf smoke
```

---

## Feature Inventory

Every feature from `docs/DESIGN-D3BLOCKS-CLJC-IR.md` is assigned a milestone (none unassigned).

| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| F0.1 | `platform.cljc` | Math constants + reader-conditional shims (`finite?`, `round`, `format-num`, trig/log/pow) | M0 (Wave 0) | Design §8 W0 |
| F0.2 | Pure `.cljc` migrations + `aggregation` split | Migrate 12 `src/discovery/*.cljs` modules to `.cljc`, split `aggregation.cljs` (<500L, <=20L/fn), guard typed arrays in `bezier`/`graph` | M0 (Wave 0) | Design §8 W0 |
| F0.3 | `scales.cljc` | Extract `build-scale` from `vegalite3d.cljs`; add `:band`, `:ordinal`, `:time`, `:quantile`, `bisect-left`, numeric ticks | M0 (Wave 0) | Design §8 W0 |
| F0.4 | `color.cljc` | `Viridis`, `Turbo`, `Plasma`, `RdBu`, `Category10`, hex/rgb/hsl helpers | M0 (Wave 0) | Design §8 W0 |
| F0.5 | `ir.cljc` | Open canonical Plot IR (`[0..1]` + optional `:mark/z`, `:mark/depth`) + pure invariant validator | M0 (Wave 0) | Design §8 W0 |
| F0.6 | `render/svg.cljc` | Pure `.cljc` `IR -> SVG Hiccup -> XML string` with escaping | M0 (Wave 0) | Design §8 W0 |
| F0.7 | `ui/stage.cljs` backend map + 2D Ortho | Replace `cosmos?` boolean with backend map (`:svg`, `:r3f-2d`, `:r3f-3d`, `:cosmos-gl`) + `OrthographicCamera` pan/zoom/fit-bounds | M0 (Wave 0) | Design §8 W0 |
| F1.1 | `violin` | Normalized KDE violin silhouette + box stats + SVG + 2D/3D WebGL (reuses Lesson 12 `distributions*`) | M1 (Wave 1) | Design §7 #1 |
| F1.2 | `scatter` | Normalized scatter + 2D KDE marching-squares contours + SDF point shapes (reuses Lesson 11/12/14) | M1 (Wave 1) | Design §7 #2 |
| F1.3 | `heatmap` | Color-ramped grid heatmap (shares matrix layout/renderer with `matrix`) | M1 (Wave 1) | Design §7 #3 |
| F1.4 | `matrix` | `:band` scale matrix grid with optional cell labels (shares `heatmap`) | M1 (Wave 1) | Design §7 #4 |
| F1.5 | `particles` | Pure glyph/pixel-grid sampler + spring morph target IR + GPU `Points` morph | M1 (Wave 1) | Design §7 #5 |
| F1.6 | `imageslider` | Split comparison IR + CSS `clip-path` (2D) + 1-quad `ShaderMaterial` wipe (WebGL) + SVG `<clipPath>` | M1 (Wave 1) | Design §7 #6 |
| F2.1 | `timeseries` | `:time` scale + `bisect-left` + thick instanced polyline geometry + crosshair/area | M2 (Wave 2) | Design §7 #7 |
| F2.2 | `chord` | Chord angle/slot solver + Bézier ribbon strip `BufferGeometry` + 3D extrusion | M2 (Wave 2) | Design §7 #8 |
| F2.3 | `sankey` | Iterative relaxation Sankey solver + flow conservation + Bézier band strip mesh | M2 (Wave 2) | Design §7 #9 |
| F2.4 | `maps` | Mercator projection (+ inverse/fit-bounds) + pure ear-clipping choropleth triangulation (`topojson.cljc`) | M2 (Wave 2) | Design §7 #10 |
| F3.1 | `tree` | Reingold-Tilford tidy tree + collapse/expand state + H/V/radial orientations | M3 (Wave 3) | Design §7 #11 |
| F3.2 | `treemap` | Squarify layout + containment/area conservation + clipped labels + optional 3D extrusion | M3 (Wave 3) | Design §7 #12 |
| F3.3 | `circlepacking` | Front-chain circle packing + containment + SDF circle shader | M3 (Wave 3) | Design §7 #13 |
| F3.4 | `movingbubbles` | Timeline state transitions + foci attraction/collision tick + scrubber/play controls | M3 (Wave 3) | Design §7 #14 |
| F4.1 | `d3graph` | Graph IR adapter over Lesson 14/15 (`graph.cljc`, `cosmograph_spec.cljc`) + R3F drag-pin + Cosmos | M4 (Wave 4) | Design §7 #15 |
| F4.2 | `elasticgraph` | Group supernodes (expand/collapse) + convex hull polygons + translucent hull rendering | M4 (Wave 4) | Design §7 #16 |
| F4.3 | `radialgraph` | BFS hop rings, components, degree, closeness, betweenness, PageRank, HITS + focus re-rooting | M4 (Wave 4) | Design §7 #17 |
| F5.1 | SDF text + `text_metrics.cljc` | `troika-three-text` SDF renderer (via `drei`/transitive `0.52.5`) + pure `.cljc` text-width estimator | M5 (Wave 5) | Design §8 W5 |
| F5.2 | `sequence` | Pure Mermaid `sequenceDiagram` parser + column/lifeline/message/activation/loop layout | M5 (Wave 5) | Design §7 #18 |
| F5.3 | `erd` | Pure Mermaid `erDiagram` parser + table card layout + crow's-foot markers | M5 (Wave 5) | Design §7 #19 |
| F5.4 | `flowgraph` | Pure Mermaid `flowchart` parser + Sugiyama DAG layout + swimlanes + optional `.cljs` `elkjs` adapter | M5 (Wave 5) | Design §7 #20 |
| F5.5 | `_shared` walkthrough & chrome | Stepper (`Prev`/`Play`/`Next`/keys), node search, brush state, PNG snapshot, dark/light tokens | M5 (Wave 5) | Design §6 #7, §8 W5 |
| FG | Global Verification & Parity | 20-block dual-target parity, PBT, Simplicity >= 80/100, code limits, build/release gates, license audit, 10k perf smoke | M6 (Final) | Design §9 |

---

## Milestones

| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| M0 | Wave 0 — `.cljc` Foundation | `npm ci`, `platform`, `color`, `scales`, `ir`, `render/svg`, `stage_contract`, migrate 12 pure modules + split `aggregation`, `ui/stage.cljs` backend map + 2D Ortho, `guide_panel.cljs` `:ir/invariant-check` | none | DONE (81 tests / 34,504 assertions / 0 warnings; JVM 20/20 load; Simplicity 91–93/100; Auditor CLEAN — committed as dc5a28d) |
| M1 | Wave 1 — Fast Wins | `kde2d`, `r3f_ir` base, `blocks/catalog`, `viewer`, `violin`, `scatter`, `heatmap`, `matrix`, `particles`, `imageslider` | M0 | DONE (6 blocks: violin, scatter, heatmap, matrix, particles, imageslider; 102 tests / 35,392 asserts / 0 warnings; Simplicity 94/100; Auditor CLEAN — committed as 9f6db93) |
| M2 | Wave 2 — Flows, Curves & Maps | `webgl_geom` (thick polylines, ribbons, polygons), `sankey`, `chord`, `geo_mercator`, `timeseries`, `maps` | M1 | DONE (10/20 blocks; 124 tests / 35,787 asserts / 0 warnings; 39/39 JVM; Simplicity 95/100; Auditor CLEAN — committed as 33dc945) |
| M3 | Wave 3 — Hierarchies & Time | `tree`, `treemap`, `circlepack`, `movingbubbles` layouts + blocks + SDF circle shader + timeline scrubber | M2 | DONE (14/20 blocks; 138 tests / 36,686 asserts / 0 warnings; 47/47 JVM; Simplicity 94/100; Auditor CLEAN — committed as 7e1b82a) |
| M4 | Wave 4 — Networks | `graph_metrics` (BFS, components, degree, closeness, betweenness, PageRank, HITS, convex hull, supernodes), `cosmos_ir`, `d3graph`, `elasticgraph`, `radialgraph` | M3 | DONE (17/20 blocks; 149 tests / 37,032 asserts / 0 warnings; 54/54 JVM; Simplicity 94–95/100; Auditor CLEAN — committed as d46117c) |
| M5 | Wave 5 — Diagrams & Walkthrough | `text_metrics`, `troika` SDF text in `r3f_ir`, Mermaid parsers (`sequence`, `erd`, `flowchart`), `layouts/sequence`, `layouts/sugiyama`, `elk_adapter`, `shared_chrome`, `sequence`, `erd`, `flowgraph` | M4 | DONE (20/20 blocks; 166 tests / 37,635 asserts / 0 warnings; 63/63 JVM; Simplicity 93–94/100; Auditor CLEAN — committed as 561bf9e) |
| M6 | Final — Global Verification & Parity | Full 20-block dual-target parity, PBT, 10k perf smoke, Simplicity Score audit, code-limits check, license check, `npm test` + `compile` + `release`, update `docs/DESIGN-D3BLOCKS-CLJC-IR.md` checkboxes, local commit | M5 | DONE (20/20 blocks; 173 tests / 38,136 asserts / 0 warnings; compile 562 0w; release 561 0w; 63/63 JVM; 158/158 AST PASS; 42/42 XML valid; Simplicity 94/100; Auditor CLEAN — committed locally) |

---

## Interface Contracts

### Canonical Plot IR (`discovery.ir`)
```clojure
{:ir/id       :keyword-or-string
 :ir/kind     :block-keyword           ;; e.g. :scatter, :sankey, :treemap
 :ir/width    1.0                      ;; normalized unit width (positive)
 :ir/height   1.0                      ;; normalized unit height (positive)
 :ir/depth    0.0                      ;; optional normalized depth (>= 0.0)
 :ir/marks    [{:mark/id    "unique-id"
                :mark/kind  :point     ;; #{:point :rect :arc :ribbon :line :bezier :poly :axis :label :image :group}
                :mark/x     0.5        ;; finite, in [0.0 .. 1.0] (or group-local)
                :mark/y     0.5        ;; finite, in [0.0 .. 1.0]
                :mark/z     0.0        ;; optional, default 0.0
                :mark/depth 0.0        ;; optional, default 0.0
                ;; kind-specific optional keys:
                ;; :mark/w :mark/h :mark/r :mark/r-inner :mark/start-angle :mark/end-angle
                ;; :mark/x2 :mark/y2 :mark/z2 :mark/points [[x y] ...] :mark/curve [[x y] ...]
                ;; :mark/ribbon {:source [...] :target [...] :width ...}
                ;; :mark/color "#..." :mark/fill "#..." :mark/stroke "#..." :mark/stroke-width ...
                ;; :mark/opacity 1.0 :mark/text "..." :mark/font-size ... :mark/anchor "middle"
                ;; :mark/href "..." :mark/clip-x ... :mark/point-shape :circle
                ;; :mark/children [...] :mark/meta {...}
                }]
 :ir/axes     [...]                    ;; optional axis specs with numeric ticks
 :ir/meta     {...}}                   ;; optional block metadata, legend, title, invariants
```

- `validate-ir [ir]` → `{:valid? bool :mark-count int :finite-coords? bool :in-unit-bounds? bool :non-negative-sizes? bool :unique-ids? bool :known-kinds? bool :errors [string ...]}`
- `ir-mark-ids [ir]` → vector/set of all `:mark/id` values (including recursive `:group` children)
- `ir-bounds [ir]` → `{:min-x :max-x :min-y :max-y :min-z :max-z}`
- `ir-mark-count [ir]` → total mark count (recursive)

### Dual-Target Renderers
- **SVG (`discovery.render.svg`)**:
  - `render-ir [ir opts]` → SVG Hiccup `[:svg {:xmlns ... :viewBox ... :data-ir-id ... :data-mark-count ...} ...]`
  - `hiccup->svg-str [hiccup]` → XML string (properly escaped attributes & text)
  - `svg-stats [hiccup]` → `{:mark-ids #{} :mark-count int :view-box [...]}` (for zero-DOM parity tests against IR & WebGL)
- **WebGL / R3F (`discovery.render.r3f-ir`)**:
  - `ir->render-plan [ir opts]` → pure data plan `{:engine :r3f-2d/:r3f-3d :mark-ids #{} :mark-count int :bounds {...} :batches {...}}` (testable in Node!)
  - `render-ir-scene [ir opts]` → R3F Hiccup tree consuming `ir->render-plan`
- **Stage backends (`discovery.ui.stage`)**:
  - `stage-backends` map: `{:svg svg-host, :r3f-2d r3f-2d-host, :r3f-3d r3f-3d-host, :cosmos-gl cosmos-host}`
  - `resolve-backend [lesson-or-opts]` → backend entry (defaults to `:r3f-3d`)
  - `fit-ortho-bounds [bounds viewport padding]` → `{:center [x y] :zoom number :left :right :top :bottom}`

### Block Registry (`discovery.blocks.catalog`)
- `blocks` → ordered vector of 20 block spec maps
- `by-id` → map `block-id -> spec`
- `build-block [block-id data opts]` → canonical IR map passing `ir/validate-ir`
- `build-default [block-id opts]` → canonical IR map built from clean built-in sample data
