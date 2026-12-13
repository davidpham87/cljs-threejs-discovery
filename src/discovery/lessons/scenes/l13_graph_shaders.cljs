(ns discovery.lessons.scenes.l13-graph-shaders
  "GLSL vertex & fragment shaders for GPU-morphed 10k-node EmbeddingGemma 2
   scatter/graph layout transitions and cosine-thresholded edge filtering.")

(def node-vertex-glsl
  "uniform float uMorph;
uniform float uPointScale;
uniform float uDpr;
uniform float uActiveCluster;
uniform vec3 uPalette[8];
attribute vec3 aFrom;
attribute vec2 aClusterDeg;
varying vec3 vColor;
varying float vAlpha;
void main() {
  int cid = int(clamp(floor(aClusterDeg.x + 0.5), 0.0, 7.0));
  float deg = aClusterDeg.y;
  vec3 p = mix(aFrom, position, uMorph);
  bool isActive = (uActiveCluster < -0.5) ||
                  (abs(float(cid) - uActiveCluster) < 0.4);
  vColor = uPalette[cid];
  vAlpha = isActive ? 0.92 : 0.10;
  vec4 mvPos = modelViewMatrix * vec4(p, 1.0);
  float baseSz = mix(3.4, 9.2, deg) * uPointScale;
  float cMult = isActive ? 1.0 : 0.52;
  gl_PointSize = clamp((baseSz * cMult * uDpr * 11.5) / max(1.6, -mvPos.z),
                       1.8, 22.0);
  gl_Position = projectionMatrix * mvPos;
}")

(def node-fragment-glsl
  "varying vec3 vColor;
varying float vAlpha;
void main() {
  vec2 p = gl_PointCoord * 2.0 - 1.0;
  float r2 = dot(p, p);
  if (r2 > 1.0) discard;
  float core = smoothstep(1.0, 0.12, r2);
  vec3 lit = mix(vColor * 0.85, min(vec3(1.0), vColor + 0.28), core * 0.45);
  gl_FragColor = vec4(lit, vAlpha * core);
}")

(def edge-vertex-glsl
  "uniform float uMorph;
uniform float uMinCos;
uniform float uActiveCluster;
uniform vec3 uPalette[8];
attribute vec3 aFrom;
attribute vec3 aEdgeMeta;
varying vec3 vColor;
varying float vAlpha;
void main() {
  int cu = int(clamp(floor(aEdgeMeta.x + 0.5), 0.0, 7.0));
  int cv = int(clamp(floor(aEdgeMeta.y + 0.5), 0.0, 7.0));
  float cosW = aEdgeMeta.z;
  vec3 p = mix(aFrom, position, uMorph);
  bool cosOk = (cosW >= uMinCos);
  bool cOk = (uActiveCluster < -0.5) ||
             ((abs(float(cu) - uActiveCluster) < 0.4) &&
              (abs(float(cv) - uActiveCluster) < 0.4));
  vColor = 0.5 * (uPalette[cu] + uPalette[cv]);
  float strength = smoothstep(uMinCos, 1.0, cosW);
  vAlpha = (cosOk && cOk) ? mix(0.14, 0.52, strength) : 0.0;
  gl_Position = projectionMatrix * modelViewMatrix * vec4(p, 1.0);
}")

(def edge-fragment-glsl
  "varying vec3 vColor;
varying float vAlpha;
void main() {
  if (vAlpha <= 0.005) discard;
  gl_FragColor = vec4(vColor, vAlpha);
}")
