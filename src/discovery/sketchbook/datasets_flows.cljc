(ns discovery.sketchbook.datasets-flows
  "Structured test.check dataset generators for Wave 2 blocks:
   timeseries, chord, sankey, and maps."
  (:require [clojure.test.check.generators :as gen]
            [discovery.blocks.maps :as maps-block]
            [discovery.color :as color]
            [discovery.platform :as p]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- ts-build
  [names fns]
  {:series
   (mapv (fn [i nm f]
           {:id (str "s" i) :label nm :color (color/category-color i)
            :points (mapv (fn [t] [t (gh/round2 (max 1.0 (f t)))])
                          (range 0 105 10))})
         (range) names fns)})

(defn- ts-seasonal
  []
  (gen/fmap
   (fn [[amp slope ph]]
     (ts-build ["Demand" "Supply" "Target"]
               [#(+ 34.0 (* slope %) (* amp (p/sin (+ ph (* 0.14 %)))))
                #(+ 28.0 (* slope 0.9 %) (* amp 0.7 (p/cos (* 0.12 %))))
                #(+ 40.0 (* slope 0.55 %))]))
   (gen/tuple (gh/gen-range 8.0 18.0) (gh/gen-range 0.35 0.65)
              (gh/gen-range 0.0 2.0))))

(defn- ts-regime-shift
  []
  (gen/fmap
   (fn [[cut lift]]
     (ts-build ["Traffic" "Errors" "Baseline"]
               [#(if (< % cut) (+ 32.0 (* 0.2 %)) (+ 32.0 lift (* 0.15 %)))
                #(if (< % cut) (+ 12.0 (* 0.1 %)) (+ 12.0 (* 0.65 lift)))
                #(if (< % cut) 42.0 (+ 42.0 (* 0.4 lift)))]))
   (gen/tuple (gen/elements [30 40 50 60]) (gh/gen-range 22.0 42.0))))

(defn- ts-damped
  []
  (gen/fmap
   (fn [[amp decay]]
     (ts-build ["Impulse" "Envelope" "Floor"]
               [#(+ 52.0 (* amp (p/exp (* (- decay) %)) (p/sin (* 0.22 %))))
                #(+ 52.0 (* amp (p/exp (* (- decay) %))))
                (constantly 52.0)]))
   (gen/tuple (gh/gen-range 22.0 38.0) (gh/gen-range 0.015 0.032))))

(defn- chord-mat
  [n cell-fn]
  (mapv (fn [r] (mapv #(cell-fn r %) (range n))) (range n)))

(defn- chord-ring
  []
  (gen/fmap
   (fn [[main skip]]
     {:labels ["Core" "Ingest" "Compute" "Store" "API"]
      :colors (gh/palette 5)
      :matrix (chord-mat 5 #(cond (= %1 %2) 0
                                  (= %2 (mod (inc %1) 5)) main
                                  (= %2 (mod (+ %1 2) 5)) skip
                                  :else 4))})
   (gen/tuple (gen/choose 22 42) (gen/choose 6 16))))

(defn- chord-hub
  []
  (gen/fmap
   (fn [[hub edge]]
     {:labels ["Hub" "East" "West" "North" "South"]
      :colors (gh/palette 5)
      :matrix (chord-mat 5 #(cond (= %1 %2) 0
                                  (or (zero? %1) (zero? %2)) hub
                                  :else edge))})
   (gen/tuple (gen/choose 26 45) (gen/choose 3 10))))

(defn- chord-asymmetric
  []
  (gen/fmap
   (fn [[lo hi]]
     {:labels ["EU" "US" "APAC" "LATAM" "MEA"]
      :colors (gh/palette 5)
      :matrix (chord-mat 5 #(cond (= %1 %2) 0 (< %1 %2) hi :else lo))})
   (gen/tuple (gen/choose 4 11) (gen/choose 18 36))))

(def ^:private energy-nodes
  [{:id "solar" :label "Solar" :color "#f59e0b"}
   {:id "wind" :label "Wind" :color "#38bdf8"}
   {:id "hydro" :label "Hydro" :color "#34d399"}
   {:id "grid" :label "Grid" :color "#818cf8"}
   {:id "batt" :label "Battery" :color "#a78bfa"}
   {:id "home" :label "Homes" :color "#fb7185"}
   {:id "ind" :label "Industry" :color "#22d3ee"}])

(defn- sankey-energy
  []
  (gen/fmap
   (fn [[s1 s2 w1 h1]]
     (let [half (quot (+ s1 w1) 2)]
       {:nodes energy-nodes
        :links [{:source "solar" :target "grid" :value s1}
                {:source "solar" :target "batt" :value s2}
                {:source "wind" :target "grid" :value w1}
                {:source "hydro" :target "grid" :value h1}
                {:source "batt" :target "home" :value s2}
                {:source "grid" :target "home" :value half}
                {:source "grid" :target "ind"
                 :value (+ h1 (- (+ s1 w1) half))}]}))
   (gen/tuple (gen/choose 20 38) (gen/choose 10 22)
              (gen/choose 26 48) (gen/choose 14 28))))

(defn- sankey-funnel
  []
  (gen/fmap
   (fn [[a b c]]
     (let [mid (+ a b c)
           keep-n (quot (* mid 3) 4)]
       {:nodes [{:id "org" :label "Organic" :color "#38bdf8"}
                {:id "ads" :label "Paid" :color "#f59e0b"}
                {:id "ref" :label "Referral" :color "#34d399"}
                {:id "visit" :label "Visit" :color "#818cf8"}
                {:id "conv" :label "Convert" :color "#4ade80"}
                {:id "churn" :label "Drop" :color "#fb7185"}]
        :links [{:source "org" :target "visit" :value a}
                {:source "ads" :target "visit" :value b}
                {:source "ref" :target "visit" :value c}
                {:source "visit" :target "conv" :value keep-n}
                {:source "visit" :target "churn" :value (- mid keep-n)}]}))
   (gen/tuple (gen/choose 25 45) (gen/choose 15 35) (gen/choose 10 25))))

(defn- sankey-recirc
  []
  (gen/fmap
   (fn [[v1 v2]]
     {:nodes [{:id "in1" :label "Raw A" :color "#38bdf8"}
              {:id "in2" :label "Raw B" :color "#22d3ee"}
              {:id "proc" :label "Process" :color "#a78bfa"}
              {:id "qa" :label "QA" :color "#f59e0b"}
              {:id "ok" :label "Release" :color "#34d399"}
              {:id "fix" :label "Rework" :color "#fb7185"}]
      :links [{:source "in1" :target "proc" :value v1}
              {:source "in2" :target "proc" :value v2}
              {:source "proc" :target "qa" :value (+ v1 v2)}
              {:source "qa" :target "ok" :value v1}
              {:source "qa" :target "fix" :value v2}]})
   (gen/tuple (gen/choose 28 48) (gen/choose 12 24))))

(defn- maps-gen
  [vals-vec]
  (let [ids ["westia" "centerland" "nordic" "cove" "austral" "orient"]]
    {:topology maps-block/default-topology
     :values (zipmap ids vals-vec)}))

(def presets-by-block
  "Map from Wave 2 block-id keyword to vector of 3 test.check presets."
  {:timeseries
   [(gh/make-preset :seasonal "Seasonal + Trend"
                    "Out-of-phase sinusoids on linear drift."
                    ts-seasonal)
    (gh/make-preset :shift "Regime Shift"
                    "Abrupt step change at mid-timeline."
                    ts-regime-shift)
    (gh/make-preset :damped "Damped Oscillation"
                    "Exponentially decaying impulse response."
                    ts-damped)]
   :chord
   [(gh/make-preset :ring "Ring Pipeline"
                    "Directed flow along circular neighbors."
                    chord-ring)
    (gh/make-preset :hub "Hub & Spoke"
                    "Strong central router exchange."
                    chord-hub)
    (gh/make-preset :asym "Asymmetric Trade"
                    "Upper-triangle surplus vs return flow."
                    chord-asymmetric)]
   :sankey
   [(gh/make-preset :energy "Multi-Stage Energy"
                    "Balanced generation, storage & demand."
                    sankey-energy)
    (gh/make-preset :funnel "Fork-Join Funnel"
                    "Acquisition channels into keep vs drop."
                    sankey-funnel)
    (gh/make-preset :recirc "QA Pipeline"
                    "Input batch split across release & fix."
                    sankey-recirc)]
   :maps
   [(gh/make-preset :gradient "North-South Gradient"
                    "Smooth latitude-ordered intensity."
                    #(gen/fmap (fn [lo] (maps-gen [lo (+ lo 18) (+ lo 52)
                                                   (+ lo 10) (+ lo 36)
                                                   (+ lo 28)]))
                               (gen/choose 15 40)))
    (gh/make-preset :hotspot "Coastal Hotspot"
                    "One dominant region against calm baseline."
                    #(gen/fmap (fn [[peak base]]
                                 (maps-gen [base base peak base base base]))
                               (gen/tuple (gen/choose 82 99)
                                          (gen/choose 12 34))))
    (gh/make-preset :bimodal "Bimodal Archipelago"
                    "High vs low split across regions."
                    #(gen/fmap (fn [[hi lo]]
                                 (maps-gen [hi lo hi lo hi lo]))
                               (gen/tuple (gen/choose 74 96)
                                          (gen/choose 14 38))))]})
