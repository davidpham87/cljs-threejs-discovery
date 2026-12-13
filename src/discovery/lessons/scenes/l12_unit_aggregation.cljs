(ns discovery.lessons.scenes.l12-unit-aggregation
  "Lesson 12 R3F scene: Single-draw-call InstancedMesh stacked unit tokens
   (Disc, Square, Octagon) morphing smoothly between Grid (Col x Row) and
   size-ranked concentric Radial facets with zero-alloc useFrame updates."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [applied-science.js-interop :as j]
            [clojure.string :as str]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l12-unit-aggregation :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [reagent.core :as r]))

(def ^:private stride 4)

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

(defn- hud-subtitle
  [spec]
  (let [mode (:agg/resolved-layout spec)
        mode-s (str (str/upper-case (name mode))
                    (when (= (:agg/layout-mode spec) :auto)
                      (if (= mode :radial) " · AUTO (>120)" " · AUTO")))
        tot (.toFixed (double (:agg/grand-total spec)) 1)
        unit (if (= (:agg/metric spec) :count) "units" "MWh")]
    (str mode-s " · " (get-in spec [:agg/shape-spec :shape/label])
         " · Σ " tot " " unit " (" (count (:agg/tokens spec)) " obs)")))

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
                "600 22px ui-monospace, monospace" "center")
    (draw-legend-swatches! ctx (:agg/color-legend spec))
    (j/assoc! tex :needsUpdate true)))

(defn- draw-axis-banner!
  [^js canvas ^js tex headers title coord-key color flip?]
  (let [^js ctx (.getContext canvas "2d")]
    (.clearRect ctx 0 0 768 96)
    (j/assoc! ctx :textBaseline "middle")
    (doseq [h headers]
      (let [v (double (get h coord-key 0.0))
            frac (/ (if flip? (- 2.9 v) (+ 2.9 v)) 5.8)]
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
      (aset targ-buf (+ b 3) (:token/height tok)))))

(defn- copy-buf!
  [^js src ^js dst n]
  (dotimes [i (* n stride)]
    (aset dst i (aget src i))))

(defn- apply-matrices!
  [^js inst ^js dummy-obj ^js curr-buf n yaw active-id]
  (dotimes [i n]
    (let [b (* i stride)
          sxz (if (= i active-id) 1.18 1.0)]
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
  (let [lam 11.0]
    (loop [i 0 max-diff 0.0]
      (if (>= i (* n stride))
        max-diff
        (let [cur (aget curr-buf i)
              tgt (aget targ-buf i)
              nxt (m/damp cur tgt lam dt)
              d (js/Math.abs (- tgt nxt))]
          (aset curr-buf i nxt)
          (recur (inc i) (max max-diff d)))))))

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
      {:ref (:inst-ref refs)
       :args [nil nil data/max-observations]
       :cast-shadow true :receive-shadow true :frustum-culled false
       :on-pointer-move #(when-let [id (pick-instance-id n %)] (on-hover id))
       :on-pointer-out (fn [^js e] (.stopPropagation e) (on-out))
       :on-click #(when-let [id (pick-instance-id n %)] (on-pin id))}
      (unit-shape-geometry shape)
      [:mesh-standard-material {:roughness 0.28 :metalness 0.20}]])))

(defn- grid-pad-mesh
  [c]
  (let [occ? (pos? (:cell/count c))]
    ^{:key (name (:cell/id c))}
    [:mesh {:position [(:cell/x c) 0.04 (:cell/z c)] :receive-shadow true}
     [:box-geometry {:args [1.18 0.08 1.18]}]
     [:mesh-standard-material
      {:color (if occ? "#162238" "#0c1322")
       :roughness 0.85 :metalness 0.15
       :transparent (not occ?) :opacity (if occ? 1.0 0.55)}]]))

(defn- radial-pad-mesh
  [c]
  (let [inner? (zero? (:cell/ring c))]
    ^{:key (name (:cell/id c))}
    [:mesh {:position [(:cell/x c) 0.04 (:cell/z c)] :receive-shadow true}
     [:cylinder-geometry {:args [0.46 0.50 0.08 24]}]
     [:mesh-standard-material
      {:color (if inner? "#1e293b" "#162238")
       :roughness 0.72 :metalness 0.25}]]))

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
  [{:keys [spec]}]
  (let [radial? (= (:agg/resolved-layout spec) :radial)]
    (hiccup/normalize-r3f-tree
     [:group
      (if radial?
        (into [:<>]
              (concat (keep radial-ring-mesh (:agg/radial-rings spec))
                      (map radial-pad-mesh (:agg/cells spec))))
        (into [:<>] (map grid-pad-mesh (:agg/cells spec))))])))

(defn- grid-axis-planes
  [col-tex row-tex]
  [:<>
   [:mesh {:position [0 0.06 3.18] :rotation [-1.15 0 0]}
    [:plane-geometry {:args [5.8 0.725]}]
    [:mesh-basic-material
     {:map col-tex :transparent true :depth-write false}]]
   [:group {:position [-3.22 0.06 0] :rotation [0 m/half-pi 0]}
    [:mesh {:rotation [-1.15 0 0]}
     [:plane-geometry {:args [5.8 0.725]}]
     [:mesh-basic-material
      {:map row-tex :transparent true :depth-write false}]]]])

(defn- use-hud-textures
  []
  (let [[hc ht] (react/useMemo #(make-canvas-tex 640 176) #js [])
        [cc ct] (react/useMemo #(make-canvas-tex 768 96) #js [])
        [rc rt] (react/useMemo #(make-canvas-tex 768 96) #js [])]
    (r3f/use-dispose! ht)
    (r3f/use-dispose! ct)
    (r3f/use-dispose! rt)
    {:hc hc :ht ht :cc cc :ct ct :rc rc :rt rt}))

(defn- stage-hud-and-headers
  [{:keys [spec]}]
  (let [{:keys [hc ht cc ct rc rt]} (use-hud-textures)]
    (react/useEffect
     #(do (draw-hud-banner! hc ht spec)
          (draw-axis-banner! cc ct (:agg/col-headers spec)
                             (:agg/col-label spec) :header/x "#38bdf8" false)
          (draw-axis-banner! rc rt (:agg/row-headers spec)
                             (:agg/row-label spec) :header/z "#f472b6" true)
          js/undefined)
     #js [spec])
    (hiccup/normalize-r3f-tree
     [:<>
      [:mesh {:position [-2.35 3.40 -3.25] :rotation [0.16 0.56 0]}
       [:plane-geometry {:args [4.0 1.10]}]
       [:mesh-basic-material
        {:map ht :transparent true :depth-write false}]]
      (when (= (:agg/resolved-layout spec) :grid)
        (grid-axis-planes ct rt))])))

(defn- tooltip-body
  [{:token/keys [weight color-val color cell-id cell-total
                 stack-idx stack-count datum]} spec pinned?]
  (let [unit (if (= (:agg/metric spec) :count) "unit" "MWh")
        facet-s (str/replace (name cell-id) "--" " x ")]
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
      [:dt "Stack Slot"] [:dd (str (inc stack-idx) " / " stack-count)]]]))

(defn- token-tooltip
  [{:keys [tok spec pinned?]}]
  (when tok
    (let [{:token/keys [x y z height]} tok]
      [r3f/html {:position [x (+ y (* 0.5 height) 0.45) z] :center true
                 :z-index-range [20 1] :pointer-events "none"
                 :style {:pointer-events "none"}}
       (r/as-element (tooltip-body tok spec pinned?))])))

(defn- stage-lights-and-floor
  []
  (hiccup/normalize-r3f-tree
   [:<>
    [:ambient-light {:intensity 0.65}]
    [:directional-light {:position [6 9 6] :intensity 1.7 :cast-shadow true
                         "shadow-mapSize-width" 1024
                         "shadow-mapSize-height" 1024
                         "shadow-bias" -0.0005}]
    [:point-light {:position [-5 4.2 3.5] :intensity 1.25 :decay 0
                   :color "#38bdf8"}]
    [:point-light {:position [4.5 3.2 -4.5] :intensity 1.15 :decay 0
                   :color "#a78bfa"}]
    [:mesh {:rotation [(- m/half-pi) 0 0] :position [0 -0.008 0]
            :receive-shadow true}
     [:plane-geometry {:args [8.8 8.8]}]
     [:mesh-standard-material {:color "#0b1220" :roughness 0.92}]]
    [:grid-helper {:args [8.6 16 "#334155" "#1e293b"]
                   :position [0 -0.002 0]}]]))

(defn- aggregation-rig
  [{:keys [spec paused?]}]
  (let [[hov set-hov!] (react/useState nil)
        [pin set-pin!] (react/useState nil)
        tokens (:agg/tokens spec)
        active-id (let [cand (or pin hov)]
                    (when (and (number? cand) (< cand (count tokens))) cand))
        active-tok (when (some? active-id) (nth tokens active-id nil))]
    [:group
     [:f> facet-pedestals {:spec spec}]
     [:f> stage-hud-and-headers {:spec spec}]
     [:f> unit-token-instanced-field
      {:spec spec :paused? paused? :active-id active-id
       :on-hover set-hov!
       :on-out #(set-hov! nil)
       :on-pin (fn [id] (set-pin! #(if (= % id) nil id)))}]
     (when active-tok
       [token-tooltip {:tok active-tok :spec spec :pinned? (some? pin)}])]))

(defn scene
  "R3F scene component for Lesson 12: Unit Aggregation & Adaptive Facets."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)]
    [:group
     (stage-lights-and-floor)
     [:f> aggregation-rig {:spec spec :paused? paused?}]]))
