(ns discovery.distributions-facet
  "Pure cross-platform (.cljc) 3D small-multiple faceting and continuous epoch
   transition compiler over statistical distributions. Zero host imports."
  (:require [discovery.distributions :as dist]
            [discovery.math :as m]
            [discovery.platform :as p]))

(defn facet-panels
  "Returns strictly non-overlapping 3D panel bounds for :none, :cols, or :grid."
  [facet-mode]
  (case facet-mode
    :cols
    [{:panel/index 0 :panel/cx -2.15 :panel/cz 0.0 :panel/x-span 3.6
      :panel/z-span 4.2 :panel/max-h 2.4 :panel/row 0 :panel/col 0}
     {:panel/index 1 :panel/cx 2.15 :panel/cz 0.0 :panel/x-span 3.6
      :panel/z-span 4.2 :panel/max-h 2.4 :panel/row 0 :panel/col 1}]
    :grid
    [{:panel/index 0 :panel/cx -2.15 :panel/cz -1.45 :panel/x-span 3.5
      :panel/z-span 2.15 :panel/max-h 1.95 :panel/row 0 :panel/col 0}
     {:panel/index 1 :panel/cx 2.15 :panel/cz -1.45 :panel/x-span 3.5
      :panel/z-span 2.15 :panel/max-h 1.95 :panel/row 0 :panel/col 1}
     {:panel/index 2 :panel/cx -2.15 :panel/cz 1.45 :panel/x-span 3.5
      :panel/z-span 2.15 :panel/max-h 1.95 :panel/row 1 :panel/col 0}
     {:panel/index 3 :panel/cx 2.15 :panel/cz 1.45 :panel/x-span 3.5
      :panel/z-span 2.15 :panel/max-h 1.95 :panel/row 1 :panel/col 1}]
    [{:panel/index 0 :panel/cx 0.0 :panel/cz 0.0 :panel/x-span 6.4
      :panel/z-span 4.4 :panel/max-h 2.6 :panel/row 0 :panel/col 0}]))

(def ^:private facet-catalog
  {:api-latency
   {:none [{:facet/id :all :facet/label "All Traffic" :facet/shift 0.0
            :facet/spread 1.0 :facet/drift 6.0}]
    :cols [{:facet/id :steady :facet/label "Steady Load" :facet/shift -4.0
            :facet/spread 0.85 :facet/drift 8.0}
           {:facet/id :burst :facet/label "Peak Burst" :facet/shift 9.0
            :facet/spread 1.22 :facet/drift -7.0}]
    :grid [{:facet/id :q1 :facet/label "Q1 Cold Start" :facet/shift -5.0
            :facet/spread 0.82 :facet/drift 6.0}
           {:facet/id :q2 :facet/label "Q2 Warm Steady" :facet/shift 0.0
            :facet/spread 0.96 :facet/drift 9.0}
           {:facet/id :q3 :facet/label "Q3 Traffic Burst" :facet/shift 8.0
            :facet/spread 1.15 :facet/drift -6.0}
           {:facet/id :q4 :facet/label "Q4 Saturated" :facet/shift 13.0
            :facet/spread 1.26 :facet/drift -10.0}]}
   :climate-temps
   {:none [{:facet/id :annual :facet/label "Annual" :facet/shift 0.0
            :facet/spread 1.0 :facet/drift 3.5}]
    :cols [{:facet/id :winter :facet/label "Winter Freeze" :facet/shift -3.5
            :facet/spread 0.88 :facet/drift 5.5}
           {:facet/id :summer :facet/label "Summer Heat" :facet/shift 4.0
            :facet/spread 1.12 :facet/drift -4.5}]
    :grid [{:facet/id :w :facet/label "Winter" :facet/shift -4.0
            :facet/spread 0.86 :facet/drift 4.5}
           {:facet/id :sp :facet/label "Spring" :facet/shift -0.5
            :facet/spread 0.98 :facet/drift 3.5}
           {:facet/id :su :facet/label "Summer" :facet/shift 4.2
            :facet/spread 1.10 :facet/drift -3.5}
           {:facet/id :au :facet/label "Autumn" :facet/shift 1.0
            :facet/spread 1.04 :facet/drift -4.5}]}
   :ab-conversion
   {:none [{:facet/id :all :facet/label "All Channels" :facet/shift 0.0
            :facet/spread 1.0 :facet/drift 8.0}]
    :cols [{:facet/id :mobile :facet/label "Mobile Web" :facet/shift -5.5
            :facet/spread 0.88 :facet/drift 10.0}
           {:facet/id :desktop :facet/label "Desktop Pro" :facet/shift 10.0
            :facet/spread 1.20 :facet/drift -8.0}]
    :grid [{:facet/id :org :facet/label "Organic" :facet/shift -6.0
            :facet/spread 0.84 :facet/drift 8.0}
           {:facet/id :app :facet/label "Mobile App" :facet/shift -1.5
            :facet/spread 0.95 :facet/drift 10.0}
           {:facet/id :web :facet/label "Desktop Web" :facet/shift 7.5
            :facet/spread 1.14 :facet/drift -7.0}
           {:facet/id :ent :facet/label "Enterprise" :facet/shift 14.0
            :facet/spread 1.24 :facet/drift -11.0}]}})

(defn facet-configs-for-dataset
  "Returns ordered facet metadata + regime shift configs for dataset and mode."
  [dataset-id facet-mode]
  (let [fm (if (#{:cols :grid} facet-mode) facet-mode :none)
        d (if (contains? facet-catalog dataset-id) dataset-id :api-latency)]
    (get-in facet-catalog [d fm])))

(defn shift-samples
  "Deterministically transforms group samples for a (facet, epoch, group-idx)
   regime while preserving sample count and domain bounds [dmin, dmax]."
  [samples [dmin dmax] {:facet/keys [shift spread drift]} epoch gidx]
  (let [t (m/clamp (double (or epoch 0.0)) 0.0 1.0)
        mu (dist/mean samples)
        sg (if (even? gidx) 1.0 -0.7)
        delta (+ (double (or shift 0.0)) (* t sg (double (or drift 0.0))))
        sp (* (double (or spread 1.0)) (+ 1.0 (* 0.22 t sg)))]
    (mapv (fn [x]
            (m/clamp (+ mu (* sp (- (double x) mu)) delta) dmin dmax))
          samples)))

(defn local-domain->wx
  "Maps scalar domain value onto local world X inside a facet panel."
  [v [dmin dmax] {:panel/keys [cx x-span]}]
  (let [span (max 1e-6 (- (double dmax) (double dmin)))
        t (m/clamp (/ (- (double v) dmin) span) 0.0 1.0)]
    (+ (double cx) (* (double x-span) (- t 0.5)))))

(defn local-lane-z
  "Computes symmetric world Z for group idx inside a panel."
  [{:panel/keys [cz z-span]} n-groups layout-mode gidx]
  (if (<= n-groups 1)
    (double cz)
    (let [uz (if (= layout-mode :overlaid)
               (min 1.1 (* 0.48 (double z-span)))
               (* 0.88 (double z-span)))
          frac (/ (double gidx) (dec n-groups))]
      (+ (double cz) (m/lerp (* 0.5 uz) (* -0.5 uz) frac)))))

(defn- box3d-in-panel
  [summary domain panel]
  {:box/wlo-wx (local-domain->wx (:stat/whisker-low summary) domain panel)
   :box/q1-wx (local-domain->wx (:stat/q1 summary) domain panel)
   :box/med-wx (local-domain->wx (:stat/median summary) domain panel)
   :box/mean-wx (local-domain->wx (:stat/mean summary) domain panel)
   :box/q3-wx (local-domain->wx (:stat/q3 summary) domain panel)
   :box/whi-wx (local-domain->wx (:stat/whisker-high summary) domain panel)
   :box/outliers-wx (mapv #(local-domain->wx % domain panel)
                          (:stat/outliers summary))})

(defn- analyze-facet-group
  [{:group/keys [samples] :as grp} fcfg fidx gidx n-grp domain opts]
  (let [shifted (shift-samples samples domain fcfg (:epoch opts) gidx)
        summary (dist/tukey-summary shifted)
        bw (* (dist/silverman-bandwidth shifted summary domain)
              (m/clamp (double (or (:bandwidth-scale opts) 1.0)) 0.35 2.5))
        kde (dist/kde-curve shifted bw domain 64)
        bins (dist/histogram-bins shifted domain (:bin-count opts))
        panel (:panel fcfg)]
    (assoc grp
           :group/samples shifted :group/summary summary :group/bandwidth bw
           :group/kde-points kde :group/kde-area (dist/trapezoid-area kde)
           :group/bins bins :group/box3d (box3d-in-panel summary domain panel)
           :group/rug-wx (vec (sort (map #(local-domain->wx % domain panel)
                                         shifted)))
           :panel/id (:facet/id fcfg) :panel/label (:facet/label fcfg)
           :panel/facet-idx fidx :panel/group-idx gidx
           :panel/slot-idx (+ (* fidx n-grp) gidx) :panel/bounds panel)))

(defn- project-kde-pts
  [pts domain panel d->y]
  (mapv #(assoc % :kde/wx (local-domain->wx (:kde/x %) domain panel)
                :kde/wy (+ dist/floor-y (d->y (:kde/density %))))
        pts))

(defn- project-bins
  [bins domain panel wbw d->y]
  (mapv (fn [b]
          (let [h (max 0.02 (d->y (:bin/density b)))]
            (assoc b :bin/wx (local-domain->wx (:bin/cx b) domain panel)
                   :bin/wy (+ dist/floor-y (* 0.5 h))
                   :bin/h h :bin/w wbw)))
        bins))

(defn- project-group-world
  [grp domain lay n-grp max-d]
  (let [panel (:panel/bounds grp)
        z (local-lane-z panel n-grp lay (:panel/group-idx grp))
        mh (:panel/max-h panel)
        sp (max 1e-6 (- (second domain) (first domain)))
        bw (if-let [b (first (:group/bins grp))] (:bin/width b) 1.0)
        wbw (* (/ bw sp) (:panel/x-span panel) 0.86)
        d->y (fn [d] (* mh (/ (double d) max-d)))]
    (assoc grp
           :group/z z
           :group/kde-points (project-kde-pts (:group/kde-points grp) domain
                                              panel d->y)
           :group/bins (project-bins (:group/bins grp) domain panel wbw d->y))))

(defn- raw-entries-at-epoch
  [groups panels cfgs domain opts]
  (let [n-grp (count groups)]
    (vec
     (for [[fi pt cf] (map vector (range) panels cfgs)
           [gi g] (map-indexed vector groups)]
       (analyze-facet-group g (assoc cf :panel pt) fi gi n-grp domain opts)))))

(defn- raw-peak-density
  [entries]
  (let [pk (fn [g] (max (apply max 0.0 (map :kde/density (:group/kde-points g)))
                        (apply max 0.0 (map :bin/density (:group/bins g)))))]
    (apply max 1e-6 (map pk entries))))

(defn- project-frame
  [entries domain lay n-grp global-max-d]
  (mapv #(project-group-world % domain lay n-grp global-max-d) entries))

(defn- lerp-summary
  [sa sb a]
  (let [mix (fn [k] (m/lerp (get sa k) (get sb k) a))]
    (assoc sa :stat/min (mix :stat/min)
           :stat/whisker-low (mix :stat/whisker-low)
           :stat/q1 (mix :stat/q1) :stat/median (mix :stat/median)
           :stat/q3 (mix :stat/q3) :stat/whisker-high (mix :stat/whisker-high)
           :stat/max (mix :stat/max) :stat/iqr (mix :stat/iqr)
           :stat/mean (mix :stat/mean) :stat/sd (mix :stat/sd)
           :stat/skew (mix :stat/skew))))

(defn- lerp-box3d
  [ba bb a]
  {:box/wlo-wx (m/lerp (:box/wlo-wx ba) (:box/wlo-wx bb) a)
   :box/q1-wx (m/lerp (:box/q1-wx ba) (:box/q1-wx bb) a)
   :box/med-wx (m/lerp (:box/med-wx ba) (:box/med-wx bb) a)
   :box/mean-wx (m/lerp (:box/mean-wx ba) (:box/mean-wx bb) a)
   :box/q3-wx (m/lerp (:box/q3-wx ba) (:box/q3-wx bb) a)
   :box/whi-wx (m/lerp (:box/whi-wx ba) (:box/whi-wx bb) a)
   :box/outliers-wx (if (< a 0.5) (:box/outliers-wx ba) (:box/outliers-wx bb))})

(defn- lerp-kde-and-bins
  [ga gb a]
  (let [kdes (mapv (fn [pt q]
                     (assoc pt
                            :kde/density (m/lerp (:kde/density pt)
                                                 (:kde/density q) a)
                            :kde/wy (m/lerp (:kde/wy pt) (:kde/wy q) a)))
                   (:group/kde-points ga) (:group/kde-points gb))
        bins (mapv (fn [x y]
                     (assoc x
                            :bin/count (m/lerp (:bin/count x)
                                               (:bin/count y) a)
                            :bin/density (m/lerp (:bin/density x)
                                                 (:bin/density y) a)
                            :bin/wy (m/lerp (:bin/wy x) (:bin/wy y) a)
                            :bin/h (m/lerp (:bin/h x) (:bin/h y) a)))
                   (:group/bins ga) (:group/bins gb))]
    {:kdes kdes :bins bins}))

(defn- lerp-group
  [ga gb a]
  (let [alpha (m/clamp (double a) 0.0 1.0)
        {:keys [kdes bins]} (lerp-kde-and-bins ga gb alpha)
        sa (:group/summary ga)
        sb (:group/summary gb)]
    (assoc ga
           :group/summary (lerp-summary sa sb alpha)
           :group/bandwidth (m/lerp (:group/bandwidth ga)
                                    (:group/bandwidth gb) alpha)
           :group/kde-points kdes
           :group/kde-area (dist/trapezoid-area kdes)
           :group/bins bins
           :group/box3d (lerp-box3d (:group/box3d ga) (:group/box3d gb) alpha)
           :group/rug-wx (mapv #(m/lerp %1 %2 alpha)
                               (:group/rug-wx ga) (:group/rug-wx gb)))))

(defn interpolate-frames
  "Pure Wasserstein-ordered convex blend of two keyframe vectors at alpha."
  [kf-a kf-b alpha]
  (if (<= alpha 0.0)
    kf-a
    (if (>= alpha 1.0)
      kf-b
      (mapv #(lerp-group %1 %2 alpha) kf-a kf-b))))

(defn sample-keyframes
  "Interpolates 3 keyframes [k0 k1 k2] cleanly at epoch in [0.0, 1.0]."
  [[k0 k1 k2] epoch]
  (let [t (m/clamp (double (or epoch 0.0)) 0.0 1.0)]
    (if (<= t 0.5)
      (interpolate-frames k0 k1 (* 2.0 t))
      (interpolate-frames k1 k2 (* 2.0 (- t 0.5))))))

(defn- panels-disjoint?
  [panels]
  (if (< (count panels) 2)
    true
    (every? true?
            (for [i (range (count panels)) j (range (inc i) (count panels))
                  :let [a (nth panels i)
                        b (nth panels j)
                        dx (p/abs (- (:panel/cx a) (:panel/cx b)))
                        dz (p/abs (- (:panel/cz a) (:panel/cz b)))
                        sx (* 0.5 (+ (:panel/x-span a) (:panel/x-span b)))
                        sz (* 0.5 (+ (:panel/z-span a) (:panel/z-span b)))]]
              (or (>= dx (+ sx 0.25)) (>= dz (+ sz 0.25)))))))

(defn- panel-lanes-ok?
  [entries]
  (every? (fn [pg]
            (let [zs (sort (map :group/z pg))]
              (or (< (count zs) 2)
                  (every? #(>= % 0.20) (map - (rest zs) zs)))))
          (vals (group-by :panel/facet-idx entries))))

(defn- order-preserved?
  [entries]
  (every? (fn [g]
            (let [b (:group/box3d g)]
              (and (<= (:box/wlo-wx b) (:box/q1-wx b) (:box/med-wx b)
                       (:box/q3-wx b) (:box/whi-wx b))
                   (every? #(>= (:kde/wy %) (- dist/floor-y 1e-4))
                           (:group/kde-points g)))))
          entries))

(defn check-facet-invariants
  "Verifies statistical, facet separation, shared Y, and order invariants."
  [entries panels kf-entries opts]
  (let [cnt-ok? (every? #(let [n (:stat/n (:group/summary %))
                               s (reduce + 0.0 (map :bin/count
                                                    (:group/bins %)))]
                           (<= (p/abs (- s n)) 1e-3))
                        entries)
        base (dist/check-invariants kf-entries (:plot-type opts)
                                    (:layout-mode opts))]
    (assoc base
           :histogram-conserves-count? cnt-ok?
           :lanes-separated? (panel-lanes-ok? entries)
           :facet-mode (:facet-mode opts)
           :n-facets (count panels)
           :epoch (:epoch opts)
           :facets-non-overlapping? (panels-disjoint? panels)
           :shared-y-scale? (pos? (:global-max-d opts))
           :transition-order-preserved? (order-preserved? entries))))

(defn- compile-keyframes
  [groups panels cfgs dom opts]
  (let [r0 (raw-entries-at-epoch groups panels cfgs dom (assoc opts :epoch 0.0))
        r1 (raw-entries-at-epoch groups panels cfgs dom (assoc opts :epoch 0.5))
        r2 (raw-entries-at-epoch groups panels cfgs dom (assoc opts :epoch 1.0))
        max-d (max (raw-peak-density r0) (raw-peak-density r1)
                   (raw-peak-density r2))
        n-grp (count groups)
        lay (:layout-mode opts)]
    [max-d [(project-frame r0 dom lay n-grp max-d)
            (project-frame r1 dom lay n-grp max-d)
            (project-frame r2 dom lay n-grp max-d)]]))

(defn compile-faceted-spec
  "Compiles 3 keyframes [0 0.5 1] under one shared density ceiling."
  [{:keys [groups domain dataset-id facet-mode epoch] :as opts}]
  (let [dom (or domain dist/default-domain)
        fmode (or facet-mode :none)
        panels (facet-panels fmode)
        cfgs (facet-configs-for-dataset dataset-id fmode)
        [max-d kfs] (compile-keyframes groups panels cfgs dom opts)
        sampled (sample-keyframes kfs epoch)
        facets (mapv #(assoc %1 :facet/id (:facet/id %2)
                             :facet/label (:facet/label %2))
                     panels cfgs)]
    {:dist/groups sampled :dist/max-density max-d :dist/domain dom
     :stat/facets facets :stat/keyframes kfs
     :dist/axes {:x-range dom :y-max max-d :z-count (count groups)}
     :dist/invariant-check
     (check-facet-invariants sampled panels (first kfs)
                             (assoc opts :global-max-d max-d
                                    :facet-mode fmode))}))
