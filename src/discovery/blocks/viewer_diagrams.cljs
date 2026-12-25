(ns discovery.blocks.viewer-diagrams
  "Pure prop-driven interactive controls for Wave 5 diagram blocks
   (sequence, erd, flowgraph) reusing discovery.blocks.shared-chrome."
  (:require [discovery.blocks.shared-chrome :as chrome]))

(def ^:private directions [:td :lr :bt :rl])

(defn sequence-controls
  "Walkthrough stepper controls for :sequence diagram."
  [{:keys [step total playing? on-action]}]
  [chrome/walkthrough-stepper
   {:index step :total total :playing? playing? :on-action on-action}])

(defn flowgraph-controls
  "Direction selector (TD/LR/BT/RL) for :flowgraph DAG block."
  [{:keys [direction on-direction]}]
  [:div.control-group
   [:span.control-label "Flow Direction"]
   [:div.choice-row {:role "group" :aria-label "Flow direction"}
    (for [d directions]
      ^{:key d}
      [:button.choice-btn
       {:type "button"
        :aria-pressed (= d (or direction :lr))
        :on-click #(when on-direction (on-direction d))}
       (name d)])]])

(defn erd-controls
  "Summary info panel for :erd entity-relationship diagram."
  [plot-ir]
  (let [m (:ir/meta plot-ir)]
    [:div.control-group
     [:span.control-label "ERD Schema"]
     [:small (str (:erd/entity-count m 0) " entities · "
                  (:erd/relation-count m 0) " relations")]]))
