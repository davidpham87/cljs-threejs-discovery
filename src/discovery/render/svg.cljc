(ns discovery.render.svg
  "Pure cross-platform (.cljc) canonical Plot IR -> SVG Hiccup -> XML string
   renderer. Zero DOM, React, Three.js, or discovery.hiccup imports."
  (:require [clojure.string :as str]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.scales :as scales]))

(defn escape-xml
  "Escapes XML special characters for safe SVG text and attribute emission."
  [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")
      (str/replace "\"" "&quot;")
      (str/replace "'" "&apos;")))

(defn- format-attr
  [[k v]]
  (when (some? v)
    (let [kname (if-let [ns-s (namespace k)]
                  (str ns-s ":" (name k))
                  (name k))]
      (str " " kname "=\"" (escape-xml v) "\""))))

(defn- format-attrs
  [attrs]
  (apply str (keep format-attr attrs)))

(defn- split-hiccup
  [node]
  (let [tag (name (first node))
        has-attrs? (map? (second node))
        attrs (if has-attrs? (second node) {})
        children (if has-attrs? (drop 2 node) (drop 1 node))]
    [tag attrs (remove nil? children)]))

(defn hiccup->svg-str
  "Serializes a pure SVG Hiccup tree into an escaped XML string."
  [node]
  (cond
    (nil? node) ""
    (string? node) (escape-xml node)
    (number? node) (str node)
    (seq? node) (apply str (map hiccup->svg-str node))
    (vector? node)
    (let [[tag attrs children] (split-hiccup node)
          attr-str (format-attrs attrs)]
      (if (empty? children)
        (str "<" tag attr-str "/>")
        (str "<" tag attr-str ">"
             (apply str (map hiccup->svg-str children))
             "</" tag ">")))
    :else (escape-xml node)))

(defn- fmt-num [x] (p/format-num x 2))
(defn- safe-num [v fallback] (if (p/finite? v) (double v) (double fallback)))
(defn- map-x [ctx x] (+ (:pad ctx) (* (safe-num x 0.0) (:inner-w ctx))))
(defn- map-y [ctx y]
  (let [u (safe-num y 0.0)]
    (+ (:pad ctx) (* (if (:y-flip? ctx) (- 1.0 u) u) (:inner-h ctx)))))
(defn- map-w [ctx w] (* (safe-num w 0.0) (:inner-w ctx)))
(defn- map-h [ctx h] (* (safe-num h 0.0) (:inner-h ctx)))
(defn- map-r [ctx r] (* (safe-num r 0.0) (min (:inner-w ctx) (:inner-h ctx))))
(defn- pt-xy [pt] (or (ir/point-coords pt) [0.0 0.0 0.0]))

(defn- base-mark-attrs
  [m]
  (cond-> {:data-mark-id (ir/canonical-id (:mark/id m))
           :data-mark-kind (name (:mark/kind m))}
    (some? (:mark/opacity m)) (assoc :opacity (fmt-num (:mark/opacity m)))
    (some? (:mark/fill m)) (assoc :fill (:mark/fill m))
    (some? (:mark/stroke m)) (assoc :stroke (:mark/stroke m))
    (some? (:mark/stroke-width m))
    (assoc :stroke-width (fmt-num (:mark/stroke-width m)))))

(defn- points-attr
  [ctx pts]
  (str/join " "
            (map (fn [pt]
                   (let [[x y] (pt-xy pt)]
                     (str (fmt-num (map-x ctx x)) ","
                          (fmt-num (map-y ctx y)))))
                 pts)))

(defn- shape-path
  [shape cx cy r]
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
    nil))

(defmulti render-mark
  "Open multimethod rendering a single IR mark map to SVG Hiccup."
  (fn [mark _ctx] (:mark/kind mark)))

(defmethod render-mark :point
  [m ctx]
  (let [cx (map-x ctx (:mark/x m))
        cy (map-y ctx (:mark/y m))
        r (max 0.5 (map-r ctx (safe-num (:mark/r m) 0.012)))
        fill (or (:mark/fill m) (:mark/color m) "#38bdf8")
        attrs (assoc (base-mark-attrs m) :fill fill)
        d (shape-path (:mark/point-shape m) cx cy r)]
    (if d
      [:path (assoc attrs :d d)]
      [:circle (assoc attrs :cx (fmt-num cx) :cy (fmt-num cy)
                      :r (fmt-num r))])))

(defmethod render-mark :rect
  [m ctx]
  (let [x (map-x ctx (:mark/x m))
        w (max 0.0 (map-w ctx (:mark/w m)))
        h (max 0.0 (map-h ctx (:mark/h m)))
        y (if (:y-flip? ctx)
            (- (map-y ctx (:mark/y m)) h)
            (map-y ctx (:mark/y m)))
        fill (or (:mark/fill m) (:mark/color m) "#60a5fa")
        rx (when (:mark/rx m) (max 0.0 (map-r ctx (:mark/rx m))))]
    [:rect (cond-> (assoc (base-mark-attrs m)
                          :x (fmt-num x) :y (fmt-num y)
                          :width (fmt-num w) :height (fmt-num h)
                          :fill fill)
             rx (assoc :rx (fmt-num rx)))]))

(defn- polar-xy
  [cx cy r angle y-flip?]
  (let [sy (p/sin angle)]
    [(+ cx (* r (p/cos angle)))
     (if y-flip? (- cy (* r sy)) (+ cy (* r sy)))]))

(defn- full-ring-subpath
  [cx cy r a0 sweep y-flip?]
  (let [mid (+ a0 p/pi)
        [x0 y0] (polar-xy cx cy r a0 y-flip?)
        [xm ym] (polar-xy cx cy r mid y-flip?)]
    (str "M" (fmt-num x0) "," (fmt-num y0)
         " A" (fmt-num r) "," (fmt-num r) " 0 0," sweep
         " " (fmt-num xm) "," (fmt-num ym)
         " A" (fmt-num r) "," (fmt-num r) " 0 0," sweep
         " " (fmt-num x0) "," (fmt-num y0) " Z")))

(defn- wedge-path-d
  [cx cy r-out r-in a0 a1 y-flip?]
  (let [large? (if (> (p/abs (- a1 a0)) p/pi) 1 0)
        base-sw (if (>= a1 a0) 1 0)
        sweep (if y-flip? (- 1 base-sw) base-sw)
        [x0 y0] (polar-xy cx cy r-out a0 y-flip?)
        [x1 y1] (polar-xy cx cy r-out a1 y-flip?)]
    (if (pos? r-in)
      (let [[ix1 iy1] (polar-xy cx cy r-in a1 y-flip?)
            [ix0 iy0] (polar-xy cx cy r-in a0 y-flip?)]
        (str "M" (fmt-num x0) "," (fmt-num y0)
             " A" (fmt-num r-out) "," (fmt-num r-out) " 0 " large? "," sweep
             " " (fmt-num x1) "," (fmt-num y1)
             " L" (fmt-num ix1) "," (fmt-num iy1)
             " A" (fmt-num r-in) "," (fmt-num r-in) " 0 " large? ","
             (- 1 sweep) " " (fmt-num ix0) "," (fmt-num iy0) " Z"))
      (str "M" (fmt-num cx) "," (fmt-num cy)
           " L" (fmt-num x0) "," (fmt-num y0)
           " A" (fmt-num r-out) "," (fmt-num r-out) " 0 " large? "," sweep
           " " (fmt-num x1) "," (fmt-num y1) " Z"))))

(defn- full-ring-hiccup
  [attrs cx cy r-out r-in a0 y-flip?]
  (if (<= r-in 0.0)
    [:circle (assoc attrs :cx (fmt-num cx) :cy (fmt-num cy)
                    :r (fmt-num r-out))]
    (let [sw (if y-flip? 0 1)]
      [:path (assoc attrs
                    :fill-rule "evenodd"
                    :d (str (full-ring-subpath cx cy r-out a0 sw y-flip?)
                            " "
                            (full-ring-subpath
                             cx cy r-in a0 (- 1 sw) y-flip?)))])))

(defmethod render-mark :arc
  [m ctx]
  (let [cx (map-x ctx (safe-num (:mark/x m) 0.5))
        cy (map-y ctx (safe-num (:mark/y m) 0.5))
        r-out (max 0.0 (map-r ctx (safe-num (:mark/r m) 0.25)))
        r-in (max 0.0 (min r-out (map-r ctx (safe-num (:mark/r-inner m) 0.0))))
        a0 (safe-num (:mark/start-angle m) 0.0)
        a1 (safe-num (:mark/end-angle m) p/half-pi)
        span (p/abs (- a1 a0))
        attrs (assoc (base-mark-attrs m)
                     :fill (or (:mark/fill m) (:mark/color m) "#818cf8"))]
    (cond
      (or (<= r-out 0.0) (<= span 1e-9)) nil
      (>= span (- p/two-pi 1e-6))
      (full-ring-hiccup attrs cx cy r-out r-in a0 (:y-flip? ctx))
      :else
      [:path (assoc attrs
                    :d (wedge-path-d cx cy r-out r-in a0 a1 (:y-flip? ctx)))])))

(defn- ribbon-ctrl-pts
  [sx0 sy0 sx1 sy1 tx0 ty0 tx1 ty1]
  (let [horiz? (> (p/abs (- sy0 sy1)) (p/abs (- sx0 sx1)))
        cx (* 0.25 (+ sx0 sx1 tx0 tx1))
        cy (* 0.25 (+ sy0 sy1 ty0 ty1))
        mx0 (* 0.5 (+ sx0 tx0))
        mx1 (* 0.5 (+ tx1 sx1))]
    (if horiz?
      [mx0 sy0 mx0 ty0 mx1 ty1 mx1 sy1]
      [cx cy cx cy cx cy cx cy])))

(defn- quad-ribbon-d
  [ctx s t]
  (let [pts [(map-x ctx (nth s 0 0.0)) (map-y ctx (nth s 1 0.0))
             (map-x ctx (nth s 2 0.0)) (map-y ctx (nth s 3 0.0))
             (map-x ctx (nth t 0 1.0)) (map-y ctx (nth t 1 1.0))
             (map-x ctx (nth t 2 1.0)) (map-y ctx (nth t 3 1.0))]
        [sx0 sy0 sx1 sy1 tx0 ty0 tx1 ty1] pts
        [c1x c1y c2x c2y d1x d1y d2x d2y] (apply ribbon-ctrl-pts pts)]
    (str "M" (fmt-num sx0) "," (fmt-num sy0)
         " C" (fmt-num c1x) "," (fmt-num c1y)
         " " (fmt-num c2x) "," (fmt-num c2y)
         " " (fmt-num tx0) "," (fmt-num ty0)
         " L" (fmt-num tx1) "," (fmt-num ty1)
         " C" (fmt-num d1x) "," (fmt-num d1y)
         " " (fmt-num d2x) "," (fmt-num d2y)
         " " (fmt-num sx1) "," (fmt-num sy1) " Z")))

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

(defn- ribbon-path-d
  [ctx {:keys [source target width]}]
  (if (and (sequential? source) (>= (count source) 4)
           (sequential? target) (>= (count target) 4))
    (quad-ribbon-d ctx source target)
    (straight-ribbon-d ctx source target width)))

(defmethod render-mark :ribbon
  [m ctx]
  (let [rib (or (:mark/ribbon m)
                {:source [(:mark/x m) (:mark/y m)]
                 :target [(:mark/x2 m) (:mark/y2 m)]
                 :width (:mark/h m)})
        fill (or (:mark/fill m) (:mark/color m) "#34d399")]
    [:path (assoc (base-mark-attrs m)
                  :d (ribbon-path-d ctx rib)
                  :fill fill)]))

(defmethod render-mark :line
  [m ctx]
  (let [stroke (or (:mark/stroke m) (:mark/color m) "#94a3b8")
        sw (fmt-num (safe-num (:mark/stroke-width m) 1.5))
        attrs (assoc (base-mark-attrs m) :stroke stroke :stroke-width sw
                     :fill "none")]
    (if-let [pts (seq (:mark/points m))]
      [:polyline (assoc attrs :points (points-attr ctx pts))]
      [:line (assoc attrs
                    :x1 (fmt-num (map-x ctx (:mark/x m)))
                    :y1 (fmt-num (map-y ctx (:mark/y m)))
                    :x2 (fmt-num (map-x ctx (:mark/x2 m)))
                    :y2 (fmt-num (map-y ctx (:mark/y2 m))))])))

(defn- bezier-path-d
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

(defmethod render-mark :bezier
  [m ctx]
  (let [pts (vec (or (:mark/curve m) (:mark/points m)))]
    (when-let [d (bezier-path-d ctx pts)]
      (let [stroke (or (:mark/stroke m) (:mark/color m) "#a78bfa")
            sw (fmt-num (safe-num (:mark/stroke-width m) 1.5))]
        [:path (assoc (base-mark-attrs m)
                      :d d :stroke stroke :stroke-width sw :fill "none")]))))

(defmethod render-mark :poly
  [m ctx]
  (let [pts (vec (or (:mark/points m) []))]
    (when (>= (count pts) 3)
      (let [fill (or (:mark/fill m) (:mark/color m) "#38bdf8")]
        [:polygon (assoc (base-mark-attrs m)
                         :points (points-attr ctx pts)
                         :fill fill)]))))

(defn- tick-label-str
  [tick]
  (if (some? (:tick/label tick))
    (str (:tick/label tick))
    (scales/format-tick-label (:tick/value tick))))

(defn- axis-tick-el
  [ctx horiz? top-axis? x1 y1 tick]
  (let [coord (safe-num (:tick/coord tick) 0.0)
        tx (if horiz? (map-x ctx coord) x1)
        ty (if horiz? y1 (map-y ctx coord))
        dy-tick (if top-axis? -5.0 5.0)
        dy-lbl (if top-axis? -8.0 16.0)]
    [:g {:class "ir-axis-tick"}
     [:line {:x1 (fmt-num tx) :y1 (fmt-num ty)
             :x2 (fmt-num (if horiz? tx (- tx 5.0)))
             :y2 (fmt-num (if horiz? (+ ty dy-tick) ty))
             :stroke "#64748b" :stroke-width "1"}]
     [:text {:x (fmt-num (if horiz? tx (- tx 8.0)))
             :y (fmt-num (if horiz? (+ ty dy-lbl) (+ ty 4.0)))
             :font-size "10" :fill "#94a3b8"
             :text-anchor (if horiz? "middle" "end")}
      (tick-label-str tick)]]))

(defmethod render-mark :axis
  [m ctx]
  (let [def-y (if (:y-flip? ctx) 0.0 1.0)
        x1 (map-x ctx (safe-num (:mark/x m) 0.0))
        y1 (map-y ctx (safe-num (:mark/y m) def-y))
        x2 (map-x ctx (safe-num (:mark/x2 m) 1.0))
        y2 (map-y ctx (safe-num (or (:mark/y2 m) (:mark/y m)) def-y))
        horiz? (<= (p/abs (- y2 y1)) (p/abs (- x2 x1)))
        top-axis? (and horiz? (:y-flip? ctx) (< y1 (* 0.5 (:height ctx))))
        stroke (or (:mark/stroke m) "#64748b")
        ticks (:mark/ticks m)]
    (into [:g (base-mark-attrs m)
           [:line {:x1 (fmt-num x1) :y1 (fmt-num y1)
                   :x2 (fmt-num x2) :y2 (fmt-num y2)
                   :stroke stroke :stroke-width "1"}]]
          (map #(axis-tick-el ctx horiz? top-axis? x1 y1 %) ticks))))

(defmethod render-mark :label
  [m ctx]
  (let [fill (or (:mark/fill m) (:mark/color m) "#e2e8f0")
        fs (str (max 0.0 (safe-num (:mark/font-size m) 12)))
        anchor (or (:mark/anchor m) "middle")]
    [:text (assoc (base-mark-attrs m)
                  :x (fmt-num (map-x ctx (:mark/x m)))
                  :y (fmt-num (map-y ctx (:mark/y m)))
                  :fill fill :font-size fs :text-anchor anchor)
     (str (:mark/text m))]))

(defn- safe-dom-id
  [raw]
  (-> (str raw)
      (str/replace "_" "__")
      (str/replace "/" "_s_")
      (str/replace #"[^A-Za-z0-9_-]" "_")))

(defn- safe-href
  [href]
  (let [s (str/trim (str (or href "")))
        probe (-> s
                  str/lower-case
                  (str/replace #"[\u0000-\u0020\u007f-\u00a0]+" ""))]
    (cond
      (empty? probe) ""
      (re-find #"[\u0000-\u001f\u007f]" s) ""
      (re-find #"^(https?:|data:image/(png|jpeg|webp);)" probe) s
      (re-find #"^[a-z][a-z0-9+.-]*:" probe) ""
      :else s)))

(defn- clipped-image-hiccup
  [base attrs x y h cw]
  (let [cid (str "clip-" (safe-dom-id (:data-mark-id attrs)))]
    [:g base
     [:defs [:clipPath {:id cid}
             [:rect {:x (fmt-num x) :y (fmt-num y)
                     :width (fmt-num (max 0.0 cw)) :height (fmt-num h)}]]]
     [:image (-> attrs
                 (dissoc :data-mark-id :data-mark-kind)
                 (assoc :clip-path (str "url(#" cid ")")))]]))

(defmethod render-mark :image
  [m ctx]
  ;; :mark/clip-x specifies clip width relative to :mark/x in unit coords.
  (let [x (map-x ctx (:mark/x m))
        w (max 0.0 (map-w ctx (safe-num (:mark/w m) 1.0)))
        h (max 0.0 (map-h ctx (safe-num (:mark/h m) 1.0)))
        y (if (:y-flip? ctx)
            (- (map-y ctx (:mark/y m)) h)
            (map-y ctx (:mark/y m)))
        base (base-mark-attrs m)
        attrs (assoc base :x (fmt-num x) :y (fmt-num y)
                     :width (fmt-num w) :height (fmt-num h)
                     :href (safe-href (:mark/href m))
                     :preserveAspectRatio "none")]
    (if-let [clip-x (:mark/clip-x m)]
      (clipped-image-hiccup base attrs x y h (max 0.0 (map-w ctx clip-x)))
      [:image attrs])))

(defmethod render-mark :group
  [m ctx]
  (into [:g (base-mark-attrs m)]
        (keep #(render-mark % ctx) (:mark/children m))))

(defmethod render-mark :default
  [_ _]
  nil)

(defn- build-svg-ctx
  [opts]
  (let [w (max 0.0 (safe-num (:width opts) 800))
        h (max 0.0 (safe-num (:height opts) 500))
        pad (max 0.0 (safe-num (:padding opts) 32))]
    {:width w :height h :pad pad
     :inner-w (max 1.0 (- w (* 2.0 pad)))
     :inner-h (max 1.0 (- h (* 2.0 pad)))
     :y-flip? (boolean (:y-flip? opts))}))

(defn- svg-root-attrs
  [plot-ir {:keys [width height]}]
  {:xmlns "http://www.w3.org/2000/svg"
   :role "img"
   :width (fmt-num width)
   :height (fmt-num height)
   :viewBox (str "0 0 " (fmt-num width) " " (fmt-num height))
   :data-ir-id (ir/canonical-id (:ir/id plot-ir))
   :data-mark-count (ir/ir-mark-count plot-ir)})

(defn render-ir
  "Renders a canonical Plot IR map into pure SVG Hiccup."
  ([plot-ir] (render-ir plot-ir {}))
  ([plot-ir {:keys [background title desc] :as opts}]
   (let [ctx (build-svg-ctx opts)
         eff-title (or title (get-in plot-ir [:ir/meta :title]))
         eff-desc (or desc (get-in plot-ir [:ir/meta :desc]))
         root [:svg (svg-root-attrs plot-ir ctx)]
         bg-rect [:rect {:x "0" :y "0" :width (fmt-num (:width ctx))
                         :height (fmt-num (:height ctx)) :fill background}]]
     (cond-> root
       eff-title (conj [:title eff-title])
       eff-desc (conj [:desc eff-desc])
       background (conj bg-rect)
       true (into (keep #(render-mark % ctx) (:ir/marks plot-ir)))))))

(defn- parse-view-box
  [vb-str]
  (when (string? vb-str)
    (let [parts (str/split (str/trim vb-str) #"\s+")]
      (when (= 4 (count parts))
        (mapv #(or (p/parse-float %) 0.0) parts)))))

(defn- collect-mark-ids
  [node acc]
  (cond
    (vector? node)
    (let [[_ attrs children] (split-hiccup node)
          acc* (if-let [mid (:data-mark-id attrs)]
                 (conj acc mid)
                 acc)]
      (reduce (fn [a c] (collect-mark-ids c a)) acc* children))
    (seq? node)
    (reduce (fn [a c] (collect-mark-ids c a)) acc node)
    :else acc))

(defn svg-stats
  "Extracts {:mark-ids #{} :mark-count int :view-box [x y w h]} stats."
  [hiccup]
  (let [attrs (if (and (vector? hiccup) (map? (second hiccup)))
                (second hiccup)
                {})
        ids (collect-mark-ids hiccup [])]
    {:mark-ids (set ids)
     :mark-count (count ids)
     :view-box (parse-view-box (:viewBox attrs))}))
