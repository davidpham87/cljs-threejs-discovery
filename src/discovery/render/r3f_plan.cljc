(ns discovery.render.r3f-plan
  "Pure cross-platform (.cljc) canonical Plot IR -> WebGL/R3F render plan
   converter. Zero React, Three.js, or DOM imports — testable in JVM & Node."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.render.svg-xml :as xml]))

(def default-viewport-3d [6.0 4.2 1.8])
(def square-viewport-3d [4.2 4.2 1.8])
(def default-viewport-2d [1.0 1.0 0.0])

(defn- safe-num
  [v fallback]
  (if (p/finite? v) (double v) (double fallback)))

(defn- safe-opacity
  [v fallback]
  (color/clamp01 (safe-num v fallback)))

(defn- normalize-engine
  [engine]
  (if (= engine :r3f-2d) :r3f-2d :r3f-3d))

(defn- valid-vp-vec
  [vp engine]
  (when (and (sequential? vp) (>= (count vp) 2))
    [(max 0.1 (safe-num (nth vp 0) 1.0))
     (max 0.1 (safe-num (nth vp 1) 1.0))
     (if (= engine :r3f-2d) 0.0 (max 0.0 (safe-num (nth vp 2 1.8) 1.8)))]))

(defn- viewport-for
  [plot-ir engine opts]
  (or (valid-vp-vec (:viewport opts) engine)
      (valid-vp-vec (:ir/viewport plot-ir) engine)
      (cond
        (= engine :r3f-2d) default-viewport-2d
        (= :square (:ir/aspect plot-ir)) square-viewport-3d
        :else default-viewport-3d)))

(defn- world-pt
  [[vw vh vd] engine x y z]
  (let [wx (if (= engine :r3f-2d)
             (* (safe-num x 0.0) vw)
             (* (- (safe-num x 0.0) 0.5) vw))
        wy (if (= engine :r3f-2d)
             (* (safe-num y 0.0) vh)
             (* (- (safe-num y 0.0) 0.5) vh))
        wz (if (= engine :r3f-2d) 0.0 (* (safe-num z 0.0) vd))]
    [wx wy wz]))

(defn- map-pt-seq
  [vp engine pts]
  (if-not (sequential? pts)
    []
    (vec (keep (fn [pt]
                 (when-let [[x y z] (ir/point-coords pt)]
                   (world-pt vp engine x y z)))
               pts))))

(defn- point-shape-code
  [shp]
  (case shp
    :square 1.0
    :triangle 2.0
    :diamond 3.0
    0.0))

(defn- batch-key-for
  [kind]
  (case kind
    :point :points
    :rect :rects
    :arc :arcs
    :ribbon :ribbons
    :line :lines
    :bezier :beziers
    :poly :polys
    :axis :axes
    :label :labels
    :image :images
    nil))

(defn- opt-world-pt
  [raw vp engine]
  (when-let [[x y z] (ir/point-coords raw)]
    (world-pt vp engine x y z)))

(defn- convert-point
  [m vp engine]
  (let [[vw vh vd] vp
        pos (world-pt vp engine (:mark/x m) (:mark/y m) (:mark/z m))
        r (* (max 0.002 (safe-num (:mark/r m) 0.012)) (min vw vh))
        hex (or (:mark/fill m) (:mark/color m) "#38bdf8")
        shp (:mark/point-shape m :circle)
        op (color/clamp01 (safe-num (:mark/opacity m) 1.0))
        d (if (= engine :r3f-2d) 0.0
              (* (max 0.0 (safe-num (:mark/depth m) 0.0)) vd))]
    {:id (ir/canonical-id (:mark/id m)) :pos pos :r r :depth d
     :from (opt-world-pt (:mark/from m) vp engine)
     :to (opt-world-pt (:mark/to m) vp engine)
     :rgb (color/hex->rgb hex) :hex hex :fill hex
     :stroke (:mark/stroke m)
     :stroke-width (max 0.0 (safe-num (:mark/stroke-width m) 0.0))
     :sdf-circle? (boolean (#{:sdf-disc :sdf-ring} shp))
     :shape shp :shape-code (point-shape-code shp)
     :node-id (get-in m [:mark/meta :node/id])
     :pinned? (boolean (get-in m [:mark/meta :node/pinned?])) :opacity op}))

(defn- convert-rect
  [m vp engine]
  (let [[vw vh vd] vp
        w (* (max 0.0 (safe-num (:mark/w m) 0.0)) vw)
        h (* (max 0.0 (safe-num (:mark/h m) 0.0)) vh)
        d (if (= engine :r3f-2d)
            0.01
            (max 0.012 (* (max 0.0 (safe-num (:mark/depth m) 0.0)) vd)))
        [x0 y0 z0] (world-pt vp engine (:mark/x m) (:mark/y m) (:mark/z m))]
    {:id (ir/canonical-id (:mark/id m))
     :pos [(+ x0 (* 0.5 w)) (+ y0 (* 0.5 h)) (+ z0 (* 0.5 d))]
     :size [w h d]
     :fill (or (:mark/fill m) (:mark/color m) "#60a5fa")
     :stroke (:mark/stroke m)
     :opacity (safe-opacity (:mark/opacity m) 1.0)}))

(defn- convert-arc
  [m vp engine]
  (let [[vw vh vd] vp
        r (* (max 0.0 (safe-num (:mark/r m) 0.25)) (min vw vh))
        ri (* (max 0.0 (safe-num (:mark/r-inner m) 0.0)) (min vw vh))
        a0 (safe-num (:mark/start-angle m) 0.0)
        a1 (safe-num (:mark/end-angle m) p/half-pi)]
    (when (and (pos? r) (> (p/abs (- a1 a0)) 1e-9))
      {:id (ir/canonical-id (:mark/id m))
       :pos (world-pt vp engine (or (:mark/x m) 0.5)
                      (or (:mark/y m) 0.5) (:mark/z m))
       :r-outer r :r-inner (min r ri)
       :start-angle a0 :end-angle a1
       :depth (if (= engine :r3f-2d) 0.0
                  (* (max 0.0 (safe-num (:mark/depth m) 0.0)) vd))
       :fill (or (:mark/fill m) (:mark/color m) "#818cf8")
       :opacity (safe-opacity (:mark/opacity m) 1.0)})))

(defn- convert-quad-ribbon
  [m rib vp engine z]
  (let [s (:source rib) t (:target rib) ctr (or (:center rib) [0.5 0.5])
        s0 (world-pt vp engine (nth s 0 0.0) (nth s 1 0.0) z)
        s1 (world-pt vp engine (nth s 2 0.0) (nth s 3 0.0) z)
        t0 (world-pt vp engine (nth t 0 1.0) (nth t 1 1.0) z)
        t1 (world-pt vp engine (nth t 2 1.0) (nth t 3 1.0) z)
        depth (if (= engine :r3f-2d) 0.0
                  (* (max 0.0 (safe-num (:mark/depth m) 0.0)) (nth vp 2)))]
    {:id (ir/canonical-id (:mark/id m))
     :mode (or (:mode rib) :sankey)
     :s0 s0 :s1 s1 :t0 t0 :t1 t1
     :center (world-pt vp engine (nth ctr 0 0.5) (nth ctr 1 0.5) z)
     :source s0 :target t0
     :width (* (max 0.002 (safe-num (:width rib) 0.02)) (second vp))
     :depth depth
     :fill (or (:mark/fill m) (:mark/color m) "#34d399")
     :opacity (safe-opacity (:mark/opacity m) 0.72)}))

(defn- convert-straight-ribbon
  [m rib vp engine]
  (let [s-pt (or (ir/point-coords (:source rib)) [0.0 0.5 0.0])
        t-pt (or (ir/point-coords (:target rib)) [1.0 0.5 0.0])]
    {:id (ir/canonical-id (:mark/id m))
     :mode :straight
     :source (apply world-pt vp engine s-pt)
     :target (apply world-pt vp engine t-pt)
     :width (* (max 0.002 (safe-num (:width rib) 0.02)) (second vp))
     :depth 0.0
     :fill (or (:mark/fill m) (:mark/color m) "#34d399")
     :opacity (safe-opacity (:mark/opacity m) 0.75)}))

(defn- convert-ribbon
  [m vp engine]
  (let [rib (or (:mark/ribbon m)
                {:source [(:mark/x m) (:mark/y m)]
                 :target [(:mark/x2 m) (:mark/y2 m)]
                 :width (or (:mark/h m) 0.02)})
        s (:source rib) t (:target rib)]
    (if (and (sequential? s) (>= (count s) 4)
             (sequential? t) (>= (count t) 4))
      (convert-quad-ribbon m rib vp engine (safe-num (:mark/z m) 0.0))
      (convert-straight-ribbon m rib vp engine))))

(defn- convert-line
  [m vp engine]
  (let [raw (:mark/points m)
        pts (if (and (sequential? raw) (seq raw))
              (map-pt-seq vp engine raw)
              [(world-pt vp engine (:mark/x m) (:mark/y m) (:mark/z m))
               (world-pt vp engine (:mark/x2 m) (:mark/y2 m)
                          (or (:mark/z2 m) (:mark/z m)))])]
    {:id (ir/canonical-id (:mark/id m))
     :points pts
     :stroke (or (:mark/stroke m) (:mark/color m) "#94a3b8")
     :stroke-width (safe-num (:mark/stroke-width m) 1.5)
     :opacity (safe-opacity (:mark/opacity m) 1.0)}))

(defn- convert-bezier
  [m vp engine]
  (let [pts (map-pt-seq vp engine (or (:mark/curve m) (:mark/points m)))]
    (when (>= (count pts) 2)
      {:id (ir/canonical-id (:mark/id m))
       :points pts
       :stroke (or (:mark/stroke m) (:mark/color m) "#a78bfa")
       :stroke-width (safe-num (:mark/stroke-width m) 1.5)
       :opacity (safe-opacity (:mark/opacity m) 1.0)})))

(defn- convert-poly
  [m vp engine]
  (let [[_ _ vd] vp
        pts (map-pt-seq vp engine (:mark/points m))]
    (when (>= (count pts) 3)
      {:id (ir/canonical-id (:mark/id m))
       :points pts
       :z (if (= engine :r3f-2d) 0.0 (* (safe-num (:mark/z m) 0.0) vd))
       :depth (if (= engine :r3f-2d)
                0.0
                (* (max 0.0 (safe-num (:mark/depth m) 0.0)) vd))
       :fill (or (:mark/fill m) (:mark/color m) "#38bdf8")
       :stroke (:mark/stroke m)
       :stroke-width (max 0.0 (safe-num (:mark/stroke-width m) 0.0))
       :opacity (safe-opacity (:mark/opacity m) 0.8)})))

(defn- axis-ticks-plan
  [vp engine horiz? x1 y1 raw-ticks]
  (let [safe-ticks (if (sequential? raw-ticks) (filter map? raw-ticks) [])]
    (mapv (fn [tk]
            (let [c (safe-num (:tick/coord tk) 0.0)]
              {:pos (world-pt vp engine (if horiz? c x1)
                              (if horiz? y1 c) 0.0)
               :label (or (:tick/label tk) (:tick/value tk))}))
          safe-ticks)))

(defn- convert-axis
  [m vp engine]
  (let [x1 (safe-num (:mark/x m) 0.0)
        y1 (safe-num (:mark/y m) 0.0)
        x2 (safe-num (:mark/x2 m) 1.0)
        y2 (safe-num (or (:mark/y2 m) y1) y1)
        horiz? (<= (p/abs (- y2 y1)) (p/abs (- x2 x1)))]
    {:id (ir/canonical-id (:mark/id m))
     :p0 (world-pt vp engine x1 y1 0.0)
     :p1 (world-pt vp engine x2 y2 0.0)
     :horiz? horiz?
     :stroke (or (:mark/stroke m) "#64748b")
     :ticks (axis-ticks-plan vp engine horiz? x1 y1 (:mark/ticks m))}))

(defn- convert-label
  [m vp engine]
  {:id (ir/canonical-id (:mark/id m))
   :pos (world-pt vp engine (:mark/x m) (:mark/y m) (:mark/z m))
   :text (str (:mark/text m))
   :font-size (max 6.0 (min 28.0 (safe-num (:mark/font-size m) 12.0)))
   :opacity (safe-opacity (:mark/opacity m) 1.0)
   :fill (or (:mark/fill m) (:mark/color m) "#e2e8f0")
   :anchor (or (:mark/anchor m) "middle")})

(defn- clamp-clip-u
  [x w-unit]
  (cond
    (not (number? x)) nil
    (p/nan? x) nil
    (not (p/finite? x)) (if (pos? (double x)) 1.0 0.0)
    :else (let [w (if (p/finite? w-unit) (max 1e-6 (double w-unit)) 1.0)
                d (max 0.0 (min w (double x)))]
            (color/clamp01 (/ d w)))))

(defn- convert-image
  [m vp engine]
  (let [[vw vh _] vp
        w-unit (max 0.0 (safe-num (:mark/w m) 1.0))
        w (* w-unit vw)
        h (* (max 0.0 (safe-num (:mark/h m) 1.0)) vh)
        [x0 y0 z0] (world-pt vp engine (:mark/x m) (:mark/y m) (:mark/z m))
        clip-u (clamp-clip-u (:mark/clip-x m) w-unit)]
    {:id (ir/canonical-id (:mark/id m))
     :pos [(+ x0 (* 0.5 w)) (+ y0 (* 0.5 h)) z0]
     :size [w h]
     :href (xml/safe-href (:mark/href m))
     :pair-href (xml/safe-href (:mark/pair-href m))
     :role (:mark/role m)
     :split clip-u}))

(defn- convert-mark
  [m vp engine]
  (case (:mark/kind m)
    :point (convert-point m vp engine)
    :rect (convert-rect m vp engine)
    :arc (convert-arc m vp engine)
    :ribbon (convert-ribbon m vp engine)
    :line (convert-line m vp engine)
    :bezier (convert-bezier m vp engine)
    :poly (convert-poly m vp engine)
    :axis (convert-axis m vp engine)
    :label (convert-label m vp engine)
    :image (convert-image m vp engine)
    nil))

(def ^:private empty-batches
  {:points [] :rects [] :arcs [] :ribbons [] :lines []
   :beziers [] :polys [] :axes [] :labels [] :images []})

(defn- add-to-plan
  [state m vp engine]
  (let [kind (:mark/kind m)
        cid (ir/canonical-id (:mark/id m))]
    (if (= kind :group)
      (cond-> state cid (update :emitted-ids conj cid))
      (if-let [bk (batch-key-for kind)]
        (if-let [raw-item (convert-mark m vp engine)]
          (let [ord (:next-order state 0)
                item (if (= bk :points) (assoc raw-item :order ord) raw-item)]
            (cond-> (-> state
                        (update-in [:batches bk] conj item)
                        (assoc :next-order (inc ord)))
              cid (update :emitted-ids conj cid)))
          state)
        state))))

(defn ir->render-plan
  "Converts canonical Plot IR into a pure, renderer-agnostic WebGL plan map
   with flattened mark IDs, count, bounds, viewport, and typed batches."
  ([plot-ir] (ir->render-plan plot-ir {}))
  ([plot-ir opts]
   (let [engine (normalize-engine (:engine opts))
         vp (viewport-for plot-ir engine opts)
         all-marks (ir/flatten-marks (:ir/marks plot-ir))
         {:keys [batches emitted-ids]}
         (reduce #(add-to-plan %1 %2 vp engine)
                 {:batches empty-batches :emitted-ids [] :next-order 0}
                 all-marks)]
     {:engine engine
      :ir-id (ir/canonical-id (:ir/id plot-ir))
      :viewport vp
      :mark-ids (set emitted-ids)
      :mark-count (count emitted-ids)
      :bounds (ir/ir-bounds plot-ir)
      :batches batches})))
