# Lesson 09 — WebGL Flexbox & 3D HTML Layout

Render real Flexbox layouts inside a 3D Three.js stage two complementary ways—and parse idiomatic kebab-case R3F tags cleanly via a pure ClojureScript compiler pass (`discovery.hiccup`).

---

## Concepts (Zero Prior Rendering Knowledge Required)

- **WebGL Meshes vs. Projected DOM (`<Html transform>`):** WebGL rasterizes 3D triangles inside `<canvas>` with real extruded depth, lighting, and shadows. `@react-three/drei`'s `<Html transform>` projects a real HTML + CSS Flexbox subtree directly over `<canvas>` using CSS `matrix3d()` transforms.
- **Flexbox Axes (1D Main + Cross):** `flex-direction` sets the main axis (`row` = horizontal X, `column` = vertical Y). Items first resolve `flex-basis`, `flex-grow`, and overflow `flex-shrink`; then `justify-content` and `align-items` distribute slack and cross alignment.
- **Coordinate Flip (Y-Down CSS -> Y-Up Three.js):** Screen CSS measures from top-left (`+Y` downward), whereas Three.js measures from the center (`+Y` upward). `data/box-3d-coords` translates every computed flex rectangle purely into centered 3D coordinates.
- **Kebab-Case Hiccup Parser (`discovery.hiccup`):** Reagent converts kebab-case prop keys (`:cast-shadow` -> `castShadow`) automatically, but forwards Hiccup element tag keywords verbatim (`:boxGeometry`). `hiccup/normalize-r3f-tree` transforms `:box-geometry` -> `:boxGeometry` before React mounts while leaving HTML/Reagent tags untouched.

---

## 1. Understand the Problem

```text
+-----------------------------------------------------------------------------+
|  3D COMPARISON STAGE  (1.0 world unit = 100 CSS px at distanceFactor = 4)   |
|                                                                             |
|    x = -1.85 u  (PURE WEBGL)              x = +1.85 u  (3D <Html> CSS)      |
|  +---------------------------+          +---------------------------+       |
|  |  Hero   | Stats | Actions |          |  Hero   | Stats | Actions |       |
|  | [mesh]  | [mesh]| [mesh]  |   vs.    | <button>| <button>| <button>      |
|  | 3D Depth + Shadows + Glow |          | Real CSS Flexbox + DOM Taps       |
|  +---------------------------+          +---------------------------+       |
+-----------------------------------------------------------------------------+
```

- **Unknown:** How can one immutable ClojureScript parameter map drive both native WebGL Flexbox geometry and live CSS Flexbox DOM elements inside the same 3D scene?
- **Given:** Container dimensions (`3.4 × 2.6` world units = `340px × 260px`), padding `0.20` (`20px`), flex options (`direction`, `justify`, `align`, `gap`, `preset`), `card-depth`, and `tilt-deg`.
- **Condition:** Every computed box remains strictly inside container bounds with zero overlap; `CanvasTexture` instances dispose deterministically via `r3f/use-dispose!`; HTML `<button>` taps increment DOM state cleanly without blocking Three.js `OrbitControls`.

---

## 2. Devise a Plan

1. **Pure Flexbox Layout Solver (`discovery.lessons.data.l09-webgl-flex`):** Implement `resolve-main-sizes`, `justify-offsets`, `align-offset`, `box-3d-coords`, `compute-flex-layout`, and `check-layout-invariants` with zero Three.js/DOM dependencies.
2. **Pure Kebab-Case Tag Normalizer (`discovery.hiccup`):** Convert Three.js element keywords (`-geometry`, `-material`, `-light`, `-helper`, `-mesh`, `-camera`, `:instanced-mesh`, `:orbit-controls`) to camelCase while skipping HTML class shortcuts (`:div.flex3d-card`).
3. **Side-by-Side 3D Scene (`discovery.lessons.scenes.l09-webgl-flex`):** Extrude each solved box into a shadow-casting `:box-geometry` with an aspect-matched `CanvasTexture` label next to `[r3f/html {:transform true :distance-factor 4 :z-index-range [20 1]}]`.

---

## 3. Carry Out the Plan

```clojure
(hiccup/normalize-r3f-tree
 [:group {:position [x 0.20 0.0] :rotation [0.0 tilt-rad 0.0]}
  [:mesh {:cast-shadow true :receive-shadow true}
   [:box-geometry {:args [width height depth]}]
   [:mesh-standard-material {:color color :roughness 0.34}]]
  [r3f/html {:transform true :distance-factor 4 :z-index-range [20 1]}
   (r/as-element [:f> html-flex-panel {:board html-board}])]])
```

- Always set `:distance-factor 4` on 3D `<Html transform>` so `4 / 400 = 0.01` world units per pixel (`340px = 3.4u`).
- Never pass `:occlude "blending"` on `r3f/html` inside an interactive OrbitControls canvas because drei sets `pointer-events: none` on the WebGL canvas.
- Isolate stacking context (`isolation: isolate`) on `.stage-canvas-wrap` so projected HTML cards stay behind `.stage-badge` and never spill into neighboring panels.

---

## 4. Look Back & Extend

- **Browser Reality Check (Three Options for HTML + Flexbox in WebGL):**
  1. **Chromium HTML-in-Canvas (`<canvas layoutsubtree>` + `gl.texElementImage2D()`, Chrome 157+):** Draws real DOM Flexbox directly into WebGL textures (experimental/Chromium-only today).
  2. **Pure WebGL Flexbox Engines (`@react-three/uikit` / `@react-three/flex`):** Uses Meta's `yoga-layout` inside WebGL meshes across every browser and WebXR without DOM forms or selection.
  3. **Projected CSS Flexbox (`@react-three/drei <Html>` + pure CLJS layout):** Works across all modern browsers today while preserving native buttons, focus rings, and full CSS Flexbox semantics.

### Exercises (Try Clicking "Show Answer & Live Result" in the Studio!)

1. **Activate Hero 2:1:1 flex-grow split:** Switch `:flex/preset` to `:hero-split` so `Primary 2×`, `Metrics 1×`, and `Feed 1×` distribute free slack proportionally (`2:1:1`) in both WebGL and CSS Flexbox.
2. **Extruded 3D depth with grazing rim light:** Tilt both boards `28°`, raise `card-depth` to `0.36u` in `:column :space-evenly` mode, and turn on the amber grazing `:point-light` to compare true 3D depth against the flat projected `<Html>` plane.
