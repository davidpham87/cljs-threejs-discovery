# Lesson 13 — Unit Aggregation: Stacked Tokens & Adaptive Facets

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
- **Unstacked Radial Color Dispersion (`:radial-cluster`):**
  When Group/Stack Mode is set to `:radial-cluster`, colors do not stack on top
  of each other in one mixed tower. Instead, each cell computes every color's
  total, places the **largest color stack at the exact cell center**, and
  disperses the remaining colors radially around it (`r >= 0.41u`). Every tower
  stays pure single-color (`:same-color-stacks?`) with `:center-is-max?`.
- **1,000,000 (`1e6`) Points in 1 WebGL Points Draw Call:**
  Beyond `180` lit `InstancedMesh` coins, the `:dense-4k` (`4,000`) and
  `:mega-1m` (`1,000,000`) tiers partition exact integer counts via **Hamilton
  largest-remainder apportionment** (`discovery.aggregation-scale`) across at
  most `64` segment boxes. A custom vertex shader packs static plastic-sequence
  offsets with `uSegBox[64]` (`72` custom uniform vectors total) and SDF-clips
  every point sprite into a crisp Disc, Square, or Octagon at `60 FPS`.
- **GPU Instance & Cell Picking:**
  Hovering or clicking any unit token reads `(j/get e :instanceId)` and highlights
  both the individual observation (`MG-42`, MWh value) and its enclosing spatial
  cell (`Cell Sum`, `Center (Max)` or `Radial #k`). In `4k`/`1e6` modes, hovering
  any cell pedestal reveals exact point counts and weighted sums.

---

## Pure Pipeline & Adaptive Facet Architecture

```text
+-----------------------------------------------------------------------------+
| 1. PURE AGGREGATION ENGINE (discovery.aggregation & aggregation-scale)     |
|    - :unit-180 (24..180)  -> exact unit tokens -> stride-5 InstancedMesh    |
|    - :dense-4k / :mega-1m -> Hamilton 192 buckets -> <= 64 uSegBox segments |
+-----------------------------------------------------------------------------+
                      |                                  |
         :stacked     v                                  v :radial-cluster
+------------------------------------+  +-------------------------------------+
|   MIXED VERTICAL STACKS            |  |   CENTER-MAX RADIAL COLOR CROWN     |
|     [Purple] (top band)            |  |             (Wind)                  |
|     [Green ]                       |  |    (Grid)  [SOLAR MAX]  (Storage)   |
|     [Blue  ]                       |  |          ^ center-is-max!           |
|     [Yellow] (bottom band)         |  |   Single-color unstacked towers     |
+------------------------------------+  +-------------------------------------+
                      \                                  /
                       v  [:instanced-mesh] OR [:points SDF ShaderMaterial]
+-----------------------------------------------------------------------------+
|  Zero-alloc useFrame m/damp morphing across Grid <-> Size-Ranked Radial     |
+-----------------------------------------------------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How can a 3D unit chart switch seamlessly between **mixed vertical
  color stacks** and **unstacked center-max radial color clusters**—and scale
  from `180` lit coins to `4,000` and `1,000,000` (`1e6`) observations in WebGL?
- **Given:** Microgrid observations (`12..180`, `4,000`, or `1,000,000`), three
  token shapes (`:disc`, `:square`, `:octagon`), `:agg/stack-mode` (`:stacked` |
  `:radial-cluster`), `:agg/scale-tier`, Col/Row facets, metric, and layout mode.
- **Condition:** Sum and integer count are strictly conserved at every scale,
  tokens never intersect (`y-min(k) > y-max(k-1)`), `:radial-cluster` enforces
  `:same-color-stacks?` and `:center-is-max?`, and `uSegBox[64]` stays within
  safe WebGL vertex uniform bounds (`72` vectors).

## 2. Devise a Plan

1. Implement `:radial-cluster` sub-stack offsets, height normalization, and
   invariants in `src/discovery/aggregation.cljs`.
2. Build pure Hamilton-apportioned `compile-scale-aggregation` (`4,000` and
   `1,000,000` points into `<= 64` segments) in `src/discovery/aggregation_scale.cljs`.
3. Render `4k`/`1e6` SDF-clipped Disc, Square, and Octagon particle towers in
   `src/discovery/lessons/scenes/l12_point_cloud.cljs` alongside stride-5
   `InstancedMesh` morphing in `l12_unit_aggregation.cljs`.

## 3. Carry Out the Plan

```clojure
;; Pure compilation for 1,000,000 points with unstacked center-max clusters:
(agg-scale/compile-scale-aggregation 1000000
  {:shape :disc :stack-mode :radial-cluster :col-dim :region
   :row-dim :quarter :color-dim :sector :metric :sum :layout-mode :auto})

;; Single-draw-call GLSL ShaderMaterial moves all 1e6 points via 64 uniforms:
vec4 box = uSegBox[int(clamp(floor(aSegCol.x + 0.5), 0.0, 63.0))];
vec3 worldPos = vec3(box.x + ox, box.y + position.x * box.w, box.z + oz);
```

- **Host Gotcha:** Declare `aSegCol` with `normalized = false` in
  `THREE.BufferAttribute(segUint8, 2, false)` so integer segment/color indices
  `0..63` arrive unscaled in GLSL, and always keep vertex uniforms `<= 128`.

## 4. Look Back & Extend

- **Rich Hickey Lens:** Isolating exact bucket math in `discovery.aggregation-scale`
  lets Node property tests assert exact `1,000,000`-point conservation, non-overlap,
  and center-max invariants in `< 1 ms` without allocating a million EDN maps.

### Exercises (Try Clicking Live Solutions in the Studio!)

1. **Octagon Stacks & 3-Dim Sum (`Region × Sector × Tier`):** Switch shape to
   `:octagon`, grid facets to `Region × Sector` (`96` obs), and color by `:tier`.
2. **Cross the `120 MWh` Threshold into Auto Radial Facets:** Raise sample size
   to `168` with Squares in `:auto` layout to watch size-ranked concentric rings.
3. **Marginal Collapse Across Dimensions:** Collapse Row Facet to `:none` across
   Sectors colored by `:region` (`120` obs) in `:radial` mode.
4. **Unstacked Radial Color Dispersion (`Center = Max`):** Switch Group/Stack
   Mode to `:radial-cluster` (`144` obs) so the largest color tower stands at cell
   center with remaining colors orbiting cleanly next to it.
5. **4,000 Observations as Radial Octagon Clusters:** Select `:dense-4k`
   (`4,000` pts) with Octagons + `:radial-cluster` in Radial layout.
6. **1,000,000 (`1e6`) Observations in 1 WebGL Points Draw Call:** Activate
   `:mega-1m` (`1,000,000` pts) with `:radial-cluster` to stream one million
   SDF-clipped sprites in one draw call.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Equal-Footprint Marks & Unstacked Radial Dispersion:** Render Disc, Square, and Octagon marks via keyed `[:instanced-mesh]` and switch cleanly between mixed stacks and center-max radial color clusters.
- **Prefix-Sum Stacking & Conservation Invariants:** Conserve sum and count across every facet split/collapse while proving `:center-is-max?`, `:same-color-stacks?`, and strictly ordered Y bounds.
- **1,000,000 (`1e6`) Points in 1 WebGL Shader Draw Call:** Partition exact Hamilton-apportioned buckets across `<= 64` `uSegBox` uniforms and stream `1e6` SDF-clipped point sprites via `THREE.Points`.
- **Adaptive Grid/Radial Layouts & Instance Picking:** Morph smoothly from Grid to size-ranked Radial rings past threshold and inspect tokens/cells accurately via `event.instanceId` or pedestal picking.
