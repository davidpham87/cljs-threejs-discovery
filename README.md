# CLJS × Three.js Discovery Studio

An interactive **ClojureScript + React Three Fiber + Three.js (`r170`)** learning studio featuring nine progressive, 100% procedural 3D lessons—combining **George Pólya's problem-solving framework** with **Rich Hickey's value-oriented design philosophy**.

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
- **100% procedural scenes**: custom `THREE.LatheGeometry`, single-draw-call `[:instancedMesh]`, and offscreen `<canvas>` textures—zero external `.glb` or `.png` downloads.

### Why Rich Hickey's Principles Elevate CLJS + Three.js
1. **Decomplect What, When, and Where:** Pure ClojureScript modules (`discovery.math`, `discovery.state`, `discovery.hiccup`, `discovery.lessons.data.*`, `discovery.lessons.guides`, `discovery.lessons.solutions`) contain **zero** Three.js, React, Reagent, or DOM imports. Every 3D scene specification is an immutable, inspectable EDN value testable under Node.js before WebGL ever mounts.
2. **The Epochal Time Model:** Discrete user intent (`!db` studio parameters, pause state, tile selection) lives in immutable state transitions; continuous 60–120 fps rendering runs inside `useFrame` over `useRef` handles with zero VDOM churn.
3. **Honest Host Interop:** Mutable Three.js calls (`set-position!`, `set-rotation!`, `apply-instance!`, `use-dispose!`) are confined to the thin boundary in `src/discovery/r3f.cljs`—respecting WebGL object lifecycles without leaking JS mutation into domain logic.

### George Pólya's 4-Stage Pedagogy
Every lesson—both in the studio's **Pólya Guide** tab and in the companion `lessons/*.md` notes—follows George Pólya's *How to Solve It* progression:

1. **Understand the Problem** — Unknown, Given, Condition, and an ASCII coordinate/architecture diagram.
2. **Devise a Plan** — Separating pure EDN data models from the R3F scene graph.
3. **Carry Out the Plan** — Concise annotated ClojureScript code and host interop notes.
4. **Look Back & Extend** — Rich Hickey design reflection, `tcoppex` comparison, and hands-on exercises. Every exercise features an interactive **"Show Answer & Live Result"** button inside the studio's **Pólya Guide** tab to reveal the answer and render its live 3D solution immediately.

---

## 9-Lesson Curriculum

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
├── package.json                 # Scripts & JS deps (Three r170, R3F, React 18)
├── shadow-cljs.edn              # :app (:browser) and :test (:node-test) builds
├── public/
│   ├── index.html               # Studio HTML shell
│   └── css/styles.css           # Light/dark CSS Grid layout & controls
├── lessons/
│   ├── 01-minimal-stage.md      # Pólya guides 01–09 (companion Markdown notes)
│   └── ...                      # ... through 09-webgl-flex-and-html.md
├── src/discovery/
│   ├── core.cljs                # Root Reagent mount, hash & motion-reduce sync
│   ├── catalog.cljs             # 9-lesson registry (specs, controls, cameras)
│   ├── hiccup.cljs              # Pure kebab-case Hiccup-to-R3F tag normalizer
│   ├── math.cljs                # Pure math: clamp, lerp, damp, spherical, hsl
│   ├── state.cljs               # Pure studio state transitions & hash parser
│   ├── r3f.cljs                 # Thin R3F boundary (use-dispose!, Html, mutators)
│   ├── ui/
│   │   ├── sidebar.cljs         # Accessible lesson navigation list
│   │   ├── stage.cljs           # Single [r3f/canvas] + camera-sync + Orbit
│   │   ├── controls.cljs        # Data-driven parameter controls renderer
│   │   └── guide_panel.cljs     # ARIA tabs: Pólya Guide, Controls, EDN
│   └── lessons/
│       ├── guides.cljs          # Pure EDN Pólya guide maps for studio UI
│       ├── solutions.cljs       # Pure CLJS exercise answers & live presets
│       ├── data/l01..l09.cljs   # Pure CLJS geometry/kinematics/flex models
│       └── scenes/l01..l09.cljs # Declarative R3F Hiccup + useFrame scenes
└── test/discovery/
    ├── core_test.cljs           # Unit tests for discovery.math & state
    ├── lessons_early_test.cljs  # Unit tests for pure lesson data 01–04
    ├── lessons_advanced_test.cljs # Unit tests for pure lesson data 05–08
    └── hiccup_and_flex_test.cljs  # Property & unit tests for hiccup + l09
```
