(ns discovery.lessons.scenes.l11-dataviz-gapminder
  "Lesson 11 R3F scene: Animated 3D Gapminder compiled from Vega-Lite-3D EDN
   with zero-allocation useFrame morphing, drop-stems, 3D trajectory trails,
   CanvasTexture axes/year backdrop, and interactive hover/click tooltips."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [applied-science.js-interop :as j]
            [clojure.string :as str]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l11-dataviz-gapminder :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [discovery.vegalite3d :as vl]
            [reagent.core :as r]))

(def ^:private kf-stride 24)
(def ^:private cbrt-scale (/ 0.28 (js/Math.cbrt 1500.0)))

(defn- make-canvas-tex [w h]
  (let [canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) w) _ (set! (.-height canvas) h)
        tex (THREE/CanvasTexture. canvas)]
    (set! (.-colorSpace tex) THREE/SRGBColorSpace)
    (set! (.-anisotropy tex) 4)
    [canvas tex]))

(defn- fill-txt! [^js ctx txt x y col font align]
  (set! (.-fillStyle ctx) col) (set! (.-font ctx) font)
  (set! (.-textAlign ctx) align) (.fillText ctx txt x y))

(defn- draw-year-banner! [^js canvas ^js tex yr z-enc rf]
  (let [^js ctx (.getContext canvas "2d")
        sub (str "GAPMINDER 3D · " (str/upper-case (name z-enc))
                 (when (not= rf :all) (str " · " (str/upper-case (name rf)))))]
    (.clearRect ctx 0 0 512 160)
    (set! (.-fillStyle ctx) "rgba(15, 23, 42, 0.74)")
    (.fillRect ctx 16 10 480 140)
    (set! (.-strokeStyle ctx) "rgba(56, 189, 248, 0.35)")
    (set! (.-lineWidth ctx) 2) (.strokeRect ctx 17 11 478 138)
    (set! (.-textBaseline ctx) "middle")
    (fill-txt! ctx (str yr) 256 70 "rgba(226,232,240,0.92)"
               "800 84px ui-monospace, monospace" "center")
    (fill-txt! ctx sub 256 128 "#38bdf8" "600 18px system-ui" "center")
    (set! (.-needsUpdate tex) true)))

(defn- draw-h-axis-tex [axis color flip?]
  (let [[canvas ^js tex] (make-canvas-tex 768 112)
        ^js ctx (.getContext canvas "2d")
        [r0 r1] (:axis/range axis) span (- (double r1) (double r0))]
    (.clearRect ctx 0 0 768 112)
    (doseq [{:tick/keys [coord label]} (:axis/ticks axis)]
      (let [raw (if (zero? span) 0.5 (/ (- (double coord) r0) span))
            t (if flip? (- 1.0 raw) raw)]
        (fill-txt! ctx label (+ 48.0 (* 672.0 t))
                   34 "#e2e8f0" "600 22px ui-monospace, monospace" "center")))
    (fill-txt! ctx (:axis/title axis) 384 82 color
               "700 26px system-ui, sans-serif" "center")
    (set! (.-needsUpdate tex) true) tex))

(defn- draw-y-axis-tex [axis]
  (let [[canvas ^js tex] (make-canvas-tex 224 768)
        ^js ctx (.getContext canvas "2d")
        [r0 r1] (:axis/range axis) span (max 1e-6 (- (double r1) (double r0)))]
    (.clearRect ctx 0 0 224 768) (set! (.-textBaseline ctx) "middle")
    (doseq [{:tick/keys [coord label]} (:axis/ticks axis)]
      (fill-txt! ctx label 178
                 (- 720.0 (* 672.0 (/ (- (double coord) r0) span)))
                 "#e2e8f0" "600 24px ui-monospace, monospace" "right"))
    (.save ctx) (.translate ctx 46 384) (.rotate ctx (- m/half-pi))
    (fill-txt! ctx (:axis/title axis) 0 0 "#34d399"
               "700 28px system-ui, sans-serif" "center")
    (.restore ctx) (set! (.-needsUpdate tex) true) tex))

(defn- build-kf-buffer [countries opts]
  (let [n (count countries) arr (js/Float32Array. (* n kf-stride))
        vl-spec (data/vega-lite-3d-spec opts) rf (:viz/region-filter opts)]
    (dotimes [k 6]
      (let [yr (nth data/keyframe-years k)
            mks (:vl/marks (vl/compile-spec
                            vl-spec (data/rows-for-year yr rf)))]
        (dotimes [i n]
          (let [mk (nth mks i) b (+ (* i kf-stride) (* k 4))]
            (aset arr b (:mark/x mk)) (aset arr (+ b 1) (:mark/y mk))
            (aset arr (+ b 2) (:mark/z mk))
            (aset arr (+ b 3) (get-in mk [:mark/datum :pop-m]))))))
    arr))

(defn- build-trail-geom [countries]
  (let [n (count countries) pos (js/Float32Array. (* n 30))
        col (js/Float32Array. (* n 30)) sc (THREE/Color.)]
    (dotimes [i n]
      (.set sc (get data/region-palette (:country/region (nth countries i))))
      (dotimes [v 10]
        (let [idx (* 3 (+ (* i 10) v))]
          (aset col idx (.-r sc)) (aset col (+ idx 1) (.-g sc))
          (aset col (+ idx 2) (.-b sc)))))
    (let [pa (THREE/BufferAttribute. pos 3)
          g (doto (THREE/BufferGeometry.) (.setAttribute "position" pa)
              (.setAttribute "color" (THREE/BufferAttribute. col 3)))]
      {:geom g :pos-arr pos :pos-attr pa})))

(defn- sample-kf! [^js kf-arr i year ^js out]
  (let [y (m/clamp (double year) 1952.0 2024.0)
        k (cond (<= y 1965.0) 0 (<= y 1980.0) 1 (<= y 1995.0) 2
                (<= y 2010.0) 3 :else 4)
        y0 (nth data/keyframe-years k)
        t (/ (- y y0) (- (nth data/keyframe-years (inc k)) y0))
        b0 (+ (* i kf-stride) (* k 4)) b1 (+ b0 4)
        pop (m/lerp (aget kf-arr (+ b0 3)) (aget kf-arr (+ b1 3)) t)]
    (aset out 0 (m/lerp (aget kf-arr b0) (aget kf-arr b1) t))
    (aset out 1 (m/lerp (aget kf-arr (+ b0 1)) (aget kf-arr (+ b1 1)) t))
    (aset out 2 (m/lerp (aget kf-arr (+ b0 2)) (aget kf-arr (+ b1 2)) t))
    (aset out 3 (+ 0.06 (* cbrt-scale
                           (js/Math.cbrt (m/clamp pop 0.0 1500.0)))))))

(defn- write-seg! [^js pos idx x0 y0 z0 x1 y1 z1]
  (aset pos idx x0) (aset pos (+ idx 1) y0) (aset pos (+ idx 2) z0)
  (aset pos (+ idx 3) x1) (aset pos (+ idx 4) y1) (aset pos (+ idx 5) z1))

(defn- write-trail-country! [^js kf-arr ^js pos-arr i year x y z]
  (let [bkf (* i kf-stride) bp (* i 30)]
    (dotimes [k 5]
      (let [y0 (nth data/keyframe-years k) y1 (nth data/keyframe-years (inc k))
            k0 (+ bkf (* k 4)) k1 (+ k0 4) pidx (+ bp (* k 6))]
        (cond
          (<= year y0) (write-seg! pos-arr pidx x y z x y z)
          (>= year y1) (write-seg! pos-arr pidx (aget kf-arr k0)
                                   (aget kf-arr (+ k0 1)) (aget kf-arr (+ k0 2))
                                   (aget kf-arr k1) (aget kf-arr (+ k1 1))
                                   (aget kf-arr (+ k1 2)))
          :else (write-seg! pos-arr pidx (aget kf-arr k0)
                            (aget kf-arr (+ k0 1)) (aget kf-arr (+ k0 2))
                            x y z))))))

(defn- apply-country-meshes! [mrefs srefs drefs mark i x y z sz]
  (let [h (max 0.04 (- y data/floor-y)) my (+ data/floor-y (* 0.5 h))]
    (when-let [m (.-current (nth mrefs i))]
      (if (= mark :bar)
        (let [w (* 1.35 sz)]
          (r3f/set-position! m x my z) (r3f/set-scale! m w h w))
        (do (r3f/set-position! m x y z)
            (r3f/set-scale! m (if (= mark :pin) (* 0.85 sz) sz)))))
    (when-let [st (.-current (nth srefs i))]
      (r3f/set-position! st x my z) (r3f/set-scale! st 1.0 h 1.0))
    (when-let [dt (.-current (nth drefs i))]
      (r3f/set-position! dt x -1.795 z)
      (r3f/set-scale! dt (* 0.65 sz) 1.0 (* 0.65 sz)))))

(defn- apply-viz-frame!
  [{:keys [n kf-arr scratch-out mark-refs stem-refs dot-refs trail show-trails?
           mark year-canvas year-tex drawn-yr-ref z-encoding region-filter]}
   year]
  (dotimes [i n]
    (sample-kf! kf-arr i year scratch-out)
    (let [x (aget scratch-out 0) y (aget scratch-out 1)
          z (aget scratch-out 2) sz (aget scratch-out 3)]
      (apply-country-meshes! mark-refs stem-refs dot-refs mark i x y z sz)
      (when show-trails?
        (write-trail-country! kf-arr (:pos-arr trail) i year x y z))))
  (when show-trails? (j/assoc! (:pos-attr trail) :needsUpdate true))
  (let [yi (js/Math.round (double year))]
    (when (not= yi (.-current drawn-yr-ref))
      (set! (.-current drawn-yr-ref) yi)
      (draw-year-banner! year-canvas year-tex yi z-encoding region-filter))))

(defn- stage-lights []
  (hiccup/normalize-r3f-tree
   [:<> [:ambient-light {:intensity 0.65}]
    [:directional-light {:position [6 9 7] :intensity 1.6 :cast-shadow true
                         "shadow-mapSize-width" 1024 "shadow-bias" -0.0005
                         "shadow-mapSize-height" 1024}]
    [:point-light {:position [-5 4 -4] :intensity 1.1 :decay 0
                   :color "#38bdf8"}]]))

(defn- axis-rod [p r l c]
  [:mesh {:position p :rotation r}
   [:cylinder-geometry {:args [0.015 0.015 l 8]}]
   [:mesh-basic-material {:color c}]])

(defn- tex-plane [p r a tx]
  [:mesh {:position p :rotation r} [:plane-geometry {:args a}]
   [:mesh-basic-material {:map tx :transparent true :depth-write false}]])

(defn- stage-axes-and-floor [x-tex y-tex z-tex year-tex]
  (hiccup/normalize-r3f-tree
   [:<>
    [:mesh {:rotation [(- m/half-pi) 0 0] :position [0 -1.808 0]
            :receive-shadow true}
     [:plane-geometry {:args [7.8 5.8]}]
     [:mesh-standard-material {:color "#0b1220" :roughness 0.92}]]
    [:grid-helper {:args [7.6 14 "#334155" "#1e293b"] :position [0 -1.8 0]}]
    (axis-rod [0 -1.8 2.35] [0 0 m/half-pi] 5.8 "#38bdf8")
    (axis-rod [-2.95 0.1 -2.35] [0 0 0] 3.8 "#34d399")
    (axis-rod [-2.95 -1.8 0] [m/half-pi 0 0] 4.6 "#f472b6")
    (tex-plane [0 -1.65 2.74] [-1.25 0 0] [5.6 0.84] x-tex)
    (tex-plane [-3.42 0.1 -2.35] [0 0 0] [1.1 3.9] y-tex)
    [:group {:position [-3.38 -1.65 0] :rotation [0 m/half-pi 0]}
     (tex-plane [0 0 0] [-1.25 0 0] [4.6 0.84] z-tex)]
    (tex-plane [0 2.02 -2.42] [0 0 0] [3.4 1.05] year-tex)]))

(defn- mark-mesh-node [id mark col hi? mref ev]
  [:mesh {:ref mref :cast-shadow true :receive-shadow true
          :on-click (fn [^js e] (.stopPropagation e) ((:on-pin ev) id))
          :on-pointer-over (fn [^js e] (.stopPropagation e)
                             ((:on-hover ev) id))
          :on-pointer-out (fn [^js e] (.stopPropagation e) ((:on-out ev) id))}
   (if (= mark :bar) [:box-geometry {:args [1 1 1]}]
       [:sphere-geometry {:args [1 20 14]}])
   [:mesh-standard-material {:color col :emissive col :roughness 0.28
                             :emissive-intensity (if hi? 0.85 0.25)
                             :metalness 0.18}]])

(defn- country-mark-node [country mark stem? mref sref dref ev]
  (let [id (:country/id country)
        col (get data/region-palette (:country/region country))]
    ^{:key (str "c-" (name id) "-" (name mark))}
    [:group (mark-mesh-node id mark col (= id (:active-id ev)) mref ev)
     (when stem?
       [:<> [:mesh {:ref sref} [:cylinder-geometry {:args [0.015 0.015 1 8]}]
             [:mesh-basic-material
              {:color col :transparent true :opacity 0.45}]]
        [:mesh {:ref dref} [:cylinder-geometry {:args [1 1 0.01 14]}]
         [:mesh-basic-material {:color col :transparent true
                                :opacity 0.55}]]])]))

(defn- tip-card-body [row col pinned?]
  (let [pop (:pop-m row)
        pop-s (if (>= pop 1000.0) (str (.toFixed (/ pop 1000.0) 2) "B")
                  (str (.toFixed (double pop) 1) "M"))]
    [:div.viz3d-tooltip {:style {:border-top (str "3px solid " col)}}
     [:div.viz3d-tooltip-header
      [:span.viz3d-tooltip-title (:country/name row)]
      [:span.viz3d-tooltip-region {:style {:color col}}
       (str (name (:country/region row)) (when pinned? " · pinned"))]]
     [:dl.viz3d-tooltip-stats
      [:dt "Year"] [:dd (js/Math.round (:year row))]
      [:dt "GDP"] [:dd (str "$" (js/Math.round (:gdp-per-cap row)))]
      [:dt "Life"] [:dd (str (.toFixed (:life-exp row) 1) " yrs")]
      [:dt "Fert"] [:dd (.toFixed (:fertility row) 2)]
      [:dt "Pop"] [:dd pop-s]]]))

(defn- country-tooltip [country spec year pinned?]
  (let [row (data/interpolate-country country year)
        mk (first (:vl/marks (vl/compile-spec (:viz/grammar spec) [row])))
        [mx my mz] (:mark/position mk)
        off (if (= (:viz/mark spec) :bar) 0.46 (+ (:mark/size mk) 0.42))]
    [r3f/html {:position [mx (+ my off) mz] :center true :z-index-range [20 1]
               :pointer-events "none" :style {:pointer-events "none"}}
     (r/as-element (tip-card-body row (:mark/color mk) pinned?))]))

(defn- use-viz-resources [spec]
  (let [rf (:viz/region-filter spec) zenc (:viz/z-encoding spec)
        countries (react/useMemo #(data/filter-countries rf) #js [rf])
        kf-arr (react/useMemo #(build-kf-buffer countries spec) #js [rf zenc])
        trail (react/useMemo #(build-trail-geom countries) #js [rf zenc])
        axes (:viz/axes spec)
        x-tex (react/useMemo #(draw-h-axis-tex (:x axes) "#38bdf8" false)
                             #js [])
        y-tex (react/useMemo #(draw-y-axis-tex (:y axes)) #js [])
        z-tex (react/useMemo #(draw-h-axis-tex (:z axes) "#f472b6" true)
                             #js [zenc])
        [yr-can yr-tex] (react/useMemo #(make-canvas-tex 512 160) #js [])]
    (r3f/use-dispose! (:geom trail)) (r3f/use-dispose! x-tex)
    (r3f/use-dispose! y-tex) (r3f/use-dispose! z-tex) (r3f/use-dispose! yr-tex)
    {:countries countries :n (count countries) :kf-arr kf-arr :trail trail
     :x-tex x-tex :y-tex y-tex :z-tex z-tex
     :year-canvas yr-can :year-tex yr-tex}))

(defn- use-year-snap! [ctx refs spec]
  (react/useEffect
   #(do (set! (.-current (:year-ref refs)) (double (:viz/year spec)))
        (set! (.-current (:drawn-yr-ref refs)) nil)
        (apply-viz-frame! ctx (:viz/year spec)) js/undefined)
   #js [(:viz/year spec) (:viz/auto-play? spec)]))

(defn- use-viz-sync! [ctx refs spec paused? active-id set-anim-yr!]
  (let [tip-yr-ref (react/useRef nil)]
    (use-year-snap! ctx refs spec)
    (react/useEffect
     #(let [yr (if (:viz/auto-play? spec)
                 (.-current (:year-ref refs)) (:viz/year spec))]
        (set! (.-current (:drawn-yr-ref refs)) nil)
        (apply-viz-frame! ctx yr) js/undefined)
     #js [(:viz/mark spec) (:viz/z-encoding spec) (:viz/region-filter spec)
          (:viz/show-trails? spec) (:viz/show-stems? spec)])
    (r3f-lib/useFrame
     (fn [_ d]
       (when (and (:viz/auto-play? spec) (not paused?))
         (let [nxt (+ (.-current (:year-ref refs))
                      (* (m/clamp d 0.0 0.05) (:viz/play-speed spec) 4.5))
               yr (if (> nxt 2024.0) 1952.0 nxt) yi (js/Math.round yr)]
           (set! (.-current (:year-ref refs)) yr) (apply-viz-frame! ctx yr)
           (when (and active-id (not= yi (.-current tip-yr-ref)))
             (set! (.-current tip-yr-ref) yi) (set-anim-yr! yi))))) 0)))

(defn- use-viz-refs [n]
  (let [mk (fn [] (mapv (fn [_] (react/createRef)) (range n)))]
    {:year-ref (react/useRef 1988.0) :drawn-yr-ref (react/useRef nil)
     :scratch-out (react/useMemo #(js/Float32Array. 4) #js [])
     :mark-refs (react/useMemo mk #js [n])
     :stem-refs (react/useMemo mk #js [n])
     :dot-refs (react/useMemo mk #js [n])}))

(defn- render-marks [countries mark stem? refs ev]
  (hiccup/normalize-r3f-tree
   (into [:group]
         (map-indexed
          #(country-mark-node %2 mark stem? (nth (:mark-refs refs) %1)
                              (nth (:stem-refs refs) %1)
                              (nth (:dot-refs refs) %1) ev) countries))))

(defn- render-rig-tree [res refs spec active-c anim-yr ev]
  (let [mark (:viz/mark spec)
        stem? (and (not= mark :bar) (or (:viz/show-stems? spec) (= mark :pin)))
        yr (if (:viz/auto-play? spec) anim-yr (:viz/year spec))]
    [:group
     (stage-axes-and-floor (:x-tex res) (:y-tex res) (:z-tex res)
                           (:year-tex res))
     (when (:viz/show-trails? spec)
       [:lineSegments {:geometry (get-in res [:trail :geom])
                       :frustum-culled false}
        [:lineBasicMaterial {:vertex-colors true :transparent true
                            :opacity 0.55}]])
     (render-marks (:countries res) mark stem? refs ev)
     (when active-c
       (country-tooltip active-c spec yr (boolean (:pinned? ev))))]))

(defn- viz-rig [{:keys [spec paused?]}]
  (let [res (use-viz-resources spec) refs (use-viz-refs (:n res))
        [hov set-hov!] (react/useState nil) [pin set-pin!] (react/useState nil)
        [anim-yr set-anim-yr!] (react/useState (:viz/year spec))
        active-id (or pin hov)
        active-c (first (filter #(= (:country/id %) active-id)
                                (:countries res)))
        ctx (merge res refs
                   {:mark (:viz/mark spec) :z-encoding (:viz/z-encoding spec)
                    :region-filter (:viz/region-filter spec)
                    :show-trails? (:viz/show-trails? spec)})]
    (use-viz-sync! ctx refs spec paused? active-id set-anim-yr!)
    (render-rig-tree
     res refs spec active-c anim-yr
     {:active-id active-id :pinned? (boolean pin) :on-hover set-hov!
      :on-out (fn [id] (set-hov! #(when (not= % id) %)))
      :on-pin (fn [id] (set-pin! #(if (= % id) nil id)))})))

(defn scene
  "R3F scene component for Lesson 11: Vega-Lite-3D & Animated Gapminder."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)]
    [:group (stage-lights) [:f> viz-rig {:spec spec :paused? paused?}]]))
