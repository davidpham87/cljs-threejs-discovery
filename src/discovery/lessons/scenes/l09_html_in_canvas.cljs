(ns discovery.lessons.scenes.l09-html-in-canvas
  "HTML-in-Canvas WebGL board (native texElementImage2D + SVG fallback)."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [applied-science.js-interop :as j]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l09-webgl-flex :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- make-2d-canvas [w h]
  (let [^js c (.createElement js/document "canvas")]
    (j/assoc! c :width w :height h)
    [c (.getContext c "2d")]))

(defn- gl-context [renderer]
  (when (and renderer (fn? (j/get renderer :getContext)))
    (.getContext ^js renderer)))

(defn- native-tex-element? [gl]
  (let [ctx (or (gl-context gl) gl)]
    (boolean (and ctx (fn? (j/get ctx :texElementImage2D))))))

(defn- draw-fallback-card! [^js ctx x y w h {:item/keys [label tag color]}]
  (let [c (or color "#38bdf8") mw (max 20 (- w 24))]
    (doto ctx
      (j/assoc! :fillStyle "#0f172a" :strokeStyle "#334155" :lineWidth 2)
      (.fillRect x y w h) (.strokeRect x y w h)
      (j/assoc! :fillStyle c) (.fillRect x y w 8)
      (j/assoc! :fillStyle "#f8fafc" :font "700 22px system-ui, sans-serif")
      (.fillText (or label "") (+ x 12) (+ y 20) mw)
      (j/assoc! :fillStyle c :font "600 17px ui-monospace, monospace")
      (.fillText (or tag "") (+ x 12) (+ y 52) mw))))

(defn- draw-fallback-board! [^js ctx hb tex]
  (let [items (:board/items hb)
        col? (= "column" (:board/flex-direction hb))
        span (- (if col? 520.0 680.0) 80.0 (* 32.0 (max 0 (dec (count items)))))
        grows (mapv #(let [n (js/parseFloat (or (:item/css-flex %) "1"))]
                       (if (pos? n) n 1.0)) items)
        tot (max 1.0 (reduce + 0.0 grows))]
    (j/assoc! ctx :fillStyle "#0f172a" :strokeStyle "#34d399" :lineWidth 3
              :textBaseline "top")
    (doto ctx (.fillRect 0 0 680 520) (.strokeRect 3 3 674 514))
    (loop [i 0 cur 40.0]
      (when (< i (count items))
        (let [sz (* span (/ (nth grows i) tot))
              [x y w h] (if col? [40.0 cur 600.0 sz] [cur 40.0 sz 440.0])]
          (draw-fallback-card! ctx x y w h (nth items i))
          (recur (inc i) (+ cur sz 32.0)))))
    (j/assoc! tex :needsUpdate true)))

(defn- draw-safe-svg! [^js ctx ^js img tex]
  (try
    (let [[st ^js sctx] (make-2d-canvas 680 520)]
      (doto sctx (.drawImage img 0 0 680 520) (.getImageData 0 0 1 1))
      (doto ctx (.clearRect 0 0 680 520) (.drawImage st 0 0))
      (j/assoc! tex :needsUpdate true))
    (catch :default _ nil)))

(defn- load-svg-into-canvas! [ctx tex svg-str dead?]
  (when (seq svg-str)
    (let [^js img (js/Image.)]
      (set! (.-onload img) #(when-not @dead? (draw-safe-svg! ctx img tex)))
      (set! (.-onerror img) (fn [_] nil))
      (set! (.-src img) (str "data:image/svg+xml;charset=utf-8,"
                             (js/encodeURIComponent svg-str))))))

(defn- append-native-card! [^js root {:item/keys [label tag color css-flex]}]
  (let [^js c (.createElement js/document "div")
        ^js t (.createElement js/document "span")
        ^js m (.createElement js/document "span")]
    (j/assoc! (.-style c) :cssText
              (str "display:flex;flex-direction:column;padding:6px;flex:"
                   css-flex ";background:#0f172a;color:#f8fafc;"
                   "border-top:4px solid " (or color "#38bdf8")))
    (j/assoc! t :textContent (or label ""))
    (j/assoc! m :textContent (or tag ""))
    (.append c t m)
    (.appendChild root c)))

(defn- upload-native-tex! [renderer ^js gl tex root]
  (try
    (j/call renderer :initTexture tex)
    (let [wt (j/get (j/call (j/get renderer :properties) :get tex)
                    :__webglTexture)
          t2d (j/get gl :TEXTURE_2D)]
      (when wt
        (.bindTexture gl t2d wt)
        (j/call gl :texElementImage2D t2d 0 (j/get gl :RGBA)
                (j/get gl :RGBA) (j/get gl :UNSIGNED_BYTE) root)
        (.bindTexture gl t2d nil)
        (j/call renderer :resetState)))
    (catch :default _ nil)))

(defn- upload-native-element! [renderer tex hb]
  (when-let [gl (gl-context renderer)]
    (when-let [^js cel (j/get renderer :domElement)]
      (.setAttribute cel "layoutsubtree" "true")
      (let [^js root (.createElement js/document "div")]
        (j/assoc! (.-style root) :cssText
                  (str "display:flex;width:340px;height:260px;padding:20px;"
                       "gap:16px;background:#0f172a;flex-direction:"
                       (:board/flex-direction hb) ";justify-content:"
                       (:board/justify-content hb) ";align-items:"
                       (:board/align-items hb)))
        (doseq [item (:board/items hb)] (append-native-card! root item))
        (.appendChild cel root)
        (upload-native-tex! renderer gl tex root)
        root))))

(defn- create-banner-tex [native?]
  (let [[c ^js ctx] (make-2d-canvas 512 96)
        sub (if native? "Native texElementImage2D"
                "SVG foreignObject -> WebGL Shader")]
    (doto ctx
      (j/assoc! :fillStyle "#0f172a" :strokeStyle "#334155" :textBaseline "top")
      (.fillRect 0 0 512 96) (.strokeRect 1 1 510 94)
      (j/assoc! :fillStyle "#a78bfa") (.fillRect 0 0 10 96)
      (j/assoc! :fillStyle "#f8fafc" :font "700 24px system-ui, sans-serif")
      (.fillText "HTML-IN-CANVAS (WEBGL TEX)" 24 16 472)
      (j/assoc! :fillStyle "#a78bfa" :font "600 17px ui-monospace, monospace")
      (.fillText sub 24 52 472))
    (doto (THREE/CanvasTexture. c)
      (j/assoc! :colorSpace THREE/SRGBColorSpace :needsUpdate true))))

(defn- create-hic-resources [native? ripple-amp]
  (let [[c ctx] (make-2d-canvas 680 520)
        tex (doto (THREE/CanvasTexture. c)
              (j/assoc! :anisotropy 4 :minFilter THREE/LinearFilter
                        :magFilter THREE/LinearFilter :generateMipmaps false))
        u (js-obj "uMap" (js-obj "value" tex) "uTime" (js-obj "value" 0.0)
                  "uRipple" (js-obj "value" (double ripple-amp)))
        mat (THREE/ShaderMaterial.
             #js {:vertexShader data/hic-vertex-glsl :uniforms u
                  :fragmentShader data/hic-fragment-glsl
                  :side THREE/DoubleSide})]
    {:ctx ctx :tex tex :mat mat :btex (create-banner-tex native?)}))

(defn- use-hic-effects! [{:keys [ctx tex mat btex]} hb svg ripple native? r]
  (r3f/use-dispose! tex)
  (r3f/use-dispose! mat)
  (r3f/use-dispose! btex)
  (react/useEffect
   #(do (some-> (j/get-in mat [:uniforms :uRipple])
                (j/assoc! :value (double (or ripple 0.0))))
        js/undefined)
   #js [mat ripple])
  (react/useEffect
   (fn []
     (let [dead? (atom false)
           root (when native? (upload-native-element! r tex hb))]
       (draw-fallback-board! ctx hb tex)
       (load-svg-into-canvas! ctx tex svg dead?)
       #(do (reset! dead? true)
            (when-let [^js p (when root (j/get root :parentNode))]
              (.removeChild p root)))))
   #js [ctx tex hb svg native? r]))

(defn- render-hic-group [x tilt-rad width height {:keys [btex mat]}]
  (hiccup/normalize-r3f-tree
   [:group {:position [x 0.20 0.0] :rotation [0.0 tilt-rad 0.0]}
    [:mesh {:position [0.0 (+ (* 0.5 height) 0.42) 0.04]}
     [:plane-geometry {:args [2.75 0.52]}]
     [:mesh-basic-material {:map btex}]]
    [:mesh {:receive-shadow true :cast-shadow true :position [0.0 0.0 -0.06]}
     [:box-geometry {:args [(+ width 0.08) (+ height 0.08) 0.08]}]
     [:mesh-standard-material {:color "#111827" :roughness 0.65}]]
    [:mesh {:position [0.0 0.0 0.085] :material mat}
     [:plane-geometry {:args [width height 32 24]}]]]))

(defn html-in-canvas-board
  "Renders an HTML Flexbox layout into a WebGL ShaderMaterial texture."
  [{:keys [x tilt-rad container html-board svg-str ripple-amp paused?]}]
  (let [{:container/keys [width height]} container
        renderer (r3f-lib/useThree (fn [^js s] (j/get s :gl)))
        native? (native-tex-element? renderer)
        res (react/useMemo #(create-hic-resources native? (or ripple-amp 0.0))
                           #js [native?])]
    (use-hic-effects! res html-board svg-str ripple-amp native? renderer)
    (r3f-lib/useFrame
     #(when-not paused?
        (when-let [ut (j/get-in (:mat res) [:uniforms :uTime])]
          (j/update! ut :value + (m/clamp %2 0.0 0.05))))
     0)
    (render-hic-group x tilt-rad width height res)))
