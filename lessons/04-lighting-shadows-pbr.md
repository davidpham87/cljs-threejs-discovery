# Lesson 04: Light, Shadow & PBR Materials

- **Lesson ID:** `:04-lighting-pbr`
- **Level:** Intermediate
- **Namespaces:** `discovery.lessons.data.l04-lighting` · `discovery.lessons.scenes.l04-lighting`
- **Camera:** `{:position [4.2 3.2 5.4] :fov 45}` -> target `[0 1.0 0]`

### Interactive Controls

| Key | Type | Default | Range / Options |
|-----|------|---------|-----------------|
| `:pbr/roughness` | Range | `0.25` | `0.05` – `1.0` (step `0.05`) |
| `:pbr/metalness` | Range | `0.75` | `0.0` – `1.0` (step `0.05`) |
| `:pbr/light-angle-deg` | Range | `45` | `0` – `360` (step `5°`) |
| `:pbr/key-intensity` | Range | `2.5` | `0.5` – `4.0` (step `0.25`) |
| `:pbr/shadows?` | Toggle | `true` | `true` / `false` |

---

## 0. Three.js & 3D Concepts (No Prior Rendering Needed)

- **Surface Normals:** Every triangle in a 3D mesh carries an invisible outward arrow called a **normal** (`N`) telling WebGL which direction the face points. Faces aimed toward a light shine brightly; faces turned away fall into shade:

```text
  Light Ray  \     N ^  (faces light -> bright)
              v   ___/___     (faces away -> shaded)   \ N
```

- **PBR (`roughness` & `metalness`):** *Physically-Based Rendering* models real materials using two `0.0`–`1.0` dials (compare the left matte sphere `0.92 / 0.0` with the right chrome sphere `0.12 / 0.95`): **roughness** controls mirror-sharp gloss (`0.05`) vs. chalky scatter (`1.0`), while **metalness** separates non-metals like plastic or stone (`0.0`) from conductors like chrome or gold (`1.0`):

```text
  metalness 0.0 (Non-Metal)         metalness 1.0 (Conductor)
  roughness 0.1 -> Glossy Plastic   roughness 0.1 -> Mirror Chrome
  roughness 0.9 -> Matte Chalk      roughness 0.9 -> Brushed / Frosted Metal
```

- **Environment Maps (`envMap`):** Shiny metal acts like a mirror—inside an empty black void it reflects pure blackness! Wrapping a studio reflection image (`envMap`) around the scene gives metallic spheres softbox highlights to reflect.
- **SpotLight Cone & Physical Decay:** A `[:spotLight]` shines a theater cone with beam width `:angle` and soft edge fade `:penumbra`. Three.js `r170` dims lights physically by inverse-square distance (`decay = 2`), so `:decay 0` keeps studio brightness steady.
- **Shadow Maps & Bias:** Shadows require a second hidden render! With `:cast-shadow true`, the GPU draws a depth image from the spotlight's viewpoint (`shadow-mapSize` `1024×1024`) to see what blocks light. A small `shadow-bias` (`-0.0005`) prevents striped self-shadow artifacts (*shadow acne*), and meshes opt in via `:cast-shadow` / `:receive-shadow`.

## 1. Understand the Problem

- **Unknown:** How do PBR material parameters (`roughness`, `metalness`), environment reflections, spherical light placement, and shadow-map settings interact to produce realistic lighting and shadows?
- **Given:** `:pbr/roughness`, `:pbr/metalness`, `:pbr/light-angle-deg`, `:pbr/key-intensity`, `:pbr/shadows?`, and `discovery.math/spherical->cartesian`.
- **Condition:** `[r3f/canvas]` enables `:shadows true`; the key `:spotLight` uses `:decay 0`, `:cast-shadow`, and **string keys** (`"shadow-mapSize-width"`, `"shadow-mapSize-height"`, `"shadow-bias"`) to bypass Reagent camelCasing; procedural environment textures are disposed via `r3f/use-dispose!`.

```text
          +Y
          |   * Key SpotLight @ spherical(r=5.6, az, polar=42 deg)
          |  /|\
          | / | \   x = r * sin(polar) * sin(az)
          |/  |  \  y = r * cos(polar)
       [PBR Totem]  z = r * sin(polar) * cos(az)
      ==============\======= Ground Disc (:receive-shadow true)
       (1024x1024 Shadow Map Frustum)
```

## 2. Devise a Plan

1. **Compute Light Coordinates Purely:** Convert `:pbr/light-angle-deg` with `m/deg->rad` and call `m/spherical->cartesian` in `discovery.lessons.data.l04-lighting/light-position`.
2. **Generate Offline Studio Reflections:** Draw a softbox gradient onto an offscreen `<canvas>` inside `react/useMemo`, tag it `THREE/EquirectangularReflectionMapping` + `THREE/SRGBColorSpace`, and register `(r3f/use-dispose! env-tex)`.
3. **Wire Shadow Maps & Reference Spheres:** Enable `:cast-shadow` / `:receive-shadow` on pedestal, hero sphere, torus, and reference spheres (matte coral vs. mirror chrome), passing nested spotlight shadow props with string keys and pairing `:hemisphereLight` + fill `:directionalLight` so shadow interiors stay readable.

## 3. Carry Out the Plan

```clojure
;; Pure spherical light placement in discovery.lessons.data.l04-lighting
(defn light-position [light-angle-deg]
  (m/spherical->cartesian 5.6 (m/deg->rad (double light-angle-deg)) (m/deg->rad 42.0)))

;; Procedural studio env map + R3F string-key shadow piercing in l04_lighting.cljs
(let [env-tex (react/useMemo make-studio-env-texture #js [])]
  (r3f/use-dispose! env-tex)
  [:group
   [:hemisphereLight {:args ["#bae6fd" "#0f172a" 0.42]}]
   [:spotLight {"shadow-mapSize-width" 1024
                "shadow-mapSize-height" 1024
                "shadow-bias" -0.0005
                :position (:light/position key-light)
                :intensity (:light/intensity key-light)
                :angle (:light/angle key-light)
                :penumbra (:light/penumbra key-light)
                :decay 0
                :cast-shadow (:light/cast-shadow key-light)}]
   [:mesh {:position (:light/position key-light)}
    [:sphereGeometry {:args [(:light/orb-radius key-light) 16 16]}]
    [:meshBasicMaterial {:color "#fef08a"}]]
   [:mesh {:position (:sphere/position hero-sphere)
           :cast-shadow true :receive-shadow true}
    [:sphereGeometry {:args [(:sphere/radius hero-sphere) 36 36]}]
    [:meshStandardMaterial {:color (:sphere/color hero-sphere)
                            :roughness (:sphere/roughness hero-sphere)
                            :metalness (:sphere/metalness hero-sphere)
                            :env-map env-tex
                            :env-map-intensity 0.9}]]])
```

**Host Interop Note:** Reagent rewrites kebab-case keywords (`:shadow-mapSize-width` -> `shadowMapSizeWidth`), breaking R3F's nested property piercing (`light.shadow.mapSize.width`). Passing **string keys** (`"shadow-mapSize-width"`) preserves the hyphens for R3F! Setting `:decay 0` prevents Three.js `0.170.0` inverse-square attenuation from darkening the spotlight, while the orbiting yellow orb uses `[:meshBasicMaterial]` so it stays bright regardless of lighting.

## 4. Look Back & Extend

- **Rich Hickey Reflection:** Pure coordinate math (`light-position` via `spherical->cartesian`) stays Node-testable, while Three.js host quirks (`"shadow-mapSize-width"`, `:decay 0`, `THREE/SRGBColorSpace`, and `use-dispose!`) stay isolated and explicit at the scene boundary.
- **Comparison with `tcoppex/cljs-r3f-projects`:** Pre-r155 demos relied on legacy light decay and often missed Reagent's keyword camelCase trap on shadow maps. Generating an equirectangular `CanvasTexture` offline also avoids external HDR/EXR downloads.
- **Hands-On Exercises:**
  1. **Shadow resolution vs. acne** — Lower `"shadow-mapSize-width"` / `"shadow-mapSize-height"` to `256` and set `"shadow-bias"` to `0.0` to observe pixelated shadow edges and surface acne.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l04_lighting.cljs`, set `:light/shadow-map-size 256` and `:light/shadow-bias 0.0` on `:pbr/key-light`, and pass them into `^{:key (str shadow-map-size "-" shadow-bias)} [:spotLight ...]` in `src/discovery/lessons/scenes/l04_lighting.cljs`. Click **"Show Answer & Live Result"** in the studio's **Pólya Guide** tab to see blocky shadows and shadow acne live in WebGL.

     </details>
  2. **Three-point studio rig** — Add a cool rim `:pointLight` at `(+ light-angle-deg 180)` degrees using `data/light-position` and `:decay 0` to separate silhouettes from the dark backdrop.
     <details><summary>Click for Answer & Live Studio Hint</summary>

     In `src/discovery/lessons/data/l04_lighting.cljs`, compute `:pbr/rim-light` at `(light-position (+ safe-angle 180.0))`, and in `src/discovery/lessons/scenes/l04_lighting.cljs`, mount a cool cyan `[:pointLight ... :decay 0]` plus orb marker opposite the warm key spotlight. Click **"Show Answer & Live Result"** in the **Pólya Guide** tab to view the three-point rim highlight live in WebGL.

     </details>

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **PBR Surface Calibration (Roughness & Metalness):** Control mirror vs. chalk highlights via `:roughness` and dielectric vs. metallic reflectance via `:metalness`.
- **Environment Reflections (`envMap`):** Supply a studio reflection `CanvasTexture` so smooth metals gleam even in dark studio backdrops.
- **Spherical Coordinates & Three.js r170 Decay:** Place spot/point lights with `spherical->cartesian` and pass `:decay 0` so physical falloff does not dim studio rigs.
- **Shadow Maps & Reagent Dash-Piercing:** Enable shadows with string keys (`"shadow-mapSize-width"`, `"shadow-bias"`) and dispose procedural textures deterministically.

---

> **Previous:** [Lesson 03 — Time & Motion](03-time-and-motion.md) · **Next:** [Lesson 05 — Raycasting, Interaction & Damped Motion](05-interaction-and-damping.md)
