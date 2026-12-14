(ns discovery.lessons.scenes.stat-distributions
  "Lesson 12 R3F scene: Statistical Distributions rendered with ExtrudeGeometry
   KDE ridges, damped single-draw-call InstancedMesh histograms, 3D Tukey
   box-and-whisker plots, raw floor rug ticks, and interactive tooltips."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [applied-science.js-interop :as j]
            [discovery.distributions :as dist]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.stat-distributions :as data]
            [discovery.lessons.scenes.stat-geom :as geom]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [reagent.core :as r]))

(def ^:private hist-cap 160)
(def ^:private rug-cap 800)
(def ^:private stride 5)

(defn- stage-lights []
  (hiccup/normalize-r3f-tree
   [:<> [:ambient-light {:intensity 0.72}]
    [:directional-light {:position [5.5 8.5 6.5] :intensity 1.65
                         :cast-shadow true "shadow-mapSize-width" 1024
                         "shadow-mapSize-height" 1024 "shadow-bias" -0.0005}]
    [:point-light {:position [-5.0 4.5 -4.0] :intensity 1.1 :decay 0
                   :color "#38bdf8"}]]))

(defn- axis-rod [p r l c]
  [:mesh {:position p :rotation r}
   [:cylinder-geometry {:args [0.016 0.016 l 8]}]
   [:mesh-basic-material {:color c}]])

(defn- tex-plane [p r a tx]
  [:mesh {:position p :rotation r}
   [:plane-geometry {:args a}]
   [:mesh-basic-material {:map tx :transparent true :depth-write false}]])

(defn- stage-axes [x-tex y-tex hud-tex]
  (hiccup/normalize-r3f-tree
   [:<>
    [:mesh {:rotation [(- m/half-pi) 0 0]
            :position [0 (- dist/floor-y 0.022) 0] :receive-shadow true}
     [:plane-geometry {:args [9.0 6.4]}]
     [:mesh-standard-material {:color "#0b1220" :roughness 0.92}]]
    [:grid-helper {:args [8.4 16 "#334155" "#1e293b"]
                   :position [0 (- dist/floor-y 0.01) 0]}]
    (axis-rod [0 dist/floor-y 2.48] [0 0 m/half-pi] 6.8 "#38bdf8")
    (axis-rod [-3.35 (- dist/floor-y -1.3) -2.45] [0 0 0] 2.7 "#34d399")
    (axis-rod [-3.35 dist/floor-y 0] [m/half-pi 0 0] 5.0 "#f472b6")
    (tex-plane [0 (- dist/floor-y -0.02) 2.86] [-1.18 0 0] [6.2 0.84] x-tex)
    (tex-plane [-3.72 -0.05 -2.20] [0 0.42 0] [1.4 3.5] y-tex)
    (tex-plane [0 2.34 -2.72] [0 0 0] [4.5 1.15] hud-tex)]))

(defn- group-events
  [gidx ev]
  {:on-pointer-over (fn [^js e] (.stopPropagation e) ((:on-hover ev) gidx))
   :on-pointer-out (fn [^js e] (.stopPropagation e) ((:on-out ev)))
   :on-click (fn [^js e] (.stopPropagation e) ((:on-pin ev) gidx))})

(defn- ridge-group-node
  [grp gidx z rain? geoms crests ev]
  (let [col (:group/color grp) hi? (= gidx (:active-idx ev))
        op (cond hi? 0.96 rain? 0.78 :else 0.84)]
    ^{:key (str "kde-" (name (:group/id grp)))}
    (hiccup/normalize-r3f-tree
     [:group {:position [0 0 z]}
      [:mesh (merge {:geometry (nth geoms gidx)
                     :cast-shadow true :receive-shadow true}
                    (group-events gidx ev))
       [:mesh-standard-material {:color col :emissive col
                                 :emissive-intensity (if hi? 0.42 0.14)
                                 :roughness 0.36 :metalness 0.12
                                 :transparent true :opacity op}]]
      [:line-segments {:geometry (nth crests gidx)}
       [:line-basic-material {:color (if hi? "#f8fafc" col)}]]])))

(defn- write-hist-targets!
  [^js targ-buf groups]
  (let [bars (vec (for [[gi g] (map-indexed vector groups)
                        b (:group/bins g)]
                    [gi (:group/z g) b]))]
    (dotimes [i (min hist-cap (count bars))]
      (let [[_ z b] (nth bars i) base (* i stride)]
        (aset targ-buf base (:bin/wx b))
        (aset targ-buf (+ base 1) (:bin/wy b))
        (aset targ-buf (+ base 2) z)
        (aset targ-buf (+ base 3) (:bin/w b))
        (aset targ-buf (+ base 4) (:bin/h b))))
    bars))

(defn- apply-hist-matrices!
  [^js inst ^js dummy ^js curr-buf n depth active-idx bar-gids]
  (dotimes [i n]
    (let [b (* i stride)
          sxz (if (= (nth bar-gids i) active-idx) 1.08 1.0)]
      (r3f/apply-instance!
       inst i dummy (aget curr-buf b) (aget curr-buf (+ b 1))
       (aget curr-buf (+ b 2)) 0.0 0.0 0.0
       (* sxz (aget curr-buf (+ b 3))) (aget curr-buf (+ b 4))
       (* sxz depth))))
  (r3f/mark-instances-dirty! inst))

(defn- damp-hist-buf!
  [^js curr ^js targ n dt]
  (loop [i 0 diff 0.0]
    (if (>= i (* n stride))
      diff
      (let [c (aget curr i) t (aget targ i) nxt (m/damp c t 11.0 dt)]
        (aset curr i nxt)
        (recur (inc i) (max diff (js/Math.abs (- t nxt))))))))

(defn- use-hist-sync!
  [{:keys [inst-ref init?-ref settled?-ref curr-buf targ-buf dummy scol]}
   groups bars depth paused? active-idx bar-gids]
  (let [n (min hist-cap (count bars))]
    (react/useEffect
     (fn []
       (when (or paused? (not (j/get init?-ref :current)))
         (dotimes [i (* n stride)] (aset curr-buf i (aget targ-buf i)))
         (j/assoc! init?-ref :current true))
       (j/assoc! settled?-ref :current false)
       (when-let [^js inst (j/get inst-ref :current)]
         (j/assoc! inst :count n :boundingSphere nil)
         (dotimes [i n]
           (r3f/set-instance-hex-color!
            inst i scol (:group/color (nth groups (first (nth bars i))))))
         (r3f/mark-instance-colors-dirty! inst)
         (apply-hist-matrices! inst dummy curr-buf n depth active-idx bar-gids))
       js/undefined)
     #js [bars depth paused? active-idx])))

(defn- use-hist-frame!
  [{:keys [inst-ref settled?-ref curr-buf targ-buf dummy]}
   n depth paused? active-idx bar-gids]
  (r3f-lib/useFrame
   (fn [_ dt]
     (when (and (not paused?) (not (j/get settled?-ref :current)))
       (when-let [^js inst (j/get inst-ref :current)]
         (let [md (damp-hist-buf! curr-buf targ-buf n (min dt 0.05))]
           (apply-hist-matrices! inst dummy curr-buf n depth active-idx
                                 bar-gids)
           (when (< md 0.002) (j/assoc! settled?-ref :current true))))))))

(defn- use-hist-state
  []
  {:inst-ref (react/useRef nil)
   :init?-ref (react/useRef false)
   :settled?-ref (react/useRef false)
   :curr-buf (react/useMemo #(js/Float32Array. (* hist-cap stride)) #js [])
   :targ-buf (react/useMemo #(js/Float32Array. (* hist-cap stride)) #js [])
   :dummy (react/useMemo #(THREE/Object3D.) #js [])
   :scol (react/useMemo #(THREE/Color.) #js [])})

(defn- hist-events
  [gids ev]
  {:on-pointer-over (fn [^js e] (.stopPropagation e)
                      (when-let [gi (nth gids (.-instanceId e) nil)]
                        ((:on-hover ev) gi)))
   :on-pointer-out (fn [^js e] (.stopPropagation e) ((:on-out ev)))
   :on-click (fn [^js e] (.stopPropagation e)
               (when-let [gi (nth gids (.-instanceId e) nil)]
                 ((:on-pin ev) gi)))})

(defn- histogram-layer
  [groups lay paused? ev]
  (let [st (use-hist-state)
        depth (if (= :overlaid lay) 0.14 0.34)
        bars (react/useMemo #(write-hist-targets! (:targ-buf st) groups)
                            #js [groups])
        gids (react/useMemo #(mapv first bars) #js [bars])]
    (use-hist-sync! st groups bars depth paused? (:active-idx ev) gids)
    (use-hist-frame! st (min hist-cap (count bars)) depth paused?
                     (:active-idx ev) gids)
    (hiccup/normalize-r3f-tree
     [:instanced-mesh
      (merge {:ref (:inst-ref st) :args [nil nil hist-cap]
              :cast-shadow true :receive-shadow true}
             (hist-events gids ev))
      [:box-geometry {:args [1 1 1]}]
      [:mesh-standard-material {:color "#ffffff" :roughness 0.34
                                :metalness 0.14}]])))

(defn- whisker-and-caps
  [b box-y box-d col]
  (let [wspan (max 0.02 (- (:box/whi-wx b) (:box/wlo-wx b)))
        wcx (* 0.5 (+ (:box/whi-wx b) (:box/wlo-wx b)))]
    [:<>
     [:mesh {:position [wcx box-y 0] :rotation [0 0 m/half-pi]}
      [:cylinder-geometry {:args [0.018 0.018 wspan 10]}]
      [:mesh-standard-material {:color "#e2e8f0" :roughness 0.4}]]
     [:mesh {:position [(:box/wlo-wx b) box-y 0]}
      [:box-geometry {:args [0.028 (* 0.72 box-d) (* 0.72 box-d)]}]
      [:mesh-standard-material {:color col}]]
     [:mesh {:position [(:box/whi-wx b) box-y 0]}
      [:box-geometry {:args [0.028 (* 0.72 box-d) (* 0.72 box-d)]}]
      [:mesh-standard-material {:color col}]]]))

(defn- outlier-spheres
  [outliers box-y]
  (into [:<>]
        (map-indexed (fn [k ox]
                       ^{:key k}
                       [:mesh {:position [ox box-y 0]}
                        [:sphere-geometry {:args [0.055 12 10]}]
                        [:mesh-standard-material
                         {:color "#fb7185" :emissive "#f43f5e"
                          :emissive-intensity 0.45}]])
                     outliers)))

(defn- box-iqr-and-markers
  [b box-y box-d col hi? rain?]
  (let [bw (max 0.06 (- (:box/q3-wx b) (:box/q1-wx b)))
        bcx (* 0.5 (+ (:box/q3-wx b) (:box/q1-wx b)))]
    [:<>
     [:mesh {:position [bcx box-y 0] :cast-shadow true :receive-shadow true}
      [:box-geometry {:args [bw (* 0.85 box-d) box-d]}]
      [:mesh-standard-material {:color col :emissive col :transparent true
                                :emissive-intensity (if hi? 0.45 0.16)
                                :roughness 0.28 :opacity 0.92}]]
     [:mesh {:position [(:box/med-wx b) box-y 0]}
      [:box-geometry {:args [0.045 (* 0.96 box-d) (* 1.08 box-d)]}]
      [:mesh-standard-material {:color "#f8fafc" :emissive "#ffffff"
                                :emissive-intensity 0.35}]]
     [:mesh {:position [(:box/mean-wx b) box-y (* 0.62 box-d)]}
      [:octahedron-geometry {:args [(if rain? 0.065 0.085) 0]}]
      [:mesh-standard-material {:color "#fde047" :emissive "#facc15"
                                :emissive-intensity 0.55}]]]))

(defn- tukey-boxplot-group
  [grp gidx z rain? ev]
  (let [b (:group/box3d grp) col (:group/color grp)
        hi? (= gidx (:active-idx ev))
        box-y (if rain? (+ dist/floor-y 0.24) (+ dist/floor-y 0.55))
        box-d (if rain? 0.22 0.42)]
    ^{:key (str "box-" (name (:group/id grp)))}
    (hiccup/normalize-r3f-tree
     [:group (merge {:position [0 0 z]} (group-events gidx ev))
      (whisker-and-caps b box-y box-d col)
      (box-iqr-and-markers b box-y box-d col hi? rain?)
      (outlier-spheres (:box/outliers-wx b) box-y)])))

(defn- use-rug-sync!
  [inst-ref dummy scol items]
  (let [n (min rug-cap (count items))]
    (react/useEffect
     (fn []
       (when-let [^js inst (j/get inst-ref :current)]
         (j/assoc! inst :count n :boundingSphere nil)
         (dotimes [i n]
           (let [[wx z col] (nth items i)]
             (r3f/apply-instance! inst i dummy wx (+ dist/floor-y 0.025) z
                                  0.0 0.0 0.0 1.0 1.0 1.0)
             (r3f/set-instance-hex-color! inst i scol col)))
         (r3f/mark-instances-dirty! inst)
         (r3f/mark-instance-colors-dirty! inst))
       js/undefined)
     #js [items])))

(defn- rug-points-layer
  [groups z-off]
  (let [inst-ref (react/useRef nil)
        dummy (react/useMemo #(THREE/Object3D.) #js [])
        scol (react/useMemo #(THREE/Color.) #js [])
        items (react/useMemo
               #(vec (for [g groups wx (:group/rug-wx g)]
                       [wx (+ (:group/z g) z-off) (:group/color g)]))
               #js [groups z-off])]
    (use-rug-sync! inst-ref dummy scol items)
    (hiccup/normalize-r3f-tree
     [:instanced-mesh {:ref inst-ref :args [nil nil rug-cap]}
      [:cylinder-geometry {:args [0.026 0.026 0.018 10]}]
      [:mesh-standard-material {:color "#ffffff" :roughness 0.35}]])))

(defn- marker-pair
  [grp]
  (let [b (:group/box3d grp) z (:group/z grp)]
    ^{:key (str "mk-" (name (:group/id grp)))}
    (hiccup/normalize-r3f-tree
     [:group {:position [0 0 z]}
      [:mesh {:position [(:box/med-wx b) (+ dist/floor-y 0.32) 0.14]}
       [:box-geometry {:args [0.036 0.64 0.04]}]
       [:mesh-standard-material {:color "#f8fafc" :emissive "#ffffff"
                                 :emissive-intensity 0.35}]]
      [:mesh {:position [(:box/mean-wx b) (+ dist/floor-y 0.14) 0.16]}
       [:octahedron-geometry {:args [0.075 0]}]
       [:mesh-standard-material {:color "#fde047" :emissive "#facc15"
                                 :emissive-intensity 0.5}]]])))

(defn- fmt [v] (.toFixed (double (or v 0.0)) 1))

(defn- stat-tooltip-card
  [grp unit pinned?]
  (let [s (:group/summary grp) col (:group/color grp)]
    [:div.viz3d-tooltip {:style {:border-top (str "3px solid " col)}}
     [:div.viz3d-tooltip-header
      [:span.viz3d-tooltip-title (:group/label grp)]
      [:span.viz3d-tooltip-region {:style {:color col}}
       (str "n=" (:stat/n s) (when pinned? " · pinned"))]]
     [:dl.viz3d-tooltip-stats
      [:dt "5-Num"] [:dd (str (fmt (:stat/min s)) " / " (fmt (:stat/q1 s)) " / "
                              (fmt (:stat/median s)) " / " (fmt (:stat/q3 s))
                              " / " (fmt (:stat/max s)) " " unit)]
      [:dt "Mean / SD"] [:dd (str (fmt (:stat/mean s)) " ± "
                                  (fmt (:stat/sd s)) " " unit)]
      [:dt "IQR / Skew"] [:dd (str (fmt (:stat/iqr s)) " · skew "
                                   (.toFixed (:stat/skew s) 2))]
      [:dt "Outliers"] [:dd (str (count (:stat/outliers s)) " · bw="
                                 (.toFixed (:group/bandwidth grp) 2))]]]))

(defn- stat-tooltip
  [grp unit pinned?]
  (when grp
    (let [med-wx (:box/med-wx (:group/box3d grp))
          z (+ (:group/z grp) 0.25)]
      [r3f/html {:position [med-wx (+ dist/floor-y 1.75) z]
                 :center true :z-index-range [20 1]
                 :pointer-events "none" :style {:pointer-events "none"}}
       (r/as-element (stat-tooltip-card grp unit pinned?))])))

(defn- use-ridge-assets
  [groups pt lay]
  (let [rd (cond (= pt :raincloud) 0.16 (= lay :overlaid) 0.14 :else 0.28)
        gs (react/useMemo
            #(mapv (fn [g] (geom/build-ridge-geometry (:group/kde-points g) rd))
                   groups)
            #js [groups rd])
        cs (react/useMemo
            #(mapv (fn [g] (geom/build-crest-geometry
                            (:group/kde-points g) (+ 0.016 (* 0.5 rd))))
                   groups)
            #js [groups rd])]
    (geom/use-dispose-all! gs)
    (geom/use-dispose-all! cs)
    {:geoms gs :crests cs}))

(defn- use-hud-textures
  [spec pt]
  (let [[hc ht] (react/useMemo #(geom/make-canvas-tex 768 184) #js [])
        xt (react/useMemo #(geom/draw-x-axis-tex
                            (:dist/domain spec) (:stat/dataset-title spec))
                          #js [spec])
        yt (react/useMemo #(geom/draw-y-axis-tex pt (:dist/max-density spec))
                          #js [pt (:dist/max-density spec)])]
    (r3f/use-dispose! ht)
    (r3f/use-dispose! xt)
    (r3f/use-dispose! yt)
    (react/useEffect #(do (geom/draw-hud-banner! hc ht spec) js/undefined)
                     #js [spec])
    {:hud-tex ht :x-tex xt :y-tex yt}))

(defn- ridge-layer
  [groups pt {:keys [geoms crests]} ev]
  (let [rain? (= pt :raincloud)]
    (into [:<>]
          (map-indexed
           (fn [i g]
             (let [z (if rain? (- (:group/z g) 0.14) (:group/z g))]
               (ridge-group-node g i z rain? geoms crests ev)))
           groups))))

(defn- box-layer
  [groups pt ev]
  (let [rain? (= pt :raincloud)]
    (into [:<>]
          (map-indexed
           (fn [i g]
             (let [z (if rain? (+ (:group/z g) 0.20) (:group/z g))]
               (tukey-boxplot-group g i z rain? ev)))
           groups))))

(defn- stat-plot-nodes
  [spec pt lay groups assets paused? ev]
  [:<>
   (when (#{:density :raincloud} pt) (ridge-layer groups pt assets ev))
   (when (= pt :histogram) [:f> histogram-layer groups lay paused? ev])
   (when (#{:boxplot :raincloud} pt) (box-layer groups pt ev))
   (when (and (:stat/show-markers? spec) (#{:density :histogram} pt))
     (into [:<>] (mapv marker-pair groups)))
   (when (:stat/show-rug? spec)
     [:f> rug-points-layer groups (if (= pt :raincloud) 0.28 0.22)])])

(defn- stat-scene-inner
  [{:keys [params paused?]}]
  (let [spec (react/useMemo #(data/scene-spec params) #js [params])
        pt (:stat/plot-type spec) lay (:stat/layout-mode spec)
        groups (:dist/groups spec)
        [hover-idx set-hover!] (react/useState nil)
        [pinned-idx set-pinned!] (react/useState nil)
        ev {:active-idx (or hover-idx pinned-idx) :on-hover set-hover!
            :on-out (fn [] (set-hover! nil))
            :on-pin (fn [i] (set-pinned! #(if (= % i) nil i)))}
        ra (use-ridge-assets groups pt lay)
        tx (use-hud-textures spec pt)]
    (react/useEffect #(do (set-pinned! nil) (set-hover! nil) js/undefined)
                     #js [(:stat/dataset spec) (:stat/group-count spec)])
    [:<> [stage-lights]
     [stage-axes (:x-tex tx) (:y-tex tx) (:hud-tex tx)]
     (stat-plot-nodes spec pt lay groups ra paused? ev)
     (stat-tooltip (when-let [ai (:active-idx ev)] (nth groups ai nil))
                   (:stat/unit spec) (some? pinned-idx))]))

(defn scene
  "R3F scene component for Lesson 12: Statistical Distributions."
  [props]
  [:f> stat-scene-inner props])
