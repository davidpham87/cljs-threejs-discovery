(ns discovery.blocks.movingbubbles
  "Clean-room pure .cljc Moving Bubbles IR block backed by timeline foci
   attraction, collision separation, and deterministic scrubber state."
  (:require [discovery.ir :as ir]
            [discovery.layouts.movingbubbles :as layout]
            [discovery.platform :as p]))

(def default-data
  "Built-in sample timeline events and state foci."
  {:states [{:id "idle" :label "Idle" :color "#94a3b8" :x 0.22 :y 0.72}
            {:id "design" :label "Design" :color "#38bdf8" :x 0.50 :y 0.80}
            {:id "build" :label "Build" :color "#a78bfa" :x 0.78 :y 0.70}
            {:id "verify" :label "Verify" :color "#34d399" :x 0.65 :y 0.26}
            {:id "ship" :label "Ship" :color "#f59e0b" :x 0.34 :y 0.26}]
   :events [{:entity "a" :state "idle" :time 0}
            {:entity "b" :state "idle" :time 0}
            {:entity "c" :state "design" :time 0}
            {:entity "d" :state "design" :time 0}
            {:entity "e" :state "build" :time 0}
            {:entity "f" :state "verify" :time 0}
            {:entity "g" :state "design" :time 0}
            {:entity "h" :state "idle" :time 0}
            {:entity "a" :state "design" :time 18}
            {:entity "b" :state "build" :time 22}
            {:entity "c" :state "build" :time 25}
            {:entity "e" :state "verify" :time 28}
            {:entity "h" :state "design" :time 30}
            {:entity "d" :state "build" :time 42}
            {:entity "f" :state "ship" :time 46}
            {:entity "a" :state "build" :time 52}
            {:entity "b" :state "verify" :time 58}
            {:entity "c" :state "verify" :time 64}
            {:entity "g" :state "build" :time 68}
            {:entity "e" :state "ship" :time 74}
            {:entity "b" :state "ship" :time 82}
            {:entity "d" :state "verify" :time 86}
            {:entity "a" :state "verify" :time 90}
            {:entity "c" :state "ship" :time 96}]})

(defn- focus->mark
  [st]
  {:mark/id (str "focus-" (:id st))
   :mark/kind :point
   :mark/x (:x st) :mark/y (:y st) :mark/z 0.0
   :mark/r 0.10
   :mark/fill (:color st)
   :mark/stroke (:color st)
   :mark/stroke-width 1.6
   :mark/opacity 0.18
   :mark/point-shape :sdf-ring
   :mark/meta {:sdf-circle? true :role :focus :state/id (:id st)}})

(defn- focus->label
  [st cnt]
  {:mark/id (str "flbl-" (:id st))
   :mark/kind :label
   :mark/x (:x st)
   :mark/y (max 0.04 (min 0.96 (+ (:y st) 0.115)))
   :mark/z 0.03
   :mark/text (str (:label st) " (" (or cnt 0) ")")
   :mark/font-size 11.0
   :mark/fill "#e2e8f0"
   :mark/anchor "middle"})

(defn- bubble->mark
  [b]
  {:mark/id (str "bub-" (:id b))
   :mark/kind :point
   :mark/x (:x b) :mark/y (:y b) :mark/z 0.06
   :mark/r (:r b)
   :mark/depth 0.025
   :mark/fill (:color b)
   :mark/stroke "#0f172a"
   :mark/stroke-width 1.0
   :mark/opacity 0.95
   :mark/point-shape :sdf-disc
   :mark/meta {:sdf-circle? true :role :bubble
               :bubble/state (:state b)
               :bubble/id (:id b)}})

(defn build-ir
  "Builds canonical Plot IR for the Moving Bubbles block at opts :time."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [t (cond (p/finite? (:time opts)) (:time opts)
                 (p/finite? (:focus-t opts)) (:focus-t opts)
                 :else 0.0)
         {:layout/keys [states bubbles scrubber counts]}
         (layout/layout-at-time (or data default-data) t opts)
         l-marks (when (not= false (:show-labels? opts))
                   (mapv #(focus->label % (get counts (:id %) 0)) states))
         marks (concat (mapv focus->mark states)
                       (mapv bubble->mark bubbles)
                       l-marks)
         meta-m {:movingbubbles/scrubber scrubber :movingbubbles/counts counts
                 :movingbubbles/bubble-count (count bubbles)}]
     (assoc (ir/make-ir (or (:ir/id opts) "movingbubbles") :movingbubbles
                        marks {:depth 0.2 :meta meta-m})
            :ir/aspect :square))))
