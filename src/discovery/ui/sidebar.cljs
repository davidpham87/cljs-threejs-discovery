(ns discovery.ui.sidebar
  "Accessible lesson navigation sidebar component.")

(defn sidebar
  "Renders the lesson list landmark with semantic <ol> and aria-current=\"page\"."
  [{:keys [lessons active-lesson-id on-select-lesson]}]
  [:nav.studio-sidebar {:aria-label "Lessons"}
   (into [:ol.lesson-list]
         (mapv (fn [lesson]
                 (let [id (:lesson/id lesson)
                       active? (= id active-lesson-id)]
                   ^{:key id}
                   [:li
                    [:button.lesson-btn
                     {:type "button"
                      :aria-current (when active? "page")
                      :on-click #(when on-select-lesson
                                   (on-select-lesson id))}
                     [:span (str (:lesson/number lesson) ". " (:lesson/title lesson))]
                     [:small (:lesson/level lesson)]]]))
               lessons))])
