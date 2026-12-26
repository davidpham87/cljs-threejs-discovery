(ns discovery.blocks.chord
  "Pure cross-platform (.cljc) circular chord diagram block.
   Uses discovery.layouts.chord to emit :arc outer groups, :ribbon chords
   pulling toward center, and outer :label marks strictly inside [0..1]."
  (:require [discovery.ir :as ir]
            [discovery.layouts.chord :as chord-layout]
            [discovery.platform :as p]))

(def default-data
  "Clean-room synthetic directional flow matrix across 5 clusters."
  {:labels ["Core" "Ingest" "Compute" "Storage" "API"]
   :colors ["#38bdf8" "#34d399" "#f59e0b" "#a78bfa" "#f472b6"]
   :matrix [[0 28 16 8 12]
            [18 0 24 14 6]
            [14 12 0 30 16]
            [6 10 22 0 18]
            [20 8 14 12 0]]})

(defn- polar-pt
  [cx cy r ang]
  [(+ cx (* r (p/cos ang)))
   (+ cy (* r (p/sin ang)))])

(defn- group-arc-marks
  [groups cx cy r-in r-out depth]
  (vec
   (keep (fn [{:keys [id start-angle end-angle color label value]}]
           (when (> (p/abs (- end-angle start-angle)) 1e-9)
             (ir/make-mark :arc id
                           {:mark/x cx :mark/y cy
                            :mark/r r-out :mark/r-inner r-in
                            :mark/start-angle start-angle
                            :mark/end-angle end-angle
                            :mark/fill color :mark/depth depth
                            :mark/opacity 0.94
                            :mark/meta {:label label :value value}})))
         groups)))

(defn- chord-ribbon-marks
  [chords cx cy r-in depth]
  (mapv (fn [{:keys [id source target color source-value target-value]}]
          (let [[sx0 sy0] (polar-pt cx cy r-in (:start-angle source))
                [sx1 sy1] (polar-pt cx cy r-in (:end-angle source))
                [tx0 ty0] (polar-pt cx cy r-in (:start-angle target))
                [tx1 ty1] (polar-pt cx cy r-in (:end-angle target))]
            (ir/make-mark :ribbon id
                          {:mark/ribbon {:source [sx0 sy0 sx1 sy1]
                                         :target [tx1 ty1 tx0 ty0]
                                         :mode :chord
                                         :r-inner r-in
                                         :center [cx cy]
                                         :width 0.02}
                           :mark/fill color
                           :mark/depth (* 0.5 depth)
                           :mark/opacity 0.62
                           :mark/meta {:source-value source-value
                                       :target-value target-value}})))
        chords))

(defn- group-label-marks
  [groups cx cy r-lbl]
  (mapv (fn [{:keys [id mid-angle label color]}]
          (let [[lx ly] (polar-pt cx cy r-lbl mid-angle)
                anchor (cond
                         (> (p/cos mid-angle) 0.25) "start"
                         (< (p/cos mid-angle) -0.25) "end"
                         :else "middle")]
            (ir/make-mark :label (str "lbl-" id)
                          {:mark/x lx :mark/y ly :mark/text label
                           :mark/fill color :mark/font-size 11
                           :mark/anchor anchor})))
        groups))

(defn- chord-ir-marks
  [groups chords depth opts]
  (let [cx 0.5 cy 0.5]
    (concat (chord-ribbon-marks chords cx cy 0.28 depth)
            (group-arc-marks groups cx cy 0.28 0.34 depth)
            (when (not= false (:show-labels? opts))
              (group-label-marks groups cx cy 0.41)))))

(defn- safe-depth
  [v]
  (if (p/finite? v) (max 0.0 (double v)) 0.08))

(defn build-ir
  "Builds canonical Plot IR for a circular chord diagram."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [mat (if (map? data) (:matrix data) data)
         lay-opts {:labels (when (map? data) (:labels data))
                   :colors (when (map? data) (:colors data))
                   :pad-angle (or (:pad-angle opts) 0.05)}
         layout (chord-layout/compute-chord mat lay-opts)
         groups (:layout/groups layout)
         chords (:layout/chords layout)
         depth (safe-depth (:depth opts))]
     (ir/make-ir :chord :chord (chord-ir-marks groups chords depth opts)
                 {:depth depth
                  :aspect :square
                  :meta {:title "Chord Diagram"
                         :chord/group-count (count groups)
                         :chord/chord-count (count chords)
                         :chord/total (:layout/total layout)}}))))
