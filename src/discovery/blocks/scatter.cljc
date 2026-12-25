(ns discovery.blocks.scatter
  "Clean-room Apache-2.0 normalized scatter plot block (.cljc) with optional
   2D KDE marching-squares contours, SDF point shapes, and :mark/z depth."
  (:require [discovery.color :as color]
            [discovery.distributions :as dist]
            [discovery.ir :as ir]
            [discovery.layouts.kde2d :as kde2d]
            [discovery.platform :as p]
            [discovery.scales :as scales]))

(def ^:private shapes [:circle :square :triangle :diamond])

(defn- gen-cluster-pts
  [seed n cx cy cz sx sy group shape idx]
  (loop [s seed i 0 out []]
    (if (>= i n)
      [s out]
      (let [[s1 gx] (dist/gaussian s)
            [s2 gy] (dist/gaussian s1)
            [s3 gz] (dist/gaussian s2)
            clamp (fn [v] (max 0.02 (min 0.98 v)))]
        (recur s3 (inc i)
               (conj out {:x (clamp (+ cx (* sx gx)))
                          :y (clamp (+ cy (* sy gy)))
                          :z (max 0.0 (min 0.35 (+ cz (* 0.05 gz))))
                          :group group :shape shape
                          :color (color/category-color idx)
                          :size (+ 0.01 (mod (* (+ i 1.0) 0.0029) 0.01))}))))))

(def default-data
  "Built-in deterministic 3-cluster 2D/3D scatter dataset (pure .cljc)."
  (let [[s1 c1] (gen-cluster-pts 17 28 0.28 0.34 0.06 0.09 0.08
                                 "Alpha" :circle 0)
        [s2 c2] (gen-cluster-pts s1 28 0.64 0.68 0.16 0.11 0.09
                                 "Beta" :diamond 1)
        [_ c3]  (gen-cluster-pts s2 24 0.72 0.30 0.24 0.08 0.07
                                 "Gamma" :triangle 2)]
    {:domain-x [0.0 1.0]
     :domain-y [0.0 1.0]
     :points (vec (concat c1 c2 c3))}))

(defn- clamp01
  [x]
  (if-not (p/finite? x) 0.5 (max 0.0 (min 1.0 (double x)))))

(defn- data-domain
  [vals opt]
  (if (and (sequential? opt)
           (= 2 (count opt))
           (p/finite? (first opt))
           (p/finite? (second opt))
           (> (double (second opt)) (double (first opt))))
    [(double (first opt)) (double (second opt))]
    (let [vs (filter p/finite? vals)]
      (if (empty? vs)
        [0.0 1.0]
        (let [lo (double (reduce min vs))
              hi (double (reduce max vs))]
          (if (< (- hi lo) 1e-6) [(- lo 0.5) (+ hi 0.5)] [lo hi]))))))

(defn- contour-marks
  [norm-pts levels]
  (let [grid (kde2d/compute-grid norm-pts {:nx 22 :ny 22
                                           :domain-x [0.12 0.94]
                                           :domain-y [0.14 0.88]})
        contours (kde2d/extract-contours grid levels)]
    (vec (for [[ci c] (map-indexed vector contours)
               [pi poly] (map-indexed vector (:contour/polylines c))
               :when (>= (count poly) 2)
               :let [col (color/rgb->hex
                          (color/plasma (+ 0.25 (* 0.65 (:contour/level c)))))
                     pts (mapv (fn [[u v]]
                                 [(clamp01 (+ 0.12 (* 0.82 u)))
                                  (clamp01 (+ 0.14 (* 0.74 v)))])
                               poly)]]
           (ir/make-mark :line (str "contour-" ci "-" pi)
                         {:mark/points pts :mark/z 0.005
                          :mark/stroke col :mark/stroke-width 1.3
                          :mark/opacity (+ 0.35 (* 0.5 (:contour/level c)))
                          :mark/meta {:level (:contour/level c)}})))))

(defn- point-mark
  [idx pt x-sc y-sc]
  (let [px (clamp01 (x-sc (:x pt)))
        py (clamp01 (y-sc (:y pt)))
        pz (if (p/finite? (:z pt)) (max 0.0 (min 1.0 (double (:z pt)))) 0.0)
        shp (if (some #{(:shape pt)} shapes) (:shape pt) :circle)
        col (or (:color pt) (color/category-color idx))
        raw-sz (:size pt)
        sz (if (and (p/finite? raw-sz) (pos? (double raw-sz)))
             (double raw-sz)
             0.013)
        r (max 0.005 (min 0.04 sz))]
    (ir/make-mark :point (str "pt-" idx)
                  {:mark/x px :mark/y py :mark/z pz :mark/r r
                   :mark/point-shape shp :mark/fill col :mark/color col
                   :mark/opacity 0.9
                   :mark/meta {:group (:group pt) :x (:x pt) :y (:y pt)}})))

(defn- scatter-axes
  [dx dy [px0 px1] [py0 py1]]
  [(ir/make-mark :axis "axis-x"
                 {:mark/x px0 :mark/y py0 :mark/x2 px1 :mark/y2 py0
                  :mark/stroke "#64748b"
                  :mark/ticks (scales/axis-ticks
                               {:type :linear :domain dx :range [px0 px1]} 5)})
   (ir/make-mark :axis "axis-y"
                 {:mark/x px0 :mark/y py0 :mark/x2 px0 :mark/y2 py1
                  :mark/stroke "#64748b"
                  :mark/ticks (scales/axis-ticks
                               {:type :linear :domain dy
                                :range [py0 py1]} 5)})])

(defn- scatter-marks
  [pts dx dy opts title-text]
  (let [[px0 px1] [0.12 0.94]
        [py0 py1] [0.14 0.88]
        x-sc (scales/scale-linear dx [px0 px1])
        y-sc (scales/scale-linear dy [py0 py1])
        norm-pts (mapv (fn [pt] [(clamp01 (x-sc (:x pt)))
                                 (clamp01 (y-sc (:y pt)))]) pts)
        contours? (if (contains? opts :contours?)
                    (boolean (:contours? opts)) true)
        levels (or (:levels opts) [0.22 0.48 0.74])
        c-marks (if (and contours? (>= (count norm-pts) 3))
                  (contour-marks norm-pts levels) [])
        p-marks (vec (map-indexed #(point-mark %1 %2 x-sc y-sc) pts))
        axes (scatter-axes dx dy [px0 px1] [py0 py1])
        title (ir/make-mark :label "title"
                            {:mark/x 0.5 :mark/y 0.95 :mark/text title-text
                             :mark/font-size 14 :mark/anchor "middle"
                             :mark/fill "#e2e8f0"})]
    [contours? (conj (into (into c-marks p-marks) axes) title)]))

(defn build-ir
  "Builds canonical Plot IR for a scatter plot with optional KDE contours."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [d (or data default-data)
         pts (vec (filter #(and (p/finite? (:x %)) (p/finite? (:y %)))
                          (or (:points d) [])))
         dx (data-domain (map :x pts) (or (:domain-x opts) (:domain-x d)))
         dy (data-domain (map :y pts) (or (:domain-y opts) (:domain-y d)))
         title-text (or (:title opts) "Scatter + 2D KDE Contours")
         [contours? marks] (scatter-marks pts dx dy opts title-text)]
     (ir/make-ir (or (:ir-id opts) :scatter) :scatter marks
                 {:depth 0.35
                  :meta {:title title-text :point-count (count pts)
                         :contours? contours?}}))))
