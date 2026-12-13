(ns discovery.lessons.scenes.l12-unit-aggregation
  "Lesson 12 R3F scene: Single-draw-call InstancedMesh stacked or radially
   clustered unit tokens plus GPU point-cloud mode for 4,000 & 1,000,000 points."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [applied-science.js-interop :as j]
            [clojure.string :as str]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l12-unit-aggregation :as data]
            [discovery.lessons.scenes.l12-point-cloud :as l12-pc]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [reagent.core :as r]))

(def ^:private stride 5)

(defn- make-canvas-tex
  [w h]
  (let [canvas (.createElement js/document "canvas")
        _ (j/assoc! canvas :width w :height h)
        tex (THREE/CanvasTexture. canvas)]
    (j/assoc! tex :colorSpace THREE/SRGBColorSpace :anisotropy 4)
    [canvas tex]))

(defn- draw-text!
  [^js ctx txt x y col font align]
  (j/assoc! ctx :fillStyle col :font font :textAlign align)
  (.fillText ctx txt x y))

(defn- draw-legend-swatches!
  [^js ctx legend]
  (let [n (max 1 (count legend))
        step (/ 580.0 n)]
    (doseq [[idx {:keys [label color]}] (map-indexed vector legend)]
      (let [x (+ 36.0 (* idx step))]
        (j/assoc! ctx :fillStyle color)
        (.fillRect ctx x 124 20 20)
        (draw-text! ctx label (+ x 28.0) 136 "#e2e8f0"
                    "600 20px system-ui, sans-serif" "left")))))

(defn- count-label
  [spec]
  (case (:agg/scale-tier spec)
    :mega-1m "1e6 pts"
    :dense-4k "4,000 pts"
    (str (count (:agg/tokens spec)) " obs")))

(defn- hud-subtitle
  [spec]
  (let [mode (:agg/resolved-layout spec)
        stk (if (= (:agg/stack-mode spec) :radial-cluster) "CLUSTER" "STACK")
        tot (long (:agg/grand-total spec))
        tot-s (if (> tot 999)
                (str (.toLocaleString tot))
                (.toFixed (double (:agg/grand-total spec)) 1))
        unit (if (= (:agg/metric spec) :count) "u" "MWh")]
    (str (str/upper-case (name mode)) " · " stk " · "
         (get-in spec [:agg/shape-spec :shape/label]) " · Σ "
         tot-s " " unit " (" (count-label spec) ")")))

(defn- draw-hud-banner!
  [^js canvas ^js tex spec]
  (let [^js ctx (.getContext canvas "2d")]
    (.clearRect ctx 0 0 640 176)
    (j/assoc! ctx :fillStyle "rgba(15, 23, 42, 0.84)")
    (.fillRect ctx 14 10 612 156)
    (j/assoc! ctx :strokeStyle "rgba(56, 189, 248, 0.42)" :lineWidth 2)
    (.strokeRect ctx 15 11 610 154)
    (j/assoc! ctx :textBaseline "middle")
    (draw-text! ctx "UNIT AGGREGATION STUDIO" 320 42 "#38bdf8"
                "700 24px system-ui, sans-serif" "center")
    (draw-text! ctx (hud-subtitle spec) 320 82 "#f8fafc"
                "600 20px ui-monospace, monospace" "center")
    (draw-legend-swatches! ctx (:agg/color-legend spec))
    (j/assoc! tex :needsUpdate true)))

(defn- draw-axis-banner!
  [^js canvas ^js tex headers title color flip? span]
  (let [^js ctx (.getContext canvas "2d")
        half (* 0.5 (double span))]
    (.clearRect ctx 0 0 768 96)
    (j/assoc! ctx :textBaseline "middle")
    (doseq [h headers]
      (let [v (double (or (:header/x h) (:header/z h) 0.0))
            frac (/ (if flip? (- half v) (+ half v)) span)]
        (draw-text! ctx (:header/label h) (* 768.0 frac) 30 "#e2e8f0"
                    "700 24px ui-monospace, monospace" "center")))
    (draw-text! ctx title 384 72 color
                "700 22px system-ui, sans-serif" "center")
    (j/assoc! tex :needsUpdate true)))

(defn- write-targets!
  [^js targ-buf tokens]
  (dotimes [i (count tokens)]
    (let [tok (nth tokens i)
          b (* i stride)]
      (aset targ-buf b (:token/x tok))
      (aset targ-buf (+ b 1) (:token/y tok))
      (aset targ-buf (+ b 2) (:token/z tok))
      (aset targ-buf (+ b 3) (:token/height tok))
      (aset targ-buf (+ b 4) (double (or (:token/footprint-scale tok) 1.0))))))

(defn- copy-buf!
  [^js src ^js dst n]
  (dotimes [i (* n stride)]
    (aset dst i (aget src i))))

(defn- apply-matrices!
  [^js inst ^js dummy-obj ^js curr-buf n yaw active-id]
  (dotimes [i n]
    (let [b (* i stride)
          s-fp (aget curr-buf (+ b 4))
          sxz (* s-fp (if (= i active-id) 1.18 1.0))]
      (r3f/apply-instance! inst i dummy-obj
                           (aget curr-buf b) (aget curr-buf (+ b 1))
                           (aget curr-buf (+ b 2)) 0.0 yaw 0.0
                           sxz (aget curr-buf (+ b 3)) sxz)))
  (r3f/mark-instances-dirty! inst))

(defn- paint-instance-colors!
  [^js inst ^js scratch-col tokens]
  (dotimes [i (count tokens)]
    (r3f/set-instance-hex-color! inst i scratch-col
                                 (:token/color (nth tokens i))))
  (r3f/mark-instance-colors-dirty! inst))

(defn- damp-tokens!
  [^js curr-buf ^js targ-buf n dt]
  (loop [i 0 max-diff 0.0]
    (if (>= i (* n stride))
      max-diff
      (let [cur (aget curr-buf i) tgt (aget targ-buf i)
            nxt (m/damp cur tgt 11.0 dt)
            d (js/Math.abs (- tgt nxt))]
        (aset curr-buf i nxt)
        (recur (inc i) (max max-diff d))))))

(defn- unit-shape-geometry
  [shape]
  (case shape
    :square [:box-geometry {:args [0.48 1.0 0.48]}]
    :octagon [:cylinder-geometry {:args [0.285 0.285 1.0 8]}]
    [:cylinder-geometry {:args [0.27 0.27 1.0 28]}]))

(defn- seed-new-slots!
  [^js targ-buf ^js curr-buf prev-n n]
  (when (> n prev-n)
    (loop [i (* prev-n stride)]
      (when (< i (* n stride))
        (aset curr-buf i (aget targ-buf i))
        (recur (inc i))))))

(defn- sync-instanced-targets!
  [{:keys [inst-ref curr-buf targ-buf init?-ref settled?-ref prev-n-ref
           dummy-obj scratch-col]}
   tokens yaw paused? active-id]
  (let [n (count tokens)]
    (write-targets! targ-buf tokens)
    (if (or paused? (not (j/get init?-ref :current)))
      (do (copy-buf! targ-buf curr-buf n)
          (j/assoc! init?-ref :current true))
      (seed-new-slots! targ-buf curr-buf (j/get prev-n-ref :current) n))
    (j/assoc! prev-n-ref :current n)
    (j/assoc! settled?-ref :current false)
    (when-let [^js inst (j/get inst-ref :current)]
      (j/assoc! inst :count n :boundingSphere nil)
      (paint-instance-colors! inst scratch-col tokens)
      (apply-matrices! inst dummy-obj curr-buf n yaw active-id))))

(defn- use-instanced-sync!
  [refs spec paused? active-id]
  (let [{:keys [inst-ref curr-buf dummy-obj]} refs
        tokens (:agg/tokens spec)
        shape (:agg/shape spec)
        yaw (get-in spec [:agg/shape-spec :shape/yaw] 0.0)
        n (count tokens)]
    (react/useEffect
     (fn []
       (sync-instanced-targets! refs tokens yaw paused? active-id)
       js/undefined)
     #js [tokens shape yaw paused?])
    (react/useEffect
     (fn []
       (when-let [^js inst (j/get inst-ref :current)]
         (apply-matrices! inst dummy-obj curr-buf n yaw active-id)
         (j/assoc! inst :boundingSphere nil))
       js/undefined)
     #js [active-id])))

(defn- use-instanced-frame!
  [refs spec paused? active-id]
  (let [{:keys [inst-ref curr-buf targ-buf settled?-ref dummy-obj]} refs
        n (count (:agg/tokens spec))
        yaw (get-in spec [:agg/shape-spec :shape/yaw] 0.0)]
    (r3f-lib/useFrame
     (fn [_ delta]
       (when (and (not paused?) (not (j/get settled?-ref :current)))
         (when-let [^js inst (j/get inst-ref :current)]
           (let [diff (damp-tokens! curr-buf targ-buf n
                                    (m/clamp delta 0.0 0.05))]
             (apply-matrices! inst dummy-obj curr-buf n yaw active-id)
             (when (< diff 1e-4)
               (copy-buf! targ-buf curr-buf n)
               (apply-matrices! inst dummy-obj curr-buf n yaw active-id)
               (j/assoc! inst :boundingSphere nil)
               (j/assoc! settled?-ref :current true))))))
     0)))

(defn- use-instanced-refs
  []
  {:inst-ref (react/useRef nil)
   :init?-ref (react/useRef false)
   :settled?-ref (react/useRef false)
   :prev-n-ref (react/useRef 0)
   :curr-buf (react/useMemo #(js/Float32Array. (* 180 stride)) #js [])
   :targ-buf (react/useMemo #(js/Float32Array. (* 180 stride)) #js [])
   :dummy-obj (react/useMemo #(THREE/Object3D.) #js [])
   :scratch-col (react/useMemo #(THREE/Color.) #js [])})

(defn- pick-instance-id
  [n ^js e]
  (.stopPropagation e)
  (let [idx (j/get e :instanceId)]
    (when (and (number? idx) (< idx n)) idx)))

(defn- unit-token-instanced-field
  [{:keys [spec paused? active-id on-hover on-out on-pin]}]
  (let [n (count (:agg/tokens spec))
        shape (:agg/shape spec)
        refs (use-instanced-refs)]
    (use-instanced-sync! refs spec paused? active-id)
    (use-instanced-frame! refs spec paused? active-id)
    (hiccup/normalize-r3f-tree
     ^{:key shape}
     [:instanced-mesh
      {:ref (:inst-ref refs) :args [nil nil data/max-observations]
       :cast-shadow true :receive-shadow true :frustum-culled false
       :on-pointer-move #(when-let [id (pick-instance-id n %)] (on-hover id))
       :on-pointer-out (fn [^js e] (.stopPropagation e) (on-out))
       :on-click #(when-let [id (pick-instance-id n %)] (on-pin id))}
      (unit-shape-geometry shape)
      [:mesh-standard-material {:roughness 0.28 :metalness 0.20}]])))

(defn- cluster-sub-ring
  [c cluster?]
  (when (and cluster? (pos? (:cell/count c)))
    [:mesh {:rotation [(- m/half-pi) 0 0]
            :position [(:cell/x c) 0.084 (:cell/z c)]}
     [:ring-geometry {:args [0.395 0.425 32]}]
     [:mesh-basic-material {:color "#38bdf8" :transparent true
                            :opacity 0.28 :side THREE/DoubleSide
                            :depth-write false}]]))

(defn- pad-interaction-props
  [c gpu? on-hover-cell on-out-cell on-pin-cell]
  (when (and gpu? (pos? (:cell/count c)))
    {:on-pointer-move (fn [^js e] (.stopPropagation e) (on-hover-cell c))
     :on-pointer-out (fn [^js e] (.stopPropagation e) (on-out-cell))
     :on-click (fn [^js e] (.stopPropagation e) (on-pin-cell c))}))

(defn- grid-pad-mesh
  [c cluster? gpu? handlers]
  (let [occ? (pos? (:cell/count c))
        w (if cluster? 1.44 1.18)]
    ^{:key (name (:cell/id c))}
    [:<>
     [:mesh (merge {:position [(:cell/x c) 0.04 (:cell/z c)] :receive-shadow true}
                   (pad-interaction-props c gpu? (:on-hover handlers)
                                          (:on-out handlers) (:on-pin handlers)))
      [:box-geometry {:args [w 0.08 w]}]
      [:mesh-standard-material
       {:color (if occ? "#162238" "#0c1322") :roughness 0.85 :metalness 0.15
        :transparent (not occ?) :opacity (if occ? 1.0 0.55)}]]
     (cluster-sub-ring c cluster?)]))

(defn- radial-pad-mesh
  [c cluster? gpu? handlers]
  (let [inner? (zero? (:cell/ring c))
        r-top (if cluster? 0.68 0.46)
        r-bot (if cluster? 0.72 0.50)]
    ^{:key (name (:cell/id c))}
    [:<>
     [:mesh (merge {:position [(:cell/x c) 0.04 (:cell/z c)] :receive-shadow true}
                   (pad-interaction-props c gpu? (:on-hover handlers)
                                          (:on-out handlers) (:on-pin handlers)))
      [:cylinder-geometry {:args [r-top r-bot 0.08 24]}]
      [:mesh-standard-material
       {:color (if inner? "#1e293b" "#162238") :roughness 0.72 :metalness 0.25}]]
     (cluster-sub-ring c cluster?)]))

(defn- radial-ring-mesh
  [{:ring/keys [index radius]}]
  (when (pos? radius)
    ^{:key (str "ring-" index)}
    [:mesh {:rotation [(- m/half-pi) 0 0] :position [0 0.008 0]}
     [:ring-geometry {:args [(- radius 0.025) (+ radius 0.025) 64]}]
     [:mesh-basic-material {:color (if (zero? index) "#38bdf8" "#a78bfa")
                            :transparent true :opacity 0.38
                            :side THREE/DoubleSide :depth-write false}]]))

(defn- facet-pedestals
  [{:keys [spec on-hover-cell on-out-cell on-pin-cell]}]
  (let [radial? (= (:agg/resolved-layout spec) :radial)
        cluster? (= (:agg/stack-mode spec) :radial-cluster)
        gpu? (= (:agg/render-mode spec) :gpu-points)
        hs {:on-hover on-hover-cell :on-out on-out-cell :on-pin on-pin-cell}]
    (hiccup/normalize-r3f-tree
     [:group
      (if radial?
        (into [:<>] (concat (keep radial-ring-mesh (:agg/radial-rings spec))
                            (map #(radial-pad-mesh % cluster? gpu? hs)
                                 (:agg/cells spec))))
        (into [:<>] (map #(grid-pad-mesh % cluster? gpu? hs)
                         (:agg/cells spec))))])))

(defn- grid-axis-planes
  [col-tex row-tex span]
  (let [edge (+ (* 0.5 span) 0.28)]
    [:<>
     [:mesh {:position [0 0.06 edge] :rotation [-1.15 0 0]}
      [:plane-geometry {:args [span 0.725]}]
      [:mesh-basic-material {:map col-tex :transparent true :depth-write false}]]
     [:group {:position [(- edge) 0.06 0] :rotation [0 m/half-pi 0]}
      [:mesh {:rotation [-1.15 0 0]}
       [:plane-geometry {:args [span 0.725]}]
       [:mesh-basic-material {:map row-tex :transparent true :depth-write false}]]]]))

(defn- use-hud-textures
  []
  (let [[hc ht] (react/useMemo #(make-canvas-tex 640 176) #js [])
        [cc ct] (react/useMemo #(make-canvas-tex 768 96) #js [])
        [rc rt] (react/useMemo #(make-canvas-tex 768 96) #js [])]
    (r3f/use-dispose! ht) (r3f/use-dispose! ct) (r3f/use-dispose! rt)
    {:hc hc :ht ht :cc cc :ct ct :rc rc :rt rt}))

(defn- stage-hud-and-headers
  [{:keys [spec]}]
  (let [{:keys [hc ht cc ct rc rt]} (use-hud-textures)
        cluster? (= (:agg/stack-mode spec) :radial-cluster)
        span (if cluster? 6.88 5.80)]
    (react/useEffect
     #(do (draw-hud-banner! hc ht spec)
          (draw-axis-banner! cc ct (:agg/col-headers spec)
                             (:agg/col-label spec) "#38bdf8" false span)
          (draw-axis-banner! rc rt (:agg/row-headers spec)
                             (:agg/row-label spec) "#f472b6" true span)
          js/undefined)
     #js [spec span])
    (hiccup/normalize-r3f-tree
     [:<>
      [:mesh {:position [-2.35 3.40 -3.25] :rotation [0.16 0.56 0]}
       [:plane-geometry {:args [4.0 1.10]}]
       [:mesh-basic-material {:map ht :transparent true :depth-write false}]]
      (when (= (:agg/resolved-layout spec) :grid)
        (grid-axis-planes ct rt span))])))

(defn- tooltip-body
  [{:token/keys [weight color-val color cell-id cell-total
                 stack-idx stack-count sub-rank datum]} spec pinned?]
  (let [unit (if (= (:agg/metric spec) :count) "unit" "MWh")
        facet-s (str/replace (name cell-id) "--" " x ")
        pos-lbl (if (= (:agg/stack-mode spec) :radial-cluster)
                  (if (zero? (or sub-rank 0)) "Center (Max)" (str "Radial #" sub-rank))
                  (str "Slot " (inc stack-idx) " / " stack-count))]
    [:div.viz3d-tooltip {:style {:border-top (str "3px solid " color)}}
     [:div.viz3d-tooltip-header
      [:span.viz3d-tooltip-title (:obs/label datum)]
      [:span.viz3d-tooltip-region {:style {:color color}}
       (str (name color-val) (when pinned? " · pinned"))]]
     [:dl.viz3d-tooltip-stats
      [:dt "Shape"] [:dd (get-in spec [:agg/shape-spec :shape/label])]
      [:dt "Facet"] [:dd facet-s]
      [:dt "Value"] [:dd (str (.toFixed (double weight) 2) " " unit)]
      [:dt "Cell Sum"] [:dd (str (.toFixed (double cell-total) 1) " " unit)]
      [:dt "Cluster"] [:dd pos-lbl]]]))

(defn- cell-tooltip-body
  [cell spec pinned?]
  (let [unit (if (= (:agg/metric spec) :count) "pts" "MWh")
        facet-s (str/replace (name (:cell/id cell)) "--" " x ")]
    [:div.viz3d-tooltip {:style {:border-top "3px solid #38bdf8"}}
     [:div.viz3d-tooltip-header
      [:span.viz3d-tooltip-title (str "Cell: " facet-s)]
      [:span.viz3d-tooltip-region {:style {:color "#38bdf8"}}
       (str (count-label spec) (when pinned? " · pinned"))]]
     [:dl.viz3d-tooltip-stats
      [:dt "Mode"] [:dd (name (:agg/stack-mode spec))]
      [:dt "Points"] [:dd (.toLocaleString (long (:cell/count cell)))]
      [:dt "Sum"] [:dd (str (.toLocaleString (js/Math.round (:cell/total cell))) " " unit)]]]))

(defn- html-tooltip
  [pos body]
  [r3f/html {:position pos :center true :z-index-range [20 1]
             :pointer-events "none" :style {:pointer-events "none"}}
   (r/as-element body)])

(defn- stage-lights-and-floor
  []
  (hiccup/normalize-r3f-tree
   [:<>
    [:ambient-light {:intensity 0.65}]
    [:directional-light {:position [6 9 6] :intensity 1.7 :cast-shadow true
                         "shadow-mapSize-width" 1024
                         "shadow-mapSize-height" 1024
                         "shadow-bias" -0.0005}]
    [:point-light {:position [-5 4.2 3.5] :intensity 1.25 :decay 0 :color "#38bdf8"}]
    [:point-light {:position [4.5 3.2 -4.5] :intensity 1.15 :decay 0 :color "#a78bfa"}]
    [:mesh {:rotation [(- m/half-pi) 0 0] :position [0 -0.008 0] :receive-shadow true}
     [:plane-geometry {:args [10.4 10.4]}]
     [:mesh-standard-material {:color "#0b1220" :roughness 0.92}]]
    [:grid-helper {:args [10.2 18 "#334155" "#1e293b"] :position [0 -0.002 0]}]]))

(defn- toggle-pin!
  [set-pin! key-fn val]
  (set-pin! #(when-not (= (key-fn %) (key-fn val)) val)))

(defn- rig-tooltips
  [atok pin acell pc spec]
  [:<>
   (when atok
     [html-tooltip
      [(:token/x atok)
       (+ (:token/y atok) (* 0.5 (:token/height atok)) 0.45)
       (:token/z atok)]
      (tooltip-body atok spec (some? pin))])
   (when acell
     [html-tooltip [(:cell/x acell) 1.65 (:cell/z acell)]
      (cell-tooltip-body acell spec (some? pc))])])

(defn- rig-field
  [spec paused? aid set-hov! set-pin!]
  (if (= (:agg/render-mode spec) :gpu-points)
    [l12-pc/point-cloud-field {:spec spec :paused? paused?}]
    [:f> unit-token-instanced-field
     {:spec spec :paused? paused? :active-id aid
      :on-hover set-hov! :on-out #(set-hov! nil)
      :on-pin (fn [id] (set-pin! #(if (= % id) nil id)))}]))

(defn- aggregation-rig
  [{:keys [spec paused?]}]
  (let [[hov set-hov!] (react/useState nil)
        [pin set-pin!] (react/useState nil)
        [hc set-hc!] (react/useState nil)
        [pc set-pc!] (react/useState nil)
        gpu? (= (:agg/render-mode spec) :gpu-points)
        tokens (:agg/tokens spec)
        aid (let [c (or pin hov)]
              (when (and (not gpu?) (number? c) (< c (count tokens))) c))]
    [:group
     [:f> facet-pedestals
      {:spec spec :on-hover-cell set-hc! :on-out-cell #(set-hc! nil)
       :on-pin-cell #(toggle-pin! set-pc! :cell/id %)}]
     [:f> stage-hud-and-headers {:spec spec}]
     (rig-field spec paused? aid set-hov! set-pin!)
     [rig-tooltips (when (some? aid) (nth tokens aid nil))
      pin (when gpu? (or pc hc)) pc spec]]))

(defn scene
  "R3F scene component for Lesson 12: Unit Aggregation & Adaptive Facets."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)]
    [:group
     (stage-lights-and-floor)
     [:f> aggregation-rig {:spec spec :paused? paused?}]]))
