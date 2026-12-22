(ns discovery.lessons.scenes.stat-stage
  "Stage pedestals, lighting, HUD banners, epoch rail, and 3D tooltips for
   Lesson 12 Statistical Distributions."
  (:require ["react" :as react]
            [discovery.distributions :as dist]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.scenes.stat-geom :as geom]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [reagent.core :as r]))

(def facet-accents
  ["#38bdf8" "#34d399" "#f59e0b" "#f472b6"])

(defn stage-lights
  "R3F three-point lighting rig for Lesson 12 stage and facet trays."
  []
  (hiccup/normalize-r3f-tree
   [:<> [:ambient-light {:intensity 0.74}]
    [:directional-light {:position [5.5 8.5 6.5] :intensity 1.65
                         :cast-shadow true "shadow-mapSize-width" 1024
                         "shadow-mapSize-height" 1024 "shadow-bias" -0.0005}]
    [:point-light {:position [-5.0 4.5 -4.0] :intensity 1.1 :decay 0
                   :color "#38bdf8"}]]))

(defn- axis-rod [p r l c]
  [:mesh {:position p :rotation r}
   [:cylinder-geometry {:args [0.015 0.015 l 8]}]
   [:mesh-basic-material {:color c}]])

(defn- tex-plane [p r a tx]
  [:mesh {:position p :rotation r}
   [:plane-geometry {:args a}]
   [:mesh-basic-material {:map tx :transparent true :depth-write false}]])

(defn- facet-tray
  [idx {:panel/keys [cx cz x-span z-span max-h]} hdr-tex]
  (let [accent (nth facet-accents (mod idx 4))
        fz (+ cz (* 0.5 z-span))
        back? (neg? cz)
        hp (if back?
             [cx (+ dist/floor-y max-h 0.22) (- cz (* 0.5 z-span) 0.02)]
             [cx (+ dist/floor-y 0.03) (+ fz 0.20)])
        hr (if back? [-0.15 0 0] [-0.90 0 0])]
    ^{:key (str "tray-" idx)}
    (hiccup/normalize-r3f-tree
     [:group {}
      [:mesh {:rotation [(- m/half-pi) 0 0] :receive-shadow true
              :position [cx (- dist/floor-y 0.014) cz]}
       [:plane-geometry {:args [(+ x-span 0.28) (+ z-span 0.24)]}]
       [:mesh-standard-material {:color "#0f172a" :roughness 0.88}]]
      (axis-rod [cx dist/floor-y (+ fz 0.06)] [0 0 m/half-pi] x-span "#38bdf8")
      (axis-rod [(- cx (* 0.5 x-span) 0.06) (+ dist/floor-y (* 0.5 max-h))
                 (- cz (* 0.5 z-span))] [0 0 0] max-h accent)
      (when hdr-tex (tex-plane hp hr [(* 0.62 x-span) 0.36] hdr-tex))])))

(defn- epoch-bar
  [hy hz prog-ref show?]
  (when show?
    [:group {:position [0 (- hy 0.72) hz]}
     [:mesh {} [:box-geometry {:args [3.8 0.14 0.05]}]
      [:mesh-basic-material {:color "#1e293b"}]]
     [:mesh {:ref prog-ref :position [0 0 0.02]}
      [:box-geometry {:args [3.72 0.10 0.06]}]
      [:mesh-basic-material {:color "#38bdf8"}]]]))

(defn- show-progress-rail?
  [spec]
  (or (:stat/animate-transition? spec)
      (pos? (:stat/epoch spec))
      (and (:stat/draw-mode spec)
           (not= :off (:stat/draw-mode spec)))))

(defn- stage-backdrop
  [spec {:keys [x-tex y-tex hud-tex]} prog-ref]
  (let [multi? (not= :none (:stat/facet-mode spec))
        hz (if multi? -2.85 -2.72)
        hy (if multi? 2.48 2.34)]
    (hiccup/normalize-r3f-tree
     [:<>
      [:mesh {:rotation [(- m/half-pi) 0 0] :receive-shadow true
              :position [0 (- dist/floor-y 0.025) 0]}
       [:plane-geometry {:args (if multi? [10.2 7.2] [9.0 6.4])}]
       [:mesh-standard-material {:color "#090f1d" :roughness 0.92}]]
      [:grid-helper {:args [(if multi? 9.6 8.4) 18 "#1e293b" "#151f32"]
                     :position [0 (- dist/floor-y 0.019) 0]}]
      (tex-plane [0 (- dist/floor-y -0.02) (if multi? 2.98 2.86)]
                 [-1.18 0 0] [6.0 0.80] x-tex)
      (tex-plane [(if multi? -4.05 -3.72) -0.10 (if multi? -1.45 -2.20)]
                 [0 0.42 0] [1.30 3.2] y-tex)
      (tex-plane [0 hy hz] [0 0 0] [4.6 1.15] hud-tex)
      (epoch-bar hy hz prog-ref (show-progress-rail? spec))])))

(defn stage-trays
  "Renders stage backdrop, epoch progress rail, and 1x1, 1x2, or 2x2 trays."
  [spec textures hdr-texs prog-ref]
  [:<>
   [stage-backdrop spec textures prog-ref]
   (if (= :none (:stat/facet-mode spec))
     (hiccup/normalize-r3f-tree
      [:<>
       (axis-rod [0 dist/floor-y 2.48] [0 0 m/half-pi] 6.8 "#38bdf8")
       (axis-rod [-3.35 (- dist/floor-y -1.3) -2.45] [0 0 0] 2.7 "#34d399")
       (axis-rod [-3.35 dist/floor-y 0] [m/half-pi 0 0] 5.0 "#f472b6")])
     (into [:<>]
           (map-indexed #(facet-tray %1 %2 (nth hdr-texs %1 nil))
                        (:stat/facets spec))))])

(defn- use-facet-hdrs
  [fts]
  (let [hs (react/useMemo
            #(if (> (count fts) 1)
               (vec (map-indexed
                     (fn [i f] (geom/draw-facet-header-tex
                                (:facet/label f) (nth facet-accents (mod i 4))))
                     fts))
               [])
            #js [fts])]
    (geom/use-dispose-all! hs)
    hs))

(defn use-hud-textures
  "Hook allocating & auto-disposing HUD, axis, and facet header CanvasTextures."
  [spec pt]
  (let [[hc ht] (react/useMemo #(geom/make-canvas-tex 768 184) #js [])
        xt (react/useMemo #(geom/draw-x-axis-tex
                            (:dist/domain spec) (:stat/dataset-title spec))
                          #js [spec])
        yt (react/useMemo #(geom/draw-y-axis-tex pt (:dist/max-density spec))
                          #js [pt (:dist/max-density spec)])
        htxs (use-facet-hdrs (:stat/facets spec))]
    (r3f/use-dispose! ht)
    (r3f/use-dispose! xt)
    (r3f/use-dispose! yt)
    (react/useEffect #(do (geom/draw-hud-banner! hc ht spec) js/undefined)
                     #js [spec])
    {:textures {:hud-tex ht :x-tex xt :y-tex yt} :hdr-texs htxs}))

(defn- fmt [v] (.toFixed (double (or v 0.0)) 1))

(defn- tooltip-count-label [s pinned?]
  (if (:stat/live? s)
    (str "LIVE n=" (:stat/n s) "/" (:stat/n-full s)
         (when pinned? " · pinned"))
    (str "n=" (:stat/n s) (when pinned? " · pinned"))))

(defn- stat-tooltip-card
  [grp facet-mode unit pinned? live-sum]
  (let [s (or live-sum (:group/summary grp)) col (:group/color grp)
        ttl (if (not= :none facet-mode)
              (str (:panel/label grp) " · " (:group/label grp))
              (:group/label grp))
        sk (.toFixed (double (or (:stat/skew s) 0.0)) 2)]
    [:div.viz3d-tooltip {:style {:border-top (str "3px solid " col)}}
     [:div.viz3d-tooltip-header
      [:span.viz3d-tooltip-title ttl]
      [:span.viz3d-tooltip-region {:style {:color col}}
       (tooltip-count-label s pinned?)]]
     [:dl.viz3d-tooltip-stats
      [:dt "5-Num"] [:dd (str (fmt (:stat/min s)) " / " (fmt (:stat/q1 s))
                              " / " (fmt (:stat/median s)) " / "
                              (fmt (:stat/q3 s)) " / " (fmt (:stat/max s))
                              " " unit)]
      [:dt "Mean / SD"] [:dd (str (fmt (:stat/mean s)) " ± "
                                  (fmt (:stat/sd s)) " " unit)]
      [:dt "IQR / Skew"] [:dd (str (fmt (:stat/iqr s)) " · skew " sk)]]]))

(defn stat-tooltip
  "Floating Html tooltip anchored above the hovered or pinned facet group."
  ([grp facet-mode unit pinned?]
   (stat-tooltip grp facet-mode unit pinned? nil))
  ([grp facet-mode unit pinned? live-sum]
   (when grp
     (let [med-wx (:box/med-wx (:group/box3d grp))
           z (+ (:group/z grp) 0.16)]
       [r3f/html {:position [med-wx (+ dist/floor-y 1.55) z]
                  :center true :z-index-range [20 1]
                  :pointer-events "none" :style {:pointer-events "none"}}
        (r/as-element
         (stat-tooltip-card grp facet-mode unit pinned? live-sum))]))))
