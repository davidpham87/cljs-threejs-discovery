(ns discovery.ui.guide-panel
  "Tabbed right-hand panel hosting the Pólya guide, live parameter controls,
   and bounded EDN inspector with full WAI-ARIA tablist keyboard navigation."
  (:require ["react" :as react]
            [cljs.pprint :as pprint]
            [clojure.string :as str]
            [clojure.walk :as walk]
            [discovery.ui.code-view :as code-view]
            [discovery.ui.controls :as controls]))

(def ^:private tabs
  [{:tab/id :guide     :tab/label "Pólya Guide"}
   {:tab/id :controls  :tab/label "Controls"}
   {:tab/id :inspector :tab/label "EDN Inspector"}])

(defn- tab-dom-id [tab-id]
  (str "studio-tab-" (name tab-id)))

(defn- panel-dom-id [tab-id]
  (str "studio-tabpanel-" (name tab-id)))

(def ^:private max-inspector-items 8)
(def ^:private preview-inspector-items 6)

(defn- bound-edn-for-display
  "Truncates large vectors/sequences (> 8 items) into valid EDN
   so the inspector remains fast for 320-shard or 14-tier specs."
  [value]
  (walk/postwalk
   (fn [x]
     (if (and (sequential? x)
              (not (map-entry? x))
              (> (count x) max-inspector-items))
       (conj (vec (take preview-inspector-items x))
             {:edn/omitted (- (count x) preview-inspector-items)
              :edn/total (count x)})
       x))
   value))

(defn- safe-pprint-str
  [x]
  (try
    (binding [pprint/*print-right-margin* 54]
      (with-out-str
        (pprint/pprint (bound-edn-for-display x))))
    (catch :default e
      (pr-str {:edn-inspector/error (ex-message e)}))))

(defn- concepts-section
  [concepts]
  (when (seq concepts)
    [:section.polya-section
     [:h3 "3D & Three.js Concepts"]
     (into [:dl.concept-list]
           (mapv (fn [{:concept/keys [term analogy detail]}]
                   ^{:key term}
                   [:div.concept-card
                    [:dt.concept-term
                     [:strong term]
                     (when analogy
                       [:span.concept-analogy (str " — " analogy)])]
                    [:dd.concept-detail detail]])
                 concepts))]))

(defn- bullet-section
  [heading items]
  (when (seq items)
    [:section.polya-section
     [:h3 heading]
     (into [:ul.polya-list]
           (mapv (fn [item]
                   ^{:key item}
                   [:li item])
                 items))]))

(defn- carry-out-section
  [carry-out]
  (when carry-out
    [:section.polya-section
     [:h3 "3. Carry Out the Plan"]
     (when-let [expl (:explanation carry-out)]
       [:p expl])
     (when-let [code (:code carry-out)]
       [code-view/code-pre
        {:class "code-block"
         :aria-label "ClojureScript implementation snippet"
         :text code}])
     (when-let [note (:cljs-note carry-out)]
       [:p note])]))

(defn- live-invariant-check
  [lesson params]
  (when-let [data-fn (:lesson/data-fn lesson)]
    (try
      (let [spec (data-fn params)]
        (or (:ir/invariant-check spec)
            (:tower/invariant-check spec)
            (:flex/invariant-check spec)
            (:globe/invariant-check spec)
            (:viz/invariant-check spec)
            (:stat/invariant-check spec)
            (:agg/invariant-check spec)
            (:graph/invariant-check spec)
            (:cosmos/invariant-check spec)))
      (catch :default _ nil))))

(defn- solution-drawer
  [panel-id sol lesson params]
  (let [inv (live-invariant-check lesson params)]
    [:div.solution-drawer {:id panel-id}
     [:p.solution-summary (:solution/summary sol)]
     [:p.solution-watch
      [:strong "Watch in 3D: "]
      (:solution/watch-for sol)]
     [code-view/code-pre
      {:class "code-block"
       :aria-label (str (:solution/title sol) " solution code")
       :text (:solution/code sol)}]
     (when inv
       [code-view/code-pre
        {:class "edn-inspector"
         :aria-label "Live slab invariant check"
         :text (safe-pprint-str inv)}])]))

(defn- solution-toggle-btn
  [active? panel-id title-id sol on-toggle-solution]
  [:button.solution-toggle-btn
   {:type "button"
    :aria-expanded (boolean active?)
    :aria-controls panel-id
    :aria-describedby title-id
    :on-click #(when on-toggle-solution (on-toggle-solution sol))}
   (if active?
     "Hide Answer & Revert"
     "Show Answer & Live Result")])

(defn- exercise-item
  [idx {:keys [title prompt]}
   {:keys [lesson params active-solution on-toggle-solution]}]
  (let [sol (nth (:lesson/solutions lesson) idx nil)
        sol-id (:solution/id sol)
        active? (and (some? sol-id)
                     (= sol-id (:solution/id active-solution)))
        panel-id (when sol-id (str "solution-panel-" (name sol-id)))
        title-id (str "ex-title-" (name (:lesson/id lesson)) "-" idx)]
    ^{:key title}
    [:li.exercise-item
     [:p.exercise-prompt [:strong {:id title-id} title] " — " prompt]
     (when sol
       [:<>
        [solution-toggle-btn active? panel-id title-id sol on-toggle-solution]
        (when active?
          [solution-drawer panel-id sol lesson params])])]))

(defn- exercises-section
  [exercises opts]
  (when (seq exercises)
    [:section.polya-section
     [:h3 "Exercises"]
     (into [:ol.exercise-list]
           (map-indexed #(exercise-item %1 %2 opts) exercises))]))

(defn- outcome-card
  [{:outcome/keys [skill check]}]
  ^{:key skill}
  [:li.outcome-card
   [:span.outcome-check-icon {:aria-hidden "true"} "✓"]
   [:div.outcome-body
    [:strong.outcome-skill skill]
    [:p.outcome-check check]]])

(defn- outcomes-section
  [outcomes]
  (when (seq outcomes)
    [:section.polya-section.outcomes-section
     [:h3 "What You Should Know"]
     [:p.outcomes-lead "By the end of this lesson, you should be able to:"]
     (into [:ul.outcome-list] (mapv outcome-card outcomes))]))

(defn- guide-content
  [{:keys [lesson] :as opts}]
  (let [guide (:lesson/guide lesson)
        lvl (:lesson/level lesson)
        lvl-cls (str "level-pill level-" (str/lower-case (or lvl "")))
        {:polya/keys [summary concepts understand plan carry-out
                      look-back exercises outcomes]} guide]
    [:<>
     [:section.polya-section
      [:div.guide-title-row
       [:h2 (:lesson/title lesson)]
       (when lvl [:span {:class lvl-cls} lvl])]
      [:p (or summary (:lesson/concept lesson))]]
     (concepts-section concepts)
     (bullet-section "1. Understand the Problem" understand)
     (bullet-section "2. Devise a Plan" plan)
     (carry-out-section carry-out)
     (bullet-section "4. Look Back & Extend" look-back)
     (exercises-section exercises opts)
     (outcomes-section outcomes)]))

(defn- controls-content
  [{:keys [lesson params on-change-param on-reset]}]
  [:<>
   [:section.polya-section
    [:h2 "Interactive Parameters"]
    [:p (str "Adjust parameters to mutate pure scene data in real time "
             "without recreating the WebGL stage.")]
    [controls/controls-panel
     {:lesson lesson
      :params params
      :on-change-param on-change-param
      :on-reset on-reset}]]
   [:section.polya-section
    [:h3 "Camera Controls"]
    [:p (str "Drag on the 3D stage to orbit the camera around the subject, "
             "scroll to zoom closer or farther, right-drag to pan sideways, "
             "or click Reset View in the header.")]]])

(defn- edn-block-section
  [heading aria-label value]
  [:section.polya-section
   [:h3 heading]
   [code-view/code-pre
    {:class "edn-inspector"
     :aria-label aria-label
     :text (safe-pprint-str value)}]])

(defn- inspector-content
  [{:keys [lesson params]}]
  (let [data-fn (:lesson/data-fn lesson)
        spec (try
               (when data-fn (data-fn params))
               (catch :default e
                 {:scene-spec/error (ex-message e)}))]
    [:<>
     [:section.polya-section
      [:h2 "EDN Inspector"]
      [:p (str "Inspect the active parameter map and the pure ClojureScript "
               "scene specification produced before WebGL renders.")]]
     (edn-block-section
      "Active Lesson Parameters (:app/params)"
      "Active lesson parameters EDN"
      params)
     (edn-block-section
      "Pure Scene Spec ((data-fn params))"
      "Pure scene specification EDN"
      spec)]))

(defn- move-tab-focus!
  [tablist-ref on-select-tab idx e]
  (let [n (count tabs)
        target-idx (case (.-key e)
                     "ArrowRight" (mod (inc idx) n)
                     "ArrowLeft"  (mod (dec idx) n)
                     "Home"       0
                     "End"        (dec n)
                     nil)]
    (when (some? target-idx)
      (.preventDefault e)
      (when on-select-tab
        (on-select-tab (:tab/id (nth tabs target-idx))))
      (when-let [tablist-el (.-current tablist-ref)]
        (let [tab-els (.querySelectorAll tablist-el "[role='tab']")]
          (when-let [el (aget tab-els target-idx)]
            (.focus el)))))))

(defn- tab-button
  [idx {:tab/keys [id label]} current-tab tablist-ref on-select-tab]
  (let [active? (= id current-tab)]
    ^{:key id}
    [:button.tab-btn
     {:type "button"
      :role "tab"
      :id (tab-dom-id id)
      :aria-selected (boolean active?)
      :aria-controls (panel-dom-id id)
      :tab-index (if active? 0 -1)
      :on-click #(when on-select-tab (on-select-tab id))
      :on-key-down #(move-tab-focus! tablist-ref on-select-tab idx %)}
     label]))

(defn- tab-panel-body
  [current-tab {:keys [lesson params on-change-param on-reset
                       active-solution on-toggle-solution]}]
  (case current-tab
    :guide     [guide-content {:lesson lesson
                               :params params
                               :active-solution active-solution
                               :on-toggle-solution on-toggle-solution}]
    :controls  [controls-content {:lesson lesson
                                  :params params
                                  :on-change-param on-change-param
                                  :on-reset on-reset}]
    :inspector [inspector-content {:lesson lesson
                                   :params params}]))

(defn- guide-panel-inner
  [{:keys [active-tab on-select-tab] :as props}]
  (let [tablist-ref (react/useRef nil)
        current-tab (if (some #(= (:tab/id %) active-tab) tabs)
                      active-tab
                      :guide)]
    [:aside.studio-panel {:aria-label "Lesson guide and controls"}
     (into [:div.tablist {:ref tablist-ref
                          :role "tablist"
                          :aria-label "Lesson panels"}]
           (map-indexed
            #(tab-button %1 %2 current-tab tablist-ref on-select-tab)
            tabs))
     [:div.tabpanel
      {:id (panel-dom-id current-tab)
       :role "tabpanel"
       :aria-labelledby (tab-dom-id current-tab)
       :tab-index 0}
      (tab-panel-body current-tab props)]]))

(defn guide-panel
  "Renders the right-hand studio panel with Pólya Guide, Controls, and EDN
   Inspector tabs."
  [props]
  [:f> guide-panel-inner props])
