(ns discovery.blocks.matrix-shared
  "Shared pure .cljc :band-scale grid builder for heatmap and matrix blocks.
   Emits normalized [0..1] :rect cells, optional :label, :axis, and :mark/z
   extrusion depth proportional to cell value."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.scales :as scales]))

(defn- safe-num
  [v fallback]
  (if (p/finite? v) (double v) (double fallback)))

(defn- row-at
  [values ri]
  (if (and (sequential? values) (< ri (count values)))
    (let [r (nth values ri)]
      (if (sequential? r) r []))
    []))

(defn- cell-at
  [values ri ci]
  (let [r (row-at values ri)]
    (when (< ci (count r))
      (nth r ci))))

(defn- row-mean
  [row]
  (let [fs (filter p/finite? row)]
    (if (empty? fs)
      0.0
      (/ (reduce + 0.0 (map double fs)) (double (count fs))))))

(defn- col-mean
  [n-rows values ci]
  (let [fs (keep (fn [ri]
                   (let [v (cell-at values ri ci)]
                     (when (p/finite? v) (double v))))
                 (range n-rows))]
    (if (empty? fs)
      0.0
      (/ (reduce + 0.0 fs) (double (count fs))))))

(defn- order-indices
  [scores sort-mode]
  (let [idxs (vec (range (count scores)))]
    (case sort-mode
      :asc (vec (sort-by #(nth scores %) idxs))
      :desc (vec (sort-by #(- (nth scores %)) idxs))
      idxs)))

(defn sort-matrix
  "Optionally reorders matrix rows and cols by mean (:none :asc :desc).
   Always preserves (count rows) x (count cols) dimensions safely."
  [rows cols values row-sort col-sort]
  (let [nr (count rows)
        nc (count cols)
        r-scores (mapv #(row-mean (row-at values %)) (range nr))
        c-scores (mapv #(col-mean nr values %) (range nc))
        r-idx (order-indices r-scores row-sort)
        c-idx (order-indices c-scores col-sort)
        s-rows (mapv #(nth rows %) r-idx)
        s-cols (mapv #(nth cols %) c-idx)
        s-vals (mapv (fn [ri]
                       (mapv #(cell-at values ri %) c-idx))
                     r-idx)]
    [s-rows s-cols s-vals]))

(defn- diverging-ramp?
  [ramp]
  (or (= ramp :rdbu) (= ramp :rd-bu)))

(defn- valid-opt-domain?
  [opt]
  (and (sequential? opt)
       (= 2 (count opt))
       (p/finite? (first opt))
       (p/finite? (second opt))
       (> (double (second opt)) (double (first opt)))))

(defn- value-domain
  [values opt-domain ramp]
  (if (valid-opt-domain? opt-domain)
    [(double (first opt-domain)) (double (second opt-domain))]
    (let [flat (filter p/finite? (mapcat identity values))
          lo (if (seq flat) (double (reduce min flat)) 0.0)
          hi (if (seq flat) (double (reduce max flat)) 1.0)]
      (cond
        (and (diverging-ramp? ramp) (neg? lo) (pos? hi))
        (let [m (max (p/abs lo) (p/abs hi))] [(- m) m])
        (< (- hi lo) 1e-9) [lo (+ lo 1.0)]
        :else [lo hi]))))

(defn- linear-chan
  [c]
  (let [u (color/clamp01 c)]
    (if (<= u 0.04045)
      (/ u 12.92)
      (p/pow (/ (+ u 0.055) 1.055) 2.4))))

(defn- rel-luminance
  [[r g b]]
  (+ (* 0.2126 (linear-chan r))
     (* 0.7152 (linear-chan g))
     (* 0.0722 (linear-chan b))))

(defn- contrast-label-color
  [rgb]
  (if (> (rel-luminance rgb) 0.17913) "#000000" "#ffffff"))

(defn- cell-label-mark
  [id-base x y bw bh depth v rgb]
  (ir/make-mark :label (str "lbl-" id-base)
                {:mark/x (+ x (* 0.5 bw))
                 :mark/y (+ y (* 0.52 bh))
                 :mark/z (+ depth 0.01)
                 :mark/text (p/format-num v 2)
                 :mark/font-size 10
                 :mark/anchor "middle"
                 :mark/fill (contrast-label-color rgb)}))

(defn- cell-marks
  [{:keys [ri ci r-lbl c-lbl v t x y bw bh ramp show-labels? extrude?]}]
  (let [id-base (str "r" ri "-c" ci)
        rgb (color/sample-ramp ramp (color/clamp01 t))
        fill (color/rgb->hex rgb)
        depth (if extrude? (* 0.25 (color/clamp01 t)) 0.0)
        rect (ir/make-mark :rect (str "cell-" id-base)
                           {:mark/x x :mark/y y :mark/w bw :mark/h bh
                            :mark/z 0.0 :mark/depth depth
                            :mark/fill fill :mark/color fill
                            :mark/stroke "#0f172a" :mark/stroke-width 0.6
                            :mark/meta {:row r-lbl :col c-lbl :value v :t t}})]
    (if show-labels?
      [rect (cell-label-mark id-base x y bw bh depth v rgb)]
      [rect])))

(defn- band-tick
  [band idx lbl]
  {:tick/value lbl
   :tick/label (str lbl)
   :tick/coord (scales/band-center band idx)})

(defn- grid-axes
  [x-band y-band rows cols [px0 px1] [py0 py1]]
  [(ir/make-mark :axis "axis-cols"
                 {:mark/x px0 :mark/y py0 :mark/x2 px1 :mark/y2 py0
                  :mark/stroke "#64748b"
                  :mark/ticks (mapv #(band-tick x-band %1 %2)
                                    (range (count cols)) cols)})
   (ir/make-mark :axis "axis-rows"
                 {:mark/x px0 :mark/y py0 :mark/x2 px0 :mark/y2 py1
                  :mark/stroke "#64748b"
                  :mark/ticks (mapv #(band-tick y-band %1 %2)
                                    (range (count rows)) rows)})])

(defn- title-mark
  [title]
  (when title
    (ir/make-mark :label "title"
                  {:mark/x 0.5 :mark/y 0.96 :mark/text title
                   :mark/font-size 14 :mark/anchor "middle"
                   :mark/fill "#e2e8f0"})))

(defn- build-cells
  [rows cols values x-band y-band [d0 d1] ramp show-labels? extrude?]
  (let [span (max 1e-9 (- d1 d0))
        bw (max 0.0 (:scale/bandwidth x-band))
        bh (max 0.0 (:scale/bandwidth y-band))]
    (vec (for [ri (range (count rows))
               ci (range (count cols))
               :let [r-lbl (nth rows ri)
                     c-lbl (nth cols ci)
                     v (safe-num (cell-at values ri ci) 0.0)
                     t (color/clamp01 (/ (- v d0) span))
                     x (scales/band-start x-band ci)
                     y (scales/band-start y-band ri)]
               m (cell-marks {:ri ri :ci ci :r-lbl r-lbl :c-lbl c-lbl
                              :v v :t t :x x :y y :bw bw :bh bh
                              :ramp ramp :show-labels? show-labels?
                              :extrude? extrude?})]
           m))))

(defn- matrix-marks
  [sr sc sv dom ramp opts]
  (let [[px0 px1] [0.14 0.92]
        [py0 py1] [0.14 0.88]
        x-band (scales/scale-band (vec (range (count sc)))
                                  [px0 px1] {:padding 0.06})
        y-band (scales/scale-band (vec (range (count sr)))
                                  [py0 py1] {:padding 0.06})
        cells (build-cells sr sc sv x-band y-band dom ramp
                           (boolean (:show-labels? opts))
                           (boolean (:extrude? opts true)))
        axes (grid-axes x-band y-band sr sc [px0 px1] [py0 py1])
        t-m (title-mark (:title opts))]
    (cond-> (into cells axes) t-m (conj t-m))))

(defn build-matrix-ir
  "Builds canonical Plot IR for heatmap/matrix from {:rows :cols :values}."
  [block-id {:keys [rows cols values]} opts]
  (let [ramp (or (:ramp opts) :viridis)
        [sr sc sv] (sort-matrix (vec (or rows [])) (vec (or cols []))
                                (vec (or values []))
                                (:sort-rows opts) (:sort-cols opts))
        dom (value-domain sv (:domain opts) ramp)
        marks (matrix-marks sr sc sv dom ramp opts)]
    (ir/make-ir (or (:ir-id opts) block-id) block-id marks
                {:depth (if (:extrude? opts true) 0.25 0.0)
                 :meta {:title (or (:title opts) (name block-id))
                        :ramp ramp :domain dom :rows sr :cols sc}})))
