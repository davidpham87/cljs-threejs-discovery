(ns discovery.ui.stage
  "Persistent single-Canvas 3D WebGL stage with camera synchronization,
   OrbitControls, and keyed lesson subtree switching."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            [applied-science.js-interop :as j]
            [discovery.r3f :as r3f]
            [reagent.core :as r]))

(defn- apply-fov!
  [^js cam fov]
  (when (and cam (number? fov))
    (j/assoc! cam :fov fov)
    (.updateProjectionMatrix ^js cam)))

(defn- reset-camera-and-controls!
  [cam camera target fov-override controls-ref]
  (when cam
    (let [[px py pz] (:position camera)]
      (r3f/set-position! cam px py pz)
      (apply-fov! cam (or fov-override (:fov camera)))))
  (when-let [^js controls (when controls-ref (j/get controls-ref :current))]
    (let [[tx ty tz] target]
      (when-let [^js ctrl-target (j/get controls :target)]
        (.set ctrl-target tx ty tz))
      (.update controls))))

(defn- camera-sync
  "Syncs the persistent Three.js camera, FOV, and OrbitControls target."
  [{:keys [lesson-id camera target controls-ref
           view-reset-token fov-override]}]
  (let [cam (r3f-lib/useThree (fn [^js s] (j/get s :camera)))]
    (react/useEffect
     (fn []
       (reset-camera-and-controls!
        cam camera target fov-override controls-ref)
       js/undefined)
     #js [lesson-id view-reset-token cam])
    (react/useEffect
     (fn []
       (when (and cam (number? fov-override))
         (apply-fov! cam fov-override))
       js/undefined)
     #js [fov-override cam])
    nil))

(def ^:private webgl-fallback-msg
  (str "WebGL is unavailable in this browser. Explore the Pólya Guide "
       "and EDN Inspector tabs to study the lesson math and data specs."))

(defn- canvas-stage
  [{:keys [lesson params paused? view-reset-token]}]
  (let [controls-ref (react/useRef nil)
        lesson-id (:lesson/id lesson)
        scene-comp (:lesson/scene lesson)]
    [r3f/canvas
     {:shadows true
      :dpr [1 2]
      :camera {:position [3.4 2.6 4.2] :fov 45 :near 0.1 :far 100}
      :fallback (r/as-element [:p.stage-figcaption webgl-fallback-msg])}
     [:color {:attach "background" :args [(:lesson/background lesson)]}]
     [:f> camera-sync
      {:lesson-id lesson-id :camera (:lesson/camera lesson)
       :target (:lesson/target lesson) :controls-ref controls-ref
       :view-reset-token view-reset-token :fov-override (:stage/fov params)}]
     [r3f/orbit-controls {:ref controls-ref :makeDefault true
                          :enableDamping true :dampingFactor 0.08}]
     ^{:key lesson-id}
     [scene-comp {:params params :paused? paused?}]]))

(defn stage
  "Renders the single persistent WebGL stage figure, badge, and caption."
  [{:keys [lesson paused? active-solution] :as props}]
  [:figure.stage-figure
   [:div.stage-canvas-wrap
    [:span.stage-badge
     (str (:lesson/number lesson) " · " (:lesson/level lesson)
          (when paused? " · Paused")
          (when active-solution
            (str " · Answer: " (:solution/title active-solution))))]
    [:f> canvas-stage props]]
   [:figcaption.stage-figcaption
    (:lesson/aria-description lesson)]])
