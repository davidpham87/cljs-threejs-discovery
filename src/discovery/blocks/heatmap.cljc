(ns discovery.blocks.heatmap
  "Clean-room Apache-2.0 color-ramped grid heatmap block (.cljc).
   Delegates :band layout and cell marks to discovery.blocks.matrix-shared."
  (:require [discovery.blocks.matrix-shared :as ms]))

(def default-data
  "Built-in deterministic weekly activity heatmap sample (pure .cljc)."
  {:rows ["Mon" "Tue" "Wed" "Thu" "Fri" "Sat" "Sun"]
   :cols ["00h" "04h" "08h" "12h" "16h" "20h"]
   :values [[0.12 0.08 0.45 0.82 0.76 0.34]
            [0.10 0.09 0.52 0.89 0.84 0.38]
            [0.14 0.11 0.58 0.94 0.91 0.42]
            [0.11 0.07 0.50 0.86 0.79 0.48]
            [0.16 0.12 0.49 0.78 0.88 0.65]
            [0.32 0.18 0.26 0.62 0.74 0.71]
            [0.28 0.15 0.22 0.55 0.61 0.44]]})

(defn build-ir
  "Builds canonical Plot IR for a heatmap block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [d (or data default-data)
         merged (merge {:ramp :viridis
                        :show-labels? false
                        :extrude? true
                        :title "Activity Heatmap"}
                       opts)]
     (ms/build-matrix-ir :heatmap d merged))))
