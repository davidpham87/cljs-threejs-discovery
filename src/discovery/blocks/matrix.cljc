(ns discovery.blocks.matrix
  "Clean-room Apache-2.0 correlation/adjacency matrix block (.cljc).
   Delegates :band layout and cell marks to discovery.blocks.matrix-shared."
  (:require [discovery.blocks.matrix-shared :as ms]))

(def default-data
  "Built-in deterministic 5x5 correlation matrix sample (pure .cljc)."
  {:rows ["CPU" "MEM" "IO" "NET" "LAT"]
   :cols ["CPU" "MEM" "IO" "NET" "LAT"]
   :values [[1.00  0.62  0.34  0.48  0.81]
            [0.62  1.00  0.29  0.15  0.54]
            [0.34  0.29  1.00 -0.22  0.43]
            [0.48  0.15 -0.22  1.00  0.37]
            [0.81  0.54  0.43  0.37  1.00]]})

(defn build-ir
  "Builds canonical Plot IR for a matrix block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [d (or data default-data)
         merged (merge {:ramp :rd-bu
                        :domain [-1.0 1.0]
                        :show-labels? true
                        :extrude? true
                        :title "Metric Correlation Matrix"}
                       opts)]
     (ms/build-matrix-ir :matrix d merged))))
