(ns discovery.lessons.data.l10-shaders
  "Pure GLSL shader sources and mode-code registry for Lesson 10.
   Zero Three.js, React, Reagent, or DOM imports.")

(def mode->code
  "Maps :globe/shader-mode keywords to float codes for ShaderMaterial uMode."
  {:textured-pbr 0.0
   :vertex-waves 1.0
   :fresnel-holo 2.0
   :procedural-noise 3.0
   :toon-cel 4.0})

(def atmosphere-vertex-glsl
  "Vertex shader for the outer Fresnel atmosphere glow shell."
  "varying vec3 vViewNormal;
varying vec3 vViewDir;
varying vec3 vWorldNormal;

void main() {
  vec4 mvPos = modelViewMatrix * vec4(position, 1.0);
  vViewNormal = normalize(normalMatrix * normal);
  vViewDir = normalize(-mvPos.xyz);
  vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
  gl_Position = projectionMatrix * mvPos;
}")

(def atmosphere-fragment-glsl
  "Fragment shader computing day-modulated Fresnel limb glow."
  "uniform float uFresnelPower;
uniform float uGlowStrength;
uniform vec3 uGlowColor;
uniform vec3 uSunDir;

varying vec3 vViewNormal;
varying vec3 vViewDir;
varying vec3 vWorldNormal;

void main() {
  vec3 N = normalize(vViewNormal);
  vec3 V = normalize(vViewDir);
  vec3 W = normalize(vWorldNormal);
  float fresnel = pow(max(1.0 - max(dot(N, V), 0.0), 0.0001), uFresnelPower);
  float day = 0.38 + 0.62 * smoothstep(-0.35, 0.55, dot(W, normalize(uSunDir)));
  float alpha = clamp(fresnel * day * uGlowStrength, 0.0, 0.95);
  gl_FragColor = vec4(uGlowColor, alpha);
}")

(def globe-vertex-glsl
  "Vertex shader supporting wave normal displacement and view-space varyings."
  "uniform float uTime;
uniform float uMode;
uniform float uWaveAmp;

varying vec2 vUv;
varying vec3 vLocalPos;
varying vec3 vViewNormal;
varying vec3 vViewDir;
varying vec3 vWorldNormal;
varying float vDisp;

void main() {
  float wave = sin(position.y * 5.0 + uTime * 2.4)
             * cos(position.x * 3.8 - uTime * 1.7)
             + 0.5 * sin(position.z * 6.2 + uTime * 1.9);
  float disp = (uMode > 0.5 && uMode < 1.5) ? wave * uWaveAmp : 0.0;
  vec3 displaced = position + normal * disp;
  vec4 mvPos = modelViewMatrix * vec4(displaced, 1.0);

  vUv = uv;
  vLocalPos = normalize(position);
  vViewNormal = normalize(normalMatrix * normal);
  vViewDir = normalize(-mvPos.xyz);
  vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
  vDisp = disp;
  gl_Position = projectionMatrix * mvPos;
}")

(def globe-fragment-glsl
  "Multi-mode fragment shader illustrating vertex waves, Fresnel holograms,
   3D procedural noise heatmaps, and cel-shaded toon outlines."
  "uniform float uTime;
uniform float uMode;
uniform float uFresnelPower;
uniform vec3 uSunDir;
uniform vec3 uAccentColor;

varying vec2 vUv;
varying vec3 vLocalPos;
varying vec3 vViewNormal;
varying vec3 vViewDir;
varying vec3 vWorldNormal;
varying float vDisp;

float planetField(vec3 p) {
  float a = sin(p.x * 3.2 + 0.4) * cos(p.y * 2.7 - 0.3) * sin(p.z * 3.5 + 0.8);
  float b = 0.50 * sin(p.x * 6.9 - p.z * 5.1 + 1.1) * cos(p.y * 5.6 + 0.5);
  float c = 0.25 * cos(p.y * 11.4 + p.x * 8.3 - p.z * 9.7);
  return clamp(0.5 + 0.45 * (a + b + c), 0.0, 1.0);
}

vec3 heatRamp(float t) {
  vec3 c0 = vec3(0.08, 0.12, 0.38);
  vec3 c1 = vec3(0.06, 0.65, 0.86);
  vec3 c2 = vec3(0.20, 0.83, 0.52);
  vec3 c3 = vec3(0.96, 0.65, 0.14);
  vec3 c4 = vec3(0.94, 0.27, 0.27);
  if (t < 0.25) return mix(c0, c1, t * 4.0);
  if (t < 0.50) return mix(c1, c2, (t - 0.25) * 4.0);
  if (t < 0.75) return mix(c2, c3, (t - 0.50) * 4.0);
  return mix(c3, c4, (t - 0.75) * 4.0);
}

void main() {
  vec3 N = normalize(vViewNormal);
  vec3 V = normalize(vViewDir);
  vec3 W = normalize(vWorldNormal);
  vec3 L = normalize(uSunDir);
  float ndotl = max(dot(W, L), 0.0);
  float fresnel = pow(max(1.0 - max(dot(N, V), 0.0), 0.0001), uFresnelPower);
  vec3 col;

  if (uMode < 1.5) {
    float crest = smoothstep(-0.18, 0.18, vDisp);
    vec3 base = mix(vec3(0.05, 0.13, 0.30), vec3(0.18, 0.78, 0.96), crest);
    col = base * (0.35 + 0.75 * ndotl) + uAccentColor * (fresnel * 0.85);
  } else if (uMode < 2.5) {
    float scan = 0.5 + 0.5 * sin(vLocalPos.y * 48.0 - uTime * 4.5);
    float mer = smoothstep(0.92, 0.99, abs(fract(vUv.x * 12.0) - 0.5) * 2.0);
    float landMask = smoothstep(0.49, 0.55, planetField(vLocalPos));
    vec3 core = vec3(0.03, 0.07, 0.16) + vec3(0.04, 0.24, 0.36) * landMask;
    col = core + uAccentColor * (fresnel * 1.15 + 0.22 * scan + 0.32 * mer);
  } else if (uMode < 3.5) {
    float h = planetField(vLocalPos + vec3(sin(uTime * 0.25) * 0.06, 0.0, 0.0));
    float contour = smoothstep(0.90, 0.97, abs(fract(h * 10.0) - 0.5) * 2.0);
    vec3 ramp = heatRamp(h) * (0.42 + 0.65 * ndotl);
    col = mix(ramp, vec3(0.97, 0.99, 1.0), contour * 0.55);
  } else {
    float land = step(0.52, planetField(vLocalPos));
    vec3 base = mix(vec3(0.07, 0.34, 0.68), vec3(0.24, 0.64, 0.34), land);
    float band = floor(ndotl * 4.0 + 0.35) / 4.0;
    float edge = smoothstep(0.22, 0.32, max(dot(N, V), 0.0));
    col = base * (0.28 + 0.82 * band) * mix(0.12, 1.0, edge);
  }

  gl_FragColor = vec4(col, 1.0);
}")
