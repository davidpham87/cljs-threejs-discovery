(ns discovery.ui.stage
  "Persistent single-Canvas 3D WebGL stage with camera synchronization,
   OrbitControls, and keyed lesson subtree switching."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            [applied-science.js-interop :as j]
            [discovery.r3f :as r3f]
            [discovery.stage-contract :as sc]
            [discovery.ui.fullscreen-overlay :as fs-overlay]
            [reagent.core :as r]))

(def resolve-backend sc/resolve-backend)
(def backend-ids sc/backend-ids)
(def fit-ortho-bounds sc/fit-ortho-bounds)

(defn- apply-fov!
  [^js cam fov]
  (when (and cam (number? fov) (not (j/get cam :isOrthographicCamera)))
    (j/assoc! cam :fov fov)
    (.updateProjectionMatrix ^js cam)))

(defn- reset-ortho-camera!
  [^js cam bounds size padding controls-ref]
  (when cam
    (let [vp {:width (or (j/get size :width) 800)
              :height (or (j/get size :height) 500)}
          {:keys [center zoom]} (sc/fit-ortho-bounds bounds vp padding)
          [cx cy] center]
      (r3f/set-position! cam cx cy 10.0)
      (j/assoc! cam :zoom zoom)
      (.updateProjectionMatrix cam)
      (when-let [^js controls (when controls-ref (j/get controls-ref :current))]
        (when-let [^js ctrl-target (j/get controls :target)]
          (.set ctrl-target cx cy 0.0))
        (.update controls)))))

(defn- reset-camera-and-controls!
  [cam camera target fov-override controls-ref]
  (when (and cam camera)
    (when-let [[px py pz] (:position camera)]
      (r3f/set-position! cam px py pz))
    (apply-fov! cam (or fov-override (:fov camera))))
  (when-let [^js controls (when controls-ref (j/get controls-ref :current))]
    (when-let [[tx ty tz] target]
      (when-let [^js ctrl-target (j/get controls :target)]
        (.set ctrl-target tx ty tz)))
    (.update controls)))

(defn- sync-camera-now!
  [ortho? cam bounds size pad camera target fov-override controls-ref]
  (if ortho?
    (reset-ortho-camera! cam bounds size pad controls-ref)
    (reset-camera-and-controls! cam camera target fov-override controls-ref)))

(defn- use-ortho-resize-sync!
  [ortho? cam bounds size pad controls-ref]
  (let [{:keys [min-x max-x min-y max-y]} bounds
        sw (j/get size :width)
        sh (j/get size :height)]
    (react/useEffect
     (fn []
       (when (and ortho? cam)
         (reset-ortho-camera! cam bounds size pad controls-ref))
       js/undefined)
     #js [ortho? cam sw sh min-x max-x min-y max-y pad])))

(defn- use-fov-sync!
  [cam ortho? fov-override]
  (react/useEffect
   (fn []
     (when (and cam (not ortho?) (number? fov-override))
       (apply-fov! cam fov-override))
     js/undefined)
   #js [fov-override ortho? cam]))

(defn- camera-sync
  "Syncs the persistent Three.js camera (ortho 2D or persp 3D) and controls."
  [{:keys [lesson-id backend camera target bounds ortho-padding controls-ref
           view-reset-token fov-override]}]
  (let [cam (r3f-lib/useThree (fn [^js s] (j/get s :camera)))
        size (r3f-lib/useThree (fn [^js s] (j/get s :size)))
        ortho? (= backend :r3f-2d)
        pad (or ortho-padding 32.0)
        {:keys [min-x max-x min-y max-y]} bounds
        [px py pz] (:position camera)
        [tx ty tz] target]
    (react/useEffect
     #(do (sync-camera-now! ortho? cam bounds size pad camera target
                            fov-override controls-ref)
          js/undefined)
     #js [lesson-id backend view-reset-token cam px py pz (:fov camera)
          tx ty tz min-x max-x min-y max-y pad])
    (use-ortho-resize-sync! ortho? cam bounds size pad controls-ref)
    (use-fov-sync! cam ortho? fov-override)
    nil))

(def ^:private webgl-fallback-msg
  (str "WebGL is unavailable in this browser. Explore the Pólya Guide "
       "and EDN Inspector tabs to study the lesson math and data specs."))

(defn- canvas-props
  [backend]
  (let [ortho? (= backend :r3f-2d)
        cosmos? (= backend :cosmos-gl)]
    {:shadows (not ortho?)
     :orthographic ortho?
     :frameloop (if cosmos? "never" "always")
     :dpr [1 2]
     :camera (if ortho?
               {:position [0.5 0.5 10] :zoom 400 :near 0.1 :far 100}
               {:position [3.4 2.6 4.2] :fov 45 :near 0.1 :far 100})
     :fallback (r/as-element [:p.stage-figcaption webgl-fallback-msg])}))

(def ^:private unit-ortho-bounds
  {:min-x 0.0 :max-x 1.0 :min-y 0.0 :max-y 1.0})

(def ^:private ortho-mouse-buttons
  ;; Three.js MOUSE enum: LEFT=0 (ROTATE), MIDDLE=1 (DOLLY), RIGHT=2 (PAN)
  #js {:LEFT 2 :MIDDLE 1 :RIGHT 2})

(defn- orbit-control-props
  [controls-ref ortho?]
  (cond-> {:ref controls-ref :makeDefault true
           :enableRotate (not ortho?) :enablePan true
           :enableZoom true :enableDamping true
           :dampingFactor 0.08}
    ortho? (assoc :mouseButtons ortho-mouse-buttons)))

(defn- camera-sync-props
  [lesson backend bounds controls-ref view-reset-token params]
  {:lesson-id (:lesson/id lesson) :backend backend
   :camera (:lesson/camera lesson) :target (:lesson/target lesson)
   :bounds bounds :ortho-padding (:lesson/ortho-padding lesson)
   :controls-ref controls-ref :view-reset-token view-reset-token
   :fov-override (:stage/fov params)})

(defn- canvas-stage
  [{:keys [lesson params paused? view-reset-token backend]}]
  (let [controls-ref (react/useRef nil)
        lid (:lesson/id lesson)
        scene-comp (:lesson/scene lesson)
        ortho? (= backend :r3f-2d)
        bounds (or (:lesson/ortho-bounds lesson) unit-ortho-bounds)
        bg (or (:lesson/background lesson) "#050814")]
    ^{:key (if ortho? :ortho :persp)}
    [r3f/canvas (canvas-props backend)
     [:color {:attach "background" :args [bg]}]
     [:f> camera-sync (camera-sync-props lesson backend bounds controls-ref
                                         view-reset-token params)]
     [r3f/orbit-controls (orbit-control-props controls-ref ortho?)]
     (when (and scene-comp (contains? #{:r3f-2d :r3f-3d} backend))
       ^{:key lid}
       [scene-comp {:params params :paused? paused? :backend backend}])]))

(defn- stage-badge-text
  [lesson paused? active-solution]
  (str (:lesson/number lesson) " · " (:lesson/level lesson)
       (when paused? " · Paused")
       (when active-solution
         (str " · Answer: " (:solution/title active-solution)))))

(defn- sync-native-fullscreen!
  [el stage-mode on-set-stage-mode]
  (when (and el (exists? js/document))
    (let [fs-el (j/get js/document :fullscreenElement)]
      (if (= stage-mode :fullscreen)
        (when (not= fs-el el)
          (if-let [req (j/get el :requestFullscreen)]
            (try
              (when-let [p (.call req el)]
                (.catch p (fn [_] (when on-set-stage-mode
                                    (on-set-stage-mode :theater)))))
              (catch :default _
                (when on-set-stage-mode (on-set-stage-mode :theater))))
            (when on-set-stage-mode (on-set-stage-mode :theater))))
        (when (= fs-el el)
          (some-> (j/call js/document :exitFullscreen)
                  (.catch (fn [_] nil))))))))

(defn- attach-fs-listeners!
  [mode-ref on-set-stage-mode]
  (let [on-fs #(when (and (nil? (j/get js/document :fullscreenElement))
                          (= (j/get mode-ref :current) :fullscreen)
                          on-set-stage-mode)
                 (on-set-stage-mode :normal))
        on-key #(when (and (= (.-key ^js %) "Escape")
                           (= (j/get mode-ref :current) :theater)
                           on-set-stage-mode)
                  (on-set-stage-mode :normal))]
    (.addEventListener js/document "fullscreenchange" on-fs)
    (.addEventListener js/window "keydown" on-key)
    (fn []
      (.removeEventListener js/document "fullscreenchange" on-fs)
      (.removeEventListener js/window "keydown" on-key))))

(defn- use-fullscreen-listeners!
  [mode-ref on-set-stage-mode]
  (react/useEffect
   #(if (and (exists? js/document) (exists? js/window))
      (attach-fs-listeners! mode-ref on-set-stage-mode)
      js/undefined)
   #js [on-set-stage-mode]))

(defn- use-fullscreen-bridge!
  [wrap-ref stage-mode on-set-stage-mode]
  (let [mode-ref (react/useRef stage-mode)]
    (j/assoc! mode-ref :current stage-mode)
    (react/useEffect
     (fn []
       (sync-native-fullscreen! (j/get wrap-ref :current) stage-mode
                                on-set-stage-mode)
       (when (exists? js/window)
         (js/window.requestAnimationFrame
          #(js/window.dispatchEvent (js/Event. "resize"))))
       js/undefined)
     #js [stage-mode])
    (use-fullscreen-listeners! mode-ref on-set-stage-mode)))

(defn- svg-host
  [{:keys [lesson params paused? view-reset-token]}]
  (let [scene-comp (:lesson/scene lesson)
        lid (:lesson/id lesson)]
    [:<>
     (when scene-comp
       ^{:key lid}
       [:div.stage-svg-host
        [scene-comp {:params params :paused? paused?
                     :view-reset-token view-reset-token
                     :backend :svg}]])
     nil]))

(defn- r3f-host
  [backend props]
  [:<>
   [:div.stage-r3f-host
    {:style {:display "block"}}
    [:f> canvas-stage (assoc props :backend backend)]]
   nil])

(defn- cosmos-host
  [{:keys [lesson params paused? view-reset-token] :as props}]
  (let [scene-comp (:lesson/scene lesson)
        lid (:lesson/id lesson)]
    [:<>
     [:div.stage-r3f-host
      {:style {:display "none"}}
      [:f> canvas-stage (assoc props :backend :cosmos-gl)]]
     (when scene-comp
       ^{:key lid}
       [:div.stage-cosmos-host
        [scene-comp {:params params :paused? paused?
                     :view-reset-token view-reset-token
                     :backend :cosmos-gl}]])]))

(def stage-backends
  "Data-driven map from backend id to stage host render function."
  {:svg svg-host
   :r3f-2d (fn [props] (r3f-host :r3f-2d props))
   :r3f-3d (fn [props] (r3f-host :r3f-3d props))
   :cosmos-gl cosmos-host})

(defn- stage-hosts
  [backend props]
  (let [host-fn (get stage-backends backend (:r3f-3d stage-backends))]
    (host-fn props)))

(defn- stage-inner
  [{:keys [lesson paused? active-solution stage-mode on-set-stage-mode]
    :as props}]
  (let [backend (sc/resolve-backend lesson)
        wrap-ref (react/useRef nil)
        mode (or stage-mode :normal)]
    (use-fullscreen-bridge! wrap-ref mode on-set-stage-mode)
    [:figure.stage-figure
     [:div.stage-canvas-wrap
      {:ref wrap-ref
       :class (when (not= mode :normal) "is-fullscreen")}
      [:span.stage-badge (stage-badge-text lesson paused? active-solution)]
      [stage-hosts backend props]
      [fs-overlay/fullscreen-overlay props]]
     [:figcaption.stage-figcaption
      (:lesson/aria-description lesson)]]))

(defn stage
  "Renders the stage figure via the resolved backend
   (:svg :r3f-2d :r3f-3d :cosmos-gl)."
  [props]
  [:f> stage-inner props])
