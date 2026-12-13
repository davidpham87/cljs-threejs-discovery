# Lesson 06: Data-Driven 3D Artefacts — Composing Worlds from Values

- **Lesson ID:** `:06-data-artefact`
- **Level:** Intermediate
- **Namespaces:** `discovery.lessons.data.l06-data-artefact` · `discovery.lessons.scenes.l06-data-artefact`
- **Camera:** `{:position [6.2 5.2 7.2] :fov 45}` -> target `[0 2.2 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:tower/tiers` | Range | `8` | `3` – `14` (step `1`) |
| `:tower/twist-deg` | Range | `15` | `0` – `45` (step `1°`) |
| `:tower/radius` | Range | `2.0` | `1.2` – `3.0` (step `0.1`) |
| `:tower/columns` | Range | `4` | `3` – `8` (step `1`) |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **3D Primitives & Segments:** Built-in Three.js shapes (`cylinderGeometry`, `boxGeometry`, `torusGeometry`) are not true curves—the GPU builds every shape from flat triangles. Segment counts (like `n-cols` sides on each cylindrical floor slab or `18, 48` on the crown torus) trade visual smoothness against triangle budget.
- **Polar Circle Placement (`x = r·sin(θ)`, `z = r·cos(θ)` / `X–Z` Ring Math):** To space `K` perimeter columns evenly around a circle of radius `r`, divide `2π` radians by `K` and add each tier's twist angle (`θ`), projecting `(r, θ)` onto the horizontal `X–Z` floor plane (`cx = r·sin(θ)`, `cz = r·cos(θ)`) so `[0 θ 0]` aligns each column radially:

```text
          -Z (Back)
           |   * Column (r*sin(theta), y, r*cos(theta))
      *----+----*
      |  (0,y,0)  ---> +X (Right)   Each tier twists angle by +twist-deg
      *----+----*
           |
          +Z (Front)
```

- **Pure EDN Blueprints:** Describing every slab, column, and crown as an open EDN map decouples *what* the sculpture is from *how* Three.js builds meshes. You can inspect every part in the **EDN Inspector** tab and test invariants in Node.js before WebGL touches a single triangle.

## 1. Understand the Problem

- **Unknown:** How do we construct a complex multi-tier Brutalist Spiral Tower so its entire 3D geometry exists as a pure, inspectable Clojure value before WebGL or React ever runs?
- **Given:** `:tower/tiers` (3–14), `:tower/twist-deg` (0–45), `:tower/radius` (1.2–3.0), and `:tower/columns` (3–8).
- **Condition:** `discovery.lessons.data.l06-data-artefact/scene-spec` produces `{:tower/parts [...]}` containing open namespaced EDN part maps (`:part/id`, `:part/kind`, `:part/position`, `:part/rotation`, `:part/size`, `:part/color`, `:part/roughness`, `:part/metalness`), and the scene renders them via one tiny pure interpreter.

```text
  Params Map       Pure Generator          EDN Parts Vector       Interpreter
  ----------  -->  (tower-parts)    -->  [{:part/id :slab-0} --> (render-part)
  {:tiers 8}                              {:part/id :col-0-1}     [:mesh ...]
                                          {:part/id :crown}]
                                                 |
                                    EDN Inspector & Node cljs.test!
```

## 2. Devise a Plan

1. **Describe Every Part as an Open EDN Map:** Generate tapered cylindrical slabs, twisted perimeter columns, and a crowning halo torus as plain Clojure maps in `discovery.lessons.data.l06-data-artefact/tower-parts`.
2. **Test Structural Invariants in Node.js:** Verify part counts, heights, radial offsets, and colors via `cljs.test` with zero WebGL mocks.
3. **Interpret Values Eagerly in Hiccup:** Write `part->geometry` and `render-part` in `discovery.lessons.scenes.l06-data-artefact`, realizing children eagerly inside `tower-turntable` via `(into [:group {:ref group-ref}] (mapv render-part parts))`.

## 3. Carry Out the Plan

```clojure
;; Pure EDN value example produced by data/l06_data_artefact/tower-parts:
{:part/id        :col-3-1
 :part/kind      :column
 :part/tier      3
 :part/position  [0.904 2.03 -0.904]
 :part/rotation  [0.0 2.356 0.0]
 :part/size      [0.16 0.42 0.30]
 :part/color     "#80e03e"
 :part/roughness 0.32
 :part/metalness 0.72}

;; Tiny pure Hiccup interpreter in discovery.lessons.scenes.l06-data-artefact:
(defn part->geometry [{:part/keys [kind size]}]
  (case kind
    :slab   [:cylinderGeometry {:args size}]
    :column [:boxGeometry {:args size}]
    :crown  [:torusGeometry {:args size}]))

(defn render-part
  [{:part/keys [id kind position rotation color roughness metalness] :as part}]
  ^{:key id}
  [:mesh {:position position :rotation rotation
          :cast-shadow true :receive-shadow true}
   (part->geometry part)
   [:meshStandardMaterial
    {:color color :roughness roughness :metalness metalness
     :emissive (if (= kind :crown) color "#000000")
     :emissive-intensity (if (= kind :crown) 0.3 0.0)}]])

;; Eagerly realized turntable rotating around Y in useFrame:
(defn- tower-turntable [{:keys [paused? parts]}]
  (let [group-ref (react/useRef nil)
        elapsed-ref (react/useRef 0.0)]
    (r3f-lib/useFrame
     (fn [_state delta]
       (when (and (not paused?) (.-current group-ref))
         (let [t (+ (.-current elapsed-ref) (m/clamp delta 0.0 0.05))]
           (set! (.-current elapsed-ref) t)
           (r3f/set-rotation! (.-current group-ref) 0.0 (* 0.18 t) 0.0))))
     0)
    (into [:group {:ref group-ref}] (mapv render-part parts))))
```

**Host Interop Note:** Attach React keys as metadata (`^{:key id} [:mesh ...]`) rather than inside props maps, and realize repeated elements eagerly with `mapv` inside `(into [:group {:ref group-ref}] ...)`—never pass bare lazy `map`/`for` seqs to Reagent. Open the studio's **EDN Inspector** tab to inspect the live generated `:tower/parts` vector!

## 4. Look Back & Extend

- **Rich Hickey Reflection:** In *The Value of Values*, Rich advocates treating structured information as immutable values rather than hidden mutable objects. Because our Brutalist Tower is plain EDN data first, you can inspect, diff, filter, serialize, and test it independently of Three.js.
- **Comparison with `tcoppex/cljs-r3f-projects`:** Most R3F demos generate meshes directly inside nested Hiccup `for` loops, coupling geometry math to React rendering. Splitting `scene-spec` from `render-part` turns scene construction into a clean, composable data pipeline.
- **Try It Live:** Set **Perimeter Columns** to `3`, then `8`, and inspect `:slab-0`'s `:part/size` radial-segments argument switching the floor slab from a triangle to an octagon.
- **Hands-On Exercises:**
  1. **Add architectural fins** — Emit a `:fin` part kind in `tower-parts` protruding radially between alternating tiers, and add a `:fin` branch to `part->geometry`.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l06_data_artefact.cljs`, emit `:part/kind :fin` radial boxes on even tiers inside `tower-parts`, and in `src/discovery/lessons/scenes/l06_data_artefact.cljs`, add `:fin [:boxGeometry {:args size}]` to `part->geometry`. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to render the amber fins live in WebGL and inspect them in **EDN Inspector**.

     </details>
  2. **Pure structural invariant** — Write a pure ClojureScript predicate checking that every `:slab` part's Y coordinate strictly increases with `:part/tier`.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l06_data_artefact.cljs`, implement `slabs-strictly-ascending?` and `slab-invariant-report`, and highlight verified slabs in `src/discovery/lessons/scenes/l06_data_artefact.cljs` (`:emissive "#10b981"`). Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to verify the emerald slabs in WebGL and view the live invariant report.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Parametric Primitives & Polygon Budgets:** Combine cylinder, box, and torus primitives with tuned radial segments for balanced silhouette quality.
- **Polar Coordinates & Helical Stacking:** Distribute columns symmetrically around `2*pi` radii and apply progressive per-tier yaw twists.
- **Data-First World Blueprints:** Represent an entire multi-part 3D sculpture as open namespaced EDN testable in Node before WebGL mounts.
- **Eager Hiccup Realization & Keying:** Translate pure part maps via a minimal interpreter using `mapv` and `^{:key id}` without lazy-seq bugs.

---

> **Previous:** [Lesson 05 — Raycasting, Interaction & Damped Motion](05-interaction-and-damping.md) · **Next:** [Lesson 07 — Procedural Geometry & Instanced Rendering](07-procedural-geometry-instancing.md)
