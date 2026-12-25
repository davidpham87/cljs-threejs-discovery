(ns discovery.blocks.shared-chrome
  "Reusable pure prop-driven shared UI chrome for IR viewers:
   walkthrough stepper + keyboard mapping, search/filter IR helper,
   brush selection state, PNG snapshot seam, theme tokens, and engine
   mode switcher. Zero raw atom props inside leaf components."
  (:require [clojure.string :as str]
            [discovery.ir :as ir]
            [discovery.platform :as p]))

(def theme-tokens
  "Dark and light surface/text/accent token maps."
  {:dark {:bg "#070b18"
          :panel "#0f172a"
          :surface "#1e293b"
          :border "#334155"
          :text "#e2e8f0"
          :muted "#94a3b8"
          :accent "#38bdf8"}
   :light {:bg "#f8fafc"
           :panel "#ffffff"
           :surface "#f1f5f9"
           :border "#cbd5e1"
           :text "#0f172a"
           :muted "#475569"
           :accent "#0284c7"}})

(def engine-modes
  "Supported viewer render engine mode keywords and display labels."
  [{:id :svg :label "SVG"}
   {:id :r3f-2d :label "2D WebGL"}
   {:id :r3f-3d :label "3D WebGL"}
   {:id :cosmos-gl :label "Cosmos GL"}])

(defn theme-for
  "Returns token map for :dark or :light (defaults to :dark)."
  [theme-key]
  (get theme-tokens (if (= theme-key :light) :light :dark)))

(defn clamp-step
  "Clamps step index into [0, max(0, total-1)]. Returns 0 on NaN/Inf/nil."
  [idx total]
  (let [n (if (p/finite? total) (max 0 (long total)) 0)
        i (if (p/finite? idx) (long idx) 0)]
    (if (zero? n)
      0
      (max 0 (min (dec n) i)))))

(defn step-walkthrough
  "Advances walkthrough state {:index :total :playing?} by :prev/:next/:first
   /:last/:toggle-play/:pause."
  [state action]
  (let [total (if (p/finite? (:total state)) (max 0 (long (:total state))) 0)
        idx (clamp-step (:index state 0) total)]
    (case action
      :prev (assoc state :index (clamp-step (dec idx) total))
      :next (assoc state :index (clamp-step (inc idx) total))
      :first (assoc state :index 0)
      :last (assoc state :index (max 0 (dec total)))
      :toggle-play (if (<= total 1)
                     (assoc state :playing? false)
                     (update state :playing? not))
      :pause (assoc state :playing? false)
      state)))

(defn- ignored-key-event?
  [evt]
  (when evt
    (let [ctrl? (or (:ctrlKey evt) (.-ctrlKey evt))
          meta? (or (:metaKey evt) (.-metaKey evt))
          alt? (or (:altKey evt) (.-altKey evt))
          tgt (or (:target evt) (.-target evt))
          tag (when tgt (str/upper-case (str (or (:tagName tgt)
                                                 (.-tagName tgt) ""))))
          edit? (when tgt (or (:isContentEditable tgt)
                              (.-isContentEditable tgt)))]
      (boolean (or ctrl? meta? alt? edit?
                   (contains? #{"INPUT" "TEXTAREA" "SELECT"} tag))))))

(defn key->step-action
  "Maps a keyboard key string to a walkthrough stepper action or nil.
   Ignores events with ctrl/meta/alt modifiers or focus in text inputs."
  ([key-name] (key->step-action key-name nil))
  ([key-name evt]
   (when-not (ignored-key-event? evt)
     (case (str key-name)
       "ArrowLeft" :prev
       "ArrowRight" :next
       "Home" :first
       "End" :last
       " " :toggle-play
       "Escape" :pause
       nil))))

(defn mark-matches-query?
  "Returns true when a mark's id, text, or label metadata matches query."
  [mark query]
  (let [q (str/lower-case (str/trim (str (or query ""))))]
    (if (empty? q)
      true
      (let [hay (->> [(ir/canonical-id (:mark/id mark))
                      (:mark/text mark)
                      (get-in mark [:mark/meta :node/id])
                      (get-in mark [:mark/meta :label])]
                     (remove nil?)
                     (str/join " ")
                     str/lower-case)]
        (str/includes? hay q)))))

(defn- dim-mark
  [m matched]
  (let [cid (ir/canonical-id (:mark/id m))]
    (if (= :group (:mark/kind m))
      (update m :mark/children #(mapv (fn [c] (dim-mark c matched)) %))
      (if (contains? matched cid)
        m
        (let [op (if (p/finite? (:mark/opacity m))
                   (max 0.0 (min 1.0 (double (:mark/opacity m))))
                   1.0)]
          (assoc m :mark/opacity (* 0.2 op)))))))

(defn filter-ir-by-query
  "Returns IR annotated with :search/match-ids and dimmed non-matching marks.
   Preserves all mark IDs, counts, and bounds for dual-target parity."
  [plot-ir query]
  (let [q (str/trim (str (or query "")))
        marks (ir/flatten-marks (:ir/marks plot-ir))
        matched (if (empty? q)
                  (set (map (comp ir/canonical-id :mark/id) marks))
                  (into #{}
                        (comp (filter #(mark-matches-query? % q))
                              (map (comp ir/canonical-id :mark/id)))
                        marks))
        base (cond-> plot-ir
               (seq q)
               (update :ir/marks
                       #(mapv (fn [m] (dim-mark m matched)) %)))]
    (-> base
        (assoc-in [:ir/meta :search/query] q)
        (assoc-in [:ir/meta :search/match-ids] matched)
        (assoc-in [:ir/meta :search/match-count] (count matched)))))

(defn toggle-brush-id
  "Toggles id membership in a brush selection set."
  [selected-ids id]
  (let [s (if (set? selected-ids) selected-ids #{})]
    (if (contains? s id) (disj s id) (conj s id))))

(defn clear-brush
  "Returns an empty brush selection set."
  []
  #{})

(defn capture-canvas-png
  "Calls canvas.toDataURL('image/png') when supported; returns nil safely."
  [canvas]
  (when (and canvas (fn? (.-toDataURL canvas)))
    (try
      (.toDataURL canvas "image/png")
      (catch :default _ nil))))

(defn- stepper-btn
  [label disabled? pressed? on-click]
  [:button.choice-btn
   (cond-> {:type "button" :disabled disabled? :on-click on-click}
     (some? pressed?) (assoc :aria-pressed (boolean pressed?)))
   label])

(defn walkthrough-stepper
  "Pure prop-driven walkthrough stepper control (Prev / Play / Next)."
  [{:keys [index total playing? on-action]}]
  (let [n (if (p/finite? total) (max 0 (long total)) 0)
        safe-i (clamp-step index n)
        fire #(when on-action (on-action %))]
    [:div.control-group
     [:span.control-label (str "Step " (if (pos? n) (inc safe-i) 0) " / " n)]
     [:div.choice-row {:role "group" :aria-label "Walkthrough stepper"}
      (stepper-btn "Prev" (zero? safe-i) nil #(fire :prev))
      (stepper-btn (if playing? "Pause" "Play") (<= n 1) playing?
                   #(fire :toggle-play))
      (stepper-btn "Next" (>= safe-i (max 0 (dec n))) nil #(fire :next))]]))

(defn search-input
  "Pure prop-driven node/label search filter input."
  [{:keys [id value match-count on-change]}]
  (let [dom-id (or id "ir-search-query")]
    [:label.control-group {:for dom-id}
     [:span.control-label
      (if (and (seq (str value)) (number? match-count))
        (str "Search (" match-count " matches)")
        "Search Marks")]
     [:input {:id dom-id
              :type "search"
              :placeholder "Filter nodes or labels..."
              :value (or value "")
              :on-change #(when on-change
                            (on-change (.. % -target -value)))}]]))

(defn theme-toggle
  "Pure prop-driven dark/light theme switcher."
  [{:keys [theme on-change]}]
  [:div.control-group
   [:span.control-label "Theme"]
   [:div.choice-row {:role "group" :aria-label "Theme toggle"}
    (for [tk [:dark :light]]
      ^{:key tk}
      [:button.choice-btn
       {:type "button"
        :aria-pressed (= tk (or theme :dark))
        :on-click #(when on-change (on-change tk))}
       (if (= tk :dark) "Dark" "Light")])]])

(defn engine-mode-switcher
  "Pure prop-driven engine mode switcher (:svg / :r3f-2d / :r3f-3d / :cosmos)."
  [{:keys [active-engine modes on-select]}]
  [:div.control-group
   [:span.control-label "Render Engine"]
   [:div.choice-row {:role "group" :aria-label "Render engine"}
    (for [{:keys [id label]} (or modes engine-modes)]
      ^{:key id}
      [:button.choice-btn
       {:type "button"
        :aria-pressed (= id active-engine)
        :on-click #(when on-select (on-select id))}
       label])]])
