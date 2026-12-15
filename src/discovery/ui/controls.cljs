(ns discovery.ui.controls
  "Pure data-driven parameter controls renderer over a lesson's :lesson/controls spec.")

(defn- control-dom-id
  [prefix lesson-id k]
  (str (or prefix "ctrl") "-" (name lesson-id) "-"
       (or (namespace k) "p") "-" (name k)))

(defn- step-decimals
  [step]
  (let [s (str (or step 1))]
    (if-let [idx (.indexOf s ".")]
      (if (neg? idx) 0 (- (count s) idx 1))
      0)))

(defn- format-range-value
  [val step unit]
  (let [n (if (number? val) val 0)
        decimals (step-decimals step)
        num-str (if (pos? decimals)
                  (.toFixed (js/Number. n) decimals)
                  (str (js/Math.round n)))]
    (if unit
      (str num-str unit)
      num-str)))

(defn- parse-range-input
  [raw step]
  (if (integer? step)
    (js/parseInt raw 10)
    (js/parseFloat raw)))

(defn- render-range-control
  [input-id val on-change-param {:control/keys [key label min max step unit]}]
  ^{:key input-id}
  [:div.control-row
   [:label {:for input-id}
    [:span label]
    [:span {:aria-hidden "true"} (format-range-value val step unit)]]
   [:input {:id input-id
            :type "range"
            :min min
            :max max
            :step step
            :value (str (if (some? val) val min))
            :on-change (fn [e]
                         (let [raw (.. e -target -value)
                               parsed (parse-range-input raw step)]
                           (when-not (js/Number.isNaN parsed)
                             (on-change-param key parsed))))}]])

(defn- render-toggle-control
  [input-id val on-change-param {:control/keys [key label]}]
  ^{:key input-id}
  [:div.control-row
   [:div.choice-group
    [:input {:id input-id
             :type "checkbox"
             :checked (boolean val)
             :on-change #(on-change-param key (.. % -target -checked))}]
    [:label {:for input-id} label]]])

(defn- choice-option-btn
  [key val on-change-param opt]
  (let [opt-val (if (map? opt) (:value opt) opt)
        opt-label (cond
                    (map? opt) (:label opt)
                    (keyword? opt-val) (name opt-val)
                    :else (str opt-val))]
    ^{:key (str opt-val)}
    [:button.choice-btn
     {:type "button"
      :aria-pressed (= val opt-val)
      :on-click #(on-change-param key opt-val)}
     opt-label]))

(defn- render-choice-control
  [input-id val on-change-param {:control/keys [key label options]}]
  (let [group-label-id (str input-id "-label")]
    ^{:key input-id}
    [:div.control-row
     [:strong {:id group-label-id} label]
     (into [:div.choice-group {:role "group"
                               :aria-labelledby group-label-id}]
           (mapv #(choice-option-btn key val on-change-param %) options))]))

(defn- render-control
  [prefix lesson-id params on-change-param {:control/keys [key type] :as spec}]
  (let [val (get params key)
        input-id (control-dom-id prefix lesson-id key)]
    (case type
      :range  (render-range-control input-id val on-change-param spec)
      :toggle (render-toggle-control input-id val on-change-param spec)
      :choice (render-choice-control input-id val on-change-param spec)
      nil)))

(defn controls-panel
  "Renders all controls in (:lesson/controls lesson) with optional id-prefix."
  [{:keys [lesson params on-change-param on-reset id-prefix reset-label]}]
  (let [lesson-id (:lesson/id lesson)
        controls (:lesson/controls lesson)
        prefix (or id-prefix "ctrl")]
    [:div.control-group
     (into [:<>]
           (mapv #(render-control prefix lesson-id params on-change-param %)
                 controls))
     [:button.action-btn
      {:type "button"
       :on-click #(when on-reset (on-reset))}
      (or reset-label "Reset Lesson Parameters")]]))
