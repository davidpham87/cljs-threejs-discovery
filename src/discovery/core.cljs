(ns discovery.core
  "Application entrypoint assembling the single Reagent state atom, URL hash &
   reduced-motion integration, accessible landmarks, and studio shell."
  (:require ["react" :as react]
            [discovery.blocks.viewer :as blocks-viewer]
            [discovery.catalog :as catalog]
            [discovery.lessons.solutions :as solutions]
            [discovery.state :as state]
            [discovery.ui.guide-panel :as guide-panel]
            [discovery.ui.sidebar :as sidebar]
            [discovery.ui.stage :as stage]
            [reagent.core :as r]
            [reagent.dom.client :as rdom]))

(defonce ^:private root-ref (atom nil))
(defonce ^:private hash-listener-installed? (atom false))

(defn- reduced-motion?
  []
  (boolean
   (when (exists? js/window)
     (some-> js/window
             (.matchMedia "(prefers-reduced-motion: reduce)")
             .-matches))))

(defn- current-hash-lesson
  []
  (when (exists? js/window)
    (state/parse-lesson-hash (.. js/window -location -hash)
                             catalog/valid-ids
                             catalog/legacy-hash-aliases)))

(defn- make-initial-state
  []
  (state/initial-state
   catalog/defaults-by-lesson
   {:lesson-id (current-hash-lesson)
    :paused? (reduced-motion?)
    :active-tab :guide}))

(defonce ^:private !db
  (r/atom (make-initial-state)))

(defn- sync-url-hash!
  [lesson-id]
  (when (and lesson-id (exists? js/window) (.-history js/window))
    (let [target-hash (str "#" (name lesson-id))]
      (when (not= target-hash (.. js/window -location -hash))
        (.replaceState js/window.history nil "" target-hash)))))

(defn- select-lesson!
  [lesson-id]
  (when (contains? catalog/valid-ids lesson-id)
    (swap! !db state/select-lesson lesson-id)
    (sync-url-hash! lesson-id)))

(defn- use-lesson-title!
  [mode lesson]
  (react/useEffect
   (fn []
     (when (exists? js/document)
       (set! (.-title js/document)
             (if (= mode :ir-blocks)
               "IR Blocks — CLJS × Three.js Discovery"
               (str (:lesson/number lesson) ". " (:lesson/title lesson)
                    " — CLJS × Three.js Discovery"))))
     js/undefined)
   #js [mode (:lesson/id lesson)]))

(defn- skip-link
  []
  [:a.skip-link.visually-hidden
   {:href "#lesson-stage"
    :on-click (fn [e]
                (.preventDefault e)
                (when-let [el (.getElementById js/document "lesson-stage")]
                  (.focus el)))}
   "Skip to 3D stage"])

(defn- hdr-btn
  [attrs label]
  [:button.action-btn (merge {:type "button"} attrs) label])

(defn- mode-toggle-btns
  [mode]
  [:div.mode-toggle {:role "group" :aria-label "Studio view"}
   [hdr-btn {:aria-pressed (= mode :lessons)
             :on-click #(swap! !db assoc :app/mode :lessons)}
    "Lessons"]
   [hdr-btn {:aria-pressed (= mode :ir-blocks)
             :on-click #(swap! !db assoc :app/mode :ir-blocks)}
    "IR Blocks"]])

(defn- header-actions
  [lesson paused? mode]
  [:div.header-actions
   [mode-toggle-btns mode]
   [:a.action-btn.sketch-link {:href "sketchbook.html"} "Sketchbook"]
   (when (= mode :lessons)
     [:<>
      [hdr-btn {:aria-pressed paused?
                :on-click #(swap! !db state/toggle-paused)}
       "Pause animation"]
      [hdr-btn {:on-click
                #(swap! !db update :app/view-reset-token (fnil inc 0))}
       "Reset View"]
      [hdr-btn {:on-click #(swap! !db state/reset-lesson-params
                                  (:lesson/defaults lesson))}
       "Reset Params"]
      [hdr-btn {:aria-label "Enter fullscreen stage"
                :on-click #(swap! !db state/set-stage-mode :fullscreen)}
       "Fullscreen"]])])

(defn- studio-header
  [lesson paused? mode]
  [:header.studio-header
   [:div.studio-brand
    [:h1 "CLJS × Three.js Discovery Studio"]
    [:span (if (= mode :ir-blocks)
             "Canonical Plot IR Blocks (20/20)"
             (str (:lesson/number lesson) ". " (:lesson/title lesson)))]]
   [header-actions lesson paused? mode]])

(defn- stage-callbacks
  [lesson]
  {:on-set-stage-mode #(swap! !db state/set-stage-mode %)
   :on-toggle-fs-controls #(swap! !db state/toggle-fs-controls)
   :on-toggle-paused #(swap! !db state/toggle-paused)
   :on-reset-view #(swap! !db update :app/view-reset-token (fnil inc 0))
   :on-change-param #(swap! !db state/set-param %1 %2)
   :on-reset-params #(swap! !db state/reset-lesson-params
                            (:lesson/defaults lesson))
   :on-toggle-solution #(swap! !db state/toggle-solution
                               % (:lesson/defaults lesson))
   :on-select-lesson select-lesson!})

(defn- stage-props
  [s lesson params paused? active-solution]
  (merge {:lesson lesson
          :lessons catalog/lessons
          :params params
          :paused? paused?
          :stage-mode (:app/stage-mode s :normal)
          :fs-controls-open? (:app/fs-controls-open? s true)
          :active-solution active-solution
          :view-reset-token (or (:app/view-reset-token s) 0)}
         (stage-callbacks lesson)))

(defn- guide-panel-props
  [s lesson params active-solution]
  {:lesson lesson
   :active-tab (:app/active-tab s)
   :params params
   :active-solution active-solution
   :on-select-tab #(swap! !db state/set-active-tab %)
   :on-change-param #(swap! !db state/set-param %1 %2)
   :on-toggle-solution #(swap! !db state/toggle-solution
                               % (:lesson/defaults lesson))
   :on-reset #(swap! !db state/reset-lesson-params
                     (:lesson/defaults lesson))})

(defn- set-bg-inert!
  [inert?]
  (when (exists? js/document)
    (doseq [sel [".studio-header" ".studio-sidebar" ".studio-panel"]]
      (when-let [el (.querySelector js/document sel)]
        (set! (.-inert el) inert?)))
    (if inert?
      (.add (.-classList js/document.body) "is-stage-fullscreen")
      (.remove (.-classList js/document.body) "is-stage-fullscreen"))))

(defn- use-fullscreen-inert!
  [expanded?]
  (react/useEffect
   (fn []
     (set-bg-inert! expanded?)
     (fn [] (set-bg-inert! false)))
   #js [expanded?]))

(defn- lessons-shell
  [s lesson params paused? sol]
  [:<>
   [sidebar/sidebar {:lessons catalog/lessons
                     :active-lesson-id (:lesson/id lesson)
                     :on-select-lesson select-lesson!}]
   [:main#lesson-stage.studio-stage {:tab-index -1}
    [stage/stage (stage-props s lesson params paused? sol)]]
   [guide-panel/guide-panel (guide-panel-props s lesson params sol)]])

(defn- studio-app-view
  []
  (let [s @!db
        mode (:app/mode s :lessons)
        lesson (get catalog/by-id (:app/lesson-id s) (first catalog/lessons))
        lid (:lesson/id lesson)
        sol-id (state/active-solution-id s lid)
        sol (when sol-id (get solutions/by-id sol-id))
        params (state/effective-lesson-params s lid)
        paused? (boolean (:app/paused? s))]
    (use-lesson-title! mode lesson)
    (use-fullscreen-inert! (state/stage-expanded? s))
    [:div.studio-shell
     [skip-link]
     [studio-header lesson paused? mode]
     (if (= mode :ir-blocks)
       [blocks-viewer/viewer-shell
        {:stage-mode (:app/stage-mode s :normal)
         :on-set-stage-mode #(swap! !db state/set-stage-mode %)}]
       [lessons-shell s lesson params paused? sol])]))

(defn studio-app
  []
  [:f> studio-app-view])

(defn- install-hash-listener!
  []
  (when (and (exists? js/window) (not @hash-listener-installed?))
    (reset! hash-listener-installed? true)
    (.addEventListener
     js/window
     "hashchange"
     (fn [_]
       (when-let [lesson-id (current-hash-lesson)]
         (swap! !db state/select-lesson lesson-id))))))

(defn ^:dev/after-load mount-root
  []
  (when-let [el (.getElementById js/document "root")]
    (when-not @root-ref
      (reset! root-ref (rdom/create-root el)))
    (rdom/render @root-ref [studio-app])))

(defn ^:export init!
  []
  (install-hash-listener!)
  (mount-root))
