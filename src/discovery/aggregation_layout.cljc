(ns discovery.aggregation-layout
  "Pure cross-platform (.cljc) Grid and Radial spatial cell placement helpers
   for unit aggregation. Zero Three.js, React, or DOM imports."
  (:require [discovery.math :as m]
            [discovery.platform :as p]))

(def default-radial-threshold 120.0)
(def default-radial-cell-threshold 17)
(def grid-step-stacked 1.45)
(def grid-step-cluster 1.72)
(def radial-pad-stacked 1.15)
(def radial-pad-cluster 1.48)

(defn stack-mode-spec
  "Returns spacing and footprint scaling factors for :stacked or :radial-cluster."
  [stack-mode]
  (if (= stack-mode :radial-cluster)
    {:stack-mode :radial-cluster :grid-step grid-step-cluster
     :radial-pad radial-pad-cluster :footprint-scale 0.50}
    {:stack-mode :stacked :grid-step grid-step-stacked
     :radial-pad radial-pad-stacked :footprint-scale 1.0}))

(defn sub-cluster-radius
  "Computes ring radius separating surrounding sub-stacks from the cell center."
  [k d-eff]
  (if (<= k 1)
    0.0
    (let [m-cnt (dec k)
          denom (* 2.0 (max 0.25 (p/sin (/ m/pi (max 1 m-cnt)))))]
      (max 0.41 (/ (* 1.22 (double d-eff)) denom)))))

(defn resolve-layout-mode
  "Resolves requested layout mode (:auto | :grid | :radial) from aggregate
   total size and active cell count."
  [layout-mode grand-total cell-count & [opts]]
  (let [r-thr (double (or (:radial-threshold opts) default-radial-threshold))
        c-thr (long (or (:radial-cell-threshold opts)
                        default-radial-cell-threshold))]
    (case layout-mode
      :grid :grid
      :radial :radial
      (if (or (> (double grand-total) r-thr)
              (>= (long cell-count) c-thr))
        :radial
        :grid))))

(defn- grid-axis-headers
  [vals dim-labels axis-key step]
  (let [n (count vals)
        half (* 0.5 (dec n))]
    (mapv (fn [idx v]
            {:header/key v
             :header/label (get dim-labels v (name v))
             :header/idx idx
             axis-key (* (- idx half) step)})
          (range n) vals)))

(defn place-grid-cells
  "Computes centered Cartesian (x, z) cell coordinates for a Col x Row grid."
  [cells col-order row-order dim-labels & [step-opt]]
  (let [step (double (or step-opt grid-step-stacked))
        cols (if (seq col-order) (vec col-order) [:all])
        rows (if (seq row-order) (vec row-order) [:all])
        hx (* 0.5 (dec (count cols)))
        hz (* 0.5 (dec (count rows)))
        placed (mapv (fn [c]
                       (assoc c
                              :cell/x (* (- (:cell/col-idx c) hx) step)
                              :cell/z (* (- (:cell/row-idx c) hz) step)
                              :cell/ring 0 :cell/radius 0.0 :cell/angle 0.0))
                     cells)]
    {:cells placed
     :col-headers (grid-axis-headers cols dim-labels :header/x step)
     :row-headers (grid-axis-headers rows dim-labels :header/z step)
     :radial-rings []}))

(defn- sort-cells-desc
  [cells]
  (vec
   (sort-by (fn [c] [(- (double (:cell/total c)))
                     (- (long (:cell/count c)))
                     (str (:cell/id c))])
            cells)))

(defn- ring-spans
  [ring-cells]
  (let [max-tot (max 1e-6 (reduce max 0.0 (map :cell/total ring-cells)))
        weights (mapv #(+ 0.55 (* 0.45 (/ (:cell/total %) max-tot)))
                      ring-cells)
        w-sum (reduce + 0.0 weights)]
    (mapv #(* m/two-pi (/ % w-sum)) weights)))

(defn- safe-ring-radius
  [spans min-radius rad-pad]
  (let [m-cnt (count spans)
        steps (map-indexed
               (fn [i sp] (* 0.5 (+ sp (nth spans (mod (inc i) m-cnt)))))
               spans)
        min-step (reduce min m/two-pi steps)
        chord (* 2.0 (p/sin (* 0.5 min-step)))]
    (max (double min-radius) (/ (* 1.12 rad-pad) (max 0.12 chord)))))

(defn- assign-ring-angles
  [spans]
  (let [m-cnt (count spans)]
    (loop [i 1 ang (- m/half-pi) out [(- m/half-pi)]]
      (if (>= i m-cnt)
        out
        (let [step (* 0.5 (+ (nth spans (dec i)) (nth spans i)))
              nxt (+ ang step)]
          (recur (inc i) nxt (conj out nxt)))))))

(defn- layout-radial-ring
  [ring-cells ring-idx min-radius rad-pad]
  (let [spans (ring-spans ring-cells)
        r (safe-ring-radius spans min-radius rad-pad)
        angles (assign-ring-angles spans)]
    {:radius r
     :cells (mapv (fn [c ang sp]
                    (assoc c
                           :cell/ring ring-idx :cell/radius r :cell/angle ang
                           :cell/arc-span sp
                           :cell/x (* r (p/cos ang))
                           :cell/z (* r (p/sin ang))))
                  ring-cells angles spans)}))

(defn- place-radial-single
  [sorted-cells]
  (let [c (assoc (first sorted-cells)
                 :cell/ring 0 :cell/radius 0.0 :cell/angle 0.0
                 :cell/arc-span m/two-pi :cell/x 0.0 :cell/z 0.0)]
    {:cells [c] :col-headers [] :row-headers []
     :radial-rings [{:ring/index 0 :ring/radius 0.0 :ring/count 1
                     :ring/label "Center (Grand Sum)"}]}))

(defn- place-radial-dual
  [sorted-cells rad-pad]
  (let [k (count sorted-cells)
        inner-n (long (min 6 (max 4 (p/ceil (/ k 3.0)))))
        min-r0 (* 1.40 rad-pad)
        inner (layout-radial-ring (subvec sorted-cells 0 inner-n)
                                  0 min-r0 rad-pad)
        r-in (:radius inner)
        outer (layout-radial-ring (subvec sorted-cells inner-n)
                                  1 (+ r-in (* 1.22 rad-pad)) rad-pad)]
    {:cells (into (:cells inner) (:cells outer))
     :col-headers [] :row-headers []
     :radial-rings [{:ring/index 0 :ring/radius r-in
                     :ring/count inner-n :ring/label "Inner Ring (Top Sums)"}
                    {:ring/index 1 :ring/radius (:radius outer)
                     :ring/count (- k inner-n)
                     :ring/label "Outer Ring (Remaining)"}]}))

(defn place-radial-cells
  "Arranges occupied cells in 1 or 2 size-ranked polar rings centered on stage."
  [cells & [rad-pad-opt]]
  (let [rad-pad (double (or rad-pad-opt radial-pad-stacked))
        sorted (sort-cells-desc (filterv #(pos? (:cell/count %)) cells))
        k (count sorted)]
    (cond
      (zero? k) {:cells [] :col-headers [] :row-headers [] :radial-rings []}
      (= 1 k) (place-radial-single sorted)
      (<= k 8) (let [{:keys [radius cells]}
                     (layout-radial-ring sorted 0 (* 1.52 rad-pad) rad-pad)]
                 {:cells cells :col-headers [] :row-headers []
                  :radial-rings [{:ring/index 0 :ring/radius radius
                                  :ring/count k :ring/label "Radial Ring"}]})
      :else (place-radial-dual sorted rad-pad))))

(defn effective-axis-order
  "Returns [:all] when dim is nil or :none, otherwise vec of dim-order."
  [dim dim-order]
  (if (or (nil? dim) (= dim :none))
    [:all]
    (vec dim-order)))

(defn resolve-placed-layout
  "Dispatches cell placement to polar rings or Cartesian grid."
  [layout cells opts]
  (let [{:keys [grid-step radial-pad]} (stack-mode-spec (:stack-mode opts))]
    (if (= layout :radial)
      (place-radial-cells cells radial-pad)
      (place-grid-cells cells
                        (effective-axis-order (:col-dim opts) (:col-order opts))
                        (effective-axis-order (:row-dim opts) (:row-order opts))
                        (:dim-labels opts)
                        grid-step))))
