(ns discovery.render.svg
  "Pure cross-platform (.cljc) canonical Plot IR -> SVG Hiccup -> XML string
   renderer. Zero DOM, React, Three.js, or discovery.hiccup imports."
  (:require [clojure.string :as str]
            [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.render.svg-paths :as sp]
            [discovery.render.svg-xml :as xml]
            [discovery.scales :as scales]))

(def escape-xml
  "Escapes XML special characters for safe SVG text and attribute emission."
  xml/escape-xml)

(def hiccup->svg-str
  "Serializes a pure SVG Hiccup tree into an escaped XML string."
  xml/hiccup->svg-str)

(def safe-dom-id
  "Encodes any string into a valid, punctuation-distinct SVG/DOM ID."
  xml/safe-dom-id)

(def safe-href
  "Sanitizes an SVG image href against unsafe schemes and control chars."
  xml/safe-href)

(defn- safe-opacity
  [v]
  (max 0.0 (min 1.0 (sp/safe-num v 1.0))))

(defn- base-mark-attrs
  [m]
  (cond-> {:data-mark-id (ir/canonical-id (:mark/id m))
           :data-mark-kind (name (:mark/kind m))}
    (some? (:mark/opacity m))
    (assoc :opacity (sp/fmt-num (safe-opacity (:mark/opacity m))))
    (some? (:mark/fill m)) (assoc :fill (:mark/fill m))
    (some? (:mark/stroke m)) (assoc :stroke (:mark/stroke m))
    (some? (:mark/stroke-width m))
    (assoc :stroke-width (sp/fmt-num (:mark/stroke-width m)))))

(defn- points-attr
  [ctx pts]
  (str/join " "
            (map (fn [pt]
                   (let [[x y] (sp/pt-xy pt)]
                     (str (sp/fmt-num (sp/map-x ctx x)) ","
                          (sp/fmt-num (sp/map-y ctx y)))))
                 pts)))

(defmulti render-mark
  "Open multimethod rendering a single IR mark map to SVG Hiccup."
  (fn [mark _ctx] (:mark/kind mark)))

(defmethod render-mark :point
  [m ctx]
  (let [cx (sp/map-x ctx (:mark/x m))
        cy (sp/map-y ctx (:mark/y m))
        r (max 0.5 (sp/map-r ctx (sp/safe-num (:mark/r m) 0.012)))
        fill (or (:mark/fill m) (:mark/color m) "#38bdf8")
        attrs (assoc (base-mark-attrs m) :fill fill)
        d (sp/shape-path (:mark/point-shape m) cx cy r)]
    (if d
      [:path (assoc attrs :d d)]
      [:circle (assoc attrs :cx (sp/fmt-num cx) :cy (sp/fmt-num cy)
                      :r (sp/fmt-num r))])))

(defmethod render-mark :rect
  [m ctx]
  (let [x (sp/map-x ctx (:mark/x m))
        w (max 0.0 (sp/map-w ctx (:mark/w m)))
        h (max 0.0 (sp/map-h ctx (:mark/h m)))
        y (if (:y-flip? ctx)
            (- (sp/map-y ctx (:mark/y m)) h)
            (sp/map-y ctx (:mark/y m)))
        fill (or (:mark/fill m) (:mark/color m) "#60a5fa")
        rx (when (:mark/rx m) (max 0.0 (sp/map-r ctx (:mark/rx m))))]
    [:rect (cond-> (assoc (base-mark-attrs m)
                          :x (sp/fmt-num x) :y (sp/fmt-num y)
                          :width (sp/fmt-num w) :height (sp/fmt-num h)
                          :fill fill)
             rx (assoc :rx (sp/fmt-num rx)))]))

(defn- full-ring-hiccup
  [attrs cx cy r-out r-in a0 y-flip?]
  (if (<= r-in 0.0)
    [:circle (assoc attrs :cx (sp/fmt-num cx) :cy (sp/fmt-num cy)
                    :r (sp/fmt-num r-out))]
    (let [sw (if y-flip? 0 1)]
      [:path (assoc attrs
                    :fill-rule "evenodd"
                    :d (str (sp/full-ring-subpath cx cy r-out a0 sw y-flip?)
                            " "
                            (sp/full-ring-subpath
                             cx cy r-in a0 (- 1 sw) y-flip?)))])))

(defmethod render-mark :arc
  [m ctx]
  (let [cx (sp/map-x ctx (sp/safe-num (:mark/x m) 0.5))
        cy (sp/map-y ctx (sp/safe-num (:mark/y m) 0.5))
        r-out (max 0.0 (sp/map-r ctx (sp/safe-num (:mark/r m) 0.25)))
        r-in (max 0.0 (min r-out
                           (sp/map-r ctx (sp/safe-num (:mark/r-inner m) 0.0))))
        a0 (sp/safe-num (:mark/start-angle m) 0.0)
        a1 (sp/safe-num (:mark/end-angle m) p/half-pi)
        span (p/abs (- a1 a0))
        attrs (assoc (base-mark-attrs m)
                     :fill (or (:mark/fill m) (:mark/color m) "#818cf8"))]
    (cond
      (or (<= r-out 0.0) (<= span 1e-9)) nil
      (>= span (- p/two-pi 1e-6))
      (full-ring-hiccup attrs cx cy r-out r-in a0 (:y-flip? ctx))
      :else
      [:path (assoc attrs
                    :d (sp/wedge-path-d
                        cx cy r-out r-in a0 a1 (:y-flip? ctx)))])))

(defmethod render-mark :ribbon
  [m ctx]
  (let [rib (or (:mark/ribbon m)
                {:source [(:mark/x m) (:mark/y m)]
                 :target [(:mark/x2 m) (:mark/y2 m)]
                 :width (:mark/h m)})
        fill (or (:mark/fill m) (:mark/color m) "#34d399")]
    [:path (assoc (base-mark-attrs m)
                  :d (sp/ribbon-path-d ctx rib)
                  :fill fill)]))

(defmethod render-mark :line
  [m ctx]
  (let [stroke (or (:mark/stroke m) (:mark/color m) "#94a3b8")
        sw (sp/fmt-num (sp/safe-num (:mark/stroke-width m) 1.5))
        attrs (assoc (base-mark-attrs m) :stroke stroke :stroke-width sw
                     :fill "none")
        raw-pts (:mark/points m)]
    (if (and (sequential? raw-pts) (seq raw-pts))
      [:polyline (assoc attrs :points (points-attr ctx raw-pts))]
      [:line (assoc attrs
                    :x1 (sp/fmt-num (sp/map-x ctx (:mark/x m)))
                    :y1 (sp/fmt-num (sp/map-y ctx (:mark/y m)))
                    :x2 (sp/fmt-num (sp/map-x ctx (:mark/x2 m)))
                    :y2 (sp/fmt-num (sp/map-y ctx (:mark/y2 m))))])))

(defmethod render-mark :bezier
  [m ctx]
  (let [raw (or (:mark/curve m) (:mark/points m))
        pts (if (sequential? raw) (vec raw) [])]
    (when-let [d (sp/bezier-path-d ctx pts)]
      (let [stroke (or (:mark/stroke m) (:mark/color m) "#a78bfa")
            sw (sp/fmt-num (sp/safe-num (:mark/stroke-width m) 1.5))]
        [:path (assoc (base-mark-attrs m)
                      :d d :stroke stroke :stroke-width sw :fill "none")]))))

(defmethod render-mark :poly
  [m ctx]
  (let [raw (:mark/points m)
        pts (if (sequential? raw) (vec raw) [])]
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
  (let [coord (sp/safe-num (:tick/coord tick) 0.0)
        tx (if horiz? (sp/map-x ctx coord) x1)
        ty (if horiz? y1 (sp/map-y ctx coord))
        dy-tick (if top-axis? -5.0 5.0)
        dy-lbl (if top-axis? -8.0 16.0)]
    [:g {:class "ir-axis-tick"}
     [:line {:x1 (sp/fmt-num tx) :y1 (sp/fmt-num ty)
             :x2 (sp/fmt-num (if horiz? tx (- tx 5.0)))
             :y2 (sp/fmt-num (if horiz? (+ ty dy-tick) ty))
             :stroke "#64748b" :stroke-width "1"}]
     [:text {:x (sp/fmt-num (if horiz? tx (- tx 8.0)))
             :y (sp/fmt-num (if horiz? (+ ty dy-lbl) (+ ty 4.0)))
             :font-size "10" :fill "#94a3b8"
             :text-anchor (if horiz? "middle" "end")}
      (tick-label-str tick)]]))

(defmethod render-mark :axis
  [m ctx]
  (let [def-y (if (:y-flip? ctx) 0.0 1.0)
        x1 (sp/map-x ctx (sp/safe-num (:mark/x m) 0.0))
        y1 (sp/map-y ctx (sp/safe-num (:mark/y m) def-y))
        x2 (sp/map-x ctx (sp/safe-num (:mark/x2 m) 1.0))
        y2 (sp/map-y ctx (sp/safe-num (or (:mark/y2 m) (:mark/y m)) def-y))
        horiz? (<= (p/abs (- y2 y1)) (p/abs (- x2 x1)))
        top-axis? (and horiz? (:y-flip? ctx) (< y1 (* 0.5 (:height ctx))))
        stroke (or (:mark/stroke m) "#64748b")
        raw-ticks (:mark/ticks m)
        ticks (if (sequential? raw-ticks) (filter map? raw-ticks) [])]
    (into [:g (base-mark-attrs m)
           [:line {:x1 (sp/fmt-num x1) :y1 (sp/fmt-num y1)
                   :x2 (sp/fmt-num x2) :y2 (sp/fmt-num y2)
                   :stroke stroke :stroke-width "1"}]]
          (map #(axis-tick-el ctx horiz? top-axis? x1 y1 %) ticks))))

(defmethod render-mark :label
  [m ctx]
  (let [fill (or (:mark/fill m) (:mark/color m) "#e2e8f0")
        fs (str (max 0.0 (sp/safe-num (:mark/font-size m) 12)))
        anchor (or (:mark/anchor m) "middle")]
    [:text (assoc (base-mark-attrs m)
                  :x (sp/fmt-num (sp/map-x ctx (:mark/x m)))
                  :y (sp/fmt-num (sp/map-y ctx (:mark/y m)))
                  :fill fill :font-size fs :text-anchor anchor)
     (str (:mark/text m))]))

(defn- clipped-image-hiccup
  [base attrs x y h cw]
  (let [cid (str "clip-" (safe-dom-id (:data-mark-id attrs)))]
    [:g base
     [:defs [:clipPath {:id cid}
             [:rect {:x (sp/fmt-num x) :y (sp/fmt-num y)
                     :width (sp/fmt-num (max 0.0 cw))
                     :height (sp/fmt-num h)}]]]
     [:image (-> attrs
                 (dissoc :data-mark-id :data-mark-kind :opacity)
                 (assoc :clip-path (str "url(#" cid ")")))]]))

(defn- clamp-clip-w
  [x w-unit]
  (cond
    (not (number? x)) nil
    (p/nan? x) nil
    (not (p/finite? x)) (if (pos? (double x)) w-unit 0.0)
    :else (max 0.0 (min w-unit (double x)))))

(defmethod render-mark :image
  [m ctx]
  (let [x (sp/map-x ctx (:mark/x m))
        w-unit (max 0.0 (sp/safe-num (:mark/w m) 1.0))
        w (sp/map-w ctx w-unit)
        h (max 0.0 (sp/map-h ctx (sp/safe-num (:mark/h m) 1.0)))
        y (if (:y-flip? ctx)
            (- (sp/map-y ctx (:mark/y m)) h)
            (sp/map-y ctx (:mark/y m)))
        base (base-mark-attrs m)
        attrs (assoc base :x (sp/fmt-num x) :y (sp/fmt-num y)
                     :width (sp/fmt-num w) :height (sp/fmt-num h)
                     :href (safe-href (:mark/href m))
                     :preserveAspectRatio "none")]
    (if-let [clip-w (clamp-clip-w (:mark/clip-x m) w-unit)]
      (clipped-image-hiccup base attrs x y h (sp/map-w ctx clip-w))
      [:image attrs])))

(defn- step-group-close
  [frames attrs]
  (let [kids (peek frames)
        parent (peek (pop frames))
        el (into [:g attrs] kids)]
    (conj (pop (pop frames)) (conj parent el))))

(defn- push-group-enter
  [rest-s frames m]
  (let [raw (:mark/children m)
        ch (if (sequential? raw) raw [])]
    [(into (conj rest-s [:exit (base-mark-attrs m)])
           (map (fn [c] [:enter c]) (reverse ch)))
     (conj frames [])]))

(defn- render-group-iterative
  [root ctx]
  (loop [stack [[:enter root]]
         frames [[]]]
    (if (empty? stack)
      (first (peek frames))
      (let [[op m] (peek stack)
            rest-s (pop stack)]
        (cond
          (= op :exit) (recur rest-s (step-group-close frames m))
          (not (map? m)) (recur rest-s frames)
          (= :group (:mark/kind m))
          (let [[ns* nf*] (push-group-enter rest-s frames m)]
            (recur ns* nf*))
          :else (let [el (render-mark m ctx)]
                  (recur rest-s
                         (if el
                           (conj (pop frames) (conj (peek frames) el))
                           frames))))))))

(defmethod render-mark :group
  [m ctx]
  (render-group-iterative m ctx))

(defmethod render-mark :default [_ _] nil)

(defn- build-svg-ctx
  [plot-ir opts]
  (let [w (max 0.0 (sp/safe-num (:width opts) 800))
        h (max 0.0 (sp/safe-num (:height opts) 500))
        pad (max 0.0 (sp/safe-num (:padding opts) 32))
        raw-w (max 1.0 (- w (* 2.0 pad)))
        raw-h (max 1.0 (- h (* 2.0 pad)))
        sq? (= :square (:ir/aspect plot-ir))
        iw (if sq? (min raw-w raw-h) raw-w)
        ih (if sq? (min raw-w raw-h) raw-h)]
    {:width w :height h :pad pad
     :pad-x (+ pad (* 0.5 (- raw-w iw)))
     :pad-y (+ pad (* 0.5 (- raw-h ih)))
     :inner-w iw :inner-h ih
     :y-flip? (boolean (:y-flip? opts))}))

(defn- svg-root-attrs
  [plot-ir {:keys [width height]}]
  {:xmlns "http://www.w3.org/2000/svg"
   :role "img"
   :width (sp/fmt-num width)
   :height (sp/fmt-num height)
   :viewBox (str "0 0 " (sp/fmt-num width) " " (sp/fmt-num height))
   :data-ir-id (ir/canonical-id (:ir/id plot-ir))
   :data-mark-count (ir/ir-mark-count plot-ir)})

(defn render-ir
  "Renders a canonical Plot IR map into pure SVG Hiccup."
  ([plot-ir] (render-ir plot-ir {}))
  ([plot-ir {:keys [background title desc] :as opts}]
   (let [ctx (build-svg-ctx plot-ir opts)
         eff-title (or title (get-in plot-ir [:ir/meta :title]))
         eff-desc (or desc (get-in plot-ir [:ir/meta :desc]))
         root [:svg (svg-root-attrs plot-ir ctx)]
         marks (if (sequential? (:ir/marks plot-ir)) (:ir/marks plot-ir) [])
         bg-rect [:rect {:x "0" :y "0" :width (sp/fmt-num (:width ctx))
                         :height (sp/fmt-num (:height ctx)) :fill background}]]
     (cond-> root
       eff-title (conj [:title eff-title])
       eff-desc (conj [:desc eff-desc])
       background (conj bg-rect)
       true (into (keep #(when (map? %) (render-mark % ctx)) marks))))))

(defn- parse-view-box
  [vb-str]
  (when (string? vb-str)
    (let [parts (str/split (str/trim vb-str) #"\s+")]
      (when (= 4 (count parts))
        (mapv #(or (p/parse-float %) 0.0) parts)))))

(defn- collect-mark-ids
  [root]
  (loop [stack [root]
         acc []]
    (if (empty? stack)
      acc
      (let [node (peek stack)
            rest-s (pop stack)]
        (cond
          (vector? node)
          (let [[_ attrs children] (xml/split-hiccup node)
                acc* (if-let [mid (:data-mark-id attrs)]
                       (conj acc mid)
                       acc)]
            (recur (into rest-s (reverse children)) acc*))
          (seq? node) (recur (into rest-s (reverse node)) acc)
          :else (recur rest-s acc))))))

(defn svg-stats
  "Extracts {:mark-ids #{} :mark-count int :view-box [x y w h]} stats."
  [hiccup]
  (let [attrs (if (and (vector? hiccup) (map? (second hiccup)))
                (second hiccup)
                {})
        ids (collect-mark-ids hiccup)]
    {:mark-ids (set ids)
     :mark-count (count ids)
     :view-box (parse-view-box (:viewBox attrs))}))
