# Lesson 11 — 3D Data Visualization: Vega-Lite & Gapminder

Compile a declarative **Vega-Lite-3D grammar** in pure ClojureScript into an
animated **1952–2024 Gapminder** 3D scatter, bar, and lollipop stage—pairing
perceptual scales (`log`, `cbrt`), grounded drop-stems, 3D trajectories, and
zero-allocation `60 FPS` WebGL updates.

---

## Concepts (Zero Prior DataViz or 3D Rendering Needed)

- **Grammar of Graphics & Vega-Lite (`data -> encoding -> scale -> mark`):**
  Instead of manually placing 24 meshes at hand-tuned coordinates, you declare
  *what* data columns map to *which* visual channels: `X = GDP / Capita`,
  `Y = Life Expectancy`, `Z = Fertility` (or `Region`), `Size = Population`,
  and `Color = Region`, then swap marks (`:sphere`, `:bar`, `:pin`) freely.
- **Why Logarithmic (`scale-log`) & Cube-Root (`scale-cbrt`) Scales Matter:**
  - *Income grows multiplicatively:* `$500 -> $5,000 -> $50,000` represent equal
    relative leaps in living standard, so base-10 `scale-log` spaces decades
    evenly along X instead of crushing poor nations against the left edge.
  - *3D sphere volume scales as $r^3$:* Mapping population linearly to radius
    exaggerates giant nations ($100\times$ pop $\to 1{,}000{,}000\times$ volume!).
    Using cube-root `scale-cbrt` keeps **sphere volume proportional to
    population**.
- **Solving 3D Depth Ambiguity (Drop-Stems & Trails):**
  A floating sphere in perspective projection looks identical whether it is
  high in `Y` or close in `Z`. Vertical **drop-stems** + floor anchor dots at
  `y = -1.8` ground every bubble onto the floor grid, while 1952–2024 **3D
  trajectories** trace each nation's path through health, wealth, and fertility.
- **Zero-Allocation 60fps State (`useFrame` + `Float32Array`):**
  Rather than triggering React re-renders 60 times per second, `use-viz-sync!`
  advances `year-ref` inside `useFrame`, interpolates a precomputed `Float32Array`
  keyframe table, and mutates unit meshes in place via `r3f/set-position!` and
  `r3f/set-scale!`.

---

## Vega-Lite-3D Compilation & Coordinate Stage

```text
+-----------------------------------------------------------------------------+
| 1. PURE CLJS GRAMMAR (discovery.vegalite3d + l11_dataviz_gapminder)         |
|    {:vl/mark :sphere|:bar|:pin                                              |
|     :vl/encoding {:x log(gdp)  :y linear(life)  :z fertility|region|0.0     |
|                   :size cbrt(pop)  :color nominal(region)}}                 |
+-----------------------------------------------------------------------------+
                                      |
                                      v  vl/compile-spec
+-----------------------------------------------------------------------------+
| 2. 3D COORDINATE STAGE (grid-helper at y = -1.8, Backdrop Year CanvasTex)   |
|       +Y Life Exp (88 yrs)                                                  |
|        |        [ 1988 / 2024 ]                                             |
|        |      *  China / USA   o  Switzerland                               |
|        |      |  (drop-stem)   |                                            |
|        +------+----------------+-------> +X log10(GDP/cap) [$500 .. $100k]  |
|       /       .  floor dot     .                                            |
|      v  +Z Fertility (0.8..8.0) or Region Lanes                             |
+-----------------------------------------------------------------------------+
```

---

## Existing Vega-Lite & 3D WebGL Ecosystem

| Library / System | Architecture | Key Lesson for `discovery.vegalite3d` |
|---|---|---|
| **Microsoft SandDance** (`vega-deck.gl` / `vega-morphcharts`) | Vega-style unit specs compiled to WebGL `deck.gl` / morphing buffers | Declarative mark specs decouple chart semantics from GPU buffer mutation |
| **VRIA** | Vega-Lite JSON compiled into WebXR / Three.js / A-Frame meshes | Standardized axis ticks, scales, and bounds checks validate 3D charts early |
| **DXR** | Vega-Lite-inspired grammar for Unity 3D / Extended Reality marks | Adding `:z` and 3D mark kinds (`:sphere`, `:bar`, `:pin`) extends 2D grammars |
| **Counterpoint** | Zero-allocation animated WebGL/Canvas attribute transitions | Pre-allocated typed arrays avoid GC pauses during timeline scrubbing |
| **This Studio (`vegalite3d`)** | Pure EDN grammar + Node PBT + R3F `Float32Array` & `BufferGeometry` | Keep scales & invariants 100% pure CLJS; mutate WebGL transforms in place |

---

## 1. Understand the Problem

- **Unknown:** How do we compile a declarative Vega-Lite-style EDN grammar into
  an animated 1952–2024 3D Gapminder visualization with 3 mark geometries, 3 Z
  encodings, growing 3D trails, and interactive tooltips—without `useFrame`
  allocations or React render churn?
- **Given:** 24 countries across 5 regions (`:europe`, `:americas`, `:asia`,
  `:africa`, `:oceania`) at keyframes `[1952 1965 1980 1995 2010 2024]`,
  continuous `:viz/year`, `:viz/auto-play?`, `:viz/play-speed`, `:viz/mark`,
  `:viz/z-encoding`, `:viz/show-trails?`, `:viz/show-stems?`, and
  `:viz/region-filter`.
- **Condition:** GDP interpolates log-linearly while life expectancy, fertility,
  and population interpolate linearly; every mark stays finite, positive-sized,
  and inside `[-2.8, 2.8] x [-1.75, 1.95] x [-2.2, 2.2]`; `:flat-2d` guarantees
  `z === 0`; and all `CanvasTexture` / `BufferGeometry` resources dispose cleanly.

---

## 2. Devise a Plan

1. **Pure Grammar Compiler (`discovery.vegalite3d`):** Build `scale-linear`,
   `scale-log` (base-10, `1e-6` floor), `scale-sqrt`, `scale-cbrt`,
   `scale-nominal`, open `build-scale` multimethod, `encode-channel`,
   `axis-ticks`, and `compile-spec` with `:vl/invariant-check`.
2. **Pure Gapminder Data & Specs (`discovery.lessons.data.l11-dataviz-gapminder`):**
   Define `region-palette`, 24 historical country records, `interpolate-country`,
   `rows-for-year`, `vega-lite-3d-spec`, `compute-trails`, and `scene-spec`.
3. **Interactive R3F Stage (`discovery.lessons.scenes.l11-dataviz-gapminder`):**
   Precompute a `Float32Array` keyframe table, update unit geometries and a
   vertex-colored `BufferGeometry` trail in `useFrame`, draw `CanvasTexture`
   axis/year banners, and render hover/click `[r3f/html]` `.viz3d-tooltip` cards.

---

## 3. Carry Out the Plan

```clojure
;; Pure grammar compilation -> open marks & invariant report (zero WebGL imports)
(let [vl-spec (vega-lite-3d-spec opts)
      rows    (rows-for-year (:viz/year opts) (:viz/region-filter opts))
      {:vl/keys [marks axes invariant-check]} (vl/compile-spec vl-spec rows)]
  (assoc spec :viz/marks marks :viz/axes axes :viz/invariant-check invariant-check))

;; Interactive tooltip anchored in 3D without blocking OrbitControls
[r3f/html {:position [mx (+ my off) mz] :center true :z-index-range [20 1]}
 (r/as-element [:div.viz3d-tooltip ...])]
```

- **Never pass `:occlude "blending"`** on `[r3f/html]` inside an `OrbitControls`
  canvas, and keep `pointer-events: none` on `.viz3d-tooltip` so hovering does
  not flicker or steal mouse events from country meshes.
- **Dispose GPU memory:** `r3f/use-dispose!` cleans up the trail
  `BufferGeometry` and all 4 `CanvasTexture` instances (`x-tex`, `y-tex`,
  `z-tex`, `year-tex`) whenever region filters or Z encodings change.

---

## 4. Look Back & Extend

- **Rich Hickey Lens:** Separating the *grammar* (`vl-spec`), the *domain facts*
  (`gapminder-countries`), and the *epochal clock* (`year-ref`) lets Node tests
  verify log decade spacing, cube-root volume invariance, and `:flat-2d` `z = 0`
  without mounting a browser.

### Exercises (Try Clicking "Show Answer & Live Result" in the Studio!)

1. **Explore 2024 Global Progress & 3D Trails:** Snap to year `2024`
   (`auto-play? false`) with `:sphere` bubbles, `:fertility` Z-depth, 3D trails,
   and drop-stems across `:all` regions to trace 72 years of rising income,
   longer lifespans, and falling family sizes.
2. **Compare Asia Surge in 3D Bars by Region:** Filter `:viz/region-filter` to
   `:asia` at year `2024` with `:viz/mark :bar` and `:viz/z-encoding :region` to
   compare East, South, and Southeast Asia as grounded 3D columns along the
   Asia lane.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Declarative Vega-Lite-3D Grammar:** Compile open EDN data, encodings, and mark types (`:sphere`, `:bar`, `:pin`) independently of Three.js scene wiring.
- **Logarithmic & Volume-Preserving Scales:** Use base-10 log scales for exponential GDP spans and cube-root (`cbrt`) scales so 3D sphere volume tracks population.
- **Resolving 3D Depth Ambiguity:** Anchor floating 3D points with grounded drop-stems, 3D trails, and non-blocking `.viz3d-tooltip` overlays.
- **Zero-Alloc Timeline Interpolation:** Precompute `Float32Array` keyframe tables and advance multi-decade Gapminder sweeps at 60fps without React churn.
