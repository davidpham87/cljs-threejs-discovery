(ns discovery.blocks.violin
  "Clean-room Apache-2.0 mirrored KDE violin + Tukey box-plot block (.cljc).
   Reuses discovery.distributions, discovery.color, and discovery.scales."
  (:require [discovery.color :as color]
            [discovery.distributions :as dist]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.scales :as scales]))

(def default-data
  "Built-in deterministic multi-group latency samples (pure .cljc)."
  {:domain [0.0 100.0]
   :groups [{:group/id "api" :group/label "API"
             :group/samples (dist/sample-normal 101 60 36.0 9.5 2.0 98.0)}
            {:group/id "cache" :group/label "Cache"
             :group/samples (dist/sample-skew-right 202 60 10.0 11.0 0.85
                                                    2.0 98.0)}
            {:group/id "worker" :group/label "Worker"
             :group/samples (dist/sample-bimodal 303 60 0.55 28.0 7.0
                                                 68.0 8.5 2.0 98.0)}
            {:group/id "batch" :group/label "Batch"
             :group/samples (dist/sample-skew-left 404 60 88.0 13.0 0.9
                                                   2.0 98.0)}]})

(defn- safe-num
  [v fallback]
  (if (p/finite? v) (double v) (double fallback)))

(defn- clamp01
  [x]
  (if-not (p/finite? x) 0.0 (max 0.0 (min 1.0 (double x)))))

(defn- clamp-range
  [x lo hi]
  (if-not (p/finite? x)
    (double lo)
    (max (double lo) (min (double hi) (double x)))))

(defn- valid-domain?
  [dom]
  (and (sequential? dom)
       (= 2 (count dom))
       (p/finite? (first dom))
       (p/finite? (second dom))
       (> (double (second dom)) (double (first dom)))))

(defn- group-samples
  [grp]
  (let [s (:group/samples grp)]
    (if (sequential? s) s [])))

(defn- safe-kde-steps
  [v]
  (if (and (p/finite? v) (pos? (double v)))
    (int (max 16.0 (min 256.0 (double v))))
    36))

(defn- resolve-domain
  [groups opt-dom]
  (if (valid-domain? opt-dom)
    [(double (first opt-dom)) (double (second opt-dom))]
    (let [all-xs (filter p/finite? (mapcat group-samples groups))]
      (if (empty? all-xs)
        [0.0 100.0]
        (let [lo (double (reduce min all-xs))
              hi (double (reduce max all-xs))]
          (if (< (- hi lo) 1e-6)
            [(- lo 0.5) (+ hi 0.5)]
            [lo hi]))))))

(defn- analyze-violin-group
  [grp idx domain bw-scale n-grid]
  (let [xs (vec (filter p/finite? (group-samples grp)))
        summary (dist/tukey-summary xs)
        raw-bw (dist/silverman-bandwidth xs summary domain)
        bw (* raw-bw (max 0.35 (min 2.5 (safe-num bw-scale 1.0))))
        kde (dist/kde-curve xs bw domain (safe-kde-steps n-grid))
        peak (reduce max 1e-9 (map :kde/density kde))
        base-id (or (:group/id grp) (str "g" idx))]
    {:idx idx
     :id (str base-id "-" idx)
     :label (or (:group/label grp) (str "Group " (inc idx)))
     :color (or (:group/color grp) (color/category-color idx))
     :samples xs :summary summary :kde kde :peak peak}))

(defn- silhouette-points
  [g cx half-w y-sc [py0 py1]]
  (let [right (mapv (fn [{:kde/keys [x density]}]
                      [(clamp01 (+ cx (* half-w (/ density (:peak g)))))
                       (clamp-range (y-sc x) py0 py1)])
                    (:kde g))
        left (mapv (fn [{:kde/keys [x density]}]
                     [(clamp01 (- cx (* half-w (/ density (:peak g)))))
                      (clamp-range (y-sc x) py0 py1)])
                   (rseq (:kde g)))]
    (into right left)))

(defn- box-stats-rects
  [gid cx bw yq1 yq3 ymed]
  [(ir/make-mark :rect (str gid "-iqr")
                 {:mark/x (- cx (* 0.5 bw)) :mark/y (min yq1 yq3)
                  :mark/w bw :mark/h (max 0.004 (p/abs (- yq3 yq1)))
                  :mark/z 0.05 :mark/depth 0.03
                  :mark/fill "#0f172a" :mark/stroke "#e2e8f0"
                  :mark/stroke-width 1.0 :mark/opacity 0.85})
   (ir/make-mark :line (str gid "-median")
                 {:mark/x (- cx (* 0.7 bw)) :mark/y ymed
                  :mark/x2 (+ cx (* 0.7 bw)) :mark/y2 ymed
                  :mark/z 0.09 :mark/stroke "#f8fafc"
                  :mark/stroke-width 2.2})])

(defn- whisker-and-box-marks
  [gid cx half-w y-sc [py0 py1] summary]
  (let [{:stat/keys [q1 q3 median whisker-low whisker-high]} summary
        yq1 (clamp-range (y-sc q1) py0 py1)
        yq3 (clamp-range (y-sc q3) py0 py1)
        ymed (clamp-range (y-sc median) py0 py1)
        ywl (clamp-range (y-sc whisker-low) py0 py1)
        ywh (clamp-range (y-sc whisker-high) py0 py1)
        bw (max 0.008 (* 0.22 half-w))
        whisker (ir/make-mark :line (str gid "-whisker")
                              {:mark/x cx :mark/y ywl
                               :mark/x2 cx :mark/y2 ywh
                               :mark/z 0.04 :mark/stroke "#cbd5e1"
                               :mark/stroke-width 1.4})]
    (into [whisker] (box-stats-rects gid cx bw yq1 yq3 ymed))))

(defn- sample-point-marks
  [gid cx half-w y-sc [py0 py1] samples outliers color]
  (let [out-set (set outliers)
        pts (if (seq outliers) outliers (take-nth 3 samples))]
    (vec (map-indexed
          (fn [i v]
            (let [jit (* 0.28 half-w (- (mod (* (+ i 1.0) 0.6180339) 1.0) 0.5))
                  is-out? (contains? out-set v)]
              (ir/make-mark :point (str gid "-pt-" i)
                            {:mark/x (clamp01 (+ cx jit))
                             :mark/y (clamp-range (y-sc v) py0 py1)
                             :mark/z 0.07
                             :mark/r (if is-out? 0.009 0.0055)
                             :mark/point-shape (if is-out? :diamond :circle)
                             :mark/fill (if is-out? "#f43f5e" color)
                             :mark/opacity (if is-out? 0.95 0.65)})))
          pts))))

(defn- group-marks
  [g x-band y-sc y-range show-points?]
  (let [gid (:id g)
        cx (scales/band-center x-band (:idx g))
        half-w (* 0.42 (:scale/bandwidth x-band))
        poly (ir/make-mark :poly (str gid "-kde")
                           {:mark/points (silhouette-points
                                          g cx half-w y-sc y-range)
                            :mark/z 0.02 :mark/depth 0.06
                            :mark/fill (:color g) :mark/stroke (:color g)
                            :mark/stroke-width 1.2 :mark/opacity 0.58
                            :mark/meta {:label (:label g)
                                        :n (:stat/n (:summary g))}})
        stats (whisker-and-box-marks gid cx half-w y-sc y-range (:summary g))
        pts (when show-points?
              (sample-point-marks gid cx half-w y-sc y-range (:samples g)
                                  (:stat/outliers (:summary g)) (:color g)))]
    (cond-> (into [poly] stats) pts (into pts))))

(defn- violin-axes
  [x-band analyzed domain [px0 px1] [py0 py1]]
  [(ir/make-mark :axis "axis-x"
                 {:mark/x px0 :mark/y py0 :mark/x2 px1 :mark/y2 py0
                  :mark/stroke "#64748b"
                  :mark/ticks (mapv (fn [g]
                                      {:tick/value (:id g)
                                       :tick/label (:label g)
                                       :tick/coord (scales/band-center
                                                    x-band (:idx g))})
                                    analyzed)})
   (ir/make-mark :axis "axis-y"
                 {:mark/x px0 :mark/y py0 :mark/x2 px0 :mark/y2 py1
                  :mark/stroke "#64748b"
                  :mark/ticks (scales/axis-ticks
                               {:type :linear :domain domain
                                :range [py0 py1]} 5)})])

(defn- violin-marks
  [analyzed domain show-pts? title-text]
  (let [[px0 px1] [0.12 0.94]
        y-range [0.14 0.88]
        [py0 py1] y-range
        x-band (scales/scale-band (mapv :idx analyzed)
                                  [px0 px1] {:padding 0.16})
        y-sc (scales/scale-linear domain y-range)
        body (vec (mapcat #(group-marks % x-band y-sc y-range show-pts?)
                          analyzed))
        axes (violin-axes x-band analyzed domain [px0 px1] [py0 py1])
        title (ir/make-mark :label "title"
                            {:mark/x 0.5 :mark/y 0.95 :mark/text title-text
                             :mark/font-size 14 :mark/anchor "middle"
                             :mark/fill "#e2e8f0"})]
    (conj (into body axes) title)))

(defn build-ir
  "Builds canonical Plot IR for a mirrored KDE violin block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [d (or data default-data)
         groups (if (sequential? (:groups d)) (vec (:groups d)) [])
         domain (resolve-domain groups (or (:domain opts) (:domain d)))
         bw-scale (:bw-scale opts 1.0)
         n-grid (:kde-steps opts 36)
         show-pts? (if (contains? opts :show-points?)
                     (boolean (:show-points? opts)) true)
         title-text (or (:title opts) "Distribution Violin Plot")
         analyzed (mapv #(analyze-violin-group %2 %1 domain bw-scale n-grid)
                        (range (count groups)) groups)
         marks (violin-marks analyzed domain show-pts? title-text)]
     (ir/make-ir (or (:ir-id opts) :violin) :violin marks
                 {:depth 0.12
                  :meta {:title title-text :domain domain
                         :group-count (count analyzed)}}))))
