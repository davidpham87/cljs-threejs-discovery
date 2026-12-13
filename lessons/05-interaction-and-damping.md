# Lesson 05: Raycasting, Interaction & Damped Motion

- **Lesson ID:** `:05-interaction-damping`
- **Level:** Intermediate
- **Namespaces:** `discovery.lessons.data.l05-interaction` · `discovery.lessons.scenes.l05-interaction`
- **Camera:** `{:position [4.4 4.2 4.8] :fov 45}` -> target `[0 0.2 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:tiles/grid-size` | Range | `3` | `2` – `5` (step `1`, $N \times N$) |
| `:tiles/damping` | Range | `6.0` | `1.0` – `14.0` (step `0.5`) |
| `:tiles/lift-height` | Range | `0.85` | `0.2` – `1.6` (step `0.1`) |
| `:tiles/spin-active?` | Toggle | `true` | `true` / `false` |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **2D Screen Pixels to 3D Space (Raycasting):** Your mouse only reports flat 2D `(x, y)` coordinates on your screen. When you hover or click on the canvas, Three.js shoots an invisible laser beam (**ray**) from the Camera through that screen pixel into 3D space to detect which mesh triangles it strikes.
- **Occlusion & `.stopPropagation`:** One ray can pierce overlapping tiles stacked behind each other. Calling `(.stopPropagation ^js e)` stops the event at the closest front tile so obscured rear tiles do not toggle too.
- **Target State vs. Visual Settling:** Clicking flips a crisp discrete boolean (`active?` in `useState`), which chooses a goal height, scale, and spin speed. Meanwhile `useFrame` eases `motion-ref` toward that target—keeping animated `:position`/`:scale` props *off* the inner `[:mesh]` so React re-renders never snap tiles back mid-motion:

```text
  Click/Hover (2D) -> Raycast Hit -> (.stopPropagation e) -> React active?
                                                                  |
  Three.js Mesh <- useFrame (m/damp cur target lambda dt) <- (tile-target)
```

- **Exponential Damping (`1 - exp(-λ·dt)`):** `m/damp` blends `(lerp cur target (- 1 (exp (* (- lambda) dt))))`—fast lift at first, silky deceleration near the target—with the exact same settling curve on 60 Hz and 144 Hz screens.

## 1. Understand the Problem

- **Unknown:** How do we turn pointer hits on an $N \times N$ grid of 3D tiles into tactile, frame-rate-independent motion without heavy external spring libraries or Reagent re-render snap-backs?
- **Given:** `:tiles/grid-size` (2–5), `:tiles/damping` ($\lambda$), `:tiles/lift-height`, `:tiles/spin-active?`, R3F pointer raycast handlers, and `discovery.math/damp`.
- **Condition:** Pointer handlers call `(.stopPropagation e)` so rays stop at the frontmost tile; discrete hover/active booleans live in React state while continuous elevation, scale, and spin interpolate smoothly via `m/damp` inside `useFrame`—without Hiccup props resetting animated transforms on render.

```text
  Camera Ray -> [Front Tile] --(.stopPropagation e)--> STOP (blocks rear)
                     |
       React State:  active? / hovered?  --> (data/tile-target ...)
                     |
       useFrame:     next-y = (m/damp y target-y lambda dt)
                     (identical settling curve at 60 Hz or 144 Hz!)
```

## 2. Devise a Plan

1. **Separate Targets from Layout Data:** Compute centered tile descriptors (`grid-tiles`) and discrete target states (`tile-target`) purely in `discovery.lessons.data.l05-interaction`.
2. **Isolate Discrete State per Tile:** Give each `[:f> acoustic-tile ...]` component local `react/useState` flags (`hovered?`, `active?`) updated by `:on-click`, `:on-pointer-over`, and `:on-pointer-out`, plus a mutable `motion-ref` (`#js {:y rest-y :scale 1.0 :rotY 0.0}`).
3. **Separate Static Position from Damped Mesh:** Put static `[x 0 z]` on an outer `[:group]` and animate the inner `[:mesh {:ref mesh-ref}]` once on mount (`useEffect`) and every tick in `useFrame` via `m/damp`.

## 3. Carry Out the Plan

```clojure
;; Pure target calculation in discovery.lessons.data.l05-interaction
(defn tile-target [{:keys [hovered? active?]} params]
  (let [{:tiles/keys [lift-height spin-active?]} (merge defaults params)
        lift (double (m/clamp lift-height 0.2 1.6))]
    {:target/y (cond active? (+ 0.16 lift)
                     hovered? (+ 0.16 (* 0.24 lift))
                     :else 0.16)
     :target/scale (cond active? 1.12 hovered? 1.05 :else 1.0)
     :target/spin-speed (if (and active? spin-active?) 1.5 0.0)
     :target/emissive-intensity (cond active? 0.55 hovered? 0.25 :else 0.05)}))

;; Initialize once on mount so Hiccup never snaps transforms back on hover/click
(react/useEffect
 (fn []
   (when-let [mesh (.-current mesh-ref)]
     (let [st (.-current motion-ref)]
       (r3f/set-position! mesh 0.0 (.-y st) 0.0)
       (r3f/set-scale! mesh (.-scale st))))
   js/undefined)
 #js [])

;; Inside useFrame (discovery.lessons.scenes.l05-interaction)
(let [st     (.-current motion-ref)
      next-y (m/damp (.-y st) (:target/y target) lam dt)
      next-s (m/damp (.-scale st) (:target/scale target) lam dt)]
  (set! (.-y st) next-y)
  (set! (.-scale st) next-s)
  (r3f/set-position! mesh 0.0 next-y 0.0)
  (r3f/set-scale! mesh next-s))

[:group {:position position}
 [:mesh {:ref mesh-ref
         :cast-shadow true :receive-shadow true
         :on-click (fn [^js e] (.stopPropagation e) (set-active! (fn [prev] (not prev))))
         :on-pointer-over (fn [^js e] (.stopPropagation e) (set-hovered! true))
         :on-pointer-out  (fn [^js e] (.stopPropagation e) (set-hovered! false))}
  [:boxGeometry {:args size}]
  [:meshStandardMaterial {:color (if active? accent-color color)
                          :emissive accent-color
                          :emissive-intensity (:target/emissive-intensity target)}]]]
```

**Host Interop Note:** Notice we do **not** pass `:position` or `:scale` on the inner `[:mesh]`. If you pass `:position` in Hiccup *and* mutate it in `useFrame`, clicking or hovering triggers a React render that snaps the tile back to its Hiccup prop! Putting static `[x 0 z]` on the outer `[:group]` and driving the inner mesh once on mount + in `useFrame` keeps damping buttery smooth. Always call `(.stopPropagation ^js e)` on R3F raycast events so rear tiles behind the cursor hit do not toggle too.

**Exponential Damping Formula:** `m/damp` computes `lerp(current, target, 1 - exp(-lambda * dt))`. Unlike a fixed-factor `lerp(current, target, 0.1)`, exponential decay converges at the exact same physical rate whether the display refreshes at 60 Hz, 120 Hz, or 144 Hz.

## 4. Look Back & Extend

- **Rich Hickey Reflection:** Discrete user intent (`active?` boolean) and continuous physical settling (`m/damp` over `dt`) belong in separate mechanisms. Keeping animation frames out of React state eliminates VDOM churn while remaining trivial to pause or test (`step-tile-motion`).
- **Comparison with `tcoppex/cljs-r3f-projects`:** `tcoppex/r3f-demos/animation.cljs` pulls in `@react-spring/three` and `regenerator-runtime` (`animated.mesh`), burying interpolation inside opaque proxy wrappers. Our 3-line pure `m/damp` formula (`lerp(cur, target, 1 - exp(-lambda * dt))`) gives frame-rate-independent easing with zero dependencies.
- **Testable Without WebGL:** Pure functions `tile-target`, `step-tile-motion`, and `grid-tiles` are verified directly in Node.js (`test/discovery/lessons_advanced_test.cljs`).
- **Try It Live:** Orbit to a shallow angle where front tiles visually overlap back tiles, then click a front tile to confirm `.stopPropagation` blocks rear hits.
- **Hands-On Exercises:**
  1. **Neighbor ripple activation** — Lift `active?` state into the grid parent and boost neighboring tiles at Manhattan distance `1` by `(* 0.5 lift-height)`.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l05_interaction.cljs`, export `manhattan-distance` and extend `tile-target` to lift `:neighbor-active?` tiles by `(* 0.5 lift)`; in `src/discovery/lessons/scenes/l05_interaction.cljs`, lift `active-ids` into `tile-grid` and check neighbor distance `= 1`. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to see the interactive cross ripple live in WebGL.

     </details>
  2. **Velocity-linked emissive glow** — Modulate `r3f/set-emissive-rgb!` dynamically proportional to `(js/Math.abs (- (:target/y target) (.-y st)))` while a tile is traveling.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l05_interaction.cljs`, define `velocity-emissive-rgb`, and in `src/discovery/lessons/scenes/l05_interaction.cljs`, compute remaining travel `(- (:target/y target) next-y)` inside `useFrame` to call `r3f/set-emissive-rgb!` with zero allocations. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab and click tiles to watch the kinetic flash live in WebGL.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Screen-to-3D Pointer Raycasting:** Explain how Three.js casts a camera ray through 2D mouse pixels to detect clicked and hovered meshes.
- **Occlusion Control via `.stopPropagation`:** Halt raycast bubbling at the frontmost intersected mesh so occluded meshes behind it do not trigger.
- **Exponential Frame-Rate Damping (`m/damp`):** Smoothly converge positions and scales with `lerp(cur, target, 1 - exp(-lambda * dt))` without spring libraries.
- **Ref-Safe Component Composition:** Keep animated transforms off Hiccup props on the inner mesh so React state toggles never snap animated tiles back.

---

> **Previous:** [Lesson 04 — Light, Shadow & PBR Materials](04-lighting-shadows-pbr.md) · **Next:** [Lesson 06 — Data-Driven 3D Artefacts](06-data-driven-artefacts.md)
