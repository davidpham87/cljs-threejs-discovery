(ns discovery.ui.fullscreen-overlay
  "Fullscreen toolbar, collapsible glassmorphic parameter drawer, quick
   exercise pills, and normal-mode Expand/Fullscreen buttons."
  (:require [discovery.ui.controls :as controls]))

(defn- adjacent-lesson-id
  [lessons cur-id delta]
  (let [n (count lessons)]
    (when (pos? n)
      (let [idx (or (first (keep-indexed
                            (fn [i l] (when (= (:lesson/id l) cur-id) i))
                            lessons))
                    0)]
        (:lesson/id (nth lessons (mod (+ idx delta) n)))))))

(defn- mini-stage-actions
  [on-set-stage-mode]
  [:div.stage-mini-actions
   {:on-pointer-down #(.stopPropagation %)}
   [:button.fs-mini-btn
    {:type "button"
     :aria-label "Fill window"
     :on-click #(when on-set-stage-mode (on-set-stage-mode :theater))}
    "Fill"]
   [:button.fs-mini-btn
    {:type "button"
     :aria-label "Enter browser fullscreen"
     :on-click #(when on-set-stage-mode (on-set-stage-mode :fullscreen))}
    "Fullscreen"]])

(defn- mode-switch-btn
  [stage-mode on-set-stage-mode]
  (if (= stage-mode :fullscreen)
    [:button.fs-btn
     {:type "button"
      :aria-label "Switch to window fill"
      :on-click #(when on-set-stage-mode (on-set-stage-mode :theater))}
     "Window Fill"]
    [:button.fs-btn
     {:type "button"
      :aria-label "Enter browser fullscreen"
      :on-click #(when on-set-stage-mode (on-set-stage-mode :fullscreen))}
     "Browser FS"]))

(defn- toolbar-core-buttons
  [paused? fs-controls-open? on-toggle-paused on-reset-view
   on-toggle-fs-controls]
  [:<>
   [:button.fs-btn
    {:type "button"
     :aria-label (if paused? "Resume animation" "Pause animation")
     :on-click #(when on-toggle-paused (on-toggle-paused))}
    (if paused? "Resume" "Pause")]
   [:button.fs-btn
    {:type "button"
     :on-click #(when on-reset-view (on-reset-view))}
    "Reset View"]
   [:button.fs-btn
    {:type "button"
     :class (when fs-controls-open? "is-active")
     :aria-expanded (boolean fs-controls-open?)
     :aria-controls "fs-controls-drawer"
     :on-click #(when on-toggle-fs-controls (on-toggle-fs-controls))}
    "Controls"]])

(defn- floating-toolbar
  [{:keys [paused? stage-mode fs-controls-open? on-toggle-paused
           on-reset-view on-toggle-fs-controls on-set-stage-mode]}]
  [:div.fs-toolbar
   {:role "toolbar"
    :aria-label "Fullscreen stage controls"
    :on-pointer-down #(.stopPropagation %)
    :on-wheel #(.stopPropagation %)}
   [toolbar-core-buttons paused? fs-controls-open? on-toggle-paused
    on-reset-view on-toggle-fs-controls]
   [mode-switch-btn stage-mode on-set-stage-mode]
   [:button.fs-btn
    {:type "button"
     :aria-label "Exit fullscreen"
     :on-click #(when on-set-stage-mode (on-set-stage-mode :normal))}
    "Exit"]])

(defn- nav-step-btn
  [label aria on-click-fn]
  [:button.fs-icon-btn
   {:type "button" :aria-label aria :on-click on-click-fn}
   label])

(defn- drawer-header
  [{:keys [lesson lessons on-select-lesson on-toggle-fs-controls]}]
  (let [lid (:lesson/id lesson)
        prev-id (adjacent-lesson-id lessons lid -1)
        next-id (adjacent-lesson-id lessons lid 1)
        go #(when (and on-select-lesson %) (on-select-lesson %))]
    [:div.fs-drawer-header
     [:strong.fs-drawer-title
      (str (:lesson/number lesson) ". " (:lesson/title lesson))]
     [:div.fs-nav-group
      [nav-step-btn "‹" "Previous lesson" #(go prev-id)]
      [nav-step-btn "›" "Next lesson" #(go next-id)]
      [nav-step-btn "×" "Hide controls"
       #(when on-toggle-fs-controls (on-toggle-fs-controls))]]]))

(defn- solution-pill
  [idx sol active-solution on-toggle-solution]
  (let [sid (:solution/id sol)
        active? (= sid (:solution/id active-solution))]
    ^{:key (str sid)}
    [:button.fs-sol-pill
     {:type "button"
      :title (:solution/title sol)
      :aria-pressed active?
      :on-click #(when on-toggle-solution (on-toggle-solution sol))}
     (str "Ex " (inc idx))]))

(defn- solutions-strip
  [solutions active-solution on-toggle-solution]
  (when (seq solutions)
    (into [:div.fs-solutions-strip
           {:role "group" :aria-label "Exercise presets"}]
          (map-indexed
           #(solution-pill %1 %2 active-solution on-toggle-solution)
           solutions))))

(defn- floating-drawer
  [{:keys [lesson params active-solution on-change-param
           on-reset-params on-toggle-solution] :as props}]
  [:aside#fs-controls-drawer.fs-controls-drawer
   {:role "region"
    :aria-label "Fullscreen controls"
    :on-pointer-down #(.stopPropagation %)
    :on-wheel #(.stopPropagation %)}
   [drawer-header props]
   [solutions-strip (:lesson/solutions lesson) active-solution
    on-toggle-solution]
   [controls/controls-panel
    {:lesson lesson
     :params params
     :id-prefix "fs-ctrl"
     :reset-label "Reset Parameters"
     :on-change-param on-change-param
     :on-reset on-reset-params}]])

(defn fullscreen-overlay
  "Renders normal-mode expand actions or floating fullscreen toolbar/drawer."
  [{:keys [stage-mode fs-controls-open? on-set-stage-mode] :as props}]
  (if (= (or stage-mode :normal) :normal)
    [mini-stage-actions on-set-stage-mode]
    [:<>
     [floating-toolbar props]
     (when fs-controls-open?
       [floating-drawer props])]))
