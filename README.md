# CLJS × Three.js Discovery Studio

An interactive **ClojureScript + React Three Fiber + Three.js (`r170`) + Cosmograph (`cosmos.gl`)** learning studio featuring fifteen progressive 3D and WebGL graph lessons—combining **George Pólya's problem-solving framework** with **Rich Hickey's value-oriented design philosophy**.

> **Live Demo:** [Live Studio on GitHub Pages](https://davidpham87.github.io/cljs-threejs-discovery/)

---

## New to 3D Rendering? The 60-Second Film-Studio Mental Model

**Rendering** turns 3D math, shapes, and lights into a flat 2D picture inside an HTML `<canvas>` using your GPU via **WebGL**. Think of Three.js as a virtual film studio with five core pieces:

```text
+-----------------------------------------------------------------------------+
|  SCENE (3D Stage: Right-Handed Y-Up Space, Origin [0 0 0])                  |
|                                                                             |
|    * LIGHT (Studio Lamps)          [ MESH = GEOMETRY  +  MATERIAL ]         |
|      Shines rays onto faces          (triangle skeleton)  (surface paint)   |
|              \                                  /                           |
|               v                                v                            |
|             +-----------------------------------+                           |
|             |   CAMERA  (position + target)     | <-- FOV cone (lens angle) |
|             +-----------------------------------+                           |
|                               |                                             |
|                               v  ~60 FPS via WebGL / GPU                    |
|             +-----------------------------------+                           |
|             | RENDERER -> 2D Pixels on <canvas> |                           |
|             +-----------------------------------+                           |
+-----------------------------------------------------------------------------+
```

- **Scene** — The 3D stage holding every object and light (`+X` right, `+Y` up, `+Z` toward you).
- **Camera** — Your virtual eye and lens (`position`, `target` look-at point, and `FOV` field-of-view cone).
- **Mesh** — A visible 3D object built from **Geometry** (3D triangle skeleton) + **Material** (surface skin/paint).
- **Light** — Studio lamps; without light, physically shaded surfaces (`meshStandardMaterial`) render pitch black!
- **Renderer** — The GPU camera crew painting 2D pixels onto `<canvas>` ~60 times per second (`~60 FPS`).

---

## Inspiration & Design Philosophy

### Standing on `tcoppex/cljs-r3f-projects`
This studio was inspired by [`tcoppex/cljs-r3f-projects`](https://github.com/tcoppex/cljs-r3f-projects), which demonstrated how gracefully Reagent Hiccup expresses declarative Three.js scene graphs via React Three Fiber. Building on that foundation for modern **Three.js `0.170.0`**, **React `18`**, and **shadow-cljs `3.6.0`**, this project resolves classic CLJS × R3F pitfalls explicitly:

- **One persistent WebGL stage** instead of tearing down `<Canvas>` contexts between examples.
- **Zero-allocation 60fps frame loops** via `useRef` + `discovery.r3f` mutators (no `setState` inside `useFrame`, no per-frame `THREE.Color.` or Clojure vector allocations).
- **Explicit Three.js `r170` host semantics**: `:decay 0` on studio point/spot lights, `THREE/SRGBColorSpace` on procedural textures, and string-key shadow piercing (`"shadow-mapSize-width"`) so Reagent never camelCases nested R3F props.
- **100% procedural & open-data scenes**: custom `THREE.LatheGeometry`, `THREE.ExtrudeGeometry` Gaussian KDE ridges & Tukey boxplots, single-draw-call `[:instancedMesh]` and `1e6` GPU `Points`, Natural Earth TopoJSON borders, Vega-Lite-3D Gapminder marks, a real `10,097`-node `google/embeddinggemma-2` 3D graph, and a live **`@cosmograph/cosmos`** 2D/3D GPU force-directed graph stage.

### Why Rich Hickey's Principles Elevate CLJS + Three.js
1. **Decomplect What, When, and Where:** Pure ClojureScript modules (`discovery.math`, `discovery.state`, `discovery.hiccup`, `discovery.topojson`, `discovery.vegalite3d`, `discovery.distributions`, `discovery.aggregation`, `discovery.aggregation-scale`, `discovery.graph`, `discovery.cosmograph-spec`, `discovery.lessons.data.*`) contain **zero** Three.js, React, Reagent, `@cosmograph/cosmos`, or DOM imports. Every scene specification is an immutable, inspectable EDN value testable under Node.js before WebGL mounts.
2. **The Epochal Time Model:** Discrete user intent (`!db` studio parameters, pause state, tile selection) lives in immutable state transitions; continuous 60–120 fps rendering runs inside `useFrame` over `useRef` handles with zero VDOM churn.
3. **Honest Host Interop:** Mutable Three.js calls (`set-position!`, `set-rotation!`, `apply-instance!`, `use-dispose!`) and `@cosmograph/cosmos` lifecycle calls stay confined to thin boundary modules (`src/discovery/r3f.cljs` and `src/discovery/lessons/scenes/l14_cosmograph.cljs`).

### George Pólya's 4-Stage Pedagogy
Every lesson—both in the studio's **Pólya Guide** tab and in the companion `lessons/*.md` notes—follows George Pólya's *How to Solve It* progression:

1. **Understand the Problem** — Unknown, Given, Condition, and an ASCII coordinate/architecture diagram.
2. **Devise a Plan** — Separating pure EDN data models from the R3F/WebGL2 scene graph.
3. **Carry Out the Plan** — Concise syntax-highlighted ClojureScript, EDN, and GLSL code alongside host interop notes.
4. **Look Back & Extend** — Rich Hickey design reflection, `tcoppex` comparison, interactive **"Show Answer & Live Result"** exercises, and an end-of-lesson **What You Should Know** mastery checklist for every lesson (`01–15`).

---

## 15-Lesson Curriculum

| # | Lesson ID | Title | Level | Core Concept & Companion Guide |
|---|-----------|-------|-------|--------------------------------|
| 01 | `:01-minimal-stage` | The Minimal Stage: Scene, Camera, Light & Mesh | Foundation | Scene, Camera/FOV, Y-up coordinates, Ambient vs. Directional lights · [01-minimal-stage.md](lessons/01-minimal-stage.md) |
| 02 | `:02-transforms-hierarchy` | Transforms & Scene Graph Hierarchy | Foundation | Nested `[:group]` coordinate frames in a Solar Orrery · [02-transforms-and-hierarchy.md](lessons/02-transforms-and-hierarchy.md) |
| 03 | `:03-time-and-motion` | Time & Motion: The Frame Loop vs. React State | Foundation | Epochal Time Model, `useFrame` + `useRef` pendulum wave · [03-time-and-motion.md](lessons/03-time-and-motion.md) |
| 04 | `:04-lighting-pbr` | Light, Shadow & PBR Materials | Intermediate | `roughness`/`metalness`, `spherical->cartesian`, string-key shadows · [04-lighting-shadows-pbr.md](lessons/04-lighting-shadows-pbr.md) |
| 05 | `:05-interaction-damping` | Raycasting, Interaction & Damped Motion | Intermediate | `.stopPropagation` raycasting + `math/damp` easing · [05-interaction-and-damping.md](lessons/05-interaction-and-damping.md) |
| 06 | `:06-data-artefact` | Data-Driven 3D Artefacts: Composing Worlds from Values | Intermediate | Pure EDN Brutalist Spiral Tower + tiny Hiccup interpreter · [06-data-driven-artefacts.md](lessons/06-data-driven-artefacts.md) |
| 07 | `:07-procedural-instancing` | Procedural Geometry & Instanced Rendering | Advanced | `THREE.LatheGeometry`, 1-draw-call `[:instancedMesh]`, `.dispose()` · [07-procedural-geometry-instancing.md](lessons/07-procedural-geometry-instancing.md) |
| 08 | `:08-cyber-pavilion` | Capstone: The Neon Cyber-Pavilion | Capstone | `car-show` homage: generalized tunnel, scrolling `CanvasTexture`, dual spots · [08-cyber-pavilion-capstone.md](lessons/08-cyber-pavilion-capstone.md) |
| 09 | `:09-webgl-flex-html` | WebGL Flexbox & 3D HTML Layout | Extension | Pure CLJS Flexbox meshes vs. 3D `<Html>` CSS Flexbox + kebab Hiccup parser · [09-webgl-flex-and-html.md](lessons/09-webgl-flex-and-html.md) |
| 10 | `:10-textures-shaders-globe` | Textures, Shaders & The Living Globe | Extension | TopoJSON Earth borders & continents, multi-map PBR UV textures + 4 custom GLSL shaders · [10-textures-shaders-globe.md](lessons/10-textures-shaders-globe.md) |
| 11 | `:11-dataviz-vega-gapminder` | 3D Data Visualization: Vega-Lite & Gapminder | Extension | Pure CLJS Vega-Lite-3D grammar, log/cbrt scales, 1952–2024 trails, drop-stems & tooltips · [11-dataviz-vega-gapminder.md](lessons/11-dataviz-vega-gapminder.md) |
| 12 | `:12-stat-distributions` | Statistical Distributions: Density, Histogram & Box Plots | Extension | Gaussian KDE ridges, histograms, Tukey `1.5*IQR` boxplots, `1x2`/`2x2` facets & 60fps transitions · [12-stat-distributions.md](lessons/12-stat-distributions.md) |
| 13 | `:13-unit-aggregation` | Unit Aggregation: Stacked Tokens & Adaptive Facets | Extension | Stacked vs. center-max radial color clusters + `4k`/`1e6` WebGL point-cloud shaders · [13-unit-aggregation.md](lessons/13-unit-aggregation.md) |
| 14 | `:14-graph-embeddinggemma2` | 3D Graph: EmbeddingGemma 2 (O(10k)) | Extension | `10,097`-node `26,000`-edge `google/embeddinggemma-2` Manifold/PCA/Sphere + 3D Bézier & Holten bundled arcs · [14-graph-embeddinggemma2.md](lessons/14-graph-embeddinggemma2.md) |
| 15 | `:15-cosmograph-gpu-graph` | Cosmograph & cosmos.gl: GPU Force-Directed Graphs | Extension | `@cosmograph/cosmos` 2D/3D GPU physics, orbit camera, sphere shading, clustering, collision & rational conic Bézier arcs · [15-cosmograph-gpu-graph.md](lessons/15-cosmograph-gpu-graph.md) |

---

## Quickstart

Requires **Node.js** (18+) and **Java** (JDK 11+ for `shadow-cljs`).

```bash
# 1. Install JS dependencies (React 18, Three.js r170, R3F, Drei OrbitControls, shadow-cljs)
npm install

# 2. Start live development server & hot-reload watcher (http://localhost:8080)
npm run watch

# 3. Run pure ClojureScript Node unit tests (math, state, lesson data generators)
npm test

# 4. Build development bundle
npm run compile

# 5. Build optimized :advanced production bundle
npm run release
```

---

## Repository Map

```text
.
├── package.json                 # Scripts & JS deps (Three r170, R3F, @cosmograph/cosmos)
├── shadow-cljs.edn              # :app (:browser) and :test (:node-test) builds
├── public/
│   ├── index.html               # Studio HTML shell
│   ├── css/styles.css           # Light/dark CSS Grid layout, controls & .viz3d-tooltip
│   └── data/
│       ├── countries-110m.json  # Natural Earth 110m TopoJSON borders & land topology
│       └── embeddinggemma2_lotte_10k.* # Real google/embeddinggemma-2 10k EG2G graph + meta
├── lessons/
│   ├── 01-minimal-stage.md      # Pólya guides 01–15 (companion Markdown notes)
│   └── ...                      # ... through 15-cosmograph-gpu-graph.md
├── src/discovery/
│   ├── core.cljs                # Root Reagent mount, hash & motion-reduce sync
│   ├── catalog.cljs             # Core 1–8 lesson registry & legacy hash aliases
│   ├── catalog_extensions.cljs  # Extension lesson descriptors (09–15)
│   ├── catalog_stat.cljs        # Lesson 12 Statistical Distributions descriptor
│   ├── bezier.cljs              # Pure CLJS 3D Quadratic/Cubic/Bundled & conic Béziers
│   ├── hiccup.cljs              # Pure kebab-case Hiccup-to-R3F tag normalizer
│   ├── math.cljs                # Pure math: clamp, lerp, damp, spherical, hsl
│   ├── state.cljs               # Pure studio state transitions & hash parser
│   ├── topojson.cljs            # Pure CLJS TopoJSON delta-arc & sphere XYZ decoder
│   ├── vegalite3d.cljs          # Pure CLJS Vega-Lite-3D grammar & scale compiler
│   ├── distributions.cljs       # Pure CLJS KDE, quantile, Tukey boxplot & hist compiler
│   ├── distributions_facet.cljs # Pure CLJS 1x2/2x2 small-multiple & epoch compiler
│   ├── aggregation.cljs         # Pure CLJS unit stacking & radial color dispersion
│   ├── aggregation_scale.cljs   # Pure CLJS Hamilton buckets for 4k / 1e6 point clouds
│   ├── graph.cljs               # Pure CLJS 3D graph engine, force layout & EG2G codec
│   ├── cosmograph_spec.cljs     # Pure CLJS Cosmograph config, 2D/3D space & invariant compiler
│   ├── syntax.cljs              # Pure CLJS/EDN/GLSL syntax tokenizer
│   ├── r3f.cljs                 # Thin R3F boundary (use-dispose!, Html, mutators)
│   ├── ui/
│   │   ├── code_view.cljs       # Syntax-colored Clojure/EDN/GLSL code viewer
│   │   ├── sidebar.cljs         # Accessible lesson navigation list + level pills
│   │   ├── stage.cljs           # Persistent [r3f/canvas] + :cosmos-gl DOM host
│   │   ├── controls.cljs        # Data-driven parameter controls renderer
│   │   └── guide_panel.cljs     # ARIA tabs: Pólya Guide + outcomes, Controls, EDN
│   └── lessons/
│       ├── guides.cljs          # Core Pólya guide maps (01–08)
│       ├── guides_extensions.cljs # Extension Pólya guide maps (09–15)
│       ├── outcomes.cljs        # End-of-lesson mastery outcomes (01–15)
│       ├── solutions.cljs       # Core CLJS exercise answers & live presets
│       ├── solutions_stat.cljs  # Lesson 12 exercise solutions
│       ├── solutions_extensions.cljs # Extension exercise solutions (09–11, 13)
│       ├── solutions_graph.cljs # Exercise solutions for Lessons 14 & 15
│       ├── data/l01..l14,stat   # Pure CLJS models + shaders + statistical datasets
│       └── scenes/l01..l14,stat # Declarative R3F + shaders + @cosmograph/cosmos stage
└── test/discovery/
    ├── core_test.cljs           # Unit tests for discovery.math & state
    ├── lessons_early_test.cljs  # Unit tests for pure lesson data 01–04
    ├── lessons_advanced_test.cljs # Unit tests for pure lesson data 05–08
    ├── hiccup_and_flex_test.cljs  # Property & unit tests for hiccup + l09
    ├── textures_shaders_test.cljs # Property & unit tests for TopoJSON + l10 globe
    ├── dataviz_vega_test.cljs   # Property & unit tests for vegalite3d + l11 Gapminder
    ├── stat_distributions_test.cljs # PBT & unit tests for Lesson 12 distributions
    ├── unit_aggregation_test.cljs # PBT & scale tests for aggregation + l13 (1e6)
    ├── graph_embeddings_test.cljs # PBT & codec tests for graph + l14 EmbeddingGemma 2
    ├── cosmograph_test.cljs     # PBT & buffer tests for Lesson 15 Cosmograph
    └── syntax_and_outcomes_test.cljs # Property & unit tests for tokenizer + outcomes
```
