# Lesson 08: Capstone — The Neon Cyber-Pavilion

- **Lesson ID:** `:08-cyber-pavilion`
- **Level:** Capstone
- **Namespaces:** `discovery.lessons.data.l08-cyber-pavilion` · `discovery.lessons.scenes.l08-cyber-pavilion`
- **Camera:** `{:position [4.8 2.4 7.8] :fov 50}` -> target `[0 0.8 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:pavilion/ring-count` | Range | `12` | `6` – `18` (step `2`) |
| `:pavilion/speed` | Range | `1.0` | `0.2` – `2.5` (step `0.1`) |
| `:pavilion/palette` | Choice | `:synthwave` | `:synthwave`, `:emerald`, `:solar`, `:bioluminescent` |
| `:pavilion/core-facets` | Range | `1` | `0` – `2` (step `1`) |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **Textures & UV Mapping:** A **Texture** wraps a 2D picture onto a 3D mesh like gift wrap. Every vertex stores `(U, V)` coordinates from `0` to `1` telling the GPU which pixel lands on each triangle. Here we draw neon grid lines onto an offscreen `<canvas>` via `THREE/CanvasTexture` instead of downloading `.png` files:

```text
  2D CanvasTexture (512x512)          3D Plane [64x64] (Repeat 16x16)
  (0,1) +-------+ (1,1)               +---+---+---+--- ... (tiled!)
        | Neon  |            ===>     |   |   |   |
  (0,0) +-------+ (1,0)               +---+---+---+--- (offset.y scrolls!)
```

- **Wrapping & UV Offset Scrolling:** Setting `THREE/RepeatWrapping` and `(.set (.-repeat tex) 16 16)` tiles one grid square across the `64×64` floor plane. Incrementing `(.-y (.-offset grid-tex))` inside `useFrame` creates an infinite forward treadmill illusion without moving the floor mesh!
- **Color Space (`THREE/SRGBColorSpace`):** Screens display gamma-encoded **sRGB** colors, while GPUs compute lighting in **linear** energy. Tagging `CanvasTexture` with `THREE/SRGBColorSpace` keeps neon grid lines vivid instead of washed out.
- **Emissive Glow & Dual Colored SpotLights:** Self-lit `:emissive` RGB values make tunnel rings glow in the dark void, while opposing colored `[:spotLight]`s (`:decay 0` + shadow maps) carve colorful highlights and crisp shadows across the faceted crystal core.

## 1. Understand the Problem

- **Unknown:** How do we synthesize scene-graph composition, zero-allocation frame loops, PBR lighting/shadows, procedural `CanvasTexture`, and resource disposal into a neon tunnel pavilion with **zero external `.glb` or `.png` assets**?
- **Given:** `:pavilion/ring-count` (6–18), `:pavilion/speed` (0.2–2.5), `:pavilion/palette`, and `:pavilion/core-facets` (0–2).
- **Condition:** Generalized `ring-z`, `ring-scale`, `ring-emissive-boost`, and `ring-frame` work cleanly for *any* `ring-count` (no hardcoded 14-ring math); zero `THREE.Color.` allocations inside `useFrame`; offscreen `<canvas>` grid uses `THREE/SRGBColorSpace` + `RepeatWrapping` + `r3f/use-dispose!`; dual colored spotlights use `:decay 0` and string-key shadow props.

```text
       * SpotLight A (decay 0)          * SpotLight B (decay 0)
        \                                /
   ( ( ( [Faceted Icosahedron Core + Halo] ) ) )  <-- N Emissive Torus Rings
  ===============================================     Scrolling Procedural
     CanvasTexture Floor (SRGBColorSpace)             UV (offset.y)
```

## 2. Devise a Plan

1. **Generalize Palettes & Tunnel Math:** Define `:synthwave`, `:emerald`, and `:solar` palettes plus generalized `ring-z`, `ring-scale`, `ring-emissive-boost`, and `ring-frame` in `discovery.lessons.data.l08-cyber-pavilion`.
2. **Generate a Procedural Grid Texture:** Draw neon grid lines onto an offscreen 512×512 `<canvas>` inside `react/useMemo`, configure `THREE/RepeatWrapping` + `THREE/SRGBColorSpace`, attach `:map` + `:emissive-map`, and register `(r3f/use-dispose! grid-tex)`.
3. **Drive Every Animation Allocation-Free:** Update torus rings in place via `r3f/set-position!`, `r3f/set-scale!`, and `r3f/set-emissive-rgb!`, spin the faceted crystal core + halo, and scroll `grid-tex.offset.y` inside `useFrame`.

## 3. Carry Out the Plan

```clojure
;; Procedural scrolling CanvasTexture grid floor (scenes/l08_cyber_pavilion.cljs)
(let [tex (THREE/CanvasTexture. canvas)]
  (set! (.-wrapS tex) THREE/RepeatWrapping)
  (set! (.-wrapT tex) THREE/RepeatWrapping)
  (set! (.-colorSpace tex) THREE/SRGBColorSpace)
  (.set (.-repeat tex) 16 16)
  (set! (.-anisotropy tex) 4)
  (set! (.-needsUpdate tex) true)
  tex)

;; Zero-alloc ring update + UV floor scroll inside useFrame
(defn- apply-rings! [ring-refs ring-count sim-t ar ag ab br bg bb]
  (dotimes [i ring-count]
    (when-let [mesh (.-current (nth ring-refs i))]
      (let [z     (data/ring-z i ring-count sim-t)
            sc    (data/ring-scale z ring-count)
            boost (data/ring-emissive-boost z ring-count)]
        (r3f/set-position! mesh 0.0 0.65 z)
        (r3f/set-scale! mesh sc)
        (if (even? i)
          (r3f/set-emissive-rgb! mesh (* ar boost) (* ag boost) (* ab boost))
          (r3f/set-emissive-rgb! mesh (* br boost) (* bg boost) (* bb boost)))))))

;; Inside cyber-pavilion-rig's useFrame & floor mesh:
(let [uv-off (.-offset grid-tex)]
  (set! (.-y uv-off) (mod (+ (.-y uv-off) (* dt (double speed) 0.75)) 1.0)))

[:mesh {:rotation [(- m/half-pi) 0.0 0.0] :position [0.0 -0.82 0.0] :receive-shadow true}
 [:planeGeometry {:args [64 64]}]
 ^{:key (name palette)}
 [:meshStandardMaterial {:map grid-tex
                         :emissive-map grid-tex
                         :emissive (:palette/grid-line pal)
                         :emissive-intensity 0.75
                         :roughness 0.38 :metalness 0.55}]]
```

**Host Interop Note:** Three.js `0.170.0` removed legacy `THREE/sRGBEncoding` in favor of `THREE/SRGBColorSpace`; setting `colorSpace` preserves saturated neon tones on the procedural grid floor. Meanwhile, `r3f/set-emissive-rgb!` mutates `material.emissive.setRGB(r, g, b)` directly in place—avoiding `new THREE.Color()` churn every frame—and `r3f/use-dispose!` frees the previous `CanvasTexture` whenever `:pavilion/palette` changes.

## 4. Look Back & Extend

- **Rich Hickey Reflection:** Every architectural habit from Lessons 1–7 converges cleanly here: palettes and tunnel math live in pure EDN/CLJS (`data/`), R3F reconciles declarative Hiccup, `useFrame` performs zero allocations, and GPU textures dispose deterministically.
- **Comparison with `tcoppex/cljs-r3f-projects`:** Directly paying homage to `tcoppex/cljs-r3f-projects/car-show`, our pavilion replaces hardcoded 14-ring arithmetic, per-frame `Color.` allocations, and external GLTF/PNG downloads with generalized pure functions and 100% procedural geometry/textures.
- **Capstone Synthesis Checklist:**
  - *Scene Graph & Lights (L01–02, L04):* Dual `:spotLight`s with `:decay 0` + string-key shadow maps (`"shadow-mapSize-width"`).
  - *Epochal Time & Disposal (L03, L07):* `elapsed-ref` + `r3f/set-emissive-rgb!` + `r3f/use-dispose!` on `CanvasTexture`.
  - *Data-Driven Palettes (L06):* Switch between `:synthwave`, `:emerald`, and `:solar` purely via EDN lookup maps.
- **Hands-On Exercises:**
  1. **Create a fourth palette** — Add a `:bioluminescent` palette map to `palettes` in `data/l08_cyber_pavilion.cljs` and expose it in `catalog.cljs` without modifying rendering code.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l08_cyber_pavilion.cljs`, add `:bioluminescent` to `palettes` (cyan/violet rings, spotlights, crystal, and grid colors), and add `{:value :bioluminescent :label "Bioluminescent"}` in `src/discovery/catalog.cljs`. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to switch the pavilion live in WebGL.

     </details>
  2. **Pulse tunnel aperture** — Adjust `ring-scale` in `data/l08_cyber_pavilion.cljs` using `m/smoothstep` so rings gently flare wider as they pass around the central crystal sculpture.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l08_cyber_pavilion.cljs`, add a 3-arity `(ring-scale z count pulse-aperture?)` adding an inverted `m/smoothstep` flare near `z = 0`, and pass `pulse-aperture?` through `apply-rings!` in `src/discovery/lessons/scenes/l08_cyber_pavilion.cljs`. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to watch the breathing tunnel aperture live in WebGL.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Procedural `CanvasTexture` & UV Scrolling:** Draw tile grids onto offscreen `<canvas>` elements with `RepeatWrapping` and animate `texture.offset.y` in `useFrame`.
- **Linear Workflow & `SRGBColorSpace`:** Tag color `CanvasTexture`s as `THREE/SRGBColorSpace` in Three.js r170 so neon emissive hues stay saturated.
- **Parametric Generalization:** Derive normalized tunnel depth/scale/emissive curves for any ring count instead of hardcoding fixed counts.
- **In-Place Emissive Mutation & Dual Spots:** Update material emissive colors cleanly via `r3f/set-emissive-rgb!` alongside opposing colored spotlights.

---

> **Previous:** [Lesson 07 — Procedural Geometry & Instanced Rendering](07-procedural-geometry-instancing.md) · **Back to Curriculum:** [README](../README.md)
