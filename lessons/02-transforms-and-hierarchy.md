# Lesson 02: Transforms & Scene Graph Hierarchy

- **Lesson ID:** `:02-transforms-hierarchy`
- **Level:** Foundation
- **Namespaces:** `discovery.lessons.data.l02-hierarchy` · `discovery.lessons.scenes.l02-hierarchy`
- **Camera:** `{:position [0 5.2 8.2] :fov 45}` -> target `[0 0 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:orrery/orbit-speed` | Range | `0.8` | `0.0` – `2.5` (step `0.1`) |
| `:orrery/planet-distance` | Range | `3.2` | `2.2` – `4.8` (step `0.2`) |
| `:orrery/axial-tilt-deg` | Range | `23` | `0` – `45` (step `1°`) |
| `:orrery/show-orbits?` | Toggle | `true` | `true` / `false` |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **Transforms (`position`, `rotation`, `scale`):** Every node (`[:mesh]` or `[:group]`) carries three `[x y z]` controls: **position** moves it in space, **rotation** tilts or spins it (`[rx ry rz]` pitch/yaw/roll), and **scale** resizes it (default `[1 1 1]`).
- **Radians & Right-Hand Rule:** Three.js measures rotation in **radians**, not degrees (`π ≈ 3.14` = `180°`, `2π` = `360°`; `m/deg->rad` converts UI degrees). Point your right thumb along `+Y` (up): your curled fingers point in the positive counter-clockwise rotation direction.
- **Pivot Origin & Scene Graph (`[:group]`):** A mesh always spins around its own local `[0 0 0]` origin (its *pivot*). Putting a planet at `[planet-distance 0 0]` inside a rotating parent `[:group]` makes it orbit the Sun—and nesting an axial-tilt `[:group]` carries the planet, its ring, and the moon's orbit together like nested frames:
  - Parent `[:group]` rotates -> every child inside rides along automatically.
  - Child `[:group {:position [d 0 0]}]` shifts the local `[0 0 0]` pivot outward by `d`.
- **PointLight vs. Emissive:** A `[:pointLight]` works like a bare bulb at `[0 0 0]`, radiating light outward in all directions onto the planet and moon. Meanwhile, `:emissive` lets the Sun's own surface glow brightly without needing another lamp shining onto it.

## 1. Understand the Problem

- **Unknown:** How do we animate a Solar Orrery—Sun, orbiting planet, tilted ring system, and orbiting moon—without computing chained world-space trigonometric positions for nested child bodies?
- **Given:** `:orrery/orbit-speed`, `:orrery/planet-distance`, `:orrery/axial-tilt-deg`, `:orrery/show-orbits?`, `m/deg->rad`, and `r3f/set-rotation!`.
- **Condition:** Parent transforms must compose automatically into child coordinate frames (`M_world = M_orbit * T_distance * R_tilt * M_moon`), with each `[:group]` owning one focused transformation.

```text
[Sun @ (0, 0, 0)]  +  [:pointLight {:decay 0}]  (omnidirectional bulb)
   |
   +-- [:group planet-orbit-ref]          (rotY = planet-orbit-angle)
          |
          +-- [:group @ [planet-distance, 0, 0]]  (local pivot shifted out!)
                 |
                 +-- [:group @ rotZ = deg->rad(axial-tilt-deg)]
                        |-- [:mesh planet-spin-ref]   (rotY = planet-spin)
                        |-- [:mesh Saturn Ring]       (rotX = pi/2)
                        +-- [:group moon-orbit-ref]   (rotY = moon-orbit)
                               +-- [:mesh Moon @ [moon-distance, 0, 0]]
```

## 2. Devise a Plan

1. **Keep Kinematics & Dimensions Pure:** Define `planet-orbit-angle`, `planet-spin-angle`, `moon-orbit-angle`, and `scene-spec` in `discovery.lessons.data.l02-hierarchy`.
2. **Nest `[:group]` Frames:** Let Three.js multiply parent-to-child transform matrices on the scene graph so tilting the planet carries its equatorial ring and Moon orbit plane automatically.
3. **Animate via Hooked `[:f> orrery-rig ...]`:** Accumulate orbital phase in a `react/useRef` (freezing when `paused?` is true) and update the four group/mesh refs (`sun-ref`, `planet-orbit-ref`, `planet-spin-ref`, `moon-orbit-ref`) via `r3f/set-rotation!`.

## 3. Carry Out the Plan

```clojure
(defn- orrery-rig [{:keys [spec paused?]}]
  (let [^js sun-ref (react/useRef nil)
        ^js planet-orbit-ref (react/useRef nil)
        ^js planet-spin-ref (react/useRef nil)
        ^js moon-orbit-ref (react/useRef nil)
        ^js phase-ref (react/useRef 0.0)
        {:orrery/keys [orbit-speed planet-distance axial-tilt-rad sun planet moon]} spec]
    (r3f-lib/useFrame
     (fn [_state delta]
       (when-not paused?
         (let [dt (min delta 0.05)
               phase (+ (.-current phase-ref) (* dt orbit-speed))]
           (set! (.-current phase-ref) phase)
           (when-let [sun-obj (.-current sun-ref)]
             (r3f/set-rotation! sun-obj 0.0 (* 0.2 phase) 0.0))
           (when-let [po (.-current planet-orbit-ref)]
             (r3f/set-rotation! po 0.0 (data/planet-orbit-angle phase 1.0) 0.0))
           (when-let [ps (.-current planet-spin-ref)]
             (r3f/set-rotation! ps 0.0 (data/planet-spin-angle phase 1.0) 0.0))
           (when-let [mo (.-current moon-orbit-ref)]
             (r3f/set-rotation! mo 0.0 (data/moon-orbit-angle phase 1.0) 0.0))))))
    [:group
     [:pointLight {:position [0.0 0.0 0.0] :intensity (:sun/light-intensity sun)
                   :color (:sun/light-color sun) :decay 0}]
     [:mesh {:ref sun-ref}
      [:sphereGeometry {:args [(:sun/radius sun) 32 32]}]
      [:meshStandardMaterial {:color (:sun/color sun) :emissive (:sun/emissive sun)
                              :emissive-intensity (:sun/emissive-intensity sun)}]]
     [:group {:ref planet-orbit-ref}
      [:group {:position [planet-distance 0.0 0.0]}
       [:group {:rotation [0.0 0.0 axial-tilt-rad]}
        [:mesh {:ref planet-spin-ref}
         [:sphereGeometry {:args [(:planet/radius planet) 28 28]}]
         [:meshStandardMaterial {:color (:planet/color planet)}]]
        [:mesh {:rotation [m/half-pi 0.0 0.0] :scale [1.0 1.0 0.25]}
         [:torusGeometry {:args [(:planet/ring-radius planet) (:planet/ring-tube planet) 12 64]}]]
        [:group {:ref moon-orbit-ref}
         [:mesh {:position [(:moon/distance moon) 0.0 0.0]}
          [:sphereGeometry {:args [(:moon/radius moon) 20 20]}]]]]]]]))
```

**Host Interop Note:** Any Reagent component calling React/R3F hooks (`react/useRef`, `r3f-lib/useFrame`) **must** be mounted via `[:f> orrery-rig props]`, otherwise React rejects hook calls outside a function component. Always convert UI degrees to radians via `m/deg->rad` before passing Euler `:rotation` vectors, and pass `:decay 0` on `:pointLight` so Three.js `0.170.0` does not dim the Sun's light by $1/r^2$ across the orbit. Notice also `^{:key planet-distance}` on the orbital guide ring `:torusGeometry` so resizing **Planet Distance** swaps the ring cleanly.

## 4. Look Back & Extend

- **Rich Hickey Reflection:** Each `[:group]` is simple because it owns *one* role—orbital angle, radial translation, or axial tilt. Composing single-purpose coordinate frames eliminates braided trigonometric expressions for child bodies.
- **Comparison with `tcoppex/cljs-r3f-projects`:** Imperative scene examples often compute flat world offsets in `useFrame` or hardcode dimensions inside JSX/Hiccup; here `data/l02_hierarchy.cljs` keeps orbital parameters and angle formulas pure and testable under Node.js.
- **Try It Live:** Slide **Axial Tilt** between `0°` and `45°` to watch the equatorial ring and lunar orbit tilt together as one inherited coordinate frame.
- **Hands-On Exercises:**
  1. **Inclined lunar orbit** — Wrap `moon-orbit-ref` in an intermediate `[:group {:rotation [0.35 0 0]}]` to incline the Moon's orbital plane relative to the planet's rings.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l02_hierarchy.cljs`, set `:moon/orbit-inclination-rad` (`0.35`), and in `src/discovery/lessons/scenes/l02_hierarchy.cljs`, wrap both the lunar guide ring and `[:group {:ref moon-orbit-ref} ...]` inside `[:group {:rotation [inclination-rad 0.0 0.0]}]`. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to render the tilted cyan lunar orbit live in WebGL.

     </details>
  2. **Add an outer ice giant** — Add a second `outer-orbit-ref` `[:group]` at `1.55×` `planet-distance` rotating at `0.45×` orbital velocity.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l02_hierarchy.cljs`, define `outer-planet-orbit-angle` (`0.45×` speed) and `:orrery/outer-planet` at `(* 1.55 safe-dist)`; in `src/discovery/lessons/scenes/l02_hierarchy.cljs`, rotate `outer-orbit-ref` inside `useFrame` and nest its radial offset, `12°` tilt, sphere, and ring. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to watch both planets orbit live in WebGL.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Translation, Rotation & Scale in Radians:** Convert degree sliders once via `deg->rad` and apply Euler angles following Three.js right-hand rotation conventions.
- **Nested `[:group]` Transform Hierarchies:** Compose parent/child `[:group]` nodes so planetary orbit, radial offset, axial tilt, and moons propagate cleanly.
- **Local Origin Pivots vs. World Motion:** Create orbital motion by offsetting a mesh inside a rotating parent group instead of computing world trig manually.
- **PointLight vs. Emissive Self-Glow:** Distinguish lights that illuminate neighbors (`:pointLight`) from material `:emissive` surfaces like the Sun.

---

> **Previous:** [Lesson 01 — The Minimal Stage](01-minimal-stage.md) · **Next:** [Lesson 03 — Time & Motion](03-time-and-motion.md)
