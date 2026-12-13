# Lesson 12 — Unit Aggregation: Stacked Tokens & Adaptive Facets

Design composable **3D unit-aggregation components** in ClojureScript & Three.js
where every individual observation is rendered as an equal-footprint shape
(**Disc**, **Square**, or **Octagon**), stacked bottom-to-top to form spatial
sums across multi-dimensional facets—while automatically adapting between a
**Column × Row Grid** and **size-ranked concentric Radial rings**.

---

## Concepts (Zero Prior 3D Rendering Needed)

- **Single-Draw-Call `InstancedMesh`:**
  Creating 180 separate React Three Fiber `<mesh>` components wastes GPU state
  switches. Instead, `[:instanced-mesh {:args [nil nil 180]}]` uploads **one**
  shared token geometry (`Disc`, `Square`, or `Octagon`) and renders up to 180
  positioned, scaled, colored coins in a single GPU draw call.
- **Equal-Footprint Shape Geometry & Per-Instance Matrix:**
  Whether viewed as round **Discs** (`r = 0.27`), crisp **Squares** (`w = 0.48`),
  or faceted **Octagons** (`r = 0.285`, rotated by `pi/8`), every unit token has
  matched horizontal footprint area (`~0.23 u²`) and unit height `1.0`. Scaling
  along `+Y` encodes observation weight (`MWh`) or count (`1.0`) without
  distorting horizontal spacing.
- **Per-Instance sRGB Colors (`instanceColor`):**
  Writing a token's categorical color via `r3f/set-instance-hex-color!` converts
  each CSS hex swatch from sRGB into Three.js r170 linear color space with zero
  per-frame allocation. Keep `:color` unset on `[:mesh-standard-material]` so
  vertex/instance colors display at full brightness.
- **Prefix-Sum Vertical Stacking:**
  Inside each spatial cell, tokens sort by `:agg/color-dim` (`Sector`, `Region`,
  `Quarter`, or `Tier`) and accumulate `y-min -> y-max + gap` along `+Y`. Every
  single observation stays inspectable while the stack top literally visualizes
  the spatial aggregate sum.
- **Multi-Dimensional Faceting & Marginal Collapse (`:none`):**
  Cross-tabulate any two categorical dimensions (`Region × Quarter`, `Region ×
  Sector`), or set `:agg/facet-col` / `:agg/facet-row` to `:none` (`:all`) to sum
  marginally across that axis into fewer, taller towers (bounded safely under
  `3.8 u` via adaptive `height-scale`).
- **Adaptive Grid vs. Size-Ranked Radial Faceting:**
  When `layout-mode` is `:auto`, modest aggregates (`<= 120.0 MWh`, `< 17`
  occupied cells) align on an ordered **Column × Row Grid**. Once aggregate
  volume crosses `120 MWh`, `place-radial-cells` switches smoothly into
  **size-ranked concentric rings**: top sums take the inner crown while smaller
  cells spread cleanly around the outer ring.
- **GPU Instance Raycasting (`event.instanceId`):**
  Hovering or clicking any coin reads `(j/get e :instanceId)` and highlights both
  the exact observation (`MG-42`, MWh value) and its enclosing spatial cell
  aggregate (`Cell Sum`, `Stack Slot k / n`).

---

## Pure Pipeline & Adaptive Facet Architecture

```text
+-----------------------------------------------------------------------------+
| 1. PURE AGGREGATION ENGINE (discovery.aggregation, 0 Three.js/DOM imports)  |
|    Observations (N=24..180) -> group-by (col, row) -> sort-by color-dim     |
|    -> prefix-sum Y stack -> resolve-layout (:auto: total > 120 => :radial)  |
+-----------------------------------------------------------------------------+
                      |                                  |
         total <= 120 v (:grid)             total > 120  v (:radial)
+------------------------------------+  +-------------------------------------+
|   COL x ROW GRID FACETS            |  |   SIZE-RANKED RADIAL FACETS         |
|     [Eu]   [Am]   [As]   [Af]      |  |          (outer: smaller sums)      |
|  S  [==]   [===]  [====] [==]      |  |        [o]     [o]     [o]          |
|  W  [===]  [==]   [===]  [=]       |  |     [o]   [===]   [====]  [o]       |
|  B  [==]   [=]    [==]   [==]      |  |          (inner: top sums)          |
|  G  [=]    [==]   [===]  [=]       |  |        [o]   [===]   [o]            |
+------------------------------------+  +-------------------------------------+
                      \                                  /
                       v  1-draw-call [:instanced-mesh] (Disc|Square|Octagon)
+-----------------------------------------------------------------------------+
|  Zero-alloc useFrame m/damp morphing + instanceId raycast .viz3d-tooltip    |
+-----------------------------------------------------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How can a single 3D chart let learners inspect individual records
  (shape, categorical color, value) *and* compare summed spatial aggregates
  across dimensions—while adapting layout from Matrix Grid to Radial Rings as
  volume grows?
- **Given:** Deterministic energy microgrid deployment records (`12..180`),
  three token shapes (`:disc`, `:square`, `:octagon`), column/row facets (plus
  `:none` collapse), color dimension, metric (`:sum` or `:count`), and layout
  policy (`:auto`, `:grid`, `:radial`).
- **Condition:** Sum and count are strictly conserved across every split/merge,
  stacked tokens never intersect vertically (`y-min(k) > y-max(k-1)`), occupied
  cell pads stay separated by `>= 1.35 * shape-diameter`, and `Float32Array`
  morphing runs at `60 FPS` without React VDOM churn.

## 2. Devise a Plan

1. Implement pure shape geometry specs, `resolve-layout-mode`, `group-observations`,
   `place-grid-cells`, `place-radial-cells`, `compute-height-scale`,
   `stack-cell-tokens`, and `check-invariants` in `src/discovery/aggregation.cljs`.
2. Generate `180` skewed multi-dimensional observations, sRGB dimension palettes,
   and 3 exercise presets in `src/discovery/lessons/data/l12_unit_aggregation.cljs`.
3. Build composable R3F components in `src/discovery/lessons/scenes/l12_unit_aggregation.cljs`:
   `unit-token-instanced-field`, `facet-pedestals`, `stage-hud-and-headers`, and
   `token-tooltip` (plus `r3f/set-instance-hex-color!` in `src/discovery/r3f.cljs`).

## 3. Carry Out the Plan

```clojure
(agg/compile-aggregation obs
  {:shape :octagon :col-dim :region :row-dim :sector
   :color-dim :tier :metric :sum :layout-mode :auto})

;; One keyed InstancedMesh draws all stacked tokens smoothly:
^{:key shape}
[:instanced-mesh {:ref (:inst-ref refs) :args [nil nil 180]
                  :on-click #(when-let [id (pick-instance-id n %)] (on-pin id))}
 (unit-shape-geometry shape)
 [:mesh-standard-material {:roughness 0.28 :metalness 0.20}]]
```

- **Host Gotcha:** Invalidate `(j/assoc! inst :boundingSphere nil)` whenever
  tokens morph between Grid and Radial positions so Three.js recomputes the
  `InstancedMesh` bounding sphere on the next pointer raycast.

## 4. Look Back & Extend

- **Rich Hickey Lens:** Separation between `discovery.aggregation` (pure EDN
  compilation & invariant verification) and `l12_unit_aggregation.cljs`
  (`Float32Array` transforms + Three.js buffers) lets property-based tests prove
  conservation, non-overlap, and layout policies across synthetic inputs before
  any WebGL context is created.

### Exercises (Try Clicking Live Solutions in the Studio!)

1. **Octagon Stacks & 3-Dim Sum (`Region × Sector × Tier`):** Switch shape to
   `:octagon`, grid facets to `Region × Sector` across `96` observations, and
   color by `:tier`.
2. **Cross the `120 MWh` Threshold into Auto Radial Facets:** Keep layout on
   `:auto`, switch shape to `:square`, and raise observations to `168` (`> 120
   MWh`) to watch stacks morph into size-ranked concentric rings.
3. **Marginal Collapse Across Dimensions:** Set Row Facet to `:none` (`:all`),
   Col Facet to `:sector`, Color to `:region`, Metric to `:count`, and Layout to
   `:radial` to collapse `120` tokens into four marginal sector towers.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Equal-Footprint Unit Marks in 1 Draw Call:** Render Disc, Square, and Octagon observations with matched `~0.23 u²` footprints via keyed `[:instanced-mesh]`.
- **Prefix-Sum Vertical Stacking & Conservation:** Sort observations by color dimension, stack `y-min -> y-max` cleanly, and conserve sum and count across facets.
- **Multi-Dimensional Spatial Sums & Marginal Collapse:** Facet by arbitrary `Col x Row` dimensions or collapse via `:none` while keeping tall stacks bounded in world space.
- **Adaptive Grid/Radial Layouts & Instance Picking:** Switch smoothly from Grid to size-ranked Radial rings past threshold and pick coins accurately via `event.instanceId`.
