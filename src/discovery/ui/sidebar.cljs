(ns discovery.ui.sidebar
  "Accessible lesson navigation sidebar component."
  (:require [clojure.string :as str]))

(defn- lesson-nav-item
  [lesson active-lesson-id on-select-lesson]
  (let [id (:lesson/id lesson)
        active? (= id active-lesson-id)
        lvl (:lesson/level lesson)
        lvl-cls (str "level-pill level-" (str/lower-case (or lvl "")))]
    ^{:key id}
    [:li
     [:button.lesson-btn
      {:type "button"
       :aria-current (when active? "page")
       :on-click #(when on-select-lesson (on-select-lesson id))}
      [:span (str (:lesson/number lesson) ". " (:lesson/title lesson))]
      [:small {:class lvl-cls} lvl]]]))

(defn sidebar
  "Renders the lesson list landmark with semantic <ol> and aria-current=\"page\"."
  [{:keys [lessons active-lesson-id on-select-lesson]}]
  [:nav.studio-sidebar {:aria-label "Lessons"}
   (into [:ol.lesson-list]
         (mapv #(lesson-nav-item % active-lesson-id on-select-lesson)
               lessons))])
