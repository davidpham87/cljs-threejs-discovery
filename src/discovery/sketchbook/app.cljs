(ns discovery.sketchbook.app
  "Interactive Sketchbook app showcasing all 20 Plot IR blocks with live
   clojure.test.check structured datasets at Std, 5k, and 100k scale across
   SVG, 2D Ortho WebGL, and 3D Perspective WebGL."
  (:require [cljs.pprint :as pprint]
            [discovery.blocks.catalog :as bcat]
            [discovery.blocks.shared-chrome :as chrome]
            [discovery.blocks.viewer :as viewer]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.render.svg :as svg]
            [discovery.render.svg-xml :as xml]
            [discovery.sketchbook.catalog :as skcat]
            [discovery.sketchbook.scale-gen :as sgen]
            [discovery.sketchbook.scale-view :as sview]
            [discovery.stage-contract :as sc]
            [discovery.ui.stage :as stage]
            [reagent.core :as r]
            [reagent.dom.client :as rdom]))

(def ^:private engines [:svg :r3f-2d :r3f-3d])
(defonce ^:private root-ref (atom nil))
(defonce ^:private !scale-cache (atom nil))

(defn- first-preset-id
  [block-id]
  (:preset/id (first (skcat/presets-for block-id))))

(defonce ^:private !state
  (r/atom {:block-id :chord
           :preset-id :hub
           :scale :std
           :engine :r3f-3d
           :theme :dark
           :seed 42
           :size 20
           :ramp :viridis
           :contours? true
           :show-labels? true
           :split 0.5
           :morph-t 0.45
           :check-result nil
           :copied? false
           :view-reset-token 0}))

(defn- get-scale-packet
  [bid pid scale-id seed opts]
  (let [ck [bid pid scale-id (long seed) (select-keys opts [:ramp :show-labels?])]
        cached @!scale-cache]
    (if (= (:key cached) ck)
      (:packet cached)
      (let [pkt (sgen/generate-scaled bid pid scale-id seed opts)]
        (reset! !scale-cache {:key ck :packet pkt})
        pkt))))

(defn- select-block!
  [bid]
  (let [spec (get bcat/by-id bid)]
    (swap! !state assoc
           :block-id bid :preset-id (first-preset-id bid)
           :engine (or (:block/default-engine spec) :r3f-2d)
           :ramp (if (= bid :matrix) :rd-bu :viridis)
           :check-result nil :copied? false)))

(defn- select-scale!
  [scale-id]
  (swap! !state
         (fn [s]
           (let [gpu? (and (not= :std scale-id)
                           (sgen/gpu-mode? (:block-id s)))]
             (assoc s :scale scale-id :check-result nil :copied? false
                    :engine (if (and gpu? (= :svg (:engine s)))
                              :r3f-3d (:engine s)))))))

(defn- step-block!
  [delta]
  (let [ids bcat/block-ids
        cur (:block-id @!state)
        idx (or (first (keep-indexed #(when (= %2 cur) %1) ids)) 0)]
    (select-block! (nth ids (mod (+ idx delta) (count ids))))))

(defn- shuffle-seed!
  []
  (let [nxt (inc (mod (+ (* 1103515245 (long (:seed @!state))) 12345) 99999))]
    (swap! !state assoc :seed nxt :check-result nil :copied? false)))

(defn- run-check!
  []
  (let [{:keys [block-id preset-id seed]} @!state]
    (swap! !state assoc :check-result
           (skcat/run-block-check block-id preset-id seed 16))))

(defn- download-svg!
  [block-id plot-ir theme]
  (when (and plot-ir (exists? js/document))
    (let [bg (:bg (chrome/theme-for theme))
          tree (svg/render-ir plot-ir {:width 800 :height 500 :padding 40
                                       :y-flip? true :background bg})
          blob (js/Blob. #js [(xml/hiccup->svg-str tree)]
                         #js {:type "image/svg+xml"})
          url (.createObjectURL js/URL blob)
          link (.createElement js/document "a")]
      (set! (.-href link) url)
      (set! (.-download link) (str (name block-id) "-sketch.svg"))
      (.click link)
      (.revokeObjectURL js/URL url))))

(defn- copy-snippet!
  [text]
  (when (and (exists? js/navigator) (.-clipboard js/navigator))
    (.writeText (.-clipboard js/navigator) text)
    (swap! !state assoc :copied? true)
    (js/setTimeout #(swap! !state assoc :copied? false) 1400)))

(defn- build-opts
  [st]
  (cond-> {:contours? (:contours? st) :show-labels? (:show-labels? st)
           :split (:split st) :morph-t (:morph-t st)}
    (#{:heatmap :matrix :maps} (:block-id st)) (assoc :ramp (:ramp st))))

(defn- make-stage-lesson
  [id wave cat title engine theme scene-fn]
  {:lesson/id (keyword (str "sk-" (name id) "-" (name engine)))
   :lesson/number wave :lesson/level cat :lesson/title title
   :lesson/stage-engine engine
   :lesson/background (:bg (chrome/theme-for theme))
   :lesson/camera {:position [0.0 0.4 7.6] :fov 42 :near 0.1 :far 100}
   :lesson/target [0.0 0.0 0.0]
   :lesson/ortho-bounds {:min-x 0.0 :max-x 1.0 :min-y 0.0 :max-y 1.0}
   :lesson/ortho-padding 32.0
   :lesson/aria-description (str title " — Sketchbook")
   :lesson/scene scene-fn})

(defn- sketch-header
  [st subtitle]
  [:header.studio-header.sketch-header
   [:div.studio-brand
    [:h1 "CLJS IR Blocks Sketchbook"]
    [:span subtitle]]
   [:div.header-actions
    [:button.action-btn {:type "button" :on-click #(step-block! -1)} "Prev"]
    [:button.action-btn {:type "button" :on-click #(step-block! 1)} "Next"]
    [:button.action-btn {:type "button" :on-click shuffle-seed!}
     (str "Seed: " (:seed st) " ↻")]
    [:a.action-btn.sketch-link {:href "index.html"} "Discovery Studio"]]])

(defn- sketch-sidebar
  [active-id]
  [:nav.studio-sidebar {:aria-label "Sketchbook Blocks"}
   [:div.sketch-nav-hdr "20 Plot IR Blocks (Std/5k/100k)"]
   [:ol.lesson-list
    (for [{:block/keys [id title category wave]} bcat/blocks]
      ^{:key id}
      [:li
       [:button.lesson-btn
        {:type "button"
         :aria-current (when (= id active-id) "page")
         :on-click #(select-block! id)}
        [:span.lesson-title title]
        [:span.level-pill (str "W" wave " · " (name category))]]])]])

(defn- scale-picker
  [active-scale block-id]
  (let [gpu? (sgen/gpu-mode? block-id)]
    [:div.control-group
     [:span.control-label "Dataset Scale (test.check)"]
     [:div.choice-row {:role "group" :aria-label "Dataset scale"}
      (for [{:scale/keys [id label]} sgen/scales]
        ^{:key id}
        [:button.choice-btn
         {:type "button" :aria-pressed (= id active-scale)
          :on-click #(select-scale! id)}
         label])]
     [:p.sketch-summary
      (if (= :std active-scale)
        "Standard interactive sample rendered in both SVG and WebGL."
        (if gpu?
          "GPU typed-buffer fast path (1-2 draw calls; SVG guarded)."
          "Raw N test.check events aggregated into compact IR (SVG+WebGL)."))]]))

(defn- preset-picker
  [block-id active-preset]
  [:div.control-group
   [:span.control-label "Dataset Structure (test.check)"]
   [:div.choice-row {:role "group" :aria-label "Dataset structure"}
    (for [{:preset/keys [id label summary]} (skcat/presets-for block-id)]
      ^{:key id}
      [:button.choice-btn
       {:type "button" :title summary :aria-pressed (= id active-preset)
        :on-click #(swap! !state assoc :preset-id id :check-result nil)}
       label])]
   (when-let [p (skcat/find-preset block-id active-preset)]
     [:p.sketch-summary (:preset/summary p)])])

(defn- engine-controls
  [st plot-ir]
  (let [modes (mapv #(hash-map :id % :label (get-in sc/backend-specs
                                                    [% :backend/label]))
                    engines)]
    [:div.control-group
     [chrome/engine-mode-switcher
      {:active-engine (:engine st) :modes modes
       :on-select #(swap! !state assoc :engine %)}]
     [:div.choice-row
      [chrome/theme-toggle
       {:theme (:theme st) :on-change #(swap! !state assoc :theme %)}]
      (when plot-ir
        [:button.choice-btn
         {:type "button"
          :on-click #(download-svg! (:block-id st) plot-ir (:theme st))}
         "Download SVG"])]]))

(defn- range-ctl
  [label val on-num]
  [:label.control-group
   [:span.control-label (str label ": " val)]
   [:input {:type "range" :min 0.0 :max 1.0 :step 0.02 :value val
            :on-change #(on-num (js/parseFloat (.. % -target -value)))}]])

(defn- extra-block-control
  [st]
  (case (:block-id st)
    :scatter (when (= :std (:scale st))
               [:label.control-group.toggle-row
                [:input {:type "checkbox" :checked (:contours? st)
                         :on-change #(swap! !state assoc :contours?
                                            (.. % -target -checked))}]
                [:span.control-label "KDE Contours"]])
    :particles [range-ctl "Morph t" (:morph-t st)
                #(swap! !state assoc :morph-t %)]
    :imageslider [range-ctl "Split" (:split st)
                  #(swap! !state assoc :split %)]
    nil))

(defn- check-badge
  [plot-ir check-res]
  (let [rep (ir/validate-ir plot-ir)
        b (ir/ir-bounds plot-ir)
        f #(p/format-num % 2)]
    [:section.ir-inspector {:aria-label "Property Check"}
     [:div.sketch-check-row
      [:h2 "test.check Verification"]
      [:button.choice-btn {:type "button" :on-click run-check!} "Run 16×"]]
     (when check-res
       [:p.sketch-pill {:class (if (:pass? check-res) "is-pass" "is-fail")}
        (if (:pass? check-res)
          (str "PASS · " (:num-tests check-res) " trials · seed "
               (:seed check-res))
          (str "FAIL · seed " (:seed check-res)))])
     [:dl.ir-stats
      [:dt "IR Valid"] [:dd (str (:valid? rep))]
      [:dt "Marks"] [:dd (str (:mark-count rep))]
      [:dt "Bounds"] [:dd (str (f (:min-x b)) ".." (f (:max-x b))
                               " × " (f (:min-y b)) ".." (f (:max-y b)))]]]))

(defn- snippet-box
  [st snippet preview]
  [:section.ir-inspector {:aria-label "Usage Code"}
   [:div.sketch-check-row
    [:h2 "Usage Snippet (.cljc/.cljs)"]
    [:button.choice-btn {:type "button" :on-click #(copy-snippet! snippet)}
     (if (:copied? st) "Copied!" "Copy")]]
   [:pre.sketch-code [:code snippet]]
   (when preview
     [:details.sketch-details
      [:summary "Generated dataset preview (EDN)"]
      [:pre.sketch-code [:code preview]]])])

(defn- scaled-snippet
  [st]
  (str "(require '[discovery.sketchbook.scale-gen :as sgen])\n\n"
       ";; test.check-seeded " (name (:scale st)) " dataset for :"
       (name (:block-id st)) "\n"
       "(def pkt (sgen/generate-scaled :" (name (:block-id st))
       " :" (name (:preset-id st)) " :" (name (:scale st))
       " " (:seed st) " {}))"))

(defn- std-snippet-panel
  [st data]
  (let [snippet (skcat/usage-snippet (:block-id st) (:preset-id st)
                                     (:seed st) (:engine st))
        edn-str (with-out-str (pprint/pprint data))
        preview (if (> (count edn-str) 900)
                  (str (subs edn-str 0 900) "\n...") edn-str)]
    [snippet-box st snippet preview]))

(defn- sketch-stage-shell
  [st toks subtitle lesson params aside-body]
  [:div.studio-shell.sketch-shell
   [sketch-header st subtitle]
   [sketch-sidebar (:block-id st)]
   [:main#lesson-stage.studio-stage
    {:tab-index -1 :style {:background (:bg toks) :color (:text toks)}}
    [stage/stage {:lesson lesson :lessons [] :paused? false
                  :stage-mode :normal :params params
                  :fs-controls-open? false
                  :view-reset-token (:view-reset-token st 0)
                  :on-set-stage-mode (fn [_] nil)
                  :on-reset-view #(swap! !state update :view-reset-token
                                         (fnil inc 0))}]]
   [:aside.studio-panel {:aria-label "Sketchbook Controls"
                         :style {:background (:panel toks) :color (:text toks)
                                 :borderColor (:border toks)}}
    [:div.panel-body aside-body]]])

(defn- scaled-aside
  [st pkt gpu?]
  [:<>
   [:div.ir-block-controls
    [scale-picker (:scale st) (:block-id st)]
    [preset-picker (:block-id st) (:preset-id st)]
    [engine-controls st (when-not gpu? (:scale/ir pkt))]
    [extra-block-control st]]
   [sview/scale-metrics-panel pkt]
   [snippet-box st (scaled-snippet st) nil]])

(defn- render-scaled-view
  [st toks spec]
  (let [bid (:block-id st)
        pkt (get-scale-packet bid (:preset-id st) (:scale st)
                              (:seed st) (build-opts st))
        gpu? (not= :ir-agg (:scale/render-mode pkt))
        sfn (if gpu? sview/scale-scene-component viewer/ir-scene-component)
        params (if gpu? {:scale-packet pkt :split (:split st)
                         :morph-t (:morph-t st)
                         :on-switch-engine #(swap! !state assoc :engine %)}
                   (assoc st :ir (:scale/ir pkt)))
        lid (keyword (str (name bid) "-" (name (:scale st))))
        lesson (make-stage-lesson lid (name (:scale st))
                                  (name (:block/category spec))
                                  (:block/title spec) (:engine st)
                                  (:theme st) sfn)]
    [sketch-stage-shell st toks
     (str (:block/title spec) " · " (name (:scale st)) " test.check")
     lesson params [scaled-aside st pkt gpu?]]))

(defn- render-std-view
  [st toks spec]
  (let [bid (:block-id st)
        data (skcat/generate-dataset bid (:preset-id st) (:seed st) (:size st))
        plot-ir (bcat/build-block bid data (build-opts st))
        lesson (make-stage-lesson bid (str "W" (:block/wave spec))
                                  (name (:block/category spec))
                                  (:block/title spec) (:engine st)
                                  (:theme st) viewer/ir-scene-component)]
    [sketch-stage-shell st toks
     (str (:block/title spec) " · test.check datasets")
     lesson (assoc st :ir plot-ir)
     [:<>
      [:div.ir-block-controls
       [scale-picker (:scale st) bid]
       [preset-picker bid (:preset-id st)]
       [engine-controls st plot-ir]
       [extra-block-control st]]
      [check-badge plot-ir (:check-result st)]
      [std-snippet-panel st data]]]))

(defn sketchbook-app
  "Root Reagent component for the IR Blocks Sketchbook app."
  []
  (let [st @!state
        spec (get bcat/by-id (:block-id st) (first bcat/blocks))
        toks (chrome/theme-for (:theme st))]
    (if (= :std (:scale st))
      [render-std-view st toks spec]
      [render-scaled-view st toks spec])))

(defn ^:dev/after-load mount-root
  []
  (when-let [el (.getElementById js/document "root")]
    (when-not @root-ref
      (reset! root-ref (rdom/create-root el)))
    (rdom/render @root-ref [sketchbook-app])))

(defn ^:export init!
  []
  (mount-root))
