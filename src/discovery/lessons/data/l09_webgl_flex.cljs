(ns discovery.lessons.data.l09-webgl-flex
  "Pure ClojureScript Flexbox layout solver and open scene spec for Lesson 9.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [clojure.string :as str]
            [discovery.math :as m]))

(def board-width 3.4)
(def board-height 2.6)
(def board-padding 0.20)
(def px-per-unit 100.0)

(def valid-render-modes
  #{:compare :webgl :html :html-in-canvas})

(def ^:private default-container
  {:container/width board-width
   :container/height board-height
   :container/padding board-padding})

(def defaults
  {:flex/render-mode :compare
   :flex/direction :row
   :flex/justify :space-between
   :flex/align :stretch
   :flex/gap 0.16
   :flex/card-depth 0.14
   :flex/tilt-deg 0
   :flex/preset :balanced})

(def item-presets
  {:balanced
   [{:item/id :hero :item/label "Hero" :item/tag "0 1 0.58"
     :item/basis 0.58 :item/grow 0.0 :item/cross 1.48 :item/color "#38bdf8"}
    {:item/id :stats :item/label "Stats" :item/tag "0 1 0.52"
     :item/basis 0.52 :item/grow 0.0 :item/cross 0.96 :item/color "#a78bfa"}
    {:item/id :actions :item/label "Actions" :item/tag "0 1 0.52"
     :item/basis 0.52 :item/grow 0.0 :item/cross 1.22 :item/color "#34d399"}]
   :hero-split
   [{:item/id :primary :item/label "Primary 2×" :item/tag "flex: 2"
     :item/basis 0.50 :item/grow 2.0 :item/cross 1.44 :item/color "#38bdf8"}
    {:item/id :metrics :item/label "Metrics 1×" :item/tag "flex: 1"
     :item/basis 0.50 :item/grow 1.0 :item/cross 1.04 :item/color "#f472b6"}
    {:item/id :feed :item/label "Feed 1×" :item/tag "flex: 1"
     :item/basis 0.50 :item/grow 1.0 :item/cross 1.24 :item/color "#34d399"}]})

(defn- safe-num
  [x fallback]
  (if (and (number? x) (not (js/Number.isNaN (double x))))
    (double x)
    fallback))

(defn resolve-preset-items
  "Returns preset item vector for key k, falling back to :balanced."
  [k]
  (get item-presets k (:balanced item-presets)))

(defn resolve-main-sizes
  "Resolves per-item main-axis sizes respecting basis, grow, and shrink."
  [items main-span gap]
  (let [n (count items)
        total-gap (* (max 0 (dec n)) (double gap))
        avail (max 0.05 (- (double main-span) total-gap))
        bases (mapv #(max 0.01 (double (:item/basis %))) items)
        total-basis (reduce + 0.0 bases)
        grows (mapv #(max 0.0 (double (or (:item/grow %) 0.0))) items)
        total-grow (reduce + 0.0 grows)
        free (- avail total-basis)]
    (cond
      (< free 0.0)
      (let [scale (/ avail (max 1e-6 total-basis))]
        {:sizes (mapv #(* % scale) bases) :remaining 0.0})
      (pos? total-grow)
      {:sizes (mapv (fn [b g] (+ b (* free (/ g total-grow)))) bases grows)
       :remaining 0.0}
      :else
      {:sizes bases :remaining (max 0.0 free)})))

(defn justify-offsets
  "Returns [lead-offset effective-step-gap] for CSS justify-content mode."
  [justify remaining n gap]
  (let [r (max 0.0 (double remaining))
        g (double gap)]
    (case justify
      :flex-end [r g]
      :center [(* 0.5 r) g]
      :space-between (if (> n 1) [0.0 (+ g (/ r (dec n)))] [0.0 g])
      :space-around (let [slot (/ r (max 1 n))] [(* 0.5 slot) (+ g slot)])
      :space-evenly (let [slot (/ r (inc n))] [slot (+ g slot)])
      [0.0 g])))

(defn align-offset
  "Returns cross-axis start offset within cross-span for CSS align-items."
  [align cross-span cross-size]
  (let [slack (max 0.0 (- (double cross-span) (double cross-size)))]
    (case align
      :flex-end slack
      :center (* 0.5 slack)
      0.0)))

(defn box-3d-coords
  "Maps top-left CSS flex box coordinates to centered Three.js Y-up [x y w h]."
  [direction inner-w inner-h m-start m-size c-start c-size]
  (let [hw (* 0.5 (double inner-w))
        hh (* 0.5 (double inner-h))]
    (if (= direction :column)
      (let [w (double c-size)
            h (double m-size)]
        [(+ (- hw) (double c-start) (* 0.5 w))
         (- hh (double m-start) (* 0.5 h))
         w h])
      (let [w (double m-size)
            h (double c-size)]
        [(+ (- hw) (double m-start) (* 0.5 w))
         (- hh (double c-start) (* 0.5 h))
         w h]))))

(defn- build-flex-box
  [direction align inner-w inner-h card-depth item m-start m-size]
  (let [col? (= direction :column)
        main-span (if col? inner-h inner-w)
        c-span (if col? inner-w inner-h)
        c-size (if (= align :stretch) c-span (min c-span (:item/cross item)))
        c-start (align-offset align c-span c-size)
        [x y w h] (box-3d-coords direction inner-w inner-h
                                 m-start m-size c-start c-size)]
    {:box/id (:item/id item) :box/label (:item/label item)
     :box/tag (:item/tag item) :box/color (:item/color item)
     :box/grow (:item/grow item) :box/basis (:item/basis item)
     :box/x x :box/y y :box/z 0.0 :box/width w :box/height h
     :box/depth card-depth :box/main-span main-span
     :box/main-start m-start :box/main-end (+ m-start m-size)}))

(defn compute-flex-layout
  "Pure Flexbox solver returning positioned 3D box maps inside container."
  [{:container/keys [width height padding]}
   {:flex/keys [direction justify align gap card-depth]} items]
  (let [inner-w (max 0.2 (- (double width) (* 2.0 (double padding))))
        inner-h (max 0.2 (- (double height) (* 2.0 (double padding))))
        main-span (if (= direction :column) inner-h inner-w)
        {:keys [sizes remaining]} (resolve-main-sizes items main-span gap)
        [lead step-gap] (justify-offsets justify remaining (count items) gap)]
    (loop [i 0 cursor lead out []]
      (if (>= i (count items))
        out
        (let [sz (nth sizes i)
              box (build-flex-box direction align inner-w inner-h card-depth
                                  (nth items i) cursor sz)]
          (recur (inc i) (+ cursor sz step-gap) (conj out box)))))))

(defn- box-in-bounds?
  [half-w half-h {:box/keys [x y width height]}]
  (let [eps 1e-5]
    (and (pos? width)
         (pos? height)
         (<= (- x (* 0.5 width)) (+ half-w eps))
         (>= (- x (* 0.5 width)) (- (- half-w) eps))
         (<= (+ x (* 0.5 width)) (+ half-w eps))
         (<= (+ y (* 0.5 height)) (+ half-h eps))
         (>= (- y (* 0.5 height)) (- (- half-h) eps)))))

(defn- non-overlapping-main?
  [boxes]
  (every? (fn [[a b]]
            (<= (:box/main-end a) (+ (:box/main-start b) 1e-5)))
          (partition 2 1 boxes)))

(defn check-layout-invariants
  "Verifies every flex box stays in bounds and non-overlapping."
  [{:container/keys [width height padding]} boxes]
  (let [inner-w (- (double width) (* 2.0 (double padding)))
        inner-h (- (double height) (* 2.0 (double padding)))
        hw (* 0.5 inner-w)
        hh (* 0.5 inner-h)]
    {:in-bounds? (every? #(box-in-bounds? hw hh %) boxes)
     :non-overlapping? (non-overlapping-main? boxes)
     :item-count (count boxes)
     :inner-width inner-w
     :inner-height inner-h}))

(defn- html-item-spec
  [direction align inner-w inner-h
   {:item/keys [id label tag color basis grow cross]}]
  (let [basis-px (js/Math.round (* px-per-unit (double basis)))
        cross-cap (if (= direction :column) inner-w inner-h)
        cross-px (js/Math.round (* px-per-unit (min cross-cap (double cross))))
        grow-str (if (= grow (js/Math.floor grow)) (str (int grow)) (str grow))
        base {:item/id id :item/label label :item/tag tag :item/color color
              :item/css-flex (str grow-str " 1 " basis-px "px")}]
    (if (= align :stretch)
      base
      (assoc base (if (= direction :column) :item/width-px :item/height-px)
             (str cross-px "px")))))

(defn html-board-spec
  "Produces pixel-matched CSS Flexbox specification for 3D <Html transform>."
  [{:container/keys [width height padding]}
   {:flex/keys [direction justify align gap]} items]
  (let [inner-w (- (double width) (* 2.0 (double padding)))
        inner-h (- (double height) (* 2.0 (double padding)))]
    {:board/width-px (js/Math.round (* px-per-unit width))
     :board/height-px (js/Math.round (* px-per-unit height))
     :board/padding-px (js/Math.round (* px-per-unit padding))
     :board/gap-px (js/Math.round (* px-per-unit gap))
     :board/flex-direction (name direction)
     :board/justify-content (name justify)
     :board/align-items (name align)
     :board/items (mapv #(html-item-spec direction align inner-w inner-h %)
                        items)}))

(defn escape-xml
  "Escapes XML special characters for safe XHTML-in-SVG embedding."
  [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")
      (str/replace "\"" "&quot;")
      (str/replace "'" "&#39;")))

(defn- svg-card-style
  [{:item/keys [css-flex color width-px height-px]}]
  (str "box-sizing:border-box;display:flex;flex-direction:column;"
       "justify-content:space-between;align-items:flex-start;gap:2px;"
       "min-width:0;min-height:0;padding:6px 7px;"
       "border:1px solid rgba(148,163,184,0.28);"
       "border-top:4px solid " (escape-xml (or color "#38bdf8")) ";"
       "border-radius:7px;background:rgba(15,23,42,0.92);color:#f8fafc;"
       "overflow:hidden;flex:" (escape-xml (or css-flex "1 1 50px")) ";"
       (when width-px (str "width:" (escape-xml width-px) ";"))
       (when height-px (str "height:" (escape-xml height-px) ";"))))

(defn- svg-card-html
  [{:item/keys [label tag color] :as item}]
  (let [c (escape-xml (or color "#38bdf8"))
        title-st (str "font-size:11px;font-weight:700;line-height:1.15;"
                      "white-space:nowrap;overflow:hidden;"
                      "text-overflow:ellipsis;max-width:100%")
        meta-st (str "font-family:ui-monospace,monospace;font-size:10px;"
                     "color:#94a3b8;line-height:1.15;white-space:nowrap;"
                     "overflow:hidden;text-overflow:ellipsis;max-width:100%")
        pill-st (str "padding:1px 4px;border-radius:9999px;white-space:nowrap;"
                     "background:rgba(52,211,153,0.14);"
                     "border:1px solid rgba(52,211,153,0.45);"
                     "font-family:system-ui,sans-serif;font-size:8.5px;"
                     "font-weight:700;color:" c)]
    (str "<div style=\"" (svg-card-style item) "\">"
         "<span style=\"" title-st "\">" (escape-xml label) "</span>"
         "<span style=\"" meta-st "\">" (escape-xml tag) "</span>"
         "<span style=\"" pill-st "\">Live CanvasTex</span></div>")))

(defn- svg-board-style
  [{:board/keys [width-px height-px padding-px gap-px
                 flex-direction justify-content align-items]}]
  (str "position:relative;box-sizing:border-box;display:flex;"
       "flex-direction:" (escape-xml (or flex-direction "row")) ";"
       "justify-content:" (escape-xml (or justify-content "space-between")) ";"
       "align-items:" (escape-xml (or align-items "stretch")) ";"
       "gap:" (or gap-px 16) "px;padding:" (or padding-px 20) "px;"
       "width:" (or width-px 340) "px;height:" (or height-px 260) "px;"
       "background:linear-gradient(160deg,#0f172a,#1e293b);"
       "border:1px solid rgba(52,211,153,0.45);border-radius:10px;"
       "font-family:system-ui,-apple-system,sans-serif;overflow:hidden;"))

(def ^:private hic-pill-html
  (str "<span style=\"position:absolute;top:4px;right:8px;"
       "padding:1px 6px;border-radius:9999px;"
       "background:rgba(15,23,42,0.9);"
       "border:1px solid rgba(56,189,248,0.55);color:#7dd3fc;"
       "font-family:ui-monospace,monospace;font-size:9px;"
       "font-weight:700\">HTML-in-Canvas</span>"))

(defn html-in-canvas-svg-str
  "Produces a self-contained XHTML-inside-SVG string matching html-board."
  [html-board]
  (let [w (or (:board/width-px html-board) 340)
        h (or (:board/height-px html-board) 260)
        cards (apply str (map svg-card-html (:board/items html-board)))]
    (str "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" w
         "\" height=\"" h "\" viewBox=\"0 0 " w " " h "\">"
         "<foreignObject x=\"0\" y=\"0\" width=\"" w "\" height=\"" h "\">"
         "<div xmlns=\"http://www.w3.org/1999/xhtml\" style=\""
         (svg-board-style html-board) "\">"
         hic-pill-html cards "</div></foreignObject></svg>")))

(def hic-vertex-glsl
  "Vertex shader rippling the HTML-in-Canvas plane gently along normal Z."
  (str "uniform float uTime;\n"
       "uniform float uRipple;\n"
       "varying vec2 vUv;\n"
       "varying float vDisp;\n\n"
       "void main() {\n"
       "  float disp = sin(uv.x * 6.283 + uTime * 2.1)\n"
       "             * cos(uv.y * 4.2 - uTime * 1.4) * uRipple;\n"
       "  vUv = uv;\n"
       "  vDisp = disp;\n"
       "  gl_Position = projectionMatrix * modelViewMatrix\n"
       "              * vec4(position + normal * disp, 1.0);\n"
       "}"))

(def hic-fragment-glsl
  "Fragment shader sampling HTML texture with glass highlight & edge glow."
  (str "uniform sampler2D uMap;\n"
       "uniform float uTime;\n"
       "varying vec2 vUv;\n"
       "varying float vDisp;\n\n"
       "void main() {\n"
       "  vec4 tex = texture2D(uMap, vUv);\n"
       "  float sweep = max(0.0001,\n"
       "                    1.0 - abs(vUv.x - fract(uTime * 0.18)) * 3.5);\n"
       "  float spec = 0.06 * pow(sweep, 2.0);\n"
       "  float edgeDist = min(min(vUv.x, 1.0 - vUv.x),\n"
       "                       min(vUv.y, 1.0 - vUv.y));\n"
       "  float edge = 1.0 - smoothstep(0.0, 0.06, edgeDist);\n"
       "  vec3 glow = vec3(0.22, 0.74, 0.97)\n"
       "            * (edge * 0.18 + max(vDisp, 0.0) * 0.65);\n"
       "  vec3 base = mix(vec3(0.059, 0.090, 0.165), tex.rgb, tex.a);\n"
       "  gl_FragColor = vec4(base + vec3(spec) + glow, 1.0);\n"
       "}"))

(defn- apply-solution-overrides
  [opts sol-id]
  (case sol-id
    :l09-ex1-hero-flex-grow
    (assoc opts :flex/preset :hero-split :flex/render-mode :compare)
    :l09-ex2-extruded-lighting
    (assoc opts :flex/rim-light? true :flex/render-mode :compare)
    :l09-ex3-html-in-canvas
    (assoc opts :flex/render-mode :html-in-canvas
           :flex/preset :hero-split
           :flex/ripple? true)
    opts))

(defn- normalize-flex-opts
  [params sol-id]
  (let [mrg (apply-solution-overrides (merge defaults params) sol-id)
        raw-mode (:flex/render-mode mrg)
        mode (if (contains? valid-render-modes raw-mode) raw-mode :compare)
        gap (m/clamp (safe-num (:flex/gap mrg) 0.16) 0.04 0.40)
        depth (m/clamp (safe-num (:flex/card-depth mrg) 0.14) 0.04 0.42)
        tilt (m/clamp (safe-num (:flex/tilt-deg mrg) 0.0) -35.0 35.0)]
    (assoc mrg :flex/render-mode mode :flex/gap gap
           :flex/card-depth depth :flex/tilt-deg tilt)))

(defn scene-spec
  "Pure function converting UI parameters into a Lesson 9 EDN scene spec."
  [params]
  (let [sol-id (:lesson/solution params)
        opts (normalize-flex-opts params sol-id)
        mode (:flex/render-mode opts)
        items (resolve-preset-items (:flex/preset opts))
        boxes (compute-flex-layout default-container opts items)
        hb (html-board-spec default-container opts items)]
    {:flex/render-mode mode :flex/container default-container
     :flex/boxes boxes :flex/html-board hb
     :flex/hic-svg (html-in-canvas-svg-str hb)
     :flex/ripple-amp (if (= mode :html-in-canvas) 0.08 0.0)
     :flex/tilt-rad (m/deg->rad (:flex/tilt-deg opts))
     :flex/webgl-x (if (= mode :compare) -1.85 0.0)
     :flex/html-x (if (= mode :compare) 1.85 0.0)
     :flex/rim-light? (boolean (:flex/rim-light? opts))
     :flex/solution sol-id
     :flex/invariant-check (check-layout-invariants default-container boxes)}))
