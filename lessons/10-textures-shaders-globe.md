# Lesson 10 — Textures, Shaders & The Living Globe

Wrap 3D geometry in rich multi-map **PBR textures** painted from real **Natural Earth 110m TopoJSON** continents, overlay crisp 3D country borders (`[:lineSegments]`), and swap live to custom **GLSL shaders** (`THREE.ShaderMaterial`) that bend vertices and paint every pixel directly on the GPU.

---

## Concepts (Zero Prior Rendering Knowledge Required)

- **Textures & UV Mapping (`u, v` coordinates):** A **texture** is a 2D picture wrapped around a 3D triangle mesh like gift wrap around a globe. Every vertex stores `(u, v)` coordinates in `[0, 1] × [0, 1]` telling the GPU which pixel `(px, py)` to sample.
- **TopoJSON Vector Cartography (`discovery.topojson`):** Unlike GeoJSON (which duplicates shared country borders), **TopoJSON** stores every shared border once as a quantized, delta-encoded **arc** (`[[x0 y0] [dx1 dy1] ...]`) plus a global `:transform` (`scale` + `translate`). Polygons reference arcs by integer index—using bitwise complement `(bit-not idx)` when traversing an arc in reverse!
- **Multi-Map PBR Materials (`MeshStandardMaterial`):** One sphere wears three synchronized `512 × 256` canvas texture maps (from `:topojson` Earth masks or `:procedural` fallback):
  - **Albedo (`:map`, sRGB):** Base surface color (deep navy ocean, tropical/arid/temperate continents, polar ice sheets).
  - **Bump (`:bump-map`, linear grayscale):** Per-pixel mountain relief (`bump-scale`) without extra triangles.
  - **Roughness (`:roughness-map`, linear grayscale):** Controls mirror shine per pixel—oceans stay glossy (`0.18`) while continents stay matte (`0.86`)!
  - **Cloud Layer (`:transparent true`):** A second slightly larger sphere (`1.635` vs. `1.60`) rotating faster with soft cloud alpha.
- **Vertex & Fragment Shaders (GPU Programs):** Vertex shaders displace vertices along `normal * wave(position, uTime)` (`Vertex Waves`); Fragment shaders compute Fresnel rim halos, 3D seam-free noise contours, and cel-shaded toon bands directly per screen pixel.

---

## TopoJSON + PBR + Shader Pipeline (CPU → GPU)

```text
+-----------------------------------------------------------------------------+
|  1. CPU (discovery.topojson + l10_textures_shaders)                         |
|     - Decode delta arcs -> [lon, lat] -> SphereGeometry XYZ & 512x256 mask  |
|     - Skip |dlon| > 180 deg jumps in LineSegments; unwrap rings for canvas  |
|     - Textures: Albedo (SRGBColorSpace), Bump & Roughness (Linear)          |
|     - Uniforms: uTime, uMode, uWaveAmp, uFresnelPower, uSunDir              |
+-----------------------------------------------------------------------------+
                                      |
                                      v
+-----------------------------------------------------------------------------+
|  2. VERTEX SHADER  (runs on every 3D vertex)                                |
|     displaced = position + normal * wave(position, uTime);                  |
|     gl_Position = projectionMatrix * modelViewMatrix * vec4(displaced, 1.0);|
+-----------------------------------------------------------------------------+
                                      |  (GPU interpolates varyings)
                                      v
+-----------------------------------------------------------------------------+
|  3. FRAGMENT SHADER  (runs on every screen pixel inside triangles)          |
|     Computes PBR maps or Fresnel rim glow, 3D noise contours, toon bands    |
|     -> gl_FragColor = vec4(r, g, b, alpha);                                 |
+-----------------------------------------------------------------------------+
```

---

## Typical Things Shaders Exist For

| Effect | Vertex or Fragment? | Core Math / Technique | Example Mode in Studio |
|--------|---------------------|-----------------------|------------------------|
| **Geometry Displacement** | Vertex | Move `position` along `normal` by waves/noise in `uTime` | `Vertex Waves` |
| **Fresnel Rim / Atmosphere** | Fragment | Edge brightness proportional to `(1.0 - max(dot(N, V), 0.0))^p` | `Atmosphere` + `Fresnel Hologram` |
| **Seam-Free 3D Procedural Fields** | Fragment | Evaluate `field(vLocalPos)` in 3D XYZ—zero polar pinching or UV seam! | `3D Noise Heatmap` |
| **Non-Photorealistic Toon / Cel** | Fragment | Quantize `dot(W, L)` lighting into discrete step bands + ink edge | `Toon / Cel` |
| **Multi-Map PBR Surfaces** | Standard Shader | Combine sRGB `:map` + linear `:bump-map` + `:roughness-map` | `Textured Globe` |

---

## 1. Understand the Problem

- **Unknown:** How do we decode Natural Earth 110m TopoJSON borders and continents without date-line chords or horizontal canvas fill streaks, align them identically with Three.js `SphereGeometry` UVs, and still support live GLSL shader modes?
- **Given:** Quantized `countries-110m.json` topology (`595` shared arcs, `objects.land`, `objects.countries`), equirectangular `(u, v)` -> `uv->unit-xyz`, shader mode selector, `:globe/map-source` (`:topojson` | `:procedural`), and `:globe/show-topojson?`.
- **Condition:** Every shared border emits once in `[:lineSegments]` skipping `|dlon| > 180°` jumps; unwrapped equirectangular rings (`ring->equirect-subpaths`) split/shift `±360°` wraps (Fiji, Chukotka, Wrangel) and close Antarctica across `-90°` before `"evenodd"` fill (preserving inland lakes like the Caspian Sea); all textures/buffers dispose cleanly via `r3f/use-dispose!`.

---

## 2. Devise a Plan

1. **Pure TopoJSON Decoder (`discovery.topojson`):** Decode delta arcs, reverse negative `(bit-not idx)` refs, stitch polygon rings, project `lon-lat->sphere-xyz` matching Three.js `SphereGeometry`, emit deduplicated `arcs->segment-coords`, and unwrap/split rings cleanly (`ring->equirect-subpaths`).
2. **Pure PBR & GLSL Data (`l10_textures_shaders.cljs`, `l10_shaders.cljs`):** Evaluate `sample-earth-texel` (with TopoJSON land mask) and `sample-globe-texel` (procedural fallback) in 3D unit XYZ so `u = 0` equals `u = 1`, and expose pure GLSL shader strings.
3. **Scene Assembly (`scenes/l10_textures_shaders.cljs`):** Fetch `"data/countries-110m.json"` once with cancellation guard (booting immediately with `topo/sample-topology`), paint `512 × 256` PBR canvases, mount `[:lineSegments]` inside the same spinning `[:group {:ref globe-ref}]` as the globe mesh, and dispose all GPU buffers via `r3f/use-dispose!`.

---

## 3. Carry Out the Plan

```clojure
;; Spin both the PBR/Shader sphere and 3D TopoJSON borders in lockstep
[:group {:ref globe-ref}
 (globe-sphere spec maps globe-mat)
 (when (:globe/show-topojson? spec)
   [:line-segments {:geometry topo-geom}
    [:line-basic-material
     {:color "#bae6fd" :transparent true :opacity 0.55}]])]
```

---

## 4. Look Back & Extend

### Exercises (Try Clicking "Show Answer & Live Result" in the Studio!)

1. **Expose UV Wrapping, Bump Relief & Specular Oceans:** Turn on `:globe/show-uv-grid?`, hide clouds, keep `:globe/map-source :topojson` + `:globe/show-topojson? true`, and raise `:globe/bump-scale` to `0.16` to trace 30-degree meridians/parallels converging seamlessly over real continents while glossy oceans catch specular sunlight.
2. **GPU Vertex Waves + Solar Fresnel Rim:** Switch to `:vertex-waves` (`wave-amp 0.20`, `fresnel-power 2.0`) to observe GPU vertex displacement working in parallel with expanding 3D TopoJSON border lines, the Fresnel atmosphere shell, and orbital probe ring.

---

## 5. What You Should Know (End-of-Lesson Checklist)

By the end of this lesson, you should be able to:

- **Multi-Map PBR Spherical UV Alignment:** Combine sRGB albedo/clouds with linear bump and roughness maps wrapped seamlessly across date-line UVs.
- **Pure TopoJSON Decoding & Antimeridian Safety:** Decode delta-encoded quantized arcs (`~idx` reversal) and split `>180 deg` jumps so Earth borders align without streaks.
- **Vertex vs. Fragment GLSL Shaders:** Displace surface normals in vertex shaders (`gl_Position`) and craft Fresnel/noise/toon lighting in fragment shaders.
- **Uniforms, Varyings & Shader Contracts:** Sync animated `uTime` and `uWaveAmp` uniforms from ClojureScript without redeclaring Three.js built-ins.
