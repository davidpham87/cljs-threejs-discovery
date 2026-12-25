(ns discovery.blocks.viewer
  "Interactive Reagent viewer for canonical Plot IR blocks across :svg,
   :r3f-2d (Ortho WebGL), and :r3f-3d (Persp WebGL) using discovery.ui.stage."
  (:require [discovery.blocks.catalog :as bcat]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.render.r3f-ir :as r3f-ir]
            [discovery.render.svg :as svg]
            [discovery.stage-contract :as sc]
            [discovery.ui.stage :as stage]
            [reagent.core :as r]))

(def ^:private engines [:svg :r3f-2d :r3f-3d])
(def ^:private ramps [:viridis :plasma :turbo :rd-bu])

(defonce ^:private !viewer
  (r/atom {:block-id :violin
           :engine :r3f-3d
           :split 0.5
           :morph-t 0.35
           :focus-t 50.0
           :contours? true
           :ramp :viridis
           :show-labels? true
           :stage-mode :normal
           :view-reset-token 0}))

(defn- build-opts
  [st]
  (let [bid (:block-id st)
        base {:contours? (:contours? st)
              :morph-t (:morph-t st)
              :focus-t (:focus-t st)
              :split (:split st)
              :show-labels? (:show-labels? st)}]
    (if (#{:heatmap :matrix :maps} bid)
      (assoc base :ramp (or (:ramp st)
                            (if (= bid :matrix) :rd-bu :viridis)))
      base)))

(defn- svg-block-view
  [plot-ir]
  (let [tree (svg/render-ir plot-ir {:width 800 :height 500
                                     :padding 40 :y-flip? true
                                     :background "#0b1120"})]
    [:div.ir-svg-frame
     (update tree 1 assoc :style {:width "100%" :height "100%"
                                  :maxHeight "100%" :display "block"})]))

(defn ir-scene-component
  "Stable top-level scene component receiving :ir, :morph-t, and :split
   via params to avoid R3F unmount/remount churn on UI updates."
  [{:keys [backend params]}]
  (let [plot-ir (:ir params)]
    (if (= backend :svg)
      [svg-block-view plot-ir]
      (r3f-ir/render-ir-scene plot-ir
                              {:engine backend
                               :morph-t (:morph-t params)
                               :split (:split params)
                               :show-labels? (:show-labels? params)}))))

(defn- make-stage-lesson
  [spec engine]
  {:lesson/id (keyword (str "ir-" (name (:block/id spec)) "-" (name engine)))
   :lesson/number (str "W" (:block/wave spec))
   :lesson/level (name (:block/category spec))
   :lesson/title (:block/title spec)
   :lesson/stage-engine engine
   :lesson/background "#070b18"
   :lesson/camera {:position [0.0 0.4 7.6] :fov 42 :near 0.1 :far 100}
   :lesson/target [0.0 0.0 0.0]
   :lesson/ortho-bounds {:min-x 0.0 :max-x 1.0 :min-y 0.0 :max-y 1.0}
   :lesson/ortho-padding 32.0
   :lesson/aria-description (str (:block/title spec) " — "
                                 (:block/description spec))
   :lesson/scene ir-scene-component})

(defn- block-sidebar
  [active-id]
  [:nav.studio-sidebar {:aria-label "IR Blocks"}
   [:ol.lesson-list
    (for [{:block/keys [id title category wave]} bcat/blocks]
      ^{:key id}
      [:li
       [:button.lesson-btn
        {:type "button"
         :aria-current (when (= id active-id) "page")
         :on-click #(swap! !viewer
                           (fn [s]
                             (let [spec (get bcat/by-id id)]
                               (assoc s :block-id id
                                      :ramp (if (= id :matrix)
                                              :rd-bu :viridis)
                                      :engine (or (:block/default-engine spec)
                                                  (:engine s))))))}
        [:span.lesson-title (str title)]
        [:span.level-pill (str "W" wave " · " (name category))]]])]])

(defn- engine-switcher
  [active-engine]
  [:div.control-group
   [:span.control-label "Render Engine"]
   [:div.choice-row {:role "group" :aria-label "Render engine"}
    (for [eng engines
          :let [lbl (get-in sc/backend-specs [eng :backend/label])]]
      ^{:key eng}
      [:button.choice-btn
       {:type "button"
        :aria-pressed (= eng active-engine)
        :on-click #(swap! !viewer assoc :engine eng)}
       lbl])]])

(defn- range-control
  [id label val min-v max-v step-v on-val]
  [:label.control-group {:for id}
   [:span.control-label (str label ": " val)]
   [:input {:id id :type "range" :min min-v :max max-v :step step-v
            :value val
            :on-change #(on-val (js/parseFloat (.. % -target -value)))}]])

(defn- toggle-control
  [label checked? on-toggle]
  [:label.control-group.toggle-row
   [:input {:type "checkbox" :checked (boolean checked?)
            :on-change #(on-toggle (.. % -target -checked))}]
   [:span.control-label label]])

(defn- ramp-switcher
  [active-ramp]
  [:div.control-group
   [:span.control-label "Color Ramp"]
   [:div.choice-row {:role "group" :aria-label "Color ramp"}
    (for [rp ramps]
      ^{:key rp}
      [:button.choice-btn
       {:type "button"
        :aria-pressed (= rp active-ramp)
        :on-click #(swap! !viewer assoc :ramp rp)}
       (name rp)])]])

(defn- block-controls
  [{:keys [block-id engine split morph-t focus-t contours? ramp show-labels?]}]
  [:div.ir-block-controls
   [engine-switcher engine]
   [toggle-control "Show Labels" show-labels?
    #(swap! !viewer assoc :show-labels? %)]
   (when (= block-id :imageslider)
     [range-control "ir-split" "Split Wipe" split 0.0 1.0 0.02
      #(swap! !viewer assoc :split %)])
   (when (= block-id :particles)
     [range-control "ir-morph" "Morph t" morph-t 0.0 1.0 0.02
      #(swap! !viewer assoc :morph-t %)])
   (when (= block-id :timeseries)
     [range-control "ir-focus" "Focus t" focus-t 0.0 100.0 2.0
      #(swap! !viewer assoc :focus-t %)])
   (when (= block-id :scatter)
     [toggle-control "KDE Contours" contours?
      #(swap! !viewer assoc :contours? %)])
   (when (#{:heatmap :matrix :maps} block-id)
     [ramp-switcher ramp])])

(defn- ir-report-summary
  [plot-ir]
  (let [rep (ir/validate-ir plot-ir)
        b (ir/ir-bounds plot-ir)
        f #(p/format-num % 2)]
    [:section.ir-inspector {:aria-label "IR Validation"}
     [:h2 "Canonical Plot IR"]
     [:dl.ir-stats
      [:dt "Valid"] [:dd (if (:valid? rep) "true" "false")]
      [:dt "Marks"] [:dd (str (:mark-count rep))]
      [:dt "Bounds X"] [:dd (str (f (:min-x b)) " .. " (f (:max-x b)))]
      [:dt "Bounds Y"] [:dd (str (f (:min-y b)) " .. " (f (:max-y b)))]]]))

(defn- viewer-stage-props
  [st lesson plot-ir shell-opts]
  (let [ext-mode (:stage-mode shell-opts)
        ext-set (:on-set-stage-mode shell-opts)]
    {:lesson lesson
     :lessons []
     :params (assoc st :ir plot-ir)
     :paused? false
     :stage-mode (or ext-mode (:stage-mode st :normal))
     :fs-controls-open? false
     :view-reset-token (:view-reset-token st 0)
     :on-set-stage-mode (or ext-set #(swap! !viewer assoc :stage-mode %))
     :on-reset-view #(swap! !viewer update :view-reset-token (fnil inc 0))}))

(defn viewer-shell
  "Renders the 3-column IR Blocks Studio sharing discovery.ui.stage."
  ([] (viewer-shell {}))
  ([shell-opts]
   (let [st @!viewer
         spec (get bcat/by-id (:block-id st) (first bcat/blocks))
         plot-ir (bcat/build-default (:block/id spec) (build-opts st))
         lesson (make-stage-lesson spec (:engine st))]
     [:<>
      [block-sidebar (:block/id spec)]
      [:main#lesson-stage.studio-stage {:tab-index -1}
       [stage/stage (viewer-stage-props st lesson plot-ir shell-opts)]]
      [:aside.studio-panel {:aria-label "IR Block Controls"}
       [:div.panel-body
        [block-controls st]
        [ir-report-summary plot-ir]]]])))
