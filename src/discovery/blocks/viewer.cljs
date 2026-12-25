(ns discovery.blocks.viewer
  "Interactive Reagent viewer for canonical Plot IR blocks across :svg,
   :r3f-2d (Ortho WebGL), and :r3f-3d (Persp WebGL) using discovery.ui.stage."
  (:require ["react" :as react]
            [discovery.blocks.catalog :as bcat]
            [discovery.blocks.shared-chrome :as chrome]
            [discovery.blocks.tree :as tree-block]
            [discovery.blocks.viewer-diagrams :as vdiag]
            [discovery.blocks.viewer-networks :as vnet]
            [discovery.ir :as ir]
            [discovery.layouts.movingbubbles :as mb-layout]
            [discovery.layouts.tree :as tree-layout]
            [discovery.platform :as p]
            [discovery.render.r3f-ir :as r3f-ir]
            [discovery.render.svg :as svg]
            [discovery.stage-contract :as sc]
            [discovery.ui.stage :as stage]
            [reagent.core :as r]))

(def ^:private engines [:svg :r3f-2d :r3f-3d])
(def ^:private ramps [:viridis :plasma :turbo :rd-bu])

(def ^:private tree-orients [:vertical :horizontal :radial])

(defonce ^:private !viewer
  (r/atom {:block-id :violin
           :engine :r3f-3d
           :split 0.5
           :morph-t 0.35
           :focus-t 50.0
           :bubble-time 24.0
           :bubble-playing? false
           :tree-orient :vertical
           :tree-collapsed #{}
           :net-metric :pagerank
           :net-pinned {}
           :elastic-collapsed #{}
           :elastic-hulls? true
           :radial-focus nil
           :seq-step nil
           :seq-playing? false
           :flow-dir :lr
           :search-query ""
           :theme :dark
           :contours? true
           :ramp :viridis
           :show-labels? true
           :stage-mode :normal
           :view-reset-token 0}))

(defn- block-extra-opts
  [bid st]
  (case bid
    (:heatmap :matrix :maps)
    {:ramp (or (:ramp st) (if (= bid :matrix) :rd-bu :viridis))}
    :movingbubbles {:time (:bubble-time st)}
    :tree {:orientation (:tree-orient st) :collapsed (:tree-collapsed st)}
    :d3graph {:metric (:net-metric st) :pinned (:net-pinned st)}
    :elasticgraph {:collapsed-groups (:elastic-collapsed st)
                   :show-hulls? (:elastic-hulls? st)}
    :radialgraph {:focus (:radial-focus st) :metric (:net-metric st)}
    :sequence (when (some? (:seq-step st)) {:step (inc (:seq-step st))})
    :flowgraph {:direction (:flow-dir st)}
    {}))

(defn- build-opts
  [st]
  (merge {:contours? (:contours? st)
          :morph-t (:morph-t st)
          :focus-t (:focus-t st)
          :show-labels? (:show-labels? st)
          :split (:split st)}
         (block-extra-opts (:block-id st) st)))

(defn- svg-block-view
  [plot-ir bg]
  (let [tree (svg/render-ir plot-ir {:width 800 :height 500
                                     :padding 40 :y-flip? true
                                     :background (or bg "#0b1120")})]
    [:div.ir-svg-frame
     (update tree 1 assoc :style {:width "100%" :height "100%"
                                  :maxHeight "100%" :display "block"})]))

(defn ir-scene-component
  "Stable top-level scene component receiving :ir, :morph-t, and :split
   via params to avoid R3F unmount/remount churn on UI updates."
  [{:keys [backend params]}]
  (let [plot-ir (:ir params)
        bg (:bg (chrome/theme-for (:theme params)))]
    (if (= backend :svg)
      [svg-block-view plot-ir bg]
      (r3f-ir/render-ir-scene plot-ir
                              {:engine backend
                               :morph-t (:morph-t params)
                               :split (:split params)
                               :show-labels? (:show-labels? params)
                               :on-pin-node (when (= (:block-id params)
                                                     :d3graph)
                                              #(swap! !viewer update
                                                      :net-pinned assoc
                                                      %1 %2))}))))

(defn- make-stage-lesson
  [spec engine theme]
  {:lesson/id (keyword (str "ir-" (name (:block/id spec)) "-" (name engine)))
   :lesson/number (str "W" (:block/wave spec))
   :lesson/level (name (:block/category spec))
   :lesson/title (:block/title spec)
   :lesson/stage-engine engine
   :lesson/background (:bg (chrome/theme-for theme))
   :lesson/camera {:position [0.0 0.4 7.6] :fov 42 :near 0.1 :far 100}
   :lesson/target [0.0 0.0 0.0]
   :lesson/ortho-bounds {:min-x 0.0 :max-x 1.0 :min-y 0.0 :max-y 1.0}
   :lesson/ortho-padding 32.0
   :lesson/aria-description (str (:block/title spec) " — "
                                 (:block/description spec))
   :lesson/scene ir-scene-component})

(defn- select-block!
  [id]
  (swap! !viewer
         (fn [s]
           (let [spec (get bcat/by-id id)]
             (cond-> (assoc s :block-id id
                            :ramp (if (= id :matrix) :rd-bu :viridis)
                            :engine (or (:block/default-engine spec)
                                        (:engine s)))
               (not= id :movingbubbles)
               (assoc :bubble-playing? false)
               (not= id :sequence)
               (assoc :seq-playing? false))))))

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
         :on-click #(select-block! id)}
        [:span.lesson-title (str title)]
        [:span.level-pill (str "W" wave " · " (name category))]]])]])

(defn- engine-switcher
  [active-engine]
  (let [modes (mapv (fn [eng]
                      {:id eng
                       :label (get-in sc/backend-specs [eng :backend/label])})
                    engines)]
    [chrome/engine-mode-switcher
     {:active-engine active-engine
      :modes modes
      :on-select #(swap! !viewer assoc :engine %)}]))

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

(defn- first-expandable-tree-node
  [root]
  (first (keep (fn [ch]
                 (when (and (map? ch) (seq (:children ch)))
                   (let [nid (str (or (:id ch) (:name ch)))]
                     {:id nid
                      :label (str (or (:label ch) (:name ch) nid))})))
               (when (map? root) (:children root)))))

(defn- bubble-domain-from-ir
  [plot-ir]
  (let [sc (get-in plot-ir [:ir/meta :movingbubbles/scrubber])
        lo (:t-min sc)
        hi (:t-max sc)]
    (if (and (p/finite? lo) (p/finite? hi) (> hi lo))
      [(double lo) (double hi)]
      [0.0 100.0])))

(defn- tree-collapse-btn
  [collapsed {:keys [id label]}]
  (when id
    [:button.choice-btn
     {:type "button"
      :aria-pressed (contains? collapsed id)
      :on-click #(swap! !viewer update :tree-collapsed
                        tree-layout/toggle-collapsed id)}
     (if (contains? collapsed id)
       (str "Expand " label)
       (str "Collapse " label))]))

(defn- tree-controls
  [orient collapsed]
  [:div.control-group
   [:span.control-label "Tree Orientation"]
   [:div.choice-row {:role "group" :aria-label "Tree orientation"}
    (for [o tree-orients]
      ^{:key o}
      [:button.choice-btn
       {:type "button"
        :aria-pressed (= o orient)
        :on-click #(swap! !viewer assoc :tree-orient o)}
       (name o)])]
   [tree-collapse-btn collapsed
    (first-expandable-tree-node tree-block/default-data)]])

(defn- advance-bubble-time
  [t lo hi]
  (let [step (max 1.0 (/ (- hi lo) 48.0))]
    (:time (mb-layout/step-scrubber
            (mb-layout/make-scrubber lo hi {:time t}) step true))))

(defn- bubble-scrubber-controls
  [bubble-time playing? lo hi]
  (react/useEffect
   (fn []
     (if playing?
       (let [id (js/setInterval
                 #(swap! !viewer update :bubble-time
                         advance-bubble-time lo hi)
                 120)]
         #(js/clearInterval id))
       js/undefined))
   #js [playing? lo hi])
  [:div.control-group
   [range-control "ir-bubble-t" "Timeline t" (int bubble-time) lo hi 1
    #(swap! !viewer assoc :bubble-time %)]
   [:button.choice-btn
    {:type "button" :aria-pressed playing?
     :on-click #(swap! !viewer update :bubble-playing? not)}
    (if playing? "Pause Timeline" "Play Timeline")]])

(defn- toggle-set
  [s item]
  (if (contains? s item) (disj s item) (conj (or s #{}) item)))

(defn- d3graph-panel
  [st plot-ir]
  [vnet/d3graph-controls
   {:metric (:net-metric st)
    :pinned-ids (keys (:net-pinned st))
    :on-metric #(swap! !viewer assoc :net-metric %)
    :on-pin #(swap! !viewer update :net-pinned assoc %1 %2)
    :on-clear-pins #(swap! !viewer assoc :net-pinned {})}
   plot-ir])

(defn- elasticgraph-panel
  [st plot-ir]
  [vnet/elasticgraph-controls
   {:collapsed-groups (:elastic-collapsed st)
    :show-hulls? (:elastic-hulls? st)
    :on-toggle-group #(swap! !viewer update :elastic-collapsed toggle-set %)
    :on-toggle-hulls #(swap! !viewer assoc :elastic-hulls? %)}
   plot-ir])

(defn- radialgraph-panel
  [st plot-ir]
  [vnet/radialgraph-controls
   {:metric (:net-metric st)
    :on-metric #(swap! !viewer assoc :net-metric %)
    :on-focus #(swap! !viewer assoc :radial-focus %)}
   plot-ir])

(defn- apply-seq-action!
  [total action]
  (swap! !viewer
         (fn [s]
           (let [cur (if (some? (:seq-step s))
                       (:seq-step s)
                       (if (= action :toggle-play) 0 (max 0 (dec total))))
                 nxt (chrome/step-walkthrough
                      {:index cur :total total
                       :playing? (boolean (:seq-playing? s))}
                      action)]
             (assoc s
                    :seq-step (:index nxt)
                    :seq-playing? (boolean (:playing? nxt)))))))

(defn- tick-seq-step!
  [total]
  (swap! !viewer
         (fn [s]
           (let [cur (or (:seq-step s) 0)
                 end-i (max 0 (dec total))]
             (if (>= cur end-i)
               (assoc s :seq-step end-i :seq-playing? false)
               (assoc s :seq-step (inc cur)))))))

(defn- use-seq-effects!
  [seq-playing? total]
  (react/useEffect
   (fn []
     (if (and seq-playing? (> total 1))
       (let [id (js/setInterval #(tick-seq-step! total) 900)]
         #(js/clearInterval id))
       js/undefined))
   #js [seq-playing? total])
  (react/useEffect
   (fn []
     (let [on-key (fn [^js e]
                    (when-let [act (chrome/key->step-action (.-key e) e)]
                      (.preventDefault e)
                      (apply-seq-action! total act)))]
       (when (exists? js/window)
         (.addEventListener js/window "keydown" on-key)
         #(.removeEventListener js/window "keydown" on-key))))
   #js [total]))

(defn- sequence-panel-inner
  [{:keys [seq-step seq-playing? total]}]
  (use-seq-effects! seq-playing? total)
  [vdiag/sequence-controls
   {:step (or seq-step (max 0 (dec total)))
    :total total
    :playing? (boolean seq-playing?)
    :on-action #(apply-seq-action! total %)}])

(defn- sequence-panel
  [st plot-ir]
  (let [total (max 1 (long (get-in plot-ir [:ir/meta :sequence/step-count] 1)))]
    [:f> sequence-panel-inner
     {:seq-step (:seq-step st)
      :seq-playing? (:seq-playing? st)
      :total total}]))

(defn- diagram-specific-control
  [block-id st plot-ir]
  (case block-id
    :sequence [sequence-panel st plot-ir]
    :flowgraph [vdiag/flowgraph-controls
                {:direction (:flow-dir st)
                 :on-direction #(swap! !viewer assoc :flow-dir %)}]
    :erd [vdiag/erd-controls plot-ir]
    (when (#{:heatmap :matrix :maps} block-id)
      [ramp-switcher (:ramp st)])))

(defn- block-specific-control
  [{:keys [block-id split morph-t focus-t bubble-time bubble-playing?
           tree-orient tree-collapsed contours?] :as st} plot-ir]
  (case block-id
    :imageslider [range-control "ir-split" "Split Wipe" split 0.0 1.0 0.02
                  #(swap! !viewer assoc :split %)]
    :particles [range-control "ir-morph" "Morph t" morph-t 0.0 1.0 0.02
                #(swap! !viewer assoc :morph-t %)]
    :timeseries [range-control "ir-focus" "Focus t" focus-t 0.0 100.0 2.0
                 #(swap! !viewer assoc :focus-t %)]
    :movingbubbles (let [[lo hi] (bubble-domain-from-ir plot-ir)]
                     [:f> bubble-scrubber-controls
                      bubble-time bubble-playing? lo hi])
    :tree [tree-controls tree-orient tree-collapsed]
    :d3graph [d3graph-panel st plot-ir]
    :elasticgraph [elasticgraph-panel st plot-ir]
    :radialgraph [radialgraph-panel st plot-ir]
    :scatter [toggle-control "KDE Contours" contours?
              #(swap! !viewer assoc :contours? %)]
    (diagram-specific-control block-id st plot-ir)))

(defn- block-controls
  [{:keys [engine show-labels? search-query theme] :as st} plot-ir]
  [:div.ir-block-controls
   [engine-switcher engine]
   [chrome/theme-toggle
    {:theme theme :on-change #(swap! !viewer assoc :theme %)}]
   [chrome/search-input
    {:value search-query
     :match-count (get-in plot-ir [:ir/meta :search/match-count])
     :on-change #(swap! !viewer assoc :search-query %)}]
   [toggle-control "Show Labels" show-labels?
    #(swap! !viewer assoc :show-labels? %)]
   (block-specific-control st plot-ir)])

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

(defn- viewer-theme-styles
  [theme]
  (let [toks (chrome/theme-for theme)]
    {:stage {:background (:bg toks) :color (:text toks)}
     :panel {:background (:panel toks) :color (:text toks)
             :borderColor (:border toks)}}))

(defn viewer-shell
  "Renders the 3-column IR Blocks Studio sharing discovery.ui.stage."
  ([] (viewer-shell {}))
  ([shell-opts]
   (let [st @!viewer
         styles (viewer-theme-styles (:theme st))
         spec (get bcat/by-id (:block-id st) (first bcat/blocks))
         raw-ir (bcat/build-default (:block/id spec) (build-opts st))
         plot-ir (chrome/filter-ir-by-query raw-ir (:search-query st))
         lesson (make-stage-lesson spec (:engine st) (:theme st))]
     [:<>
      [block-sidebar (:block/id spec)]
      [:main#lesson-stage.studio-stage {:tab-index -1 :style (:stage styles)}
       [stage/stage (viewer-stage-props st lesson plot-ir shell-opts)]]
      [:aside.studio-panel {:aria-label "IR Block Controls"
                            :style (:panel styles)}
       [:div.panel-body
        [block-controls st plot-ir]
        [ir-report-summary plot-ir]]]])))
