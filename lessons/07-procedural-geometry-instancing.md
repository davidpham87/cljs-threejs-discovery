# Lesson 07: Procedural Geometry & Instanced Rendering

- **Lesson ID:** `:07-procedural-instancing`
- **Level:** Advanced
- **Namespaces:** `discovery.lessons.data.l07-procedural-instancing` · `discovery.lessons.scenes.l07-procedural-instancing`
- **Camera:** `{:position [5.2 3.2 6.2] :fov 45}` -> target `[0 1.2 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:vessel/profile` | Choice | `:amphora` | `:amphora`, `:chalice`, `:spindle`, `:goblet` |
| `:vessel/segments` | Range | `32` | `8` – `48` (step `4`) |
| `:swarm/count` | Range | `180` | `40` – `320` (step `20`) |
| `:swarm/orbit-radius` | Range | `3.2` | `2.2` – `4.8` (step `0.2`) |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **Inside `BufferGeometry`:** Under the hood, every 3D geometry stores flat GPU arrays of `[x y z]` vertex positions, triangle index triples, and surface normals for shading. Calling `(.computeVertexNormals)` calculates smooth lighting normals across curved procedural vertices automatically.
- **`LatheGeometry` & Back-Face Culling:** Revolving a 2D `[radius, y]` outline `360°` around `+Y` turns a vessel like a potter's wheel. For speed, GPUs skip drawing triangle backs (*back-face culling*), so setting `:side THREE/DoubleSide` makes the hollow inside wall visible too.
- **Draw Calls & `InstancedMesh`:** Every separate `[:mesh]` triggers its own CPU-to-GPU **draw call**, slowing down fast past ~100 objects. `[:instancedMesh]` draws 40–320 copies of one shared geometry and material in **1 single draw call** using per-shard 4×4 transform matrices:

```text
  320 x [:mesh]        --> 320 React nodes + 320 GPU draw calls
  1 x [:instancedMesh] -->   1 React node  +   1 GPU draw call (40..320 shards)
```

- **GPU VRAM & `.dispose()`:** JavaScript's garbage collector frees CPU objects, *not* vertex buffers allocated in graphics-card memory (VRAM). Calling `(r3f/use-dispose! lathe-geom)` explicitly frees old GPU buffers whenever `profile` or `segments` changes or the lesson unmounts.

## 1. Understand the Problem

- **Unknown:** How do we revolve custom 2D profile curves into smooth 3D vessels (`THREE.LatheGeometry`) and orbit up to 320 crystalline shards in **1 GPU draw call** without leaking WebGL buffers or allocating GC garbage per frame?
- **Given:** Pure 2D `[r y]` profile points (`:amphora`, `:chalice`, `:spindle`), `:vessel/segments` (8–48), `:swarm/count` (40–320), `:swarm/orbit-radius`, and `discovery.r3f` instancing/disposal helpers.
- **Condition:** Profile radii stay $\ge 0$; `THREE.LatheGeometry` is memoized and disposed via `r3f/use-dispose!`; `[:instancedMesh]` packs static seeds into a flat `Float32Array`, reuses scratch `Object3D`/`Color`, and remounts cleanly via `^{:key count}`.

```text
  2D Profile [r, y]    Revolve 0..2*pi     [:instancedMesh {:args [nil nil N]}]
    |  * (0.56, 2.74)    _________         1 Geometry + 1 Material + Float32
    | /                 /         \               |
    |*   (0.96, 1.32) ->|  Vessel  | <~~ [40..320 Shards in 1 Draw Call!]
    | \                 \_________/    Float32Array -> r3f/apply-instance!
    |__* (0.54, 0.00)  (use-dispose!)  + mark-instances-dirty! (0 alloc!)
```

## 2. Devise a Plan

1. **Author Pure 2D Profiles & Orbit Seeds:** Store `:amphora`, `:chalice`, and `:spindle` `[r y]` curves plus deterministic `shard-seed`, `shard-transform`, and `shard-color` in `discovery.lessons.data.l07-procedural-instancing`.
2. **Memoize & Dispose `LatheGeometry`:** Convert `[r y]` tuples to `THREE.Vector2` points inside `react/useMemo`, compute vertex normals, and guard the geometry with `(r3f/use-dispose! lathe-geom)`.
3. **Batch Shards into `[:instancedMesh]`:** Pre-pack seeds into a `Float32Array` (`build-seed-buffer`), pre-allocate one `THREE.Object3D` and `THREE.Color`, write colors in `useEffect`, and update matrices per frame via `apply-swarm-transforms!` (`r3f/apply-instance!` + `r3f/mark-instances-dirty!`).

## 3. Carry Out the Plan

```clojure
;; Zero-alloc batch matrix upload across all 40..320 shards (1 draw call!)
(defn- apply-swarm-transforms! [^js inst-mesh ^js dummy-obj ^js seed-buf cnt t]
  (dotimes [i cnt]
    (let [base   (* i seed-stride)
          az0    (aget seed-buf base)
          radius (aget seed-buf (+ base 1))
          y-base (aget seed-buf (+ base 2))
          bob    (aget seed-buf (+ base 3))
          speed  (aget seed-buf (+ base 4))
          phase  (aget seed-buf (+ base 5))
          sc     (aget seed-buf (+ base 6))
          az     (+ az0 (* speed t))
          y      (+ y-base (* bob (js/Math.sin (+ phase (* t 1.4)))))
          rx     (+ phase (* t 1.2))
          ry     (+ az (* t 0.8))
          rz     (* 0.5 (js/Math.sin (+ phase t)))]
      (r3f/apply-instance! inst-mesh i dummy-obj
                           (* radius (js/Math.cos az)) y (* radius (js/Math.sin az))
                           rx ry rz sc (* 1.45 sc) sc)))
  (r3f/mark-instances-dirty! inst-mesh))

;; Procedural LatheGeometry + Single-Draw-Call InstancedMesh (l07_procedural_instancing.cljs)
(let [dummy-obj     (react/useMemo #(THREE/Object3D.) #js [])
      scratch-color (react/useMemo #(THREE/Color.) #js [])
      seed-buf      (react/useMemo #(build-seed-buffer count orbit-radius)
                                   #js [count orbit-radius])
      lathe-geom    (react/useMemo
                     (fn []
                       (let [pts   (data/vessel-profile-points profile)
                             vec2s (into-array
                                    (map (fn [[r y]] (THREE/Vector2. r y)) pts))]
                         (doto (THREE/LatheGeometry. vec2s segments)
                           (.computeVertexNormals))))
                     #js [profile segments])]
  (r3f/use-dispose! lathe-geom)
  [:group
   [:mesh {:ref vessel-ref :geometry lathe-geom :cast-shadow true :receive-shadow true}
    [:meshStandardMaterial {:color "#cbd5e1" :roughness 0.22 :metalness 0.80
                            :side THREE/DoubleSide}]]
   ^{:key count}
   [:instancedMesh {:ref inst-ref :args [nil nil count]
                    :cast-shadow true :frustum-culled false}
    [:octahedronGeometry {:args [0.12 0]}]
    [:meshStandardMaterial {:roughness 0.25 :metalness 0.65}]]])
```

**Host Interop Note:** Three.js `BufferGeometry` objects allocate GPU vertex/index buffers outside JavaScript's garbage collector—always call `(r3f/use-dispose! lathe-geom)` so old geometries free VRAM whenever `profile` or `segments` changes. Likewise, `InstancedMesh` fixes `instanceMatrix` capacity at mount time, so wrapping it in `^{:key count}` ensures a clean remount whenever `:swarm/count` changes.

**Why Flat `Float32Array` + Scratch Objects?** Pre-packing static shard seeds (`azimuth0`, `radius`, `y-base`, `bob-amp`, `speed`, `phase`, `scale`) once when `:swarm/count` or `:swarm/orbit-radius` changes—and reusing one `THREE/Object3D` and `THREE/Color` via `react/useMemo`—ensures `useFrame` performs zero Clojure map lookups or heap allocations across all 320 shards.

## 4. Look Back & Extend

- **Rich Hickey Reflection:** Honest host interop means keeping the mathematical curves (`[r y]` vectors) pure and simple while giving manual GPU allocations explicit, deterministic lifetime hooks (`useMemo` + `use-dispose!`).
- **Comparison with `tcoppex/cljs-r3f-projects`:** Mounting 320 individual `[:mesh]` elements creates 320 React nodes and 320 WebGL draw calls; instancing with a flat `Float32Array` seed buffer and scratch `Object3D`/`Color` delivers 1 draw call and zero GC pressure.
- **Try It Live:** Slide **Radial Segments** down to `8` and up to `48`, then orbit above `:amphora` to see how segments shape silhouettes and why `THREE/DoubleSide` reveals the inner wall.
- **Hands-On Exercises:**
  1. **Design a flared goblet profile** — Add a `:goblet` profile curve in `data/l07_procedural_instancing.cljs` with a narrow stem and wide bowl, ensuring all radii remain $\ge 0$.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l07_procedural_instancing.cljs`, add `:goblet` `[r y]` points to `profiles` (keeping all `r >= 0`), and register `{:value :goblet :label "Goblet"}` in `src/discovery/catalog.cljs`. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to revolve the goblet live in WebGL.

     </details>
  2. **Animate per-instance colors** — Animate per-shard hue over time in `useFrame` using `r3f/set-instance-color!` and `r3f/mark-instance-colors-dirty!`.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l07_procedural_instancing.cljs`, export `animated-shard-color`, and in `src/discovery/lessons/scenes/l07_procedural_instancing.cljs`, loop inside `useFrame` calling `r3f/set-instance-color!` (reusing `scratch-color`) followed by `r3f/mark-instance-colors-dirty!`. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to watch 220 shards ripple in rainbow hues live in WebGL.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Custom `BufferGeometry` & Vertex Normals:** Revolve 2D `[r y]` profiles into `THREE.LatheGeometry`, recompute vertex normals, and enable `THREE/DoubleSide`.
- **Single-Draw-Call `InstancedMesh`:** Render up to 320 animated shards in 1 GPU draw call using typed `Float32Array` seeds and scratch `Object3D`/`Color`.
- **Deterministic GPU VRAM Cleanup:** Pair procedural geometries and textures with `r3f/use-dispose!` so GPU buffers never leak across swaps.
- **Keying Fixed-Capacity Instance Buffers:** Re-mount `[:instancedMesh]` cleanly with `^{:key count}` when total buffer capacity increases.

---

> **Previous:** [Lesson 06 — Data-Driven 3D Artefacts](06-data-driven-artefacts.md) · **Next:** [Lesson 08 — Capstone: The Neon Cyber-Pavilion](08-cyber-pavilion-capstone.md)
