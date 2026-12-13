# Lesson 03: Time & Motion — The Frame Loop vs. React State

- **Lesson ID:** `:03-time-and-motion`
- **Level:** Foundation
- **Namespaces:** `discovery.lessons.data.l03-motion` · `discovery.lessons.scenes.l03-motion`
- **Camera:** `{:position [6.5 3.6 7.5] :fov 45}` -> target `[0 0 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:wave/count` | Range | `12` | `5` – `18` (step `1`) |
| `:wave/speed` | Range | `1.2` | `0.2` – `3.0` (step `0.1`) |
| `:wave/amplitude` | Range | `1.3` | `0.4` – `2.2` (step `0.1`) |
| `:wave/phase-step` | Range | `0.45` | `0.1` – `1.2` (step `0.05`) |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **Frames & FPS (60 Hz Flipbook):** 3D animation works like a rapid flipbook—the Renderer redraws the entire scene from scratch ~60 to 120 times per second (every ~16.7 ms at 60 FPS), moving objects slightly before each snapshot.
- **The Render Loop (`useFrame`):** R3F's `useFrame` registers a callback that runs automatically right before WebGL paints each frame, giving you the elapsed state and frame duration `delta`.
- **Delta Time (`dt`) & Clamping:** `delta` is the seconds elapsed since the previous frame. Multiplying velocity by `delta` ensures identical real-world swing speed on 60 Hz laptops and 144 Hz displays, while `(min delta 0.05)` prevents giant jumps if you switch browser tabs and come back:

```text
  60 Hz monitor :  delta ~ 0.0167s  x 60 frames = 1.00 sec/sec real-time speed
  144 Hz monitor:  delta ~ 0.0069s  x 144 frames = 1.00 sec/sec real-time speed
  Tab switched  :  delta = 4.2000s  --> clamped to 0.05s max (no sudden leap!)
```

- **Refs (`useRef`) vs. React State:** React state (`!db` / `useState`) rebuilds Hiccup trees and belongs to discrete UI events (sliders or **Pause**). `useRef` holds direct mutable pointers (`elapsed-ref`, `pivot-refs`) so `useFrame` updates Three.js rotations at 60–120 FPS with zero VDOM overhead or garbage collection.

## 1. Understand the Problem

- **Unknown:** How do we animate `N` phase-shifted harmonic pendulums smoothly at 60–120 fps *and* pause/resume cleanly without waking React's reconciler or allocating objects every frame?
- **Given:** `:wave/count`, `:wave/speed`, `:wave/amplitude`, `:wave/phase-step`, studio `paused?` state, and frame delta `dt` inside `r3f-lib/useFrame`.
- **Condition:** Zero `swap!`/`setState` calls inside `useFrame`, zero per-frame JS/CLJS map or vector allocations, and monotonic elapsed-time accumulation (`elapsed += min(delta, 0.05)` only when active).

```text
  Discrete React State (UI)                 Continuous Frame Loop (GPU)
  -------------------------                 ---------------------------
  !db atom (params, paused?)  --mount-->    elapsed-ref += min(delta, 0.05)
          |                                         |
   (only on slider /                        (data/pendulum-angle idx t ...)
    Pause button click)                             |  [scalar float, 0 alloc!]
                                            r3f/set-rotation! (mutates Euler)
```

## 2. Devise a Plan

1. **Split Scalar Kinematics from Inspectable Poses:** Provide both pure scalar `(pendulum-angle idx elapsed speed amplitude phase-step)` for zero-alloc frame ticks and `(pendulum-pose ...)` for `scene-spec` and Node tests in `discovery.lessons.data.l03-motion`.
2. **Hold Refs Outside React State:** Store `elapsed-ref` and an array `pivot-refs` in `react/useRef` so advancing time never triggers Reagent re-renders.
3. **Mutate Existing Three.js Eulers in Place:** Call `(r3f/set-rotation! pivot angle 0.0 0.0)` inside `useFrame`, writing directly to Three.js's existing `Euler` object on each pendulum's pivot `[:group]`.

## 3. Carry Out the Plan

```clojure
;; Pure scalar + inspectable pose in discovery.lessons.data.l03-motion
(defn pendulum-angle [idx elapsed speed amplitude phase-step]
  (let [max-angle (* 0.55 (double amplitude))
        phase (- (* (double elapsed) (double speed))
                 (* (double idx) (double phase-step)))]
    (* max-angle (js/Math.sin phase))))

(defn pendulum-pose [idx count elapsed {:keys [speed amplitude phase-step]}]
  (let [angle (pendulum-angle idx elapsed speed amplitude phase-step)
        rgb   (m/hsl->rgb (/ (double idx) (double count)) 0.82 0.62)]
    {:pose/idx idx :pose/angle angle :pose/color rgb}))

;; Zero-allocation frame loop + pivot group in scenes/l03_motion.cljs
(r3f-lib/useFrame
 (fn [_state delta]
   (let [t (if paused?
             (.-current elapsed-ref)
             (let [next-t (+ (.-current elapsed-ref) (min delta 0.05))]
               (set! (.-current elapsed-ref) next-t)
               next-t))]
     (dotimes [idx count]
       (when-let [pivot (aget (.-current pivot-refs) idx)]
         (r3f/set-rotation!
          pivot (data/pendulum-angle idx t speed amplitude phase-step) 0.0 0.0))))))

;; Each pendulum hangs rod + bob below its [x y 0.0] pivot group:
^{:key idx}
[:group {:position [x y 0.0] :ref cb}
 [:mesh [:sphereGeometry {:args [0.055 12 12]}]]
 [:mesh {:position [0.0 (* -0.5 rod-length) 0.0]}
  [:cylinderGeometry {:args [0.02 0.02 rod-length 8]}]]
 [:mesh {:position [0.0 (- rod-length) 0.0]}
  [:sphereGeometry {:args [0.18 24 24]}]
  [:meshStandardMaterial {:color hex :emissive hex :emissive-intensity 0.2}]]]
```

**Host Interop Note:** Because `pendulum-angle` returns a raw primitive number, `dotimes` inside `useFrame` allocates **zero** Clojure maps or vectors across 60–120 frames per second—while `pendulum-pose` gives Node tests and the **EDN Inspector** an inspectable map at `elapsed = 0`. Memoized `ref-callbacks` populate `pivot-refs` cleanly when `:wave/count` changes, and `(min delta 0.05)` prevents giant simulation leaps after backgrounding a tab.

**What to Watch:** Notice each bob also receives an even slice of color hue via `(m/hsl->rgb (/ idx count) 0.82 0.62)`, turning a single `phase-step` offset into a traveling rainbow wave.

## 4. Look Back & Extend

- **Rich Hickey Reflection:** *Are We There Yet?* separates immutable **Values** (wave parameters), **State** (discrete UI snapshots in `!db`), and continuous **Processes**. Driving animation ticks through React state complects UI reconciliation with GPU refresh cadence.
- **Comparison with `tcoppex/cljs-r3f-projects`:** In `tcoppex/r3f-demos/animation.cljs` (`Boxes.cljs`), calling `setState` inside `useFrame` re-renders VDOM 60 times/sec and `rotate-mesh!` allocates fresh `[x y z]` vectors every frame. Here, `r3f/set-rotation!` mutates in place with zero GC pressure.
- **Testable Without WebGL:** Because `pendulum-angle`, `pendulum-pose`, and `scene-spec` live in pure ClojureScript, `test/discovery/lessons_early_test.cljs` verifies phase symmetry, amplitude bounds, and HSL-to-RGB colors directly in Node.js (`npm test`).
- **Try It Live:** Click **Pause** in the studio header and drag **Pendulum Count** or **Phase Step**—notice how `elapsed-ref` freezes cleanly while Hiccup re-renders at that exact timestamp.
- **Hands-On Exercises:**
  1. **Lissajous 2D swing** — Add a secondary Z-axis cosine angle helper in `data/l03_motion.cljs` and pass both `rx` and `rz` via `(r3f/set-rotation! pivot rx 0.0 rz)` so the pendulums trace 3D ellipses.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l03_motion.cljs`, export `pendulum-z-angle` using `js/Math.cos` at `1.5×` speed, and in `src/discovery/lessons/scenes/l03_motion.cljs`, pass that Z angle to `(r3f/set-rotation! pivot rx 0.0 rz)` inside `useFrame` with zero allocations. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to watch the 3D Lissajous ribbon live in WebGL.

     </details>
  2. **Smooth pause deceleration** — Replace the instantaneous freeze when `paused?` toggles with a time-scale multiplier smoothly eased toward `0.0` or `1.0` using `m/damp`.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l03_motion.cljs`, expose `:wave/smooth-pause?`, and in `src/discovery/lessons/scenes/l03_motion.cljs`, damp a mutable `time-scale-ref` toward `(if paused? 0.0 1.0)` via `(m/damp (.-current time-scale-ref) target 2.8 dt)` before scaling `elapsed-ref`. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to test smooth ramp-up and Pause coasting live in WebGL.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Epochal Time Model (State vs. Render Loop):** Separate discrete React atom changes from continuous `60-120 fps` GPU transforms inside `useFrame`.
- **Delta Time & Tab-Switch Clamping:** Scale velocities by clamped `(min delta 0.05)` so motion stays identical on 60 Hz and 144 Hz monitors.
- **Zero-Allocation Frame Loops:** Mutate existing Euler handles via `useRef` and `r3f/set-rotation!` with zero per-frame vector or map allocations.
- **Monotonic Pause & Resume:** Accumulate `elapsed-ref` cleanly so pausing freezes phase without timeline jumps upon resuming.

---

> **Previous:** [Lesson 02 — Transforms & Scene Graph Hierarchy](02-transforms-and-hierarchy.md) · **Next:** [Lesson 04 — Light, Shadow & PBR Materials](04-lighting-shadows-pbr.md)
