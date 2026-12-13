# Lesson 09 — WebGL Flexbox, 3D HTML & HTML-in-Canvas

Render real Flexbox layouts inside a 3D Three.js stage three complementary ways—pure WebGL meshes, projected 3D DOM (`<Html transform>`), and live HTML-in-Canvas WebGL textures deformed by custom GLSL shaders—while parsing idiomatic kebab-case R3F tags via a pure ClojureScript compiler pass (`discovery.hiccup`).

---

## Concepts (Zero Prior Rendering Knowledge Required)

- **WebGL Meshes vs. Projected DOM (`<Html transform>`):** WebGL rasterizes 3D triangles inside `<canvas>` with real extruded depth, lighting, and shadows. `@react-three/drei`'s `<Html transform>` projects a real HTML + CSS Flexbox subtree directly over `<canvas>` using CSS `matrix3d()` transforms.
- **HTML-in-Canvas (`<canvas layoutsubtree>` + `gl.texElementImage2D()`):** Experimental Chromium `canvas-html` APIs (Chrome 157+) allow DOM subtrees attached inside `<canvas layoutsubtree>` to upload directly into WebGL textures via `gl.texElementImage2D()`, uniting real CSS layout with custom WebGL `ShaderMaterial` effects.
- **Progressive SVG `<foreignObject>` Fallback:** Because `canvas-html` is only available in one engine today, `l09_html_in_canvas` paints an instant Canvas2D preview and loads a self-contained XHTML-inside-SVG `<foreignObject>` data URI (zero external URLs/fonts) into a linear `NoColorSpace` `THREE.CanvasTexture` for cross-browser `ShaderMaterial` rendering.
- **Flexbox Axes & Y-Up Flip (`data/box-3d-coords`):** `flex-direction` sets the main axis (`row` vs. `column`). Items resolve `flex-basis`, `flex-grow`, and overflow `flex-shrink` first; then `justify-content` and `align-items` distribute slack while `box-3d-coords` converts Y-down CSS coordinates to Y-up Three.js space.
- **Kebab-Case Hiccup Parser (`discovery.hiccup`):** `hiccup/normalize-r3f-tree` transforms `:box-geometry` -> `:boxGeometry` before React mounts while leaving HTML/Reagent tags untouched.

---

## 1. Understand the Problem

```text
+-----------------------------------------------------------------------------+
|  3D FLEXBOX RENDERING MODES  (1.0 world unit = 100 CSS px at distFactor 4)  |
|                                                                             |
|  [A] :compare / :webgl / :html         [B] :html-in-canvas (WebGL Texture)  |
|  +---------------+ +---------------+   +----------------------------------+ |
|  | PURE WEBGL    | | 3D <Html> CSS |   | DOM Flexbox / SVG <foreignObj>   | |
|  | [box]  [box]  | | <btn>  <btn>  |   |   -> CanvasTexture (NoColorSpc)  | |
|  | Real 3D Depth | | Real DOM Taps |   |   -> ShaderMaterial Wave + Spec  | |
|  +---------------+ +---------------+   +----------------------------------+ |
+-----------------------------------------------------------------------------+
```

- **Unknown:** How can one immutable ClojureScript Flexbox spec drive native WebGL geometry, projected DOM `<Html>`, and a shader-deformed HTML-in-Canvas WebGL texture safely across all browsers?
- **Given:** Container dimensions (`3.4 × 2.6` world units = `340px × 260px`), padding `0.20` (`20px`), flex options (`direction`, `justify`, `align`, `gap`, `preset`), `card-depth`, `tilt-deg`, and `:flex/render-mode` (`:compare`, `:webgl`, `:html`, `:html-in-canvas`).
- **Condition:** Every computed box remains inside bounds with zero overlap; SVG `<foreignObject>` contains zero external URLs/fonts and probes a staging canvas before drawing so WebGL never taints; uniform keys update via `applied-science.js-interop` for Closure `:advanced` safety; all textures/materials dispose via `r3f/use-dispose!`.

---

## 2. Devise a Plan

1. **Pure Flexbox Layout & SVG Serializer (`discovery.lessons.data.l09-webgl-flex`):** Compute pure 3D box coordinates (`compute-flex-layout`), invariants (`check-layout-invariants`), pixel-matched `:flex/html-board`, self-contained `html-in-canvas-svg-str` (`escape-xml`), and pure GLSL shaders (`hic-vertex-glsl` + `hic-fragment-glsl`).
2. **Pure Kebab-Case Tag Normalizer (`discovery.hiccup`):** Convert Three.js element keywords (`-geometry`, `-material`, `-light`, `-helper`, `-mesh`) to camelCase while skipping HTML class shortcuts (`:div.flex3d-card`).
3. **HTML-in-Canvas Board (`discovery.lessons.scenes.l09-html-in-canvas`):** Feature-detect `gl.texElementImage2D` (`native-tex-element?`), upload a `<canvas layoutsubtree>` Flexbox child when supported, and run the safe `680×520` Canvas2D + SVG `<foreignObject>` progressive fallback feeding `uMap`, `uTime`, and `uRipple` into `THREE.ShaderMaterial`.

---

## 3. Carry Out the Plan

```clojure
;; Native HTML-in-Canvas feature detection + progressive fallback:
(defn- native-tex-element? [gl]
  (let [ctx (or (gl-context gl) gl)]
    (boolean (and ctx (fn? (j/get ctx :texElementImage2D))))))

;; Keep CanvasTexture in default linear NoColorSpace so raw GLSL
;; texture2D(uMap, vUv) preserves exact CSS colors without darkening:
(THREE/ShaderMaterial.
 #js {:vertexShader data/hic-vertex-glsl
      :fragmentShader data/hic-fragment-glsl
      :uniforms (js-obj "uMap" (js-obj "value" tex)
                        "uTime" (js-obj "value" 0.0)
                        "uRipple" (js-obj "value" (double ripple-amp)))})
```

- **Never taint WebGL:** Self-contained `data:image/svg+xml` `<foreignObject>` markup omits all external URLs/fonts and is drawn onto an offscreen staging canvas checked with `.getImageData` inside `try/catch` before copying onto the WebGL texture's canvas.
- **Keep `CanvasTexture` linear (`NoColorSpace`)** when feeding a custom `ShaderMaterial` so `texture2D(uMap, vUv)` does not double-darken CSS colors.
- **Avoid `:occlude "blending"`** on `r3f/html` inside interactive `OrbitControls`, and always pass `:distance-factor 4` so `100px = 1.0` world unit.

---

## 4. Look Back & Extend

- **Modern Web Guidance Volatile-Feature Status (`canvas-html`):** `Modern Web Guidance` classifies `canvas-html` (`<canvas layoutsubtree>` + `gl.texElementImage2D()`) as a **volatile single-engine experimental feature** gated behind explicit opt-in (`npx modern-web-guidance@latest set-allow-volatile-features`). Because Chromium's `canvas-html` API is still evolving and absent from Safari/Firefox, always gate native `texElementImage2D()` behind runtime feature detection and pair it with a standard cross-browser fallback.
- **Four Ways to Combine HTML/Flexbox and WebGL:**
  1. **Chromium HTML-in-Canvas (`<canvas layoutsubtree>` + `gl.texElementImage2D()`):** Zero-copy DOM-to-WebGL texture with shader deformation (experimental single-engine today).
  2. **SVG `<foreignObject>` -> `CanvasTexture` + `ShaderMaterial`:** Progressive cross-browser bridge rendering real CSS Flexbox into a shader-animated WebGL plane without tainting.
  3. **Pure WebGL Flexbox (`@react-three/uikit` / CLJS solver):** Full 3D extrusion, PBR shadows, and WebXR compatibility across every browser.
  4. **Projected CSS Flexbox (`@react-three/drei <Html>`):** Native `<button>` clicks, accessibility, and crisp DOM typography over the WebGL stage.

### Exercises (Try Clicking "Show Answer & Live Result" in the Studio!)

1. **Activate Hero 2:1:1 flex-grow split:** Switch `:flex/preset` to `:hero-split` so `Primary 2×`, `Metrics 1×`, and `Feed 1×` distribute free slack proportionally (`2:1:1`) in both WebGL and CSS Flexbox.
2. **Extruded 3D depth with grazing rim light:** Tilt both boards `28°`, raise `card-depth` to `0.36u` in `:column :space-evenly` mode, and turn on the amber grazing `:point-light` to compare true 3D depth against the flat projected `<Html>` plane.
3. **Render HTML Flexbox inside a WebGL Shader (`:l09-ex3-html-in-canvas`):** Switch `:flex/render-mode` to `:html-in-canvas` (`:hero-split`, `18°` tilt) to render live CSS Flexbox into a WebGL `ShaderMaterial` (`uMap`, `uTime`, `uRipple`) with normal-Z wave ripple and glass specular sweep.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **WebGL Meshes vs. `<Html>` vs. HTML-in-Canvas:** Compare extruded 3D WebGL UI meshes, projected Drei `<Html transform>` DOM panels, and shader-sampled textures.
- **1D Flexbox Solving & Y-Up Conversion:** Compute `flex-basis`, `flex-grow`/`shrink`, `justify-content`, `align-items`, and CSS-to-Three.js Y-up coordinates purely.
- **Kebab-Case Hiccup Normalization:** Normalize Clojure kebab-case tags (`:box-geometry`) into R3F camelCase while preserving DOM/Reagent keywords.
- **Progressive HTML-in-Canvas & Security:** Feature-detect volatile `gl.texElementImage2D()` and fall back safely to untainted SVG `<foreignObject>` + `ShaderMaterial`.
