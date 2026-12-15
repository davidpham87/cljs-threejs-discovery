(ns discovery.lessons.scenes.l13-graph-shaders
  "GLSL vertex & fragment shaders for GPU-morphed 10k-node EmbeddingGemma 2
   scatter/graph layout transitions, cosine filtering, and 3D Bézier edges.")

(def node-vertex-glsl
  "uniform float uMorph;
uniform float uPointScale;
uniform float uDpr;
uniform float uActiveCluster;
uniform float uNodeOpacity;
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
  vAlpha = isActive ? uNodeOpacity : (0.11 * uNodeOpacity);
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
  if (r2 > 1.0 || vAlpha <= 0.005) discard;
  float core = smoothstep(1.0, 0.12, r2);
  vec3 lit = mix(vColor * 0.85, min(vec3(1.0), vColor + 0.28), core * 0.45);
  gl_FragColor = vec4(lit, vAlpha * core);
}")

(def edge-vertex-glsl
  "uniform float uMorph;
uniform float uMinCos;
uniform float uActiveCluster;
uniform vec3 uPalette[8];
uniform float uCurveMode;
uniform float uCurvature;
uniform float uSegments;
uniform float uEdgeOpacity;
uniform vec3 uCentroidsFrom[8];
uniform vec3 uCentroidsTo[8];
attribute vec3 aSrcFrom;
attribute vec3 aDstFrom;
attribute vec3 aSrc;
attribute vec3 aDst;
attribute vec3 aEdgeMeta;
varying vec3 vColor;
varying float vAlpha;
void main() {
  int cu = int(clamp(floor(aEdgeMeta.x + 0.5), 0.0, 7.0));
  int cv = int(clamp(floor(aEdgeMeta.y + 0.5), 0.0, 7.0));
  float cosW = aEdgeMeta.z;
  bool cosOk = (cosW >= uMinCos);
  bool cOk = (uActiveCluster < -0.5) ||
             ((abs(float(cu) - uActiveCluster) < 0.4) &&
              (abs(float(cv) - uActiveCluster) < 0.4));
  if (!(cosOk && cOk)) {
    vAlpha = 0.0;
    vColor = vec3(0.0);
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    return;
  }
  vec3 p0 = mix(aSrcFrom, aSrc, uMorph);
  vec3 p1 = mix(aDstFrom, aDst, uMorph);
  float t = clamp(position.x / max(1.0, uSegments), 0.0, 1.0);
  float u = 1.0 - t;
  vec3 dVec = p1 - p0;
  float len = length(dVec);
  vec3 dir = (len > 1e-6) ? (dVec / len) : vec3(1.0, 0.0, 0.0);
  vec3 up = (abs(dir.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
  vec3 pRaw = cross(dir, up);
  vec3 perp1 = (length(pRaw) > 1e-6) ? normalize(pRaw) : vec3(0.0, 0.0, 1.0);
  vec3 mid = 0.5 * (p0 + p1);
  vec3 radProj = mid - dir * dot(mid, dir);
  vec3 nOut = (length(radProj) > 1e-4) ? normalize(radProj) : perp1;
  vec3 curvePos = mix(p0, p1, t);
  float h = max(0.0, uCurvature);
  if (uCurveMode > 0.5 && uCurveMode < 1.5 && len > 1e-5) {
    vec3 ctrl = mid + nOut * (len * h * 0.65);
    curvePos = u * u * p0 + 2.0 * u * t * ctrl + t * t * p1;
  } else if (uCurveMode >= 1.5 && uCurveMode < 2.5 && len > 1e-5) {
    vec3 sOff = perp1 * (len * h * 0.65);
    vec3 lift = nOut * (len * h * 0.22);
    vec3 c1 = mix(p0, p1, 1.0 / 3.0) + sOff + lift;
    vec3 c2 = mix(p0, p1, 2.0 / 3.0) - sOff + lift;
    curvePos = u * u * u * p0 + 3.0 * u * u * t * c1 +
               3.0 * u * t * t * c2 + t * t * t * p1;
  } else if (uCurveMode >= 2.5) {
    vec3 cSrc = mix(uCentroidsFrom[cu], uCentroidsTo[cu], uMorph);
    vec3 cDst = mix(uCentroidsFrom[cv], uCentroidsTo[cv], uMorph);
    float beta = clamp(h * 1.10, 0.0, 0.94);
    vec3 c1 = mix(mix(p0, p1, 1.0 / 3.0), cSrc, beta);
    vec3 c2 = mix(mix(p0, p1, 2.0 / 3.0), cDst, beta);
    curvePos = u * u * u * p0 + 3.0 * u * u * t * c1 +
               3.0 * u * t * t * c2 + t * t * t * p1;
  }
  vColor = mix(uPalette[cu], uPalette[cv], t);
  float strength = smoothstep(uMinCos, 1.0, cosW);
  vAlpha = mix(0.285 * uEdgeOpacity, uEdgeOpacity, strength);
  gl_Position = projectionMatrix * modelViewMatrix * vec4(curvePos, 1.0);
}")

(def edge-fragment-glsl
  "varying vec3 vColor;
varying float vAlpha;
void main() {
  if (vAlpha <= 0.005) discard;
  gl_FragColor = vec4(vColor, vAlpha);
}")
