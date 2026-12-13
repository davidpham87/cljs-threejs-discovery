# Lesson 01: The Minimal Stage — Scene, Camera, Light & Mesh

- **Lesson ID:** `:01-minimal-stage`
- **Level:** Foundation
- **Namespaces:** `discovery.lessons.data.l01-stage` · `discovery.lessons.scenes.l01-stage`
- **Camera:** `{:position [3.4 2.6 4.2] :fov 45}` -> target `[0 0.4 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:stage/shape` | Choice | `:octahedron` | `:box`, `:octahedron`, `:torus-knot`, `:dodecahedron` |
| `:stage/size` | Range | `1.2` | `0.5` – `2.2` (step `0.1`) |
| `:stage/wireframe?` | Toggle | `false` | `true` / `false` |
| `:stage/show-axes?` | Toggle | `true` | `true` / `false` |
| `:stage/color` | Choice | `"#ff7a59"` | `"#ff7a59"`, `"#38bdf8"`, `"#a78bfa"`, `"#34d399"` |
| `:stage/fov` | Range | `45°` | `25°` – `85°` (step `5°`) |
| `:stage/light-mode` | Choice | `:studio` | `:studio`, `:ambient-only`, `:lights-off`, `:rim-only` |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **Rendering & WebGL:** **Rendering** turns 3D math, triangle meshes, and lights into a flat 2D picture inside an HTML `<canvas>` using your GPU via **WebGL**.
- **Scene & Right-Handed Y-Up Coordinates:** The `Scene` holds every object and light around center origin `[0 0 0]`. Toggle **Show XYZ Axes**: Red `+X` points right, Green `+Y` points up, and Blue `+Z` points out of the screen toward you.
- **Camera, FOV & Frustum:** A virtual eye at `position` (`[3.4 2.6 4.2]`) looking at `target` (`[0 0.4 0]`). **FOV** (Field of View) sets the vertical lens angle—drag **Camera FOV** between `25°` (telephoto zoom) and `85°` (wide-angle)—while `near` (`0.1`) and `far` (`100`) planes bound the viewing pyramid (*frustum*):

```text
  [Camera Eye] ===( near 0.1 )===>  25 deg narrow zoom  ...  85 deg wide lens
                 \----------------[ Subject Mesh ]----------------/ (far 100)
```

- **Mesh = Geometry + Material:** Every visible 3D object (`[:mesh]`) pairs a **Geometry** (3D vertices wired into triangles—toggle **Wireframe** to expose the skeleton!) with a **Material** (`meshStandardMaterial`, the surface skin deciding color and light bounce).
- **Lighting (Ambient vs. Directional):** Physically shaded `meshStandardMaterial` multiplies light by surface color (`0 light = pitch black`)! Try **Lighting Mode**: **`:lights-off`** removes all lamps (black silhouette), **`:ambient-only`** lights every face equally (flat 2D look), and **`:studio`** adds directional sun-like rays that reveal 3D faces and depth.

## 1. Understand the Problem

- **Unknown:** How do we turn plain ClojureScript values into a lit, interactive 3D stage with live camera-lens and lighting experiments—without imperative `new THREE.Scene()` boilerplate?
- **Given:** One persistent `[r3f/canvas]` with `OrbitControls` in `discovery.ui.stage`, camera `{:position [3.4 2.6 4.2] :fov 45}` aimed at `[0 0.4 0]`, and pure parameters (`:stage/shape`, `:stage/size`, `:stage/wireframe?`, `:stage/show-axes?`, `:stage/color`, `:stage/fov`, `:stage/light-mode`).
- **Condition:** Switching lessons or tweaking controls updates only the scene subtree (or `cam.fov` without snapping orbited camera coordinates), obeys right-handed Y-up coordinates, clamps invalid FOV/sizes safely, and stays inspectable as pure EDN.

```text
          +Y (Green, Up)
           |
           |    [Subject Mesh @ (0, center-y, 0)]
           |   / \        <-- Directional Key Light [4.5, 6.5, 4.0]
           |  /___\
          / \             Right-Handed Y-Up Frame:
         /   `--------> +X (Red, Right)
        v
      +Z (Blue, Toward Viewer)   Camera @ [3.4, 2.6, 4.2] -> [0, 0.4, 0]
   === Grid Helper @ y = -1.0 ===   Frustum: FOV 25°..85°, near 0.1, far 100
```

## 2. Devise a Plan

1. **Separate What from How:** Define `defaults`, `shape-geometries`, `valid-light-modes`, `lights-by-mode`, and `(scene-spec params)` as pure EDN in `discovery.lessons.data.l01-stage` with zero DOM or Three.js imports.
2. **Drive Lights & Geometry from Data:** In `discovery.lessons.scenes.l01-stage`, map `:stage/lights` cleanly (`0` lights for `:lights-off`, `1` for `:ambient-only`, `3` for `:studio`), plus `render-subject`, `render-helper-grid`, and optional `render-helper-axes`.
3. **Sync Camera FOV Without Resetting Orbit:** Pass `:stage/fov` into `discovery.ui.stage/camera-sync` (`apply-fov!`) to update `cam.fov` and call `(.updateProjectionMatrix ^js cam)` independently of lesson-reset effects.

## 3. Carry Out the Plan

```clojure
;; Pure geometry & lighting mode lookup in discovery.lessons.data.l01-stage
(def valid-light-modes #{:studio :ambient-only :lights-off})

(def ^:private lights-by-mode
  {:studio       [{:light/kind :ambient :light/intensity 0.65 :light/color "#e2e8f0"}
                  {:light/kind :directional :light/position [4.5 6.5 4.0]
                   :light/intensity 1.6 :light/color "#fff7ed"}
                  {:light/kind :directional :light/position [-4.0 2.5 -3.5]
                   :light/intensity 0.5 :light/color "#93c5fd"}]
   :ambient-only [{:light/kind :ambient :light/intensity 1.35 :light/color "#f1f5f9"}]
   :lights-off   []})

;; Declarative Hiccup renderer in discovery.lessons.scenes.l01-stage
(defn- render-subject [shape wireframe? color subject]
  (let [{:subject/keys [geometry geometry-args position rotation scale]} subject]
    ^{:key "subject"}
    [:mesh {:position position :rotation rotation :scale scale
            :cast-shadow true :receive-shadow true}
     ^{:key (name shape)} [geometry {:args geometry-args}]
     [:meshStandardMaterial {:color color :roughness 0.35
                             :metalness 0.25 :wireframe wireframe?}]]))

(defn scene [{:keys [params]}]
  (let [{:stage/keys [shape wireframe? color subject grid axes lights]}
        (data/scene-spec params)
        children (cond-> (into [] (keep-indexed render-light) lights)
                   true (conj (render-subject shape wireframe? color subject))
                   true (conj (render-helper-grid grid))
                   axes (conj (render-helper-axes axes)))]
    (into [:group] children)))

;; Camera FOV update in discovery.ui.stage (keeps orbited position intact)
(defn- apply-fov! [^js cam fov]
  (when (and cam (number? fov))
    (j/assoc! cam :fov fov)
    (.updateProjectionMatrix ^js cam)))
```

**Host Interop Note:** On native R3F tags (`:octahedronGeometry`, `:meshStandardMaterial`), Reagent converts prop maps and `:args` vectors to JavaScript props automatically. Tagging the geometry with `^{:key (name shape)}` ensures React replaces the Three.js geometry cleanly on shape switches, and calling `(.updateProjectionMatrix ^js cam)` in `discovery.ui.stage/apply-fov!` recomputes the camera projection matrix whenever `:stage/fov` moves.

## 4. Look Back & Extend

- **Rich Hickey Reflection:** Placing `[r3f/canvas]` once in `discovery.ui.stage` *decomplects* WebGL context ownership from lesson content. Every change to `:stage/light-mode`, `:stage/shape`, or `:stage/fov` becomes a pure data transition inspectable in the **EDN Inspector** tab before WebGL draws a frame.
- **Comparison with `tcoppex/cljs-r3f-projects`:** Many `tcoppex` examples mount a separate `<Canvas>` per widget and inline fixed lights inside Hiccup. Sharing one persistent Canvas and deriving `:stage/lights` from `lights-by-mode` lets beginners isolate ambient vs. directional shading effortlessly.
- **Hands-On Exercises:**
  1. **Add a fourth polyhedron** — Extend `shape-geometries` in `data/l01_stage.cljs` and `catalog.cljs` with `:dodecahedron -> {:geometry/type :dodecahedronGeometry :geometry/args [0.95 0]}`.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l01_stage.cljs`, add `:dodecahedron` to `shape-geometries`, and in `src/discovery/catalog.cljs`, append `{:value :dodecahedron :label "Dodecahedron"}` to `:stage/shape`. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to switch the stage live to a violet dodecahedron in WebGL.

     </details>
  2. **Add a rim-lit preset to `:stage/light-mode`** — Extend `valid-light-modes` in `data/l01_stage.cljs` with `:rim-only` (one `directionalLight` behind the mesh) and sweep `:stage/fov` between `25°` and `85°`.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l01_stage.cljs`, add `:rim-only` to `valid-light-modes` and `lights-by-mode` with a single back-directional light at `[-3.2 2.4 -5.2]`, and expose `{:value :rim-only :label "Rim Only"}` in `src/discovery/catalog.cljs`. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to inspect the backlit silhouette at `65°` FOV live in WebGL.

     </details>
  3. **Explore physical light decay** — Add a fill `:pointLight` first with `:decay 0` and then with `:decay 2` to observe Three.js `r170` inverse-square falloff.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l01_stage.cljs` and `src/discovery/lessons/scenes/l01_stage.cljs`, extend `render-light` with a `:point` branch passing `:decay` (`0` vs. `2`) and mount equidistant cyan (`:decay 0`) vs. amber (`:decay 2`) point lights. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to compare constant vs. $1/r^2$ attenuation side by side in WebGL.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **The 3D Rendering Pipeline:** Explain how Scene, Camera, Light, Mesh (Geometry + Material), and WebGL Renderer combine to paint each frame.
- **Right-Handed Y-Up Coordinates:** Locate objects along `+X` (right), `+Y` (up), and `+Z` (toward the viewer) around origin `[0 0 0]`.
- **Camera FOV & Projection Matrix:** Predict narrow telephoto (`25 deg`) vs. wide-angle (`85 deg`) lens distortion and sync `cam.fov` without resetting `OrbitControls`.
- **Data-Driven Hiccup in One Persistent Canvas:** Keep WebGL context alive across parameter changes while driving geometries and light modes from pure EDN.

---

> **Next:** [Lesson 02 — Transforms & Scene Graph Hierarchy](02-transforms-and-hierarchy.md)
