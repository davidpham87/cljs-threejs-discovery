(ns discovery.lessons.scenes.l09-webgl-flex
  "Lesson 9 R3F scene: compares pure WebGL Flexbox meshes side-by-side
   with live projected 3D DOM Flexbox via @react-three/drei Html."
  (:require ["react" :as react]
            ["three" :as THREE]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l09-webgl-flex :as data]
            [discovery.lessons.scenes.l09-html-in-canvas :as hic-board]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [reagent.core :as r]))

(defn- draw-card-frame!
  [ctx cw ch color]
  (set! (.-fillStyle ctx) "#0f172a")
  (.fillRect ctx 0 0 cw ch)
  (set! (.-fillStyle ctx) color)
  (.fillRect ctx 0 0 cw 10)
  (set! (.-strokeStyle ctx) color)
  (set! (.-lineWidth ctx) 3)
  (.strokeRect ctx 2 2 (- cw 4) (- ch 4)))

(defn- draw-card-canvas!
  [ctx cw ch label tag w h color]
  (let [unit (min cw ch)
        title-px (js/Math.round (m/clamp (* unit 0.19) 12 24))
        sub-px (js/Math.round (m/clamp (* unit 0.13) 10 15))]
    (draw-card-frame! ctx cw ch color)
    (set! (.-fillStyle ctx) "#f8fafc")
    (set! (.-font ctx) (str "700 " title-px "px system-ui, sans-serif"))
    (set! (.-textBaseline ctx) "top")
    (.fillText ctx label 12 18 (- cw 24))
    (set! (.-fillStyle ctx) "#94a3b8")
    (set! (.-font ctx) (str "600 " sub-px "px ui-monospace, monospace"))
    (.fillText ctx tag 12 (+ 22 title-px) (- cw 24))
    (set! (.-fillStyle ctx) color)
    (.fillText ctx (str (.toFixed (double w) 2) "×"
                        (.toFixed (double h) 2) "u")
               12 (- ch (+ sub-px 12)) (- cw 24))))

(defn- create-card-texture
  [label tag w h color]
  (let [cw (long (m/clamp (js/Math.round (* 160.0 (double w))) 112 512))
        ch (long (m/clamp (js/Math.round (* 160.0 (double h))) 112 512))
        canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) cw)
        _ (set! (.-height canvas) ch)
        ctx (.getContext canvas "2d")]
    (draw-card-canvas! ctx cw ch label tag w h color)
    (doto (THREE/CanvasTexture. canvas)
      (-> .-colorSpace (set! THREE/SRGBColorSpace))
      (-> .-anisotropy (set! 4))
      (-> .-needsUpdate (set! true)))))

(defn- draw-banner-canvas!
  [ctx title subtitle accent]
  (set! (.-fillStyle ctx) "#0f172a")
  (.fillRect ctx 0 0 512 96)
  (set! (.-fillStyle ctx) accent)
  (.fillRect ctx 0 0 10 96)
  (set! (.-strokeStyle ctx) "#334155")
  (set! (.-lineWidth ctx) 2)
  (.strokeRect ctx 1 1 510 94)
  (set! (.-fillStyle ctx) "#f8fafc")
  (set! (.-font ctx) "700 24px system-ui, sans-serif")
  (set! (.-textBaseline ctx) "top")
  (.fillText ctx title 26 16)
  (set! (.-fillStyle ctx) accent)
  (set! (.-font ctx) "600 17px ui-monospace, monospace")
  (.fillText ctx subtitle 26 52))

(defn- create-banner-texture
  [title subtitle accent]
  (let [canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) 512)
        _ (set! (.-height canvas) 96)
        ctx (.getContext canvas "2d")]
    (draw-banner-canvas! ctx title subtitle accent)
    (doto (THREE/CanvasTexture. canvas)
      (-> .-colorSpace (set! THREE/SRGBColorSpace))
      (-> .-needsUpdate (set! true)))))

(defn- board-banner
  [{:keys [title subtitle accent height]}]
  (let [tex (react/useMemo
             (fn [] (create-banner-texture title subtitle accent))
             #js [title subtitle accent])]
    (r3f/use-dispose! tex)
    (hiccup/normalize-r3f-tree
     [:mesh {:position [0.0 (+ (* 0.5 height) 0.34) 0.0]}
      [:plane-geometry {:args [2.75 0.52]}]
      [:mesh-basic-material {:map tex}]])))

(defn- webgl-flex-card
  [{:box/keys [label tag x y width height depth color]}]
  (let [tex (react/useMemo
             (fn [] (create-card-texture label tag width height color))
             #js [label tag width height color])
        half-d (* 0.5 (double depth))]
    (r3f/use-dispose! tex)
    (hiccup/normalize-r3f-tree
     [:group {:position [x y (+ 0.04 half-d)]}
      [:mesh {:cast-shadow true :receive-shadow true}
       [:box-geometry {:args [width height depth]}]
       [:mesh-standard-material {:color color
                                 :roughness 0.34
                                 :metalness 0.22}]]
      [:mesh {:position [0.0 0.0 (+ half-d 0.004)]}
       [:plane-geometry {:args [(* 0.94 width) (* 0.94 height)]}]
       [:mesh-basic-material {:map tex}]]])))

(defn- webgl-flex-board
  [{:keys [x tilt-rad container boxes]}]
  (let [{:container/keys [width height]} container]
    (hiccup/normalize-r3f-tree
     (into [:group {:position [x 0.20 0.0] :rotation [0.0 tilt-rad 0.0]}
            [:f> board-banner {:title "PURE WEBGL FLEXBOX"
                               :subtitle "CLJS solver -> GPU meshes + CanvasTex"
                               :accent "#38bdf8" :height height}]
            [:mesh {:receive-shadow true :cast-shadow true}
             [:box-geometry {:args [width height 0.08]}]
             [:mesh-standard-material {:color "#111827"
                                       :roughness 0.65
                                       :metalness 0.15}]]]
           (mapv (fn [box]
                   ^{:key (:box/id box)}
                   [:f> webgl-flex-card box])
                 boxes)))))

(defn- html-card-style
  [{:item/keys [css-flex color width-px height-px]}]
  (cond-> {:flex css-flex
           :border-top (str "4px solid " color)
           "--card-accent" color}
    width-px (assoc :width width-px)
    height-px (assoc :height height-px)))

(defn- html-flex-card
  [{:keys [item]}]
  (let [[taps set-taps!] (react/useState 0)
        {:item/keys [label tag]} item]
    [:button.flex3d-card
     {:type "button"
      :style (html-card-style item)
      :on-click (fn [e]
                  (.stopPropagation e)
                  (set-taps! inc))}
     [:span.flex3d-card-title label]
     [:span.flex3d-card-meta tag]
     [:span.flex3d-card-clicks
      (if (zero? taps) "Tap me" (str taps " tap" (when (> taps 1) "s")))]]))

(defn- html-board-style
  [{:board/keys [width-px height-px padding-px gap-px
                 flex-direction justify-content align-items]}]
  {:display "flex"
   :flex-direction flex-direction
   :justify-content justify-content
   :align-items align-items
   :gap (str gap-px "px")
   :padding (str padding-px "px")
   :inline-size (str width-px "px")
   :block-size (str height-px "px")})

(defn- html-flex-panel
  [board]
  (into [:div.flex3d-board {:style (html-board-style board)}]
        (mapv (fn [item]
                ^{:key (:item/id item)}
                [:f> html-flex-card {:item item}])
              (:board/items board))))

(defn- html-flex-board
  [{:keys [x tilt-rad container html-board]}]
  (let [{:container/keys [width height]} container]
    (hiccup/normalize-r3f-tree
     [:group {:position [x 0.20 0.0] :rotation [0.0 tilt-rad 0.0]}
      [:f> board-banner {:title "3D <Html> CSS FLEXBOX"
                         :subtitle "CSS engine -> matrix3d() over WebGL"
                         :accent "#34d399" :height height}]
      [:mesh {:receive-shadow true :cast-shadow true}
       [:box-geometry {:args [width height 0.08]}]
       [:mesh-standard-material {:color "#111827"
                                 :roughness 0.65
                                 :metalness 0.15}]]
      [r3f/html {:transform true
                 :distance-factor 4
                 :position [0.0 0.0 0.05]
                 :z-index-range [20 1]}
       (r/as-element (html-flex-panel html-board))]])))

(defn- stage-lights
  [rim-light?]
  (hiccup/normalize-r3f-tree
   [:<>
    [:ambient-light {:intensity 0.55}]
    [:directional-light {:position [5.0 7.0 6.5]
                         :intensity 1.75
                         :cast-shadow true
                         "shadow-mapSize-width" 1024
                         "shadow-mapSize-height" 1024
                         "shadow-bias" -0.0005}]
    [:point-light {:position [-4.0 3.0 -3.0]
                   :intensity 1.2
                   :decay 0
                   :color "#38bdf8"}]
    (when rim-light?
      [:point-light {:position [-4.4 2.2 2.4]
                     :intensity 2.4
                     :decay 0
                     :color "#f59e0b"}])]))

(defn- stage-ground
  []
  (hiccup/normalize-r3f-tree
   [:<>
    [:mesh {:rotation [(- m/half-pi) 0.0 0.0]
            :position [0.0 -1.35 0.0]
            :receive-shadow true}
     [:circle-geometry {:args [9.0 48]}]
     [:mesh-standard-material {:color "#0f172a" :roughness 0.9}]]
    [:grid-helper {:args [16 16 "#334155" "#1e293b"]
                   :position [0.0 -1.34 0.0]}]]))

(defn- standard-boards
  [spec mode tilt container]
  [:<>
   (when (not= mode :html)
     (webgl-flex-board {:x (:flex/webgl-x spec)
                        :tilt-rad tilt
                        :container container
                        :boxes (:flex/boxes spec)}))
   (when (not= mode :webgl)
     (html-flex-board {:x (:flex/html-x spec)
                       :tilt-rad tilt
                       :container container
                       :html-board (:flex/html-board spec)}))])

(defn scene
  "R3F scene component for Lesson 9: WebGL Flexbox, <Html>, & HTML-in-Canvas."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)
        mode (:flex/render-mode spec)
        tilt (:flex/tilt-rad spec)
        container (:flex/container spec)]
    [:group
     (stage-lights (:flex/rim-light? spec))
     (if (= mode :html-in-canvas)
       [:f> hic-board/html-in-canvas-board
        {:x 0.0 :tilt-rad tilt :container container
         :html-board (:flex/html-board spec)
         :svg-str (:flex/hic-svg spec)
         :ripple-amp (:flex/ripple-amp spec)
         :paused? paused?}]
       (standard-boards spec mode tilt container))
     (stage-ground)]))
