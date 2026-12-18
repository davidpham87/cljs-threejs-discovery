(ns discovery.lessons.scenes.stat-geom
  "Procedural Three.js geometries and CanvasTexture HUD/axis generators for
   Lesson 12 Statistical Distributions. Confines Three.js mutations here."
  (:require ["react" :as react]
            ["three" :as THREE]
            [applied-science.js-interop :as j]
            [clojure.string :as str]
            [discovery.distributions :as dist]))

(defn make-canvas-tex
  "Creates a high-anisotropy sRGB CanvasTexture paired with its 2D canvas."
  [w h]
  (let [canvas (.createElement js/document "canvas")
        _ (j/assoc! canvas :width w :height h)
        tex (THREE/CanvasTexture. canvas)]
    (j/assoc! tex :colorSpace THREE/SRGBColorSpace :anisotropy 4)
    [canvas tex]))

(defn- draw-text!
  [^js ctx txt x y col font align]
  (j/assoc! ctx :fillStyle col :font font :textAlign align)
  (.fillText ctx txt x y))

(defn- plot-subtitle
  [spec]
  (let [pt (:stat/plot-type spec)
        lay (if (= :overlaid (:stat/layout-mode spec)) "TIGHT" "RIDGE")
        fm (case (:stat/facet-mode spec) :cols "1×2" :grid "2×2" "1×1")
        ep (.toFixed (double (or (:stat/epoch spec) 0.0)) 2)
        dm (:stat/draw-mode spec)
        tag (cond
              (= dm :histogram-fill) "FILL HIST"
              (= dm :leaf-towers) "LEAF TOWERS"
              (:stat/animate-transition? spec) "LIVE"
              :else (str "t=" ep))
        meta (case pt
               :density (str "KDE · "
                             (.toFixed (:stat/bandwidth-scale spec) 2) "×")
               :histogram (str "HIST · " (:stat/bin-count spec) "B")
               :boxplot "TUKEY 1.5×IQR"
               "RAINCLOUD")]
    (str meta " · " lay " · " fm " · " tag)))

(defn- draw-legend-swatches!
  [^js ctx groups]
  (let [n (max 1 (count groups))
        step (/ 720.0 n)]
    (doseq [[idx grp] (map-indexed vector groups)]
      (let [x (+ 24.0 (* idx step))
            lbl (first (str/split (:group/label grp) #" "))]
        (j/assoc! ctx :fillStyle (:group/color grp))
        (.fillRect ctx x 126 16 16)
        (draw-text! ctx lbl (+ x 24.0) 136 "#e2e8f0"
                    "600 20px system-ui, sans-serif" "left")))))

(defn draw-hud-banner!
  "Repaints the Lesson 12 backdrop HUD texture with dataset, mode, and legend."
  [^js canvas ^js tex spec]
  (let [^js ctx (.getContext canvas "2d")
        ng (or (:stat/group-count spec) 5)
        legend-groups (vec (take ng (:dist/groups spec)))]
    (.clearRect ctx 0 0 768 184)
    (j/assoc! ctx :fillStyle "rgba(15, 23, 42, 0.86)")
    (.fillRect ctx 12 10 744 164)
    (j/assoc! ctx :strokeStyle "rgba(56, 189, 248, 0.45)" :lineWidth 2)
    (.strokeRect ctx 13 11 742 162)
    (j/assoc! ctx :textBaseline "middle")
    (draw-text! ctx (str/upper-case (or (:stat/dataset-title spec) ""))
                384 44 "#38bdf8" "700 26px system-ui, sans-serif" "center")
    (draw-text! ctx (plot-subtitle spec) 384 86 "#f8fafc"
                "600 22px ui-monospace, monospace" "center")
    (draw-legend-swatches! ctx legend-groups)
    (j/assoc! tex :needsUpdate true)))

(defn draw-x-axis-tex
  "Draws domain value ticks along the shared floor X axis."
  [[dmin dmax] title]
  (let [[canvas ^js tex] (make-canvas-tex 768 104)
        ^js ctx (.getContext canvas "2d")
        span (- (double dmax) (double dmin))]
    (.clearRect ctx 0 0 768 104)
    (j/assoc! ctx :textBaseline "middle")
    (doseq [k (range 6)]
      (let [t (/ k 5.0)
            v (+ dmin (* span t))
            lbl (str (js/Math.round v))]
        (draw-text! ctx lbl (+ 48.0 (* 672.0 t)) 30 "#e2e8f0"
                    "700 24px ui-monospace, monospace" "center")))
    (draw-text! ctx (or title "") 384 74 "#38bdf8"
                "700 24px system-ui, sans-serif" "center")
    (j/assoc! tex :needsUpdate true)
    tex))

(defn draw-y-axis-tex
  "Draws vertical Y density ticks (or quartile anatomy label for boxplots)."
  [plot-type max-dens]
  (let [[canvas ^js tex] (make-canvas-tex 256 768)
        ^js ctx (.getContext canvas "2d")]
    (.clearRect ctx 0 0 256 768)
    (j/assoc! ctx :textBaseline "middle")
    (when (not= plot-type :boxplot)
      (doseq [k (range 5)]
        (let [t (/ k 4.0)]
          (draw-text! ctx (.toFixed (* t max-dens) 3) 222 (- 704.0 (* 640.0 t))
                      "#e2e8f0" "700 29px ui-monospace, monospace" "right"))))
    (.save ctx)
    (.translate ctx 52 384)
    (.rotate ctx (- (/ js/Math.PI 2.0)))
    (draw-text! ctx (if (= plot-type :boxplot) "Tukey 1.5×IQR" "Density")
                0 0 "#34d399" "700 32px system-ui, sans-serif" "center")
    (.restore ctx)
    (j/assoc! tex :needsUpdate true)
    tex))

(defn build-ridge-geometry
  "Builds an extruded 3D filled KDE ribbon centered symmetrically at z = 0."
  [kde-pts depth]
  (let [shape (THREE/Shape.)
        p0 (first kde-pts)
        plast (peek kde-pts)]
    (.moveTo shape (:kde/wx p0) dist/floor-y)
    (doseq [pt kde-pts]
      (.lineTo shape (:kde/wx pt) (:kde/wy pt)))
    (.lineTo shape (:kde/wx plast) dist/floor-y)
    (.closePath shape)
    (let [geom (THREE/ExtrudeGeometry.
                shape #js {"depth" depth "bevelEnabled" true
                           "bevelThickness" 0.014 "bevelSize" 0.012
                           "bevelSegments" 2 "curveSegments" 1})]
      (.translate geom 0.0 0.0 (* -0.5 depth))
      (.computeVertexNormals geom)
      geom)))

(defn build-crest-geometry
  "Builds segmented BufferGeometry pairs tracing the top crest of a KDE curve."
  [kde-pts z-front]
  (let [segs (max 0 (dec (count kde-pts)))
        arr (js/Float32Array. (* 6 segs))]
    (dotimes [i segs]
      (let [a (nth kde-pts i) b (nth kde-pts (inc i)) off (* 6 i)]
        (aset arr off (:kde/wx a))
        (aset arr (+ off 1) (+ 0.012 (:kde/wy a)))
        (aset arr (+ off 2) z-front)
        (aset arr (+ off 3) (:kde/wx b))
        (aset arr (+ off 4) (+ 0.012 (:kde/wy b)))
        (aset arr (+ off 5) z-front)))
    (doto (THREE/BufferGeometry.)
      (.setAttribute "position" (THREE/BufferAttribute. arr 3)))))

(defn use-dispose-all!
  "Disposes a vector of Three.js resources whenever it changes or unmounts."
  [resources]
  (react/useEffect
   (fn []
     (fn []
       (doseq [^js res resources]
         (when res (.dispose res)))))
   #js [resources]))

(defn draw-facet-header-tex
  "Draws a crisp sRGB facet tray badge CanvasTexture (384x72)."
  [label accent]
  (let [[canvas ^js tex] (make-canvas-tex 384 72)
        ^js ctx (.getContext canvas "2d")]
    (.clearRect ctx 0 0 384 72)
    (j/assoc! ctx :fillStyle "rgba(15, 23, 42, 0.92)")
    (.fillRect ctx 4 6 376 60)
    (j/assoc! ctx :strokeStyle (or accent "#38bdf8") :lineWidth 3)
    (.strokeRect ctx 5 7 374 58)
    (j/assoc! ctx :textBaseline "middle")
    (draw-text! ctx (str/upper-case (or label "FACET")) 192 37 "#f8fafc"
                "700 26px system-ui, sans-serif" "center")
    (j/assoc! tex :needsUpdate true)
    tex))
