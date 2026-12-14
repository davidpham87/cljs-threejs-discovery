# Lesson 12 — Statistical Distributions: Density, Histogram & Box Plots

Compare up to five probability distributions simultaneously in 3D using **Gaussian KDE density ridges**, **density-normalized instanced histograms**, **Tukey `1.5 × IQR` box plots with outlier spheres**, and **composite raincloud views**.

---

## Concepts (Zero Prior Statistical Plotting Knowledge Needed)

- **Gaussian KDE & Silverman's Rule-of-Thumb:**
  A kernel density estimate turns discrete samples $x_1, \dots, x_n$ into a
  continuous curve by averaging Gaussian bells of bandwidth $h = 0.9 \min(\text{SD}, \text{IQR}/1.34) n^{-0.2}$.
  Narrowing `h` resolves bimodal humps; widening `h` smooths random sampling variance.
- **Density-Normalized 3D Histograms:**
  Raw bar counts shrink whenever you double `:stat/bin-count`. Dividing each
  bucket by $n \cdot \Delta x$ turns height into **probability density**, so
  the total area of every histogram sums strictly to $1.0$ and aligns directly
  against KDE ridges on one shared vertical `+Y` scale.
- **3D Tukey Box Plot Anatomy (`1.5 × IQR`):**
  Every group displays a translucent `[Q1, Q3]` IQR block split by a white
  **Median** bar, a golden **Mean** octahedron (revealing skewness when it pulls
  away from the Median), whiskers reaching the tightest observations inside
  `[Q1 - 1.5*IQR, Q3 + 1.5*IQR]`, and crimson **outlier** spheres beyond fences.
- **Rainclouds & Floor Rug Ticks:**
  Boxplots alone cannot see bimodality or gaps. Layering a group's KDE ridge
  slightly behind its front Tukey box and floor rug points reveals both summary
  quartiles and the underlying distribution shape together.
- **3D Small-Multiple Faceting (`1x1`, `1x2`, `2x2`):**
  Splitting subgroups across disjoint horizontal columns (`:cols`) or a 2×2
  grid (`:grid`) partitions world `(X, Z)` into labeled pedestal trays while
  locking all panels to **one global peak density ceiling** along `+Y` so peak
  heights stay strictly comparable across panels.
- **Zero-Allocation Keyframe Transitions (`useFrame`):**
  Precompile `3` regime keyframes (`t = 0.0 -> 0.5 -> 1.0`) under one unified Y
  scale once in `useMemo`, flatten coordinates into typed `Float32Array` tables,
  and damp vertices and `InstancedMesh` matrices in `useFrame` at 60 FPS with
  zero ClojureScript heap allocations per frame.

| Plot Mode | Three.js Primitive | Key Strength | Limitation Addressed |
|---|---|---|---|
| Density (KDE) | Fixed-topology ribbon `BufferGeometry` + crest `Line` | Shows skewness & bimodal peaks cleanly | Smooths across sparse tails & outliers |
| Histogram | Single `[:instanced-mesh]` (`Float32Array`) | Exact discrete empirical buckets | Sensitive to bin width choice |
| Tukey Box Plot | 7 `InstancedMesh` layers (`Box`, `Cylinder`, `Sphere`, `Octahedron`) | Exact quartiles, whiskers, outliers across facets | Hides bimodal distributions |
| Raincloud | Layered KDE + Box Plot + Floor Rug `InstancedMesh` | Summary + full density + raw ticks | — |

---

## Faceted & Animated Architecture (80-Column ASCII Diagram)

```text
+-----------------------------------------------------------------------------+
|  3D SMALL-MULTIPLE 2x2 FACETS (Shared Global Y Density Ceiling)             |
|   +-------------------------------+     +-------------------------------+   |
|   | [Q1 Cold Start]  (KDE / Hist) |     | [Q2 Warm Steady] (Peak High)  |   |
|   +-------------------------------+     +-------------------------------+   |
|                     <--- 0.76u central Z gutter --->                        |
|   +-------------------------------+     +-------------------------------+   |
|   | [Q3 Traffic Burst]            |     | [Q4 Saturated]  (Wide/Flatter)|   |
|   +-------------------------------+     +-------------------------------+   |
+-----------------------------------------------------------------------------+
                                      |
      Epoch Keyframes [t = 0 -> 0.5 -> 1] (Pure CLJS -> Float32Array)
                                      v
+-------------------------------------+   +-----------------------------------+
| discovery.distributions-facet       |   | stat_morph.cljs & stat_stage.cljs |
|  - facet-panels (:none/:cols/:grid) |-->|  - 20 morph ribbon geoms (64 pts) |
|  - compile-faceted-spec -> 3 kfs    |   |  - Float32Array lerp + damp-arr!  |
|  - check-facet-invariants           |   |  - 640 hist / 3200 rug / 20 boxes |
+-------------------------------------+   +-----------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How do we compute exact order statistics, Silverman KDEs, and
  density histograms purely in ClojureScript, then facet them onto disjoint 3D
  pedestals and morph every bar, box, curve, and rug tick continuously at 60 FPS?
- **Given:** Five synthetic groups (`n = 160` each) across *ML Inference Latency
  (`ms`)*, *Alpine Elevation Temps (`°C`)*, and *Checkout Session Value (`$`)*,
  plus controls for facet mode, animation toggle, epoch slider, and speed.
- **Condition:** Every facet compiles under one global `max-density`, facet
  trays never overlap (`:facets-non-overlapping?`), quartiles remain monotone at
  every interpolated `epoch`, and `useFrame` performs zero allocations.

## 2. Devise a Plan

1. Implement deterministic generators, Hyndman-Fan quartiles, Tukey fences,
   Silverman bandwidths, and histograms in `src/discovery/distributions.cljs`.
2. Add pure `1x1`/`1x2`/`2x2` facet layouts and 3-keyframe interpolation +
   invariant checks in `src/discovery/distributions_facet.cljs`.
3. Curate 3 multi-shape datasets and 6 exercise presets in
   `src/discovery/lessons/data/stat_distributions.cljs` & `solutions_stat.cljs`.
4. Build zero-allocation morph buffers (`stat_morph.cljs`), textured facet plinths
   (`stat_stage.cljs`), and scene bindings (`stat_distributions.cljs`).

## 3. Carry Out the Plan

```clojure
;; discovery.lessons.scenes.stat-morph (zero-alloc useFrame loop)
(morph/sample-pack-into! pack epoch (:targ bufs))
(morph/damp-all-bufs! pack bufs 18.0 dt false)
(morph/update-morph-ridge! geom wx wy (* s morph/kde-n) z hd)
```

- **Host Interop & Zero-Alloc Buffer Discipline:** Preallocate 20 fixed-topology
  ribbon `BufferGeometry` slots and capped `InstancedMesh` layers with
  `:frustumCulled false`, initialize full `instanceColor` buffers on mount, and
  mutate `Float32Array` positions & matrices inside `useFrame` cleanly.

## 4. Look Back & Extend

- **Rich Hickey Lens:** Isolating quantile math, facet bounds, and convex
  keyframe interpolation inside `discovery.distributions-facet` lets property
  tests verify separation, shared Y ceilings, and quartile ordering over any
  `t in [0.0, 1.0]` before WebGL renders a pixel.

### Exercises (Try Clicking Live Solutions in the Studio!)

1. **Reveal Bimodal & Skewed KDE Ridges with Sharp Bandwidth:**
   Set KDE Bandwidth Scale to `0.75` on ML Latency to split *Bimodal Cache* into
   two crisp peaks alongside right-skewed *Batch Queue*.
2. **Compare 24-Bin Density Histograms on Alpine Temperatures:**
   Switch Plot Type to `Histogram` (`24 bins`) on *Alpine Elevation Temps (°C)* to
   inspect mirrored left skew vs. bimodal valley winters on shared density Y.
3. **Inspect 3D Tukey Box Plots, Whiskers & Outliers:**
   Inspect *Checkout Session Value ($)* in `Box Plot` mode to track golden Mean
   diamonds pulling past white Median markers on right-skewed tiers.
4. **Combine Density + Box Plot + Rug into a 3D Raincloud:**
   Enable `Raincloud` mode on ML Latency and hover *Bimodal Cache* to observe how
   IQR boxes alone mask the double hump revealed by the KDE ridge behind it.
5. **Facet 5 Distributions Across a 2×2 Small-Multiple Grid:**
   Switch Facet Mode to `Grid (2x2)` on ML Latency to inspect 20 KDE ridges
   across Q1 Cold Start through Q4 Saturated under one shared density ceiling.
6. **Animate Continuous Keyframe Transitions Across Split Cols:**
   Toggle `Animate Transitions` in `Split Cols (1x2)` Alpine Rainclouds to watch
   clouds, Tukey boxes, and sorted floor rug points morph between Winter and
   Summer regimes at 60 FPS.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Gaussian KDE & Silverman Bandwidth:** Compute Silverman rule-of-thumb bandwidths and evaluate extruded 3D kernel density ridges that stay non-negative and integrate near `1.0`.
- **Density-Normalized 3D Histograms:** Partition continuous intervals into equal-width bins weighted by `count / (n * binWidth)` across shared Y scales rendered in one `InstancedMesh` draw call.
- **Tukey 1.5xIQR Box Plots & Rainclouds:** Assemble Hyndman-Fan `Q1`/Median/`Q3` boxes, `1.5*IQR` whiskers, Mean diamonds, and outlier spheres paired with KDE clouds to catch multimodality.
- **Multi-Distribution Comparison in Z-Lanes:** Separate up to 5 statistical groups cleanly along front-to-back Z ridgeline lanes paired with floor rug ticks and exact invariant checks.
- **Small-Multiple 3D Facets & 60 FPS Morphing:** Partition disjoint `1x2` and `2x2` pedestal trays under one global density ceiling and morph vertices + instances across compiled keyframes via `Float32Array` buffers.
