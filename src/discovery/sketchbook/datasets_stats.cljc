(ns discovery.sketchbook.datasets-stats
  "Structured test.check dataset generators for Wave 1 blocks:
   violin, scatter, heatmap, matrix, particles, and imageslider."
  (:require [clojure.test.check.generators :as gen]
            [discovery.blocks.imageslider :as imageslider]
            [discovery.color :as color]
            [discovery.platform :as p]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- gen-mixture-samples
  [n w m1 s1 m2 s2]
  (gen/vector
   (gen/bind (gh/gen-unit)
             (fn [u]
               (if (< u w)
                 (gh/gen-gauss m1 s1 2.0 98.0)
                 (gh/gen-gauss m2 s2 2.0 98.0))))
   n))

(defn- violin-multimodal
  []
  (gen/fmap
   (fn [[a b c d]]
     {:domain [0.0 100.0]
      :groups [{:group/id "api" :group/label "API" :group/samples a}
               {:group/id "cache" :group/label "Cache" :group/samples b}
               {:group/id "worker" :group/label "Worker" :group/samples c}
               {:group/id "batch" :group/label "Batch" :group/samples d}]})
   (gen/tuple (gen-mixture-samples 40 0.5 28.0 6.5 68.0 7.0)
              (gen-mixture-samples 40 0.8 18.0 5.0 52.0 8.0)
              (gen-mixture-samples 40 0.45 34.0 8.0 76.0 6.5)
              (gen-mixture-samples 40 0.65 62.0 7.5 86.0 4.5))))

(defn- gen-skew-samples
  [n lo span power]
  (gen/vector
   (gen/fmap #(gh/clamp (+ lo (* span (p/pow % power))) 2.0 98.0)
             (gh/gen-unit))
   n))

(defn- violin-skew
  []
  (gen/fmap
   (fn [[a b c d]]
     {:domain [0.0 100.0]
      :groups [{:group/id "fast" :group/label "Fast" :group/samples a}
               {:group/id "mid" :group/label "Mid" :group/samples b}
               {:group/id "tail" :group/label "Tail" :group/samples c}
               {:group/id "inv" :group/label "Left" :group/samples d}]})
   (gen/tuple (gen-skew-samples 40 4.0 86.0 2.6)
              (gen-skew-samples 40 12.0 78.0 1.7)
              (gen-skew-samples 40 10.0 86.0 3.2)
              (gen/fmap #(mapv (fn [x] (- 100.0 x)) %)
                        (gen-skew-samples 40 6.0 84.0 2.4)))))

(defn- violin-regimes
  []
  (gen/bind
   (gen/tuple (gh/gen-range 12.0 20.0) (gh/gen-range 18.0 23.0))
   (fn [[base gap]]
     (gen/fmap
      (fn [[a b c d]]
        {:domain [0.0 100.0]
         :groups [{:group/id "r1" :group/label "R1" :group/samples a}
                  {:group/id "r2" :group/label "R2" :group/samples b}
                  {:group/id "r3" :group/label "R3" :group/samples c}
                  {:group/id "r4" :group/label "R4" :group/samples d}]})
      (gen/tuple
       (gen/vector (gh/gen-gauss base 4.5 2.0 98.0) 36)
       (gen/vector (gh/gen-gauss (+ base gap) 5.5 2.0 98.0) 36)
       (gen/vector (gh/gen-gauss (+ base (* 2.0 gap)) 5.0 2.0 98.0) 36)
       (gen/vector (gh/gen-gauss (+ base (* 3.0 gap)) 4.0 2.0 98.0) 36))))))

(defn- scatter-pt
  [x y z grp shape idx sz]
  {:x (gh/clamp01 x) :y (gh/clamp01 y) :z (gh/clamp z 0.0 0.35)
   :group grp :shape shape :color (color/category-color idx)
   :size (gh/clamp sz 0.008 0.022)})

(defn- ring-row->pt
  [i [ang jit r-idx]]
  (let [r (case (int r-idx) 0 0.14 1 0.28 0.41)
        rad (+ r jit)
        shp (case (int r-idx) 0 :circle 1 :diamond :triangle)]
    (scatter-pt (+ 0.5 (* rad (p/cos ang))) (+ 0.5 (* rad (p/sin ang)))
                (* 0.1 (inc r-idx)) (str "Ring " (inc r-idx)) shp r-idx
                (+ 0.01 (mod (* (inc i) 0.0017) 0.008)))))

(defn- scatter-rings
  []
  (gen/fmap
   (fn [rows]
     {:domain-x [0.0 1.0] :domain-y [0.0 1.0]
      :points (vec (map-indexed ring-row->pt rows))})
   (gen/vector (gen/tuple (gh/gen-range 0.0 (* 2.0 p/pi))
                          (gh/gen-gauss 0.0 0.022 -0.05 0.05)
                          (gen/choose 0 2))
               84)))

(defn- spiral-row->pt
  [[t jit arm]]
  (let [ang (+ (* arm p/pi) (* 3.2 t))
        rad (+ 0.05 (* 0.4 t) jit)]
    (scatter-pt (+ 0.5 (* rad (p/cos ang))) (+ 0.5 (* rad (p/sin ang)))
                (* 0.28 t) (if (zero? arm) "Arm A" "Arm B")
                (if (zero? arm) :circle :square) arm 0.014)))

(defn- scatter-spirals
  []
  (gen/fmap
   (fn [rows]
     {:domain-x [0.0 1.0] :domain-y [0.0 1.0]
      :points (mapv spiral-row->pt rows)})
   (gen/vector (gen/tuple (gh/gen-unit)
                          (gh/gen-gauss 0.0 0.02 -0.04 0.04)
                          (gen/choose 0 1))
               84)))

(defn- cluster-row->pt
  [shifts i [dx dy cid]]
  (let [ctrs [[0.26 0.30 :circle "Core"]
              [0.68 0.72 :diamond "Edge"]
              [0.72 0.28 :triangle "Tail"]]
        [cx cy shp grp] (nth ctrs cid)
        [sx sy] (nth shifts cid)]
    (scatter-pt (+ cx (* sx dx)) (+ cy (* sy dy)) (* 0.11 cid)
                grp shp cid (+ 0.01 (* 0.004 (mod i 3))))))

(defn- scatter-clusters
  []
  (gen/fmap
   (fn [[shifts noise]]
     {:domain-x [0.0 1.0] :domain-y [0.0 1.0]
      :points (vec (map-indexed #(cluster-row->pt shifts %1 %2) noise))})
   (gen/tuple (gen/vector (gen/tuple (gh/gen-range 0.05 0.11)
                                     (gh/gen-range 0.04 0.10)) 3)
              (gen/vector (gen/tuple (gh/gen-normal)
                                     (gh/gen-normal)
                                     (gen/choose 0 2)) 84))))

(defn- heat-labels [prefix n] (mapv #(str prefix (inc %)) (range n)))

(defn- grid-map
  [n f]
  (mapv (fn [r] (mapv (fn [c] (gh/round2 (gh/clamp (f r c) 0.02 0.99)))
                      (range n)))
        (range n)))

(defn- heatmap-block-diag
  []
  (gen/fmap
   (fn [[hi lo]]
     {:rows (heat-labels "R" 7) :cols (heat-labels "C" 7)
      :values (grid-map 7 #(if (= (quot %1 3) (quot %2 3)) hi lo))})
   (gen/tuple (gh/gen-range 0.65 0.96) (gh/gen-range 0.06 0.28))))

(defn- heatmap-wave
  []
  (gen/fmap
   (fn [[phase freq]]
     {:rows (heat-labels "Y" 7) :cols (heat-labels "X" 7)
      :values (grid-map
               7 #(+ 0.5 (* 0.44 (p/sin (+ phase (* freq (+ %1 %2)))))))})
   (gen/tuple (gh/gen-range 0.0 (* 2.0 p/pi)) (gh/gen-range 0.55 1.15))))

(defn- bump2
  [r c br bc]
  (p/exp (* -0.45 (+ (* (- r br) (- r br)) (* (- c bc) (- c bc))))))

(defn- heatmap-hotspots
  []
  (gen/fmap
   (fn [[r0 c0 r1 c1]]
     {:rows (heat-labels "S" 7) :cols (heat-labels "T" 7)
      :values (grid-map 7 #(+ 0.06 (bump2 %1 %2 r0 c0)
                              (* 0.8 (bump2 %1 %2 r1 c1))))})
   (gen/tuple (gen/choose 0 3) (gen/choose 0 3)
              (gen/choose 3 6) (gen/choose 3 6))))

(defn- matrix-signed-corr
  []
  (gen/fmap
   (fn [angs]
     (let [labels ["CPU" "MEM" "IO" "NET" "LAT" "QPS"]]
       {:rows labels :cols labels
        :values (mapv (fn [a] (mapv #(gh/round2 (p/cos (- (double a)
                                                          (double %)))) angs))
                      angs)}))
   (gen/vector (gh/gen-range 0.0 p/pi) 6)))

(defn- matrix-checker
  []
  (gen/fmap
   (fn [amp]
     (let [labels ["A" "B" "C" "D" "E" "F"]]
       {:rows labels :cols labels
        :values (mapv (fn [r]
                        (mapv #(if (= r %) 1.0
                                   (gh/round2 (if (even? (+ r %)) amp (- amp))))
                              (range 6)))
                      (range 6))}))
   (gh/gen-range 0.45 0.92)))

(defn- matrix-sparse-hub
  []
  (gen/fmap
   (fn [hub]
     (let [labels ["N1" "N2" "N3" "N4" "N5" "N6"]]
       {:rows labels :cols labels
        :values (mapv (fn [r]
                        (mapv #(cond (= r %) 1.0
                                     (or (= r hub) (= % hub)) 0.78
                                     (even? (+ r %)) -0.35
                                     :else 0.08)
                              (range 6)))
                      (range 6))}))
   (gen/choose 0 5)))

(defn- slider-gen
  [b a bl al]
  (gen/return {:before-href b :after-href a
               :before-label bl :after-label al}))

(def presets-by-block
  "Map from Wave 1 block-id keyword to vector of 3 test.check presets."
  {:violin
   [(gh/make-preset :multimodal "Multimodal Mixture"
                    "Bimodal latency peaks across 4 services."
                    violin-multimodal)
    (gh/make-preset :skew "Heavy-Tail Skew"
                    "Right- and left-skewed power-law samples."
                    violin-skew)
    (gh/make-preset :regimes "Separated Regimes"
                    "Cleanly shifted mean bands per cohort."
                    violin-regimes)]
   :scatter
   [(gh/make-preset :rings "Concentric Rings"
                    "Three noisy circular shells for KDE."
                    scatter-rings)
    (gh/make-preset :spirals "Twin Spirals"
                    "Two interleaved Archimedean arms."
                    scatter-spirals)
    (gh/make-preset :clusters "Anisotropic Clusters"
                    "Three stretched Gaussian clouds."
                    scatter-clusters)]
   :heatmap
   [(gh/make-preset :block-diag "Block Diagonal"
                    "Strong intra-group tiles along diagonal."
                    heatmap-block-diag)
    (gh/make-preset :wave "Harmonic Wave"
                    "Diagonal sinusoidal interference field."
                    heatmap-wave)
    (gh/make-preset :hotspots "Peak Hotspots"
                    "Dual Gaussian thermal peaks."
                    heatmap-hotspots)]
   :matrix
   [(gh/make-preset :corr "Signed Correlation"
                    "Symmetric cosine-angle correlation matrix."
                    matrix-signed-corr)
    (gh/make-preset :checker "Anti-Block Checker"
                    "Alternating positive and negative cells."
                    matrix-checker)
    (gh/make-preset :hub "Sparse Hub"
                    "One dominant row/column cross-pattern."
                    matrix-sparse-hub)]
   :particles
   [(gh/make-preset :ir-3d "IR -> 3D"
                    "Classic glyph morph between IR and 3D."
                    #(gen/elements [{:from "IR" :to "3D"}
                                    {:from "2D" :to "3D"}]))
    (gh/make-preset :ok-go "OK -> GO"
                    "High-contrast short word transition."
                    #(gen/elements [{:from "OK" :to "GO"}
                                    {:from "UP" :to "HI"}]))
    (gh/make-preset :fn-cl "FN -> CL"
                    "Functional Clojure monogram morph."
                    #(gen/elements [{:from "FN" :to "CL"}
                                    {:from "ED" :to "IR"}]))]
   :imageslider
   [(gh/make-preset :baseline "Baseline -> After"
                    "Procedural cool grid vs warm diagonal."
                    #(slider-gen imageslider/before-png-data-uri
                                 imageslider/after-png-data-uri
                                 "Before" "After"))
    (gh/make-preset :swapped "Inverted Pair"
                    "Swapped warm/cool comparison panes."
                    #(slider-gen imageslider/after-png-data-uri
                                 imageslider/before-png-data-uri
                                 "Warm" "Cool"))
    (gh/make-preset :labels "Stage Compare"
                    "Annotated pipeline snapshot labels."
                    #(slider-gen imageslider/before-png-data-uri
                                 imageslider/after-png-data-uri
                                 "v1" "v2"))]})
