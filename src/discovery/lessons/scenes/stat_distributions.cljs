(ns discovery.lessons.scenes.stat-distributions
  "Lesson 12 R3F scene: Statistical Distributions with 3D small-multiple
   faceting (:none, :cols, :grid) and zero-allocation 60fps keyframe morphing."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [applied-science.js-interop :as j]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.stat-distributions :as data]
            [discovery.lessons.scenes.stat-draw :as sdraw]
            [discovery.lessons.scenes.stat-geom :as geom]
            [discovery.lessons.scenes.stat-live :as slive]
            [discovery.lessons.scenes.stat-morph :as morph]
            [discovery.lessons.scenes.stat-stage :as stage]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- slot-events
  [s ev]
  {:on-pointer-over (fn [^js e] (.stopPropagation e) ((:on-hover ev) s))
   :on-pointer-out (fn [^js e] (.stopPropagation e) ((:on-out ev)))
   :on-click (fn [^js e] (.stopPropagation e) ((:on-pin ev) s))})

(defn- inst-events
  [div-by ev]
  {:on-pointer-over
   (fn [^js e] (.stopPropagation e)
     ((:on-hover ev) (quot (.-instanceId e) (max 1 div-by))))
   :on-pointer-out (fn [^js e] (.stopPropagation e) ((:on-out ev)))
   :on-click
   (fn [^js e] (.stopPropagation e)
     ((:on-pin ev) (quot (.-instanceId e) (max 1 div-by))))})

(defn- ridge-slot
  [st cols active-slot rain? ev s]
  (let [col (nth cols s "#38bdf8")
        hi? (= s active-slot)
        op (cond hi? 0.96 rain? 0.78 :else 0.84)]
    ^{:key (str "mr-" s)}
    (hiccup/normalize-r3f-tree
     [:group {}
      [:mesh (merge {:geometry (nth (:ridge-geoms st) s)
                     :cast-shadow true :receive-shadow true}
                    (slot-events s ev))
       [:mesh-standard-material
        {:color col :emissive col :side THREE/DoubleSide
         :emissive-intensity (if hi? 0.42 0.14)
         :roughness 0.36 :metalness 0.12 :transparent true :opacity op}]]
      [:line-segments {:geometry (nth (:crest-geoms st) s)}
       [:line-basic-material {:color (if hi? "#f8fafc" col)}]]])))

(defn- ridge-layer
  [st pack pt active-slot ev]
  (let [vis? (#{:density :raincloud} pt)
        rain? (= pt :raincloud)
        cols (:colors pack)
        n (if vis? (:n-slots pack) 0)]
    (into [:<>] (map #(ridge-slot st cols active-slot rain? ev %) (range n)))))

(defn- mean-inst-node
  [ref-obj vis?]
  [:instanced-mesh {:ref ref-obj :args [nil nil morph/max-slots]
                    :visible vis? :frustumCulled false}
   [:octahedron-geometry {:args [0.075 0]}]
   [:mesh-standard-material
    {:color "#fde047" :emissive "#facc15" :emissive-intensity 0.55}]])

(defn- box-instanced-nodes
  [trefs vis? ev]
  (hiccup/normalize-r3f-tree
   [:<>
    [:instanced-mesh (merge {:ref (:iqr trefs) :args [nil nil morph/max-slots]
                             :visible vis? :frustumCulled false
                             :cast-shadow true :receive-shadow true}
                            (when vis? (inst-events 1 ev)))
     [:box-geometry {:args [1 1 1]}]
     [:mesh-standard-material {:color "#ffffff" :roughness 0.28
                               :transparent true :opacity 0.92}]]
    [:instanced-mesh {:ref (:med trefs) :args [nil nil morph/max-slots]
                      :visible vis? :frustumCulled false}
     [:box-geometry {:args [1 1 1]}]
     [:mesh-standard-material {:color "#f8fafc" :emissive "#ffffff"
                               :emissive-intensity 0.35}]]
    (mean-inst-node (:mean trefs) vis?)]))

(defn- cap-inst-node
  [ref-obj vis?]
  [:instanced-mesh {:ref ref-obj :args [nil nil morph/max-slots]
                    :visible vis? :frustumCulled false}
   [:box-geometry {:args [0.028 0.72 0.72]}]
   [:mesh-standard-material {:color "#ffffff"}]])

(defn- whisker-instanced-nodes
  [trefs vis?]
  (hiccup/normalize-r3f-tree
   [:<>
    [:instanced-mesh {:ref (:whi trefs) :args [nil nil morph/max-slots]
                      :visible vis? :frustumCulled false}
     [:cylinder-geometry {:args [0.018 0.018 1.0 10]}]
     [:mesh-standard-material {:color "#e2e8f0" :roughness 0.4}]]
    (cap-inst-node (:cap-lo trefs) vis?)
    (cap-inst-node (:cap-hi trefs) vis?)
    [:instanced-mesh {:ref (:outlier trefs)
                      :args [nil nil morph/max-outliers]
                      :visible vis? :frustumCulled false}
     [:sphere-geometry {:args [0.055 10 8]}]
     [:mesh-standard-material {:color "#fb7185" :emissive "#f43f5e"
                               :emissive-intensity 0.45}]]]))

(defn- marker-inst-nodes
  [st mk?]
  [:<>
   [:instanced-mesh {:ref (:med-mk-ref st) :args [nil nil morph/max-slots]
                     :visible mk? :frustumCulled false}
    [:box-geometry {:args [0.036 0.64 0.04]}]
    [:mesh-standard-material {:color "#f8fafc" :emissive "#ffffff"
                              :emissive-intensity 0.35}]]
   [:instanced-mesh {:ref (:mean-mk-ref st) :args [nil nil morph/max-slots]
                     :visible mk? :frustumCulled false}
    [:octahedron-geometry {:args [0.075 0]}]
    [:mesh-standard-material {:color "#fde047" :emissive "#facc15"
                              :emissive-intensity 0.5}]]])

(defn- rug-inst-node
  [ref-obj rug?]
  [:instanced-mesh {:ref ref-obj :args [nil nil morph/max-rug]
                    :visible rug? :frustumCulled false}
   [:cylinder-geometry {:args [0.024 0.024 0.016 8]}]
   [:mesh-standard-material {:color "#ffffff" :roughness 0.35}]])

(defn- leaf-events
  [draw-pack ev]
  {:on-pointer-over
   (fn [^js e] (.stopPropagation e)
     ((:on-hover ev) (aget (:slot draw-pack) (.-instanceId e))))
   :on-pointer-out (fn [^js e] (.stopPropagation e) ((:on-out ev)))
   :on-click
   (fn [^js e] (.stopPropagation e)
     ((:on-pin ev) (aget (:slot draw-pack) (.-instanceId e))))})

(defn- leaf-inst-node
  [ref-obj draw-pack vis? op ev]
  [:instanced-mesh
   (merge {:ref ref-obj :args [nil nil sdraw/max-draw-obs]
           :visible vis? :frustumCulled false
           :cast-shadow true :receive-shadow true}
          (when vis? (leaf-events draw-pack ev)))
   [:box-geometry {:args [1 1 1]}]
   [:mesh-standard-material {:color "#ffffff" :roughness 0.30
                             :metalness 0.12 :transparent true :opacity op}]])

(defn- hist-inst-node
  [ref-obj vis? op n-bins ev]
  [:instanced-mesh (merge {:ref ref-obj :args [nil nil morph/max-hist]
                           :visible vis? :frustumCulled false
                           :cast-shadow true :receive-shadow true}
                          (when vis? (inst-events n-bins ev)))
   [:box-geometry {:args [1 1 1]}]
   [:mesh-standard-material {:color "#ffffff" :roughness 0.34
                             :metalness 0.14 :transparent true :opacity op}]])

(defn- aux-instanced-nodes
  [st pt spec n-bins draw-pack ev]
  (let [dm (:stat/draw-mode spec)
        hist? (or (= dm :histogram-fill)
                  (and (= pt :histogram) (= dm :off)))
        h-op (if (= pt :histogram) 0.96 0.26)
        leaf? (not= dm :off)
        l-op (if (= pt :histogram) 0.96 0.78)
        mk? (boolean (and (:stat/show-markers? spec)
                          (#{:density :histogram} pt)))
        rug? (boolean (:stat/show-rug? spec))]
    (hiccup/normalize-r3f-tree
     [:<>
      (hist-inst-node (:hist-ref st) hist? h-op n-bins ev)
      (leaf-inst-node (:leaf-ref st) draw-pack leaf? l-op ev)
      (marker-inst-nodes st mk?)
      (rug-inst-node (:rug-ref st) rug?)])))

(defn- init-cap-colors!
  [^js inst cap ^js scol]
  (when inst
    (dotimes [i cap] (r3f/set-instance-hex-color! inst i scol "#ffffff"))
    (r3f/mark-instance-colors-dirty! inst)
    (when-let [^js mat (j/get inst :material)]
      (j/assoc! mat :needsUpdate true))))

(defn- color-slot-inst!
  [^js inst count ^js scol cols div]
  (when inst
    (dotimes [i count]
      (r3f/set-instance-hex-color! inst i scol
                                   (nth cols (quot i (max 1 div)) "#38bdf8")))
    (r3f/mark-instance-colors-dirty! inst)))

(defn- apply-pack-colors!
  [st {:keys [n-slots n-bins n-rug colors]}]
  (let [scol (:scol st) tr (:tukey-refs st)]
    (color-slot-inst! (j/get (:hist-ref st) :current) (* n-slots n-bins)
                      scol colors n-bins)
    (color-slot-inst! (j/get (:rug-ref st) :current) (* n-slots n-rug)
                      scol colors n-rug)
    (doseq [k [:iqr :cap-lo :cap-hi]]
      (color-slot-inst! (j/get (get tr k) :current) n-slots scol colors 1))))

(defn- use-tukey-refs []
  {:iqr (react/useRef nil) :med (react/useRef nil)
   :mean (react/useRef nil) :whi (react/useRef nil)
   :cap-lo (react/useRef nil) :cap-hi (react/useRef nil)
   :outlier (react/useRef nil)})

(defn- use-morph-state []
  (let [mk-rg #(vec (repeatedly morph/max-slots morph/make-morph-ridge-geom))
        mk-cg #(vec (repeatedly morph/max-slots morph/make-morph-crest-geom))
        rg (react/useMemo mk-rg #js [])
        cg (react/useMemo mk-cg #js [])]
    (geom/use-dispose-all! rg)
    (geom/use-dispose-all! cg)
    {:ridge-geoms rg :crest-geoms cg
     :bufs (react/useMemo #(morph/alloc-morph-bufs) #js [])
     :dummy (react/useMemo #(THREE/Object3D.) #js [])
     :scol (react/useMemo #(THREE/Color.) #js [])
     :hist-ref (react/useRef nil) :leaf-ref (react/useRef nil)
     :rug-ref (react/useRef nil) :med-mk-ref (react/useRef nil)
     :mean-mk-ref (react/useRef nil) :prog-ref (react/useRef nil)
     :init?-ref (react/useRef false) :settled?-ref (react/useRef false)
     :epoch-ref (react/useRef 0.0) :phase-ref (react/useRef 0.28)
     :draw-phase-ref (react/useRef 0.0) :prev-active-ref (react/useRef nil)
     :tip-n-ref (react/useRef -1) :tip-ms-ref (react/useRef 0.0)
     :tukey-refs (use-tukey-refs)}))

(defn- push-kde-slots!
  [st {:keys [n-slots]} curr rain? lay fm]
  (let [d (cond rain? 0.12 (= fm :grid) 0.16 (= lay :overlaid) 0.14 :else 0.28)
        hd (* 0.5 d) zo (if rain? -0.11 0.0)]
    (dotimes [s n-slots]
      (let [z (+ (aget (:slot-z curr) s) zo)
            off (* s morph/kde-n)]
        (morph/update-morph-ridge! (nth (:ridge-geoms st) s)
                                   (:kde-wx curr) (:kde-wy curr) off z hd)
        (morph/update-morph-crest! (nth (:crest-geoms st) s)
                                   (:kde-wx curr) (:kde-wy curr) off
                                   (+ z hd 0.012))))))

(defn- deref-tukey [tr]
  (reduce-kv (fn [m k r] (assoc m k (j/get r :current))) {} tr))

(defn- lane-depth
  [spec]
  (if (= :overlaid (:stat/layout-mode spec))
    0.14
    (if (= :grid (:stat/facet-mode spec)) 0.20 0.30)))

(defn- push-progress-bar!
  [st frac]
  (when-let [^js pm (j/get (:prog-ref st) :current)]
    (let [sc (max 0.02 (double frac))]
      (r3f/set-scale! pm sc 1.0 1.0)
      (r3f/set-position! pm (* -1.86 (- 1.0 sc)) 0.0 0.02))))

(defn- push-aux-layers!
  [st pack curr spec active-slot]
  (let [pt (:stat/plot-type spec) ns (:n-slots pack)
        nb (:n-bins pack) nr (:n-rug pack)
        hd (lane-depth spec)]
    (when (and (= pt :histogram) (= :off (:stat/draw-mode spec)))
      (morph/sync-hist-inst! (j/get (:hist-ref st) :current) (:dummy st)
                             (:hist curr) (* ns nb) hd active-slot nb))
    (when (and (:stat/show-markers? spec) (#{:density :histogram} pt))
      (morph/sync-marker-insts! (j/get (:med-mk-ref st) :current)
                                (j/get (:mean-mk-ref st) :current)
                                (:dummy st) (:box curr) (:slot-z curr) ns))
    (when (:stat/show-rug? spec)
      (morph/sync-rug-inst! (j/get (:rug-ref st) :current) (:dummy st)
                            (:rug curr) (:slot-z curr) ns nr
                            (if (= pt :raincloud) 0.26 0.20)))))

(defn- push-active-layers!
  [st pack curr spec ep active-slot]
  (when (= :off (:stat/draw-mode spec))
    (let [pt (:stat/plot-type spec) lay (:stat/layout-mode spec)
          fm (:stat/facet-mode spec) ns (:n-slots pack)
          kf (cond (< ep 0.25) 0 (< ep 0.75) 1 :else 2)]
      (when (#{:density :raincloud} pt)
        (push-kde-slots! st pack curr (= pt :raincloud) lay fm))
      (when (#{:boxplot :raincloud} pt)
        (morph/sync-tukey-insts! (deref-tukey (:tukey-refs st)) (:dummy st)
                                 (:box curr) (:slot-z curr) ns (= pt :raincloud)
                                 active-slot (:outliers pack) kf))
      (push-aux-layers! st pack curr spec active-slot)
      (push-progress-bar! st ep))))

(defn- use-color-init!
  [st pack draw-pack]
  (react/useEffect
   (fn []
     (let [scol (:scol st) tr (:tukey-refs st)
           leaf (j/get (:leaf-ref st) :current)]
       (init-cap-colors! (j/get (:hist-ref st) :current) morph/max-hist scol)
       (init-cap-colors! leaf sdraw/max-draw-obs scol)
       (init-cap-colors! (j/get (:rug-ref st) :current) morph/max-rug scol)
       (doseq [k [:iqr :cap-lo :cap-hi]]
         (init-cap-colors! (j/get (get tr k) :current) morph/max-slots scol)))
     js/undefined)
   #js [])
  (react/useEffect #(do (apply-pack-colors! st pack) js/undefined) #js [pack])
  (react/useEffect
   #(do (sdraw/color-draw-inst! (j/get (:leaf-ref st) :current)
                                (:scol st) draw-pack)
        js/undefined)
   #js [draw-pack]))

(defn- step-anim-epoch!
  [st pack cdt sp]
  (let [ph (+ (j/get (:phase-ref st) :current) (* cdt sp 0.58))
        u (mod ph 2.0)
        tri (if (<= u 1.0) u (- 2.0 u))
        t (m/smoothstep 0.0 1.0 tri)]
    (j/assoc! (:phase-ref st) :current ph)
    (j/assoc! (:epoch-ref st) :current t)
    (morph/sample-pack-into! pack t (get-in st [:bufs :targ]))
    (j/assoc! (:settled?-ref st) :current false)))

(defn- draw-gpu-refs [st]
  {:leaf (j/get (:leaf-ref st) :current)
   :hist (j/get (:hist-ref st) :current)
   :rug (when (j/get (:rug-ref st) :current)
          (j/get (:rug-ref st) :current))})

(defn- live-gpu-bundle [st]
  {:ridge-geoms (:ridge-geoms st) :crest-geoms (:crest-geoms st)
   :dummy (:dummy st) :tukey (deref-tukey (:tukey-refs st))
   :med-mk (j/get (:med-mk-ref st) :current)
   :mean-mk (j/get (:mean-mk-ref st) :current)})

(defn- maybe-push-live-tip!
  [st lst active-slot set-tip! force?]
  (when (and (some? active-slot) set-tip!)
    (let [now (js/performance.now)
          n (slive/slot-landed-count lst active-slot)
          prev-n (j/get (:tip-n-ref st) :current)
          prev-ms (j/get (:tip-ms-ref st) :current)]
      (when (and (not= n prev-n) (or force? (>= (- now prev-ms) 95.0)))
        (j/assoc! (:tip-n-ref st) :current n)
        (j/assoc! (:tip-ms-ref st) :current now)
        (set-tip! (slive/slot-live-summary lst active-slot))))))

(defn- sync-draw-now!
  [st draw-pack lst spec active-slot set-tip! force-reset?]
  (let [dm (:stat/draw-mode spec)]
    (when (not= dm :off)
      (let [p (min 1.0 (double (j/get (:draw-phase-ref st) :current)))
            z-off (if (= :raincloud (:stat/plot-type spec)) 0.26 0.20)
            refs (draw-gpu-refs st)
            d? (sdraw/step-draw-delta! refs (:dummy st) draw-pack lst dm p
                                       (lane-depth spec) active-slot z-off
                                       force-reset?)]
        (when d?
          (slive/flush-dirty-slots! (live-gpu-bundle st) lst spec active-slot)
          (maybe-push-live-tip! st lst active-slot set-tip! force-reset?))
        (when-not (:stat/animate-transition? spec)
          (push-progress-bar! st p))))))

(defn- step-draw-anim!
  [st draw-pack lst spec cdt sp active-slot set-tip!]
  (let [ph (j/get (:draw-phase-ref st) :current)
        nxt (mod (+ ph (* cdt sp 0.24)) 1.30)]
    (j/assoc! (:draw-phase-ref st) :current nxt)
    (sync-draw-now! st draw-pack lst spec active-slot set-tip! false)))

(defn- sync-snap!
  [st pack spec paused? active-slot anim? ep]
  (let [e (if anim? (j/get (:epoch-ref st) :current) ep)]
    (j/assoc! (:epoch-ref st) :current e)
    (morph/sample-pack-into! pack e (get-in st [:bufs :targ])))
  (let [snap? (or paused? (not (j/get (:init?-ref st) :current)))]
    (when snap?
      (morph/damp-all-bufs! pack (:bufs st) 12.0 0.02 true)
      (push-active-layers! st pack (get-in st [:bufs :curr])
                           spec (j/get (:epoch-ref st) :current) active-slot)
      (j/assoc! (:init?-ref st) :current true))
    (j/assoc! (:settled?-ref st) :current snap?)))

(defn- step-morph-frame!
  [st pack spec cdt anim? sp active-slot]
  (when (and anim? (= :off (:stat/draw-mode spec)))
    (step-anim-epoch! st pack cdt sp))
  (when (and (= :off (:stat/draw-mode spec))
             (not (j/get (:settled?-ref st) :current)))
    (let [md (morph/damp-all-bufs! pack (:bufs st)
                                   (if anim? 18.0 9.0) cdt false)]
      (push-active-layers! st pack (get-in st [:bufs :curr]) spec
                           (j/get (:epoch-ref st) :current) active-slot)
      (when (and (not anim?) (< md 0.0015))
        (j/assoc! (:settled?-ref st) :current true)))))

(defn- use-active-highlight!
  [st draw-pack lst spec active-slot set-tip! dm]
  (react/useEffect
   #(let [old (j/get (:prev-active-ref st) :current)]
      (j/assoc! (:prev-active-ref st) :current active-slot)
      (j/assoc! (:tip-n-ref st) :current -1)
      (when (not= dm :off)
        (sdraw/highlight-slot-change! (draw-gpu-refs st) (:dummy st)
                                      draw-pack lst dm (lane-depth spec)
                                      old active-slot)
        (slive/flush-dirty-slots! (live-gpu-bundle st) lst spec active-slot)
        (maybe-push-live-tip! st lst active-slot set-tip! true))
      js/undefined)
   #js [active-slot]))

(defn- use-draw-effects!
  [st draw-pack lst spec paused? active-slot set-tip!]
  (let [dm (:stat/draw-mode spec) pt (:stat/plot-type spec)]
    (react/useEffect
     #(do (j/assoc! (:draw-phase-ref st) :current (if paused? 0.72 0.0))
          (j/assoc! (:tip-n-ref st) :current -1)
          (if (= dm :off)
            (set-tip! nil)
            (sync-draw-now! st draw-pack lst spec active-slot set-tip! true))
          js/undefined)
     #js [draw-pack lst dm pt])
    (use-active-highlight! st draw-pack lst spec active-slot set-tip! dm)))

(defn- use-morph-sync!
  [st pack draw-pack lst spec paused? active-slot set-tip!]
  (let [anim? (boolean (:stat/animate-transition? spec))
        dm (:stat/draw-mode spec)
        ep (double (or (:stat/epoch spec) 0.0))
        sp (double (or (:stat/transition-speed spec) 1.0))]
    (use-color-init! st pack draw-pack)
    (use-draw-effects! st draw-pack lst spec paused? active-slot set-tip!)
    (react/useEffect
     #(do (sync-snap! st pack spec paused? active-slot anim? ep) js/undefined)
     #js [pack spec paused? active-slot anim? ep])
    (r3f-lib/useFrame
     (fn [_ dt]
       (when-not paused?
         (let [cdt (min dt 0.05)]
           (step-morph-frame! st pack spec cdt anim? sp active-slot)
           (when (not= dm :off)
             (step-draw-anim! st draw-pack lst spec cdt sp active-slot
                              set-tip!))))))))

(defn- scene-plot-layers
  [st pack draw-pack spec textures hdr-texs ev pinned? live-tip]
  (let [pt (:stat/plot-type spec)
        box? (boolean (#{:boxplot :raincloud} pt))]
    [:<> [stage/stage-lights]
     [stage/stage-trays spec textures hdr-texs (:prog-ref st)]
     (ridge-layer st pack pt (:active-idx ev) ev)
     (box-instanced-nodes (:tukey-refs st) box? ev)
     (whisker-instanced-nodes (:tukey-refs st) box?)
     (aux-instanced-nodes st pt spec (:n-bins pack) draw-pack ev)
     (stage/stat-tooltip (when-let [si (:active-idx ev)]
                           (nth (:dist/groups spec) si nil))
                         (:stat/facet-mode spec) (:stat/unit spec) pinned?
                         (when (not= :off (:stat/draw-mode spec)) live-tip))]))

(defn- use-stat-selection [spec]
  (let [[hover-slot set-hover!] (react/useState nil)
        [pinned-slot set-pinned!] (react/useState nil)
        [live-tip set-live-tip!] (react/useState nil)]
    (react/useEffect #(do (set-pinned! nil) (set-hover! nil)
                          (set-live-tip! nil) js/undefined)
                     #js [(:stat/dataset spec) (:stat/group-count spec)
                          (:stat/facet-mode spec)])
    {:ev {:active-idx (or hover-slot pinned-slot) :on-hover set-hover!
          :on-out (fn [] (set-hover! nil))
          :on-pin (fn [i] (set-pinned! #(if (= % i) nil i)))}
     :pinned? (some? pinned-slot) :live-tip live-tip
     :set-live-tip! set-live-tip!}))

(defn- stat-scene-inner
  [{:keys [params paused?]}]
  (let [spec (react/useMemo #(data/scene-spec params) #js [params])
        pack (react/useMemo #(morph/build-kf-pack spec) #js [spec])
        draw-pack (react/useMemo #(sdraw/build-draw-pack spec) #js [spec])
        lst (react/useMemo #(slive/build-live-state spec) #js [spec])
        {:keys [ev pinned? live-tip set-live-tip!]} (use-stat-selection spec)
        st (use-morph-state)
        {:keys [textures hdr-texs]}
        (stage/use-hud-textures spec (:stat/plot-type spec))]
    (use-morph-sync! st pack draw-pack lst spec paused? (:active-idx ev)
                     set-live-tip!)
    (scene-plot-layers st pack draw-pack spec textures hdr-texs ev
                       pinned? live-tip)))

(defn scene
  "R3F scene component for Lesson 12: Faceted & Animated Distributions."
  [props]
  [:f> stat-scene-inner props])
