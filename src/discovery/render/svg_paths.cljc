(ns discovery.render.svg-paths
  "Pure cross-platform (.cljc) coordinate mapping and SVG path-data ('d')
   geometry builders shared by discovery.render.svg."
  (:require [clojure.string :as str]
            [discovery.ir :as ir]
            [discovery.platform :as p]))

(defn fmt-num
  "Formats a numeric value to 2 decimal places for SVG attributes."
  [x]
  (p/format-num x 2))

(defn safe-num
  "Returns x as double when finite, else fallback as double."
  [v fallback]
  (if (p/finite? v) (double v) (double fallback)))

(defn map-x
  "Maps unit x [0..1] into SVG viewport pixel x."
  [ctx x]
  (+ (or (:pad-x ctx) (:pad ctx)) (* (safe-num x 0.0) (:inner-w ctx))))

(defn map-y
  "Maps unit y [0..1] into SVG viewport pixel y (respects :y-flip?)."
  [ctx y]
  (let [u (safe-num y 0.0)]
    (+ (or (:pad-y ctx) (:pad ctx))
       (* (if (:y-flip? ctx) (- 1.0 u) u) (:inner-h ctx)))))

(defn map-w
  "Maps unit width into SVG viewport pixels."
  [ctx w]
  (* (safe-num w 0.0) (:inner-w ctx)))

(defn map-h
  "Maps unit height into SVG viewport pixels."
  [ctx h]
  (* (safe-num h 0.0) (:inner-h ctx)))

(defn map-r
  "Maps unit radius into SVG viewport pixels using min inner dimension."
  [ctx r]
  (* (safe-num r 0.0) (min (:inner-w ctx) (:inner-h ctx))))

(defn pt-xy
  "Extracts [x y z] doubles from a point tuple or map."
  [pt]
  (or (ir/point-coords pt) [0.0 0.0 0.0]))

(defn shape-path
  "Returns SVG path 'd' for :square, :diamond, or :triangle, else nil."
  [shape cx cy r]
  (let [cx (safe-num cx 0.0)
        cy (safe-num cy 0.0)
        r (max 0.0 (safe-num r 0.0))]
    (case shape
      :square (str "M" (fmt-num (- cx r)) "," (fmt-num (- cy r))
                   "h" (fmt-num (* 2.0 r)) "v" (fmt-num (* 2.0 r))
                   "h" (fmt-num (* -2.0 r)) "Z")
      :diamond (str "M" (fmt-num cx) "," (fmt-num (- cy r))
                    "L" (fmt-num (+ cx r)) "," (fmt-num cy)
                    "L" (fmt-num cx) "," (fmt-num (+ cy r))
                    "L" (fmt-num (- cx r)) "," (fmt-num cy) "Z")
      :triangle (str "M" (fmt-num cx) "," (fmt-num (- cy r))
                     "L" (fmt-num (+ cx r)) "," (fmt-num (+ cy r))
                     "L" (fmt-num (- cx r)) "," (fmt-num (+ cy r)) "Z")
      nil)))

(defn polar-xy
  "Converts polar offset (r, angle) around (cx, cy) into SVG coordinates."
  [cx cy r angle y-flip?]
  (let [cx (safe-num cx 0.0)
        cy (safe-num cy 0.0)
        r (safe-num r 0.0)
        a (safe-num angle 0.0)
        sy (p/sin a)]
    [(+ cx (* r (p/cos a)))
     (if y-flip? (- cy (* r sy)) (+ cy (* r sy)))]))

(defn full-ring-subpath
  "Builds a closed circular SVG subpath from two semicircular arcs."
  [cx cy r a0 sweep y-flip?]
  (let [cx (safe-num cx 0.0)
        cy (safe-num cy 0.0)
        r (max 0.0 (safe-num r 0.0))
        a0 (safe-num a0 0.0)
        sw (if (= 1 sweep) 1 0)
        mid (+ a0 p/pi)
        [x0 y0] (polar-xy cx cy r a0 y-flip?)
        [xm ym] (polar-xy cx cy r mid y-flip?)]
    (str "M" (fmt-num x0) "," (fmt-num y0)
         " A" (fmt-num r) "," (fmt-num r) " 0 0," sw
         " " (fmt-num xm) "," (fmt-num ym)
         " A" (fmt-num r) "," (fmt-num r) " 0 0," sw
         " " (fmt-num x0) "," (fmt-num y0) " Z")))

(defn- annular-wedge-d
  [cx cy r-out r-in a0 a1 large? sweep y-flip?]
  (let [[x0 y0] (polar-xy cx cy r-out a0 y-flip?)
        [x1 y1] (polar-xy cx cy r-out a1 y-flip?)
        [ix1 iy1] (polar-xy cx cy r-in a1 y-flip?)
        [ix0 iy0] (polar-xy cx cy r-in a0 y-flip?)]
    (str "M" (fmt-num x0) "," (fmt-num y0)
         " A" (fmt-num r-out) "," (fmt-num r-out) " 0 " large? "," sweep
         " " (fmt-num x1) "," (fmt-num y1)
         " L" (fmt-num ix1) "," (fmt-num iy1)
         " A" (fmt-num r-in) "," (fmt-num r-in) " 0 " large? ","
         (- 1 sweep) " " (fmt-num ix0) "," (fmt-num iy0) " Z")))

(defn- wedge-arc-flags
  [a0 a1 y-flip?]
  (let [raw-span (- a1 a0)
        large? (if (or (not (p/finite? raw-span)) (> (p/abs raw-span) p/pi))
                 1 0)
        base-sw (if (>= a1 a0) 1 0)]
    [large? (if y-flip? (- 1 base-sw) base-sw)]))

(defn wedge-path-d
  "Builds an SVG path 'd' for a pie wedge or annular arc sector."
  [cx cy r-out r-in a0 a1 y-flip?]
  (let [cx (safe-num cx 0.0)
        cy (safe-num cy 0.0)
        r-out (max 0.0 (safe-num r-out 0.0))
        r-in (max 0.0 (min r-out (safe-num r-in 0.0)))
        a0 (safe-num a0 0.0)
        a1 (safe-num a1 0.0)
        [large? sweep] (wedge-arc-flags a0 a1 y-flip?)
        [x0 y0] (polar-xy cx cy r-out a0 y-flip?)
        [x1 y1] (polar-xy cx cy r-out a1 y-flip?)]
    (if (pos? r-in)
      (annular-wedge-d cx cy r-out r-in a0 a1 large? sweep y-flip?)
      (str "M" (fmt-num cx) "," (fmt-num cy)
           " L" (fmt-num x0) "," (fmt-num y0)
           " A" (fmt-num r-out) "," (fmt-num r-out) " 0 " large? "," sweep
           " " (fmt-num x1) "," (fmt-num y1) " Z"))))

(defn- ribbon-ctrl-pts
  [sx0 sy0 sx1 sy1 tx0 ty0 tx1 ty1 mode center]
  (let [horiz? (if mode
                 (= mode :sankey)
                 (> (p/abs (- sy0 sy1)) (p/abs (- sx0 sx1))))
        cx (if center (nth center 0) (* 0.25 (+ sx0 sx1 tx0 tx1)))
        cy (if center (nth center 1) (* 0.25 (+ sy0 sy1 ty0 ty1)))
        mx0 (* 0.5 (+ sx0 tx0))
        mx1 (* 0.5 (+ tx1 sx1))]
    (if horiz?
      [mx0 sy0 mx0 ty0 mx1 ty1 mx1 sy1]
      [cx cy cx cy cx cy cx cy])))

(defn- arc-sweep-flag
  [cx cy ax ay bx by]
  (let [ux (- ax cx) uy (- ay cy)
        vx (- bx cx) vy (- by cy)]
    (if (>= (- (* ux vy) (* uy vx)) 0.0) 1 0)))

(defn- chord-end-cmd
  [ctr r-px ax ay bx by]
  (if (and ctr (pos? r-px))
    (let [[cx cy] ctr
          sw (arc-sweep-flag cx cy ax ay bx by)]
      (str " A" (fmt-num r-px) "," (fmt-num r-px) " 0 0," sw
           " " (fmt-num bx) "," (fmt-num by)))
    (str " L" (fmt-num bx) "," (fmt-num by))))

(defn- quad-ribbon-pts
  [ctx s t]
  [(map-x ctx (nth s 0 0.0)) (map-y ctx (nth s 1 0.0))
   (map-x ctx (nth s 2 0.0)) (map-y ctx (nth s 3 0.0))
   (map-x ctx (nth t 0 1.0)) (map-y ctx (nth t 1 1.0))
   (map-x ctx (nth t 2 1.0)) (map-y ctx (nth t 3 1.0))])

(defn- quad-ribbon-d
  [ctx s t mode center r-inner]
  (let [[sx0 sy0 sx1 sy1 tx0 ty0 tx1 ty1] (quad-ribbon-pts ctx s t)
        ctr (when (and (sequential? center) (>= (count center) 2))
              [(map-x ctx (nth center 0)) (map-y ctx (nth center 1))])
        [c1x c1y c2x c2y d1x d1y d2x d2y]
        (ribbon-ctrl-pts sx0 sy0 sx1 sy1 tx0 ty0 tx1 ty1 mode ctr)
        r-px (if (and (= mode :chord) (p/finite? r-inner) (pos? r-inner))
               (map-r ctx r-inner) 0.0)]
    (str "M" (fmt-num sx0) "," (fmt-num sy0)
         " C" (fmt-num c1x) "," (fmt-num c1y)
         " " (fmt-num c2x) "," (fmt-num c2y)
         " " (fmt-num tx0) "," (fmt-num ty0)
         (chord-end-cmd ctr r-px tx0 ty0 tx1 ty1)
         " C" (fmt-num d1x) "," (fmt-num d1y)
         " " (fmt-num d2x) "," (fmt-num d2y)
         " " (fmt-num sx1) "," (fmt-num sy1)
         (when (pos? r-px) (chord-end-cmd ctr r-px sx1 sy1 sx0 sy0))
         " Z")))

(defn- straight-ribbon-d
  [ctx source target width]
  (let [[px py] (pt-xy source)
        [qx qy] (pt-xy target)
        sx (map-x ctx px) sy (map-y ctx py)
        tx (map-x ctx qx) ty (map-y ctx qy)
        hw (* 0.5 (max 0.0 (map-h ctx (safe-num width 0.02))))
        mx (* 0.5 (+ sx tx))]
    (str "M" (fmt-num sx) "," (fmt-num (- sy hw))
         " C" (fmt-num mx) "," (fmt-num (- sy hw))
         " " (fmt-num mx) "," (fmt-num (- ty hw))
         " " (fmt-num tx) "," (fmt-num (- ty hw))
         " L" (fmt-num tx) "," (fmt-num (+ ty hw))
         " C" (fmt-num mx) "," (fmt-num (+ ty hw))
         " " (fmt-num mx) "," (fmt-num (+ sy hw))
         " " (fmt-num sx) "," (fmt-num (+ sy hw)) " Z")))

(defn ribbon-path-d
  "Builds SVG path 'd' for a quad or endpoint-pair cubic ribbon."
  [ctx {:keys [source target width mode center r-inner]}]
  (if (and (sequential? source) (>= (count source) 4)
           (sequential? target) (>= (count target) 4))
    (quad-ribbon-d ctx source target mode center r-inner)
    (straight-ribbon-d ctx source target width)))

(defn bezier-path-d
  "Builds SVG path 'd' for 2-pt line, 3-pt quad, 4-pt cubic, or polyline."
  [ctx pts]
  (let [xy (fn [pt]
             (let [[x y] (pt-xy pt)]
               (str (fmt-num (map-x ctx x)) "," (fmt-num (map-y ctx y)))))
        n (count pts)]
    (cond
      (< n 2) nil
      (= n 2) (str "M" (xy (first pts)) " L" (xy (second pts)))
      (= n 3) (str "M" (xy (nth pts 0)) " Q" (xy (nth pts 1))
                   " " (xy (nth pts 2)))
      (= n 4) (str "M" (xy (nth pts 0)) " C" (xy (nth pts 1))
                   " " (xy (nth pts 2)) " " (xy (nth pts 3)))
      :else (str "M" (str/join " L" (map xy pts))))))
