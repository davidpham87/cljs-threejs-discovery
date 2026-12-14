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

| Plot Mode | Three.js Primitive | Key Strength | Limitation Addressed by Raincloud |
|---|---|---|---|
| Density (KDE) | `THREE.ExtrudeGeometry` + crest `Line` | Shows skewness & bimodal peaks | Smooths across sparse tails & outliers |
| Histogram | Single `[:instanced-mesh]` (`Float32Array`) | Exact discrete empirical buckets | Sensitive to bin width choice |
| Tukey Box Plot | Procedural Group (`Box`, `Cylinder`, `Sphere`, `Octahedron`) | Exact quartiles, whiskers, outliers | Hides bimodal distributions |
| Raincloud | Layered KDE + Box Plot + Floor Rug `InstancedMesh` | Summary + full density + raw ticks | — |

---

## Distribution Architecture & Z-Lane Geometry (80-Column ASCII Diagram)

```text
+-----------------------------------------------------------------------------+
|  3D STATISTICAL DISTRIBUTIONS (Shared X [-3.2..+3.2] & Shared Peak Y)       |
|  1. DENSITY (KDE)     : ExtrudeGeometry Gaussian bell ridges + crest rim    |
|  2. HISTOGRAM         : Single InstancedMesh bars damped in useFrame        |
|  3. TUKEY BOX PLOT    : 1.5*IQR whiskers + Q1..Q3 box + Median + Mean + Out |
|  4. RAINCLOUD         : Translucent KDE cloud (z-0.14) + Box (z+0.20) + Rug |
+-----------------------------------------------------------------------------+
                                      |
          Pure CLJS (0 DOM imports)   |   R3F Host (scenes/stat_*.cljs)
                                      v
+-------------------------------------+   +-----------------------------------+
| discovery.distributions             |   | stat_geom.cljs & stat_dist*.cljs  |
|  - sample-normal / bimodal / skew   |-->|  - THREE/ExtrudeGeometry (#js)    |
|  - tukey-summary & outlier fences   |   |  - [:instanced-mesh] 160 bars/800 |
|  - silverman-bandwidth & kde-curve  |   |  - CanvasTexture HUD & shared X/Y |
+-------------------------------------+   +-----------------------------------+
```

---

## 1. Understand the Problem

- **Unknown:** How do we compute exact order statistics, Silverman KDEs, and
  density histograms purely in ClojureScript, then compare multiple groups cleanly
  in Three.js across Ridgeline and Tight Z-lanes?
- **Given:** Five synthetic groups (`n = 160` each) across *ML Inference Latency
  (`ms`)*, *Alpine Elevation Temps (`°C`)*, and *Checkout Session Value (`$`)*,
  plus controls for plot type, dataset, group count, bandwidth, bins, and rug.
- **Condition:** Every distribution maps onto shared world X `[-3.2, +3.2]` and
  a single shared `max-density` along `+Y`; histograms conserve sample counts and
  integrate to `1.0`; Three.js geometries/textures dispose deterministically.

## 2. Devise a Plan

1. Implement deterministic generators, Hyndman-Fan quartiles, Tukey fences,
   Silverman bandwidths, equal-width density histograms, and invariant checkers in
   `src/discovery/distributions.cljs`.
2. Curate 3 multi-shape datasets and 4 exercise presets in
   `src/discovery/lessons/data/stat_distributions.cljs`.
3. Build extruded KDE geometry and shared `CanvasTexture` axes in
   `src/discovery/lessons/scenes/stat_geom.cljs`, and render animated instanced
   bars, Tukey assemblies, floor rug markers, and hover/click `.viz3d-tooltip`
   inspectors in `src/discovery/lessons/scenes/stat_distributions.cljs`.

## 3. Carry Out the Plan

```clojure
;; discovery.lessons.scenes.stat-geom (ExtrudeGeometry with string keys)
(THREE/ExtrudeGeometry.
 shape
 #js {"depth" depth "bevelEnabled" true
      "bevelThickness" 0.014 "bevelSize" 0.012
      "bevelSegments" 2 "curveSegments" 1})
```

- **Host Interop & Disposal Discipline:** Pass string-keyed JS options to
  `THREE/ExtrudeGeometry` under Closure `:advanced`, keep histogram animation
  inside `useFrame` with preallocated `Float32Array` buffers, and call
  `use-dispose-all!` whenever KDE shapes or `CanvasTexture` axes regenerate.

## 4. Look Back & Extend

- **Rich Hickey Lens:** Isolating quantile, KDE, and binning algebra in
  `discovery.distributions` allows property-based Node tests to verify count
  conservation, unit bar areas, and fence invariants over randomized inputs before
  any WebGL geometry allocates.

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

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Gaussian KDE & Silverman Bandwidth:** Compute Silverman rule-of-thumb bandwidths and evaluate extruded 3D kernel density ridges that stay non-negative and integrate near `1.0`.
- **Density-Normalized 3D Histograms:** Partition continuous intervals into equal-width bins weighted by `count / (n * binWidth)` across shared Y scales rendered in one `InstancedMesh` draw call.
- **Tukey 1.5xIQR Box Plots & Rainclouds:** Assemble Hyndman-Fan `Q1`/Median/`Q3` boxes, `1.5*IQR` whiskers, Mean diamonds, and outlier spheres paired with KDE clouds to catch multimodality.
- **Multi-Distribution Comparison in Z-Lanes:** Separate up to 5 statistical groups cleanly along front-to-back Z ridgeline lanes paired with floor rug ticks and exact invariant checks.
