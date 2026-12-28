(ns discovery.blocks.particles
  "Clean-room Apache-2.0 pure .cljc glyph/grid particle morph block.
   Zero DOM/Canvas: uses compact 5x7 bitmap glyphs and geometric presets."
  (:require [clojure.string :as str]
            [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.platform :as p]))

(def ^:private font-5x7
  {\I ["#####" "  #  " "  #  " "  #  " "  #  " "  #  " "#####"]
   \R ["#### " "#   #" "#   #" "#### " "# #  " "#  # " "#   #"]
   \3 ["#### " "    #" "    #" " ### " "    #" "    #" "#### "]
   \D ["#### " "#   #" "#   #" "#   #" "#   #" "#   #" "#### "]
   \C [" ####" "#    " "#    " "#    " "#    " "#    " " ####"]
   \L ["#    " "#    " "#    " "#    " "#    " "#    " "#####"]
   \J ["  ###" "   # " "   # " "   # " "#  # " "#  # " " ##  "]
   \S [" ####" "#    " "#    " " ### " "    #" "    #" "#### "]
   \0 [" ### " "#  ##" "# # #" "# # #" "##  #" "#   #" " ### "]
   \1 ["  #  " " ##  " "  #  " "  #  " "  #  " "  #  " "#####"]
   \2 [" ### " "#   #" "    #" "  ## " " #   " "#    " "#####"]
   \A [" ### " "#   #" "#   #" "#####" "#   #" "#   #" "#   #"]
   \B ["#### " "#   #" "#   #" "#### " "#   #" "#   #" "#### "]
   \E ["#####" "#    " "#    " "#### " "#    " "#    " "#####"]
   \F ["#####" "#    " "#    " "#### " "#    " "#    " "#    "]
   \G [" ####" "#    " "#    " "# ###" "#   #" "#   #" " ####"]
   \H ["#   #" "#   #" "#   #" "#####" "#   #" "#   #" "#   #"]
   \K ["#   #" "#  # " "# #  " "##   " "# #  " "#  # " "#   #"]
   \N ["#   #" "##  #" "# # #" "#  ##" "#   #" "#   #" "#   #"]
   \O [" ### " "#   #" "#   #" "#   #" "#   #" "#   #" " ### "]
   \P ["#### " "#   #" "#   #" "#### " "#    " "#    " "#    "]
   \T ["#####" "  #  " "  #  " "  #  " "  #  " "  #  " "  #  "]
   \U ["#   #" "#   #" "#   #" "#   #" "#   #" "#   #" " ### "]
   \W ["#   #" "#   #" "#   #" "# # #" "# # #" "## ##" "#   #"]
   \space ["     " "     " "     " "     " "     " "     " "     "]})

(defn- glyph-points
  [chars]
  (let [n-ch (count chars)
        total-w (+ (* n-ch 6) -1)
        total-h 7]
    (vec (for [ci (range n-ch)
               :let [glyph (get font-5x7 (nth chars ci)
                                (get font-5x7 \space))
                     x-off (* ci 6)]
               ry (range total-h)
               rx (range 5)
               :when (= \# (nth (nth glyph ry) rx))]
           [(+ 0.14 (* 0.72 (/ (+ x-off rx) (double (max 1 (dec total-w))))))
            (+ 0.24 (* 0.52 (/ (- (dec total-h) ry) (double (dec total-h)))))
            (* 0.14 (p/sin (* 0.5 (+ x-off rx))))]))))

(defn- sample-text-coords
  [text]
  (let [chars (vec (str/upper-case (or text "IR")))]
    (if (empty? chars) [] (glyph-points chars))))

(defn- sample-ring-coords
  [n]
  (let [cnt (max 8 (int n))]
    (mapv (fn [i]
            (let [ang (* p/two-pi (/ (double i) (double cnt)))
                  r (+ 0.28 (* 0.04 (p/sin (* 3.0 ang))))]
              [(+ 0.5 (* r (p/cos ang)))
               (+ 0.5 (* r (p/sin ang)))
               (+ 0.12 (* 0.10 (p/sin (* 2.0 ang))))]))
          (range cnt))))

(defn- sample-grid-coords
  [cols rows]
  (vec (for [ry (range rows)
             rx (range cols)]
         [(+ 0.16 (* 0.68 (/ (double rx) (double (max 1 (dec cols))))))
          (+ 0.18 (* 0.64 (/ (double ry) (double (max 1 (dec rows))))))
          (* 0.08 (p/cos (* 0.7 (+ rx ry))))])))

(defn sample-pattern
  "Samples a preset (:ring, :grid, or string like \"IR\" / \"3D\") to [x y z]."
  [preset]
  (cond
    (= preset :ring) (sample-ring-coords 96)
    (= preset :grid) (sample-grid-coords 12 8)
    (string? preset) (let [pts (sample-text-coords preset)]
                       (if (seq pts) pts (sample-ring-coords 64)))
    :else (sample-text-coords "IR")))

(defn- resample-coords
  [coords n]
  (let [src (vec (if (seq coords) coords [[0.5 0.5 0.0]]))
        m (count src)]
    (mapv (fn [i] (nth src (mod i m))) (range n))))

(defn- clamp01-morph
  [x]
  (cond
    (not (number? x)) 0.0
    (p/nan? x) 0.0
    (not (p/finite? x)) (if (pos? (double x)) 1.0 0.0)
    :else (max 0.0 (min 1.0 (double x)))))

(defn ease-in-out
  "Smooth cubic ease-in-out clamped to [0..1] (Inf->1, -Inf/NaN->0)."
  [t]
  (let [u (clamp01-morph t)]
    (if (< u 0.5)
      (* 4.0 u u u)
      (- 1.0 (* 0.5 (p/pow (+ (* -2.0 u) 2.0) 3.0))))))

(defn- safe-coord
  [v]
  (if (p/finite? v) (double v) 0.0))

(defn- safe-pt3
  [pt]
  (when (sequential? pt)
    [(safe-coord (nth pt 0 0.0))
     (safe-coord (nth pt 1 0.0))
     (safe-coord (nth pt 2 0.0))]))

(defn- lerp3
  [[x0 y0 z0] [x1 y1 z1] u]
  [(+ x0 (* u (- x1 x0)))
   (+ y0 (* u (- y1 y0)))
   (+ z0 (* u (- z1 z0)))])

(def default-data
  "Built-in deterministic particle morph presets ('IR' -> '3D')."
  {:from "IR" :to "3D"})

(defn- morph-mark
  [m u]
  (if (= :point (:mark/kind m))
    (let [p0 (safe-pt3 (:mark/from m))
          p1 (safe-pt3 (:mark/to m))]
      (if (and p0 p1)
        (let [[x y z] (lerp3 p0 p1 u)]
          (assoc m :mark/x x :mark/y y :mark/z z
                 :mark/from p0 :mark/to p1))
        m))
    m))

(defn morph-state
  "Returns a new IR with each particle mark's x/y/z interpolated between
   :mark/from and :mark/to using clamped cubic easing at t in [0..1]."
  [plot-ir t]
  (let [tc (clamp01-morph t)
        u (ease-in-out tc)
        marks (mapv #(morph-mark % u) (:ir/marks plot-ir))]
    (-> plot-ir
        (assoc :ir/marks marks)
        (assoc-in [:ir/meta :morph-t] tc)
        (assoc-in [:ir/meta :particles/morph-t] tc)
        (assoc-in [:ir/meta :particles/eased-t] u))))

(defn- particle-mark
  [i n p0 p1 u]
  (let [[x y z] (lerp3 p0 p1 u)
        frac (/ (double i) (double (max 1 n)))
        col (color/rgb->hex (color/turbo frac))]
    (ir/make-mark :point (str "particle-" i)
                  {:mark/x x :mark/y y :mark/z z :mark/r 0.011
                   :mark/from p0 :mark/to p1
                   :mark/fill col :mark/color col
                   :mark/point-shape :circle :mark/opacity 0.92})))

(defn- particles-marks
  [src dst t d opts]
  (let [n (count src)
        u (ease-in-out t)
        pts (mapv #(particle-mark % n (nth src %) (nth dst %) u) (range n))
        lbl (ir/make-mark :label "title"
                          {:mark/x 0.5 :mark/y 0.94
                           :mark/text (or (:title opts)
                                          (str "Particles Morph: "
                                               (:from d) " → " (:to d)))
                           :mark/font-size 14 :mark/anchor "middle"
                           :mark/fill "#e2e8f0"})]
    (conj pts lbl)))

(defn build-ir
  "Builds canonical Plot IR for a morphing particle glyph/pattern block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [d (or data default-data)
         src-raw (sample-pattern (or (:from d) "IR"))
         dst-raw (sample-pattern (or (:to d) "3D"))
         n (max (count src-raw) (count dst-raw))
         src (resample-coords src-raw n)
         dst (resample-coords dst-raw n)
         t (clamp01-morph (if (contains? opts :morph-t) (:morph-t opts) 0.35))
         u (ease-in-out t)]
     (ir/make-ir (or (:ir-id opts) :particles) :particles
                 (particles-marks src dst t d opts)
                 {:depth 0.30
                  :meta {:title (or (:title opts) "Particles Morph")
                         :from (:from d) :to (:to d)
                         :morph-t t :particles/morph-t t
                         :particles/eased-t u :particle-count n}}))))
