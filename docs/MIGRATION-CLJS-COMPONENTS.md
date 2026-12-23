# Migration Plan: deps.edn + Reagent 2 + cljs-components

Concrete, evidence-backed plan to move `cljs-threejs-discovery` from
standalone `shadow-cljs.edn` + Reagent `1.2.0` + React `18.3.1` to `deps.edn`
+ Reagent `2.0.1` + React `19.2.x` + `cljs-components` pinned at:

```text
33fa4673f4bcd115379ca55c252b0c8f7a37d14c
```

Status: **Plan only** (no edits to `src/`, `test/`, `shadow-cljs.edn`, or
`package.json`). Baseline `cljs-threejs-discovery` commit: `51dd5e5`.

---

## 1. Executive Summary

Good news from the source audit: `cljs-threejs-discovery` is much closer to
Reagent 2 than its `shadow-cljs.edn` suggests.

- `src/discovery/core.cljs:12,200-201` already uses `reagent.dom.client`
  (`create-root` + `rdom/render`), and all hook components use `[:f> ...]`.
- Zero occurrences of `reagent.dom/render`, `r/create-class`, or `r/with-let`
  exist anywhere in `src/` or `test/`.
- All 11 test namespaces in `test/discovery/` are pure Node tests with zero
  React, Reagent, or DOM imports.
- `shadow-cljs` is already `"3.6.0"` in both repositories.

The real migration work is **JS peer-dependency alignment** (React 19 forces
`@react-three/fiber` v8 -> v9 and `@react-three/drei` v9 -> v10), **explicit
consumer deps** (`cljs-components` puts Reagent/Re-frame in `:aliases :cljs`),
and **incremental UI adoption** using `:skin :unstyled :slot-mode :replace` so
the existing 1,764-line `public/css/styles.css` stays intact.

**Do NOT upgrade to `@react-three/fiber` v10.** R3F v10 defaults `<Canvas>`
to `WebGPURenderer`, breaks GLSL `ShaderMaterial` (used in Lessons 09, 10, 13,
and 14), and requires `three >= 0.185.0`. Stay on R3F `9.8.x` + drei `10.7.x`
with the existing `three` `0.170.0`.

---

## 2. Architecture: Current vs. Target Layering

```text
CURRENT (standalone shadow-cljs, React 18, bespoke UI)
+----------------------------------------------------------------------------+
| shadow-cljs.edn (:dependencies)   | package.json (React 18.3.1, R3F 8.18)  |
+----------------------------------------------------------------------------+
| discovery.core (r/atom, rdom/create-root, shell layout, hash, inert)       |
+------------------------+-----------------------+---------------------------+
| discovery.ui.*         | discovery.r3f         | scenes/l14_cosmograph     |
| - controls, sidebar    | - adapt-react-class   | - @cosmograph/cosmos      |
| - guide_panel, tabs    |   Canvas/Orbit/Html   |   imperative Graph()      |
| - code_view, overlay   | - use-dispose!        |                           |
+------------------------+-----------------------+---------------------------+
| Pure CLJS: math, state, syntax (:tok/kind), catalog, vegalite3d, graph,    |
|            distributions, aggregation, topojson, bezier, cosmograph_spec   |
+----------------------------------------------------------------------------+
```

```text
TARGET (deps.edn + Reagent 2 + React 19 + cljs-components, zero 3D leakage)
+----------------------------------------------------------------------------+
| deps.edn (malli, reagent 2.0.1, re-frame 1.4.7, js-interop, cljs-comp)     |
| shadow-cljs.edn (:deps true, builds :app & :test only)                     |
| package.json (react/react-dom ^19.2.0, r3f 9.8.2, drei 10.7.9, 3.js 0.170) |
+----------------------------------------------------------------------------+
| discovery.core (state atom, URL hash, reduced-motion, fullscreen inert)    |
+-----------------------------+----------------------------------------------+
| Thin UI Adapters            | 3D / GPU Host Boundary (stays local!)        |
| (skin :unstyled, :replace)  | - discovery.r3f (Canvas, Orbit, Html)        |
| - ui/controls -> cc.controls| - discovery.lessons.scenes.* (R3F + GLSL)    |
| - ui/sidebar  -> cc.sidebar | - scenes/l14_cosmograph (@cosmograph/cosmos) |
| - ui/tabs     -> cc.tabs    |                                              |
| - ui/code_view-> cc.code    |                                              |
| - ui/inspector-> cc.insp.   |                                              |
| - ui/overlay  -> cc.overlay |                                              |
| - shell       -> cc.layout/ |                                              |
|                  split_view |                                              |
+-----------------------------+----------------------------------------------+
| cljs-components (git pin 33fa467...) | Pure discovery.* data & specs       |
| Zero Three.js / R3F / Cosmos deps!   | + defmethod :glsl on cc.syntax      |
+--------------------------------------+-------------------------------------+
```

Key invariant: `cljs-components` remains 100% domain-agnostic (zero Three.js,
R3F, Drei, GLSL-core, or Cosmograph imports). Domain extensions (`:glsl`
syntax dialect, 3D stage host, lesson parameter maps) live exclusively in
`cljs-threejs-discovery`.

---

## 3. Audited Dependency Matrix

### 3.1 Clojure / ClojureScript (`deps.edn` + `shadow-cljs.edn`)

Current `cljs-threejs-discovery/shadow-cljs.edn:1-3` uses standalone
`:dependencies`. There is no `deps.edn` yet.

| Artifact | Current | Target | Location / Notes |
| --- | --- | --- | --- |
| `reagent/reagent` | `1.2.0` | `2.0.1` | `deps.edn` `:deps` (explicit) |
| `re-frame/re-frame` | none | `1.4.7` | `deps.edn` `:deps` (Phase 3)* |
| `metosin/malli` | none | `0.20.3` | Via `cljs-components` |
| `applied-science/js-interop` | `0.4.2` | `0.4.2` | Move to `deps.edn` |
| `cljs-components` | none | `33fa467` | Full SHA below (Phase 3) |
| `thheller/shadow-cljs` | npm `3.6` | npm `3.6` | Aligned; keep in npm |

\* **Transitive dependency trap**: `cljs-components/deps.edn:5-8` declares
`reagent/reagent "2.0.1"` and `re-frame/re-frame "1.4.7"` under
`:aliases {:cljs}`, NOT top-level `:deps`. Consumer `deps.edn` MUST declare
both explicitly. In `cljs-components`, 11 of 20 `ui/*.cljs` namespaces
require `re-frame.core`:

- Require `re-frame.core` (11): `card`, `controls`, `dialog`, `form`,
  `navigation`, `overlay`, `sidebar`, `split_view`, `table`, `tabs`,
  `text_input`.
- No `re-frame.core` (9): `alert`, `badge`, `button`, `code_input`,
  `code_view`, `data_display`, `inspector`, `layout`, `progress`.

Full git coordinate for Phase 3:

```clojure
io.github.davidpham87/cljs-components
{:git/url "https://github.com/davidpham87/cljs-components"
 :git/sha "33fa4673f4bcd115379ca55c252b0c8f7a37d14c"}
```

Target `shadow-cljs.edn` change (Phase 1): replace `:source-paths` and
`:dependencies` with `:deps {:aliases [:test]}` (or `:deps true` when paths
are in top-level `:paths`), moving `"src"` and `"test"` into `deps.edn`.

### 3.2 npm Dependencies (`package.json`)

Peer ranges verified directly with `npm view` on 2026-12-23:

| Package | Current | Target | Peer / Compatibility |
| --- | --- | --- | --- |
| `react` | `18.3.1` | `^19.2.0` | Matches `cljs-components` |
| `react-dom` | `18.3.1` | `^19.2.0` | Matches `cljs-components` |
| `create-react-class` | none | `^15.7.0` | `cljs-components` parity |
| `@react-three/fiber` | `8.18.0` | `9.8.2` | `react >=19 <19.4` |
| `@react-three/drei` | `9.122.0` | `10.7.9` | `react ^19`, `r3f ^9` |
| `three` | `0.170.0` | `0.170.0` | Meets `>=0.156`, `>=0.159` |
| `@cosmograph/cosmos` | `2.6.1` | `2.6.1` | Zero peer deps; latest |
| `shadow-cljs` (dev) | `3.6.0` | `3.6.0` | Matches `cljs-components` |

Verified peer incompatibilities that block partial upgrades:

- `@react-three/fiber@8.18.0` requires `react >=18 <19` (fails on React 19).
- `@react-three/drei@9.122.0` requires `react ^18`, `@react-three/fiber ^8`.
- `@react-three/fiber@9.8.2` requires `react >=19 <19.4`, `three >=0.156`.
  **Do not** bump React past `19.3.x` without checking R3F's ceiling.
- `@react-three/drei@10.7.9` requires `react ^19`, `three >=0.159`,
  `@react-three/fiber ^9.0.0`.
- `@cosmograph/cosmos@2.6.1` has zero peer dependencies (pure DOM/WebGL2).
- `three@0.170.0` does not need to move during this migration; latest is
  `0.188.0`, which can be evaluated separately after Reagent 2 lands.

---

## 4. File-by-File Breaking Change Audit

Every Reagent, React DOM, R3F, Drei, ref, and `useEffect` boundary in `src/`
and `test/` was inspected directly.

### 4.1 Core & Boundary Modules

- **`src/discovery/core.cljs:12,200-201`**: Already uses
  `reagent.dom.client/create-root` and `rdom/render`. Action: keep and
  re-test `mount-root` HMR and React 19 concurrent batching.
- **`src/discovery/core.cljs:41`**: Single `r/atom` (`!db`). Action: keep.
  Reagent 2.0.0 (#630) flushes ratom updates via `react-dom/flushSync`;
  verify smooth range-slider drags.
- **`src/discovery/core.cljs:58-65,154-158`**: `use-lesson-title!` and
  `use-fullscreen-inert!` (`react/useEffect`). Action: safe under StrictMode
  (cleanup resets `inert` and body class).
- **`src/discovery/core.cljs:183`**: `[:f> studio-app-view]`. Supported in
  Reagent 2.0.1; optional future refactor to `r/defc`.
- **`src/discovery/r3f.cljs:10-17`**: `r/adapt-react-class` wraps `Canvas`,
  `OrbitControls`, `Html`. Action: verify under Reagent 2.0.1 + React 19 +
  R3F 9.8.2 + drei 10.7.9.
- **`src/discovery/r3f.cljs:19-27`**: `use-dispose!` calls `.dispose` in
  `useEffect` cleanup. **StrictMode watch**: double-invoke disposes memoized
  GPU objects on simulated unmount; keep StrictMode off until verified.

### 4.2 UI Modules (`src/discovery/ui/*`)

- **`src/discovery/ui/stage.cljs:58`**: `r/as-element` for Canvas
  `:fallback`. Action: verify React 19 accepts returned element.
- **`src/discovery/ui/stage.cljs:65-75`**: `[r3f/canvas]` with `:shadows`,
  `:frameloop`, `[r3f/orbit-controls {:ref controls-ref}]`, and keyed
  `[scene-comp]`. Action: keep persistent stage outside remounting keys;
  verify `controls-ref` and camera sync under R3F 9.8.
- **`src/discovery/ui/stage.cljs:120-139`**: `use-fullscreen-bridge!` attaches
  listeners with cleanup. StrictMode-safe.
- **`src/discovery/ui/stage.cljs:146-153`**: `.stage-r3f-host` (`display:none`
  for Cosmos) + `.stage-cosmos-host`. Preserve mount topology in Phase 3.
- **`src/discovery/ui/controls.cljs:1-110`**: Range/toggle/choice renderer;
  zero React imports. Phase 3: adapt to `cc.ui.controls/controls-panel`
  (controlled `:controls/params` mode).
- **`src/discovery/ui/sidebar.cljs:1-26`**: `<ol>` nav with
  `aria-current="page"`; zero React imports. Phase 3: adapt to
  `cc.ui.sidebar`.
- **`src/discovery/ui/code_view.cljs:1-26`**: Maps `:tok/kind` to `.tok-*`
  spans. Phase 3: adapt to `cc.ui.code-view/code-pre` + CSS var mapping.
- **`src/discovery/ui/guide_panel.cljs:298-320`**: `react/useRef` tablist,
  `[:f> guide-panel-inner]`, bounded EDN pprint, controls tab. Phase 3: adopt
  `cc.ui.tabs`, `cc.ui.inspector/edn-inspector`, and `cc.ui.controls`.
- **`src/discovery/ui/fullscreen_overlay.cljs:1-152`**: Normal mini-actions +
  floating toolbar/drawer. Phase 3: adapt to
  `cc.ui.overlay/fullscreen-overlay` (reuses `controls-panel`).

### 4.3 Syntax Tokenizer Contract Drift

- **`src/discovery/syntax.cljs:54`**: Emits `{:tok/kind ... :tok/text ...}`
  with `:interop` and GLSL keywords (`vec2`, `vec3`, `uniform`, etc.).
- **`cljs-components.headless.syntax`**: Emits `{:tok/type ... :tok/text ...}`
  with open multimethods `normalize-format` (`syntax.cljc:45`) and
  `tokenize-format` (`syntax.cljc:93`); no built-in `:glsl` or `:interop`.
- **`test/discovery/syntax_and_outcomes_test.cljs`**: Asserts lossless
  round-trip on `discovery.syntax`. Phase 3: register `:glsl` via `defmethod`
  and keep a thin adapter so existing PBT invariants remain green.

### 4.4 Scene Modules (`src/discovery/lessons/scenes/*`)

14 of 15 lessons use `[:f> ...]` and raw `react/*` hooks (`l01_stage.cljs`
has zero): 175 `useMemo`/`useRef`/`useEffect`/`useState` calls in
`src/discovery/lessons/scenes/` (186 non-guide `src/`, 192 incl. guides),
plus 2 `createRef` sites.

- **`scenes/l03_motion.cljs:95-100`**: Callback ref returns
  `(aset (.-current pivot-refs) idx el)` (non-function, non-`undefined`).
  **Fix in Phase 2**: React 19 reserves callback ref returns for cleanup fns;
  wrap to return `nil`.
- **`scenes/l08_cyber_pavilion.cljs:175`**: `react/createRef` in `useMemo`
  vector. Valid in React 19; verify resize on `ring-count` change.
- **`scenes/l11_dataviz_gapminder.cljs:298`**: `react/createRef` in `useMemo`
  helper. Valid in React 19; verify under R3F 9.8.
- **`scenes/l09_webgl_flex.cljs:186-190`**: `[r3f/html {:transform true ...}]`
  with `r/as-element`. **High-value test**: verify drei 10.7 `Html` renders
  non-empty (may require `:portal` ref over Canvas).
- **`scenes/l11_dataviz_gapminder.cljs:248-250`**: `[r3f/html]` tooltip with
  `r/as-element`. Test hover/pin under drei 10.7 + React 19.2.
- **`scenes/l12_unit_aggregation.cljs:394-396`**: `[r3f/html]` tooltip with
  `r/as-element`. Test under drei 10.7 + React 19.2.
- **`scenes/l13_graph_embeddings.cljs:286-288`**: `[r3f/html]` tooltip with
  `r/as-element`. Test under drei 10.7 + React 19.2.
- **`scenes/stat_stage.cljs:168-171`**: `[r3f/html]` tooltip with
  `r/as-element`. Test under drei 10.7 + React 19.2.
- **`scenes/l09_html_in_canvas.cljs:150-158`**: `useEffect` uploads native
  DOM element / SVG fallback and removes `root`. Verify idempotence.
- **`scenes/l10_textures_shaders.cljs:256-268`**: Fetch `useEffect` with
  `cancelled?` atom cleanup. Safe; `THREE/SRGBColorSpace` is already set
  explicitly (R3F v9 removed auto-sRGB conversion).
- **`scenes/l13_graph_embeddings.cljs:40-46`**: Fetch checks
  `(= :idle (:status @remote-cache))`. Safe under StrictMode.
- **`scenes/l14_cosmograph.cljs:116-130`**: `use-mount-graph!` constructs
  `(Graph. el ...)` and calls `(.destroy g)` on cleanup. Verify no WebGL2
  context leak or stale `g.ready` rejection under React 19.
- **`scenes/l05_interaction.cljs:40-65,164-169`**: Sync `useEffect` hooks.
  Safe; re-verify raycast `.stopPropagation` under R3F 9.8.
- **`scenes/l07_procedural_instancing.cljs:107-115`**: `r3f/use-dispose!` +
  swarm upload. Verify VRAM cleanup & remount (`^{:key count}`).
- **`scenes/stat_geom.cljs:153-157`**: `useEffect` calls `(.dispose res)`.
  Same StrictMode watch as `r3f/use-dispose!`.
- **All 6 `r/as-element` sites** (`stage.cljs:58` + 5 `r3f/html` sites):
  smoke test under Reagent 2.0.1 + React 19.2.

### 4.5 Tests, Docs & CI

- **`test/discovery/*_test.cljs` (11 files)**: Pure Node CLJS tests; zero
  Reagent/React/DOM imports. Keep untouched in Phases 1-2; run `npm test`
  after every phase.
- **`README.md:92`**: Mentions "React 18" in Quickstart comment. Update to
  React 19 / Reagent 2 / `deps.edn` in Phase 2/3.
- **`.github/workflows/deploy-pages.yml:1-59`**: Missing `pull_request`
  trigger, `setup-clojure`, Maven/gitlibs cache, and Playwright smoke test.
  Uses `actions/checkout@v4`, `setup-java@v4`, `setup-node@v4`,
  `upload-pages-artifact@v3`, `deploy-pages@v4`.

---

## 5. Phased Rollout Plan

Each phase is a small, independently mergeable, rollback-safe PR.

### Phase 1: `deps.edn` Without Changing Runtime Versions

Goal: isolate build-tool migration from React/Reagent upgrades.

1. Add `deps.edn`:
   - `:paths ["src" "resources"]`
   - `:deps` with `reagent/reagent` `1.2.0` and
     `applied-science/js-interop` `0.4.2`
   - `:aliases {:test {:extra-paths ["test"]}}`
2. Update `shadow-cljs.edn`: replace `:source-paths` and `:dependencies`
   with `:deps {:aliases [:test]}`.
3. Update `.github/workflows/deploy-pages.yml` to install Clojure CLI
   (`DeLaGuardo/setup-clojure@13.8.0`) and cache `~/.m2/repository`,
   `~/.gitlibs`, `~/.deps.clj`, `.cpcache`.
4. Verify: `npm test && npm run release` produces equivalent bundle.

### Phase 2: Reagent 2.0.1 + React 19.2.x + R3F 9.8.2 + drei 10.7.9

Goal: upgrade the React/R3F stack with zero visual or API redesign.

1. `deps.edn`: bump `reagent/reagent` to `2.0.1`.
2. `package.json`:
   - `react` -> `^19.2.0`, `react-dom` -> `^19.2.0`
   - add `create-react-class` -> `^15.7.0`
   - `@react-three/fiber` -> `9.8.2`
   - `@react-three/drei` -> `10.7.9`
   - keep `three` `0.170.0`, `@cosmograph/cosmos` `2.6.1`, `shadow-cljs`
     `3.6.0`.
3. `src/discovery/lessons/scenes/l03_motion.cljs:95-100`: make ref callback
   return `nil` (avoid returning `el`).
4. Run `npm install`, `npm test`, `npm run compile`, `npm run release`.
5. Verify all 15 lessons in browser (especially `r3f/html` tooltips in
   Lessons 09, 11, 12, 13, 14, Lesson 10 GLSL/TopoJSON, Lesson 15 Cosmograph
   2D/3D toggle, and Canvas WebGL fallback).
6. If `r3f/html` renders empty under `fiber 9.8` + `drei 10.7` + React 19.2,
   add an overlay `<div ref=portal-ref>` inside `.stage-canvas-wrap`
   (`ui/stage.cljs:163`) and pass `:portal portal-ref`.
7. Update `README.md:92`.

### Phase 3: Incremental `cljs-components` Adoption

Goal: replace bespoke UI chrome with `cljs-components` primitives using
`:skin :unstyled :slot-mode :replace` so `public/css/styles.css` (1,764 lines,
`@layer reset, tokens, layout, components, utilities`) keeps full visual
control.

1. Add `cljs-components` (pinned at
   `33fa4673f4bcd115379ca55c252b0c8f7a37d14c`) AND explicit
   `re-frame/re-frame {:mvn/version "1.4.7"}` to `deps.edn`.
2. Adopt components in low-risk order (one PR or atomic commit each):
   - **3a. Controls**: `ui/controls.cljs` -> `cc.ui.controls/controls-panel`
     in controlled mode (`:controls/params` + `:on-change-param`).
   - **3b. Syntax & Code View**: register `:glsl` dialect via `defmethod` on
     `cc.headless.syntax/normalize-format` and `tokenize-format`; wrap
     `ui/code_view.cljs` around `cc.ui.code-view/code-pre` (keeping
     `discovery.syntax` tests green during transition).
   - **3c. Sidebar**: `ui/sidebar.cljs` -> `cc.ui.sidebar`.
   - **3d. Tabs & EDN Inspector**: `ui/guide_panel.cljs` -> `cc.ui.tabs` +
     `cc.ui.inspector/edn-inspector`.
   - **3e. Fullscreen Overlay**: `ui/fullscreen_overlay.cljs` ->
     `cc.ui.overlay/fullscreen-overlay` (reusing `controls-panel`).
   - **3f. Layout / Split View**: optional `cc.ui.layout` +
     `cc.ui.split-view` around `.studio-stage` and `.studio-panel`. Keep
     `[r3f/canvas]` persistently mounted (never remount on split resize).
3. Optional follow-up: opt into `:semantic-css` or `:tailwind-md3` skins once
   parity with `public/css/styles.css` is confirmed.

### Phase 4: CI Hardening & Playwright Smoke Suite

Goal: prevent regressions across React 19, R3F 9, Drei 10, and Cosmograph.

1. Add `pull_request` trigger to `.github/workflows/deploy-pages.yml` (gate
   Pages deploy job to `push` on `main` / `workflow_dispatch`, matching
   `cljs-components/.github/workflows/ci.yml:76-89`).
2. Add Playwright headless Chromium smoke script checking:
   - App mounts `#root` with zero console errors or React warnings.
   - All 15 lesson hash routes load without crashing.
   - `r3f/html` tooltips appear non-empty (Lessons 09, 11, 12, 13, 14).
   - Parameter slider/toggle updates EDN Inspector and scene.
   - Fullscreen enter/exit restores `inert` cleanly.
   - Keyboard nav works on sidebar and tabs (`ArrowRight`/`Home`/`End`).
   - Lesson 15 Cosmograph canvas mounts and destroys cleanly on switch.
3. Audit GitHub Action versions via `gh api` for Node 24 support before
   bumping (`checkout`, `setup-java`, `setup-node`, `upload-pages-artifact`,
   `deploy-pages`, `cache`).

---

## 6. Risk Table & Rollback Plan

- **Drei 10.7 `Html` empty commit** (Likelihood: Medium-High, Impact: High):
  Under R3F 9.8 + React 19.2, test all 5 `r3f/html` sites; pass explicit
  `:portal` overlay `div` ref inside `.stage-canvas-wrap`.
- **Accidental R3F v10 upgrade** (Likelihood: Low if pinned, Impact:
  Critical): Pin `@react-three/fiber` to `9.8.2` (not `latest`). R3F v10
  defaults to WebGPU and breaks GLSL `ShaderMaterial`.
- **React 19 `<19.4` peer ceiling** (Likelihood: Low, Impact: Medium): Keep
  `react`/`react-dom` on `^19.2.0`; verify with `npm ls` in CI.
- **Hidden `:cljs` alias deps** (Likelihood: High if missed, Impact: High):
  Declare both `reagent` `2.0.1` and `re-frame` `1.4.7` in consumer
  `deps.edn`.
- **StrictMode double-invoke** (Likelihood: Medium, Impact: High): Leave
  `<StrictMode>` off until GPU buffer disposal (`use-dispose!`, `stat_geom`)
  and `Graph()` destroy/recreate are verified.
- **Reagent 2 `flushSync` (#630)** (Likelihood: Low-Medium, Impact: Low):
  Profile range-slider drags on Lessons 12-14; debounce only if janky.
- **`l03_motion.cljs:99` ref return** (Likelihood: Certain warn, Impact:
  Low): Wrap `aset` in callback returning `nil`.
- **Syntax token key drift** (Likelihood: Certain, Impact: Medium): Register
  `:glsl` multimethod + adapter (`:tok/kind` vs `:tok/type`); keep PBT green.
- **CSS cascade collision** (Likelihood: Medium, Impact: Medium): Adopt
  `:skin :unstyled :slot-mode :replace` first; preserve `public/css/styles.css`.
- **Cold Maven HTTP 429 locally** (Likelihood: Known, Impact: Low): Verify
  full builds on GitHub Actions CI with `~/.m2` cache.

### Rollback Plan

- **Phase 1**: `git revert` the `deps.edn` / `shadow-cljs.edn` PR; restores
  standalone `shadow-cljs.edn` cleanly.
- **Phase 2**: `git revert` the Reagent 2 / React 19 / R3F 9 PR and run
  `npm ci` against restored `package-lock.json`; no data format changes.
- **Phase 3**: Each sub-step (`3a`-`3f`) swaps one `src/discovery/ui/*`
  adapter behind its existing props signature and `:skin :unstyled :replace`.
  Revert the single failing commit without touching `cljs-components` or 3D
  scenes.
- **Phase 4**: CI workflow and Playwright smoke tests are additive and can be
  rolled back independently.

---

## 7. Rich Hickey Simplicity Score (Target Boundary)

Assessment of the proposed target architecture across the 5 un-complected
dimensions (gate: `>= 80/100`):

- **State / Time Separation — 18 / 20**: Discrete app state stays in `!db`
  and pure `discovery.state`; 60fps mutation stays in `useFrame` + `useRef`.
  Minor note: `flushSync` coupling at the Reagent 2 boundary.
- **Data / Behavior Decoupling — 19 / 20**: Scene specs, controls specs,
  syntax tokens, and skin maps remain plain open maps; `:glsl` extends
  `cc.headless.syntax` via multimethod accretion.
- **I/O vs. Pure Logic Isolation — 18 / 20**: All 11 pure Node test suites
  stay untouched; fetches, `inert`, fullscreen, WebGL2, and `Graph()` live
  strictly at thin edges.
- **Mechanism vs. Policy — 18 / 20**: `cljs-components` provides UI
  mechanisms (`controls-panel`, `tabs`, `edn-inspector`, `overlay`);
  `discovery` supplies policy (`:skin :unstyled`, `:slot-mode :replace`, CSS,
  lesson specs).
- **Module Decoupling — 19 / 20**: **Zero** Three.js, R3F, Drei, or
  `@cosmograph/cosmos` leakage into `cljs-components`. Dependency arrow is
  strictly one-way (`discovery` -> `cljs-components`).
- **Total: 92 / 100 — PASS** (gate `>= 80/100`).

Potential braids avoided by this plan:

- Mixing `deps.edn` migration, React 19 upgrade, and CSS rewrite in one PR.
- Leaking GLSL keywords or 3D stage assumptions into `cljs-components`.
- Remounting `[r3f/canvas]` on tab or split-view state transitions.
