(ns discovery.lessons.scenes.l13-graph-embeddings
  "Lesson 14 R3F scene: Real 10,097-node google/embeddinggemma-2 semantic k-NN
   graph in 2 WebGL draw calls (Points + Instanced Bézier LineSegments) with
   GPU Manifold <-> PCA <-> Sphere morphing, raycast picking, and ego curves."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            ["three" :as THREE]
            [applied-science.js-interop :as j]
            [clojure.string :as str]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l13-graph-embeddings :as data]
            [discovery.lessons.scenes.l13-graph-geom :as ggeom]
            [discovery.lessons.scenes.l13-graph-shaders :as shaders]
            [discovery.math :as m]
            [discovery.r3f :as r3f]
            [reagent.core :as r]))

(defonce ^:private remote-cache (atom {:status :idle :bundle nil}))

(defn- fetch-eg2-remote!
  [set-ver!]
  (swap! remote-cache assoc :status :loading)
  (-> (js/Promise.all
       #js [(-> (js/fetch "data/embeddinggemma2_lotte_10k.bin")
                (.then (fn [^js r] (when (.-ok r) (.arrayBuffer r)))))
            (-> (js/fetch "data/embeddinggemma2_lotte_10k_meta.json")
                (.then (fn [^js r] (when (.-ok r) (.json r)))))])
      (.then (fn [^js res]
               (when-let [b (data/decode-fetched-bundle (aget res 0)
                                                        (aget res 1))]
                 (reset! remote-cache {:status :ready :bundle b})
                 (set-ver! inc))))
      (.catch (fn [_] (swap! remote-cache assoc :status :error)))))

(defn- use-eg2-dataset
  [dataset-kw]
  (let [[ver set-ver!] (react/useState 0)
        synth (react/useMemo
               #(data/synth-to-bundle data/synthetic-concept-graph) #js [])]
    (react/useEffect
     #(do (when (and (not= dataset-kw :synthetic-small)
                     (= :idle (:status @remote-cache))
                     (exists? js/fetch))
            (fetch-eg2-remote! set-ver!))
          js/undefined)
     #js [dataset-kw])
    (let [raw (:bundle @remote-cache)]
      (react/useMemo
       #(cond (= dataset-kw :synthetic-small) synth (nil? raw) synth
              (= dataset-kw :ego-hubs-500) (data/slice-top-hubs raw 500)
              :else raw)
       #js [dataset-kw raw ver]))))

(defn- layout-xyz
  [bundle layout]
  (case layout
    :pca (:pca-xyz bundle)
    :sphere (:sphere-xyz bundle)
    (:manifold-xyz bundle)))

(defn- make-palette-arr
  []
  (into-array (mapv #(THREE/Color. %) data/cluster-palette)))

(defn- make-pts-mat
  []
  (THREE/ShaderMaterial.
   #js {:vertexShader shaders/node-vertex-glsl
        :fragmentShader shaders/node-fragment-glsl
        :transparent true :depthWrite false
        :uniforms (js-obj "uMorph" (js-obj "value" 1.0)
                          "uPointScale" (js-obj "value" 1.0)
                          "uDpr" (js-obj "value" 1.0)
                          "uActiveCluster" (js-obj "value" -1.0)
                          "uNodeOpacity" (js-obj "value" 0.90)
                          "uPalette" (js-obj "value" (make-palette-arr)))}))

(defn- make-edge-mat
  []
  (THREE/ShaderMaterial.
   #js {:vertexShader shaders/edge-vertex-glsl
        :fragmentShader shaders/edge-fragment-glsl
        :transparent true :depthWrite false
        :uniforms (js-obj "uMorph" (js-obj "value" 1.0)
                          "uMinCos" (js-obj "value" 0.72)
                          "uActiveCluster" (js-obj "value" -1.0)
                          "uPalette" (js-obj "value" (make-palette-arr))
                          "uCurveMode" (js-obj "value" 1.0)
                          "uCurvature" (js-obj "value" 0.35)
                          "uSegments" (js-obj "value" 14.0)
                          "uEdgeOpacity" (js-obj "value" 0.55)
                          "uCentroidsFrom"
                          (js-obj "value" (ggeom/make-centroid-vec3s))
                          "uCentroidsTo"
                          (js-obj "value" (ggeom/make-centroid-vec3s)))}))

(defn- make-materials [] {:pts-mat (make-pts-mat) :edge-mat (make-edge-mat)})

(defn- blend-into-from!
  [^js from-arr ^js to-arr alpha]
  (let [n (alength from-arr)
        inv (- 1.0 (double alpha))]
    (dotimes [i n]
      (aset from-arr i (+ (* inv (aget from-arr i))
                          (* alpha (aget to-arr i)))))))

(defn- update-geom-attrs!
  [^js g attr-names]
  (doseq [a attr-names] (j/assoc! (.getAttribute g a) :needsUpdate true))
  (.computeBoundingSphere g))

(defn- sync-centroids-morph!
  [{:keys [cen-from cen-to]} edge-mat cen-map lay m-cur]
  (let [^js tgt (get cen-map lay (:manifold cen-map))
        eu (j/get edge-mat :uniforms)]
    (ggeom/blend-centroids! cen-from cen-to m-cur)
    (.set cen-to tgt)
    (ggeom/write-centroid-vec3s!
     (j/get-in eu [:uCentroidsFrom :value]) cen-from)
    (ggeom/write-centroid-vec3s! (j/get-in eu [:uCentroidsTo :value]) cen-to)))

(defn- sync-morph-target!
  [{:keys [geoms mats morph-ref] :as refs} bundle cen-map lay paused?]
  (let [{:keys [pts-geom pts-pos pts-from edge-geom src-pos dst-pos src-from
                dst-from]} geoms
        {:keys [pts-mat edge-mat]} mats
        target (layout-xyz bundle lay)
        m-cur (if paused? 1.0 (j/get morph-ref :current))
        m0 (if paused? 1.0 0.0)]
    (blend-into-from! pts-from pts-pos m-cur) (.set pts-pos target)
    (blend-into-from! src-from src-pos m-cur)
    (blend-into-from! dst-from dst-pos m-cur)
    (ggeom/fill-edge-endpoints! src-pos dst-pos target
                                (:edge-src bundle) (:edge-dst bundle))
    (sync-centroids-morph! refs edge-mat cen-map lay m-cur)
    (update-geom-attrs! pts-geom ["aFrom" "position"])
    (update-geom-attrs! edge-geom ["aSrcFrom" "aDstFrom" "aSrc" "aDst"])
    (j/assoc! morph-ref :current m0)
    (j/assoc-in! pts-mat [:uniforms :uMorph :value] m0)
    (j/assoc-in! edge-mat [:uniforms :uMorph :value] m0)))

(defn- apply-curve-uniforms!
  [pts-mat edge-mat edge-geom spec]
  (let [pu (j/get pts-mat :uniforms) eu (j/get edge-mat :uniforms)
        cidx (double (:graph/cluster-index spec))
        ec (:graph/edge-curve spec)
        segs (if (= ec :straight) 1 (:graph/curve-segments spec))]
    (j/assoc-in! pu [:uPointScale :value] (:graph/point-size spec))
    (j/assoc-in! pu [:uActiveCluster :value] cidx)
    (j/assoc-in! pu [:uNodeOpacity :value] (:graph/node-opacity spec))
    (j/assoc-in! eu [:uMinCos :value] (:graph/min-cosine spec))
    (j/assoc-in! eu [:uActiveCluster :value] cidx)
    (j/assoc-in! eu [:uCurveMode :value] (get ggeom/curve-mode->num ec 1.0))
    (j/assoc-in! eu [:uCurvature :value] (:graph/curve-strength spec))
    (j/assoc-in! eu [:uSegments :value] (double segs))
    (j/assoc-in! eu [:uEdgeOpacity :value] (:graph/edge-opacity spec))
    (.setDrawRange ^js edge-geom 0 (* 2 segs))))

(defn- use-graph-sync!
  [refs bundle cen-map spec paused?]
  (let [{:keys [pts-mat edge-mat]} (:mats refs)
        edge-geom (:edge-geom (:geoms refs))
        lay (:graph/layout spec)]
    (react/useEffect
     #(do (sync-morph-target! refs bundle cen-map lay paused?) js/undefined)
     #js [bundle cen-map lay paused?])
    (react/useEffect
     #(do (apply-curve-uniforms! pts-mat edge-mat edge-geom spec) js/undefined)
     #js [spec edge-geom])))

(defn- use-graph-frame!
  [{:keys [mats morph-ref group-ref]} spec paused? pinned?]
  (let [{:keys [pts-mat edge-mat]} mats]
    (r3f-lib/useFrame
     (fn [^js state delta]
       (let [dt (m/clamp delta 0.0 0.05)
             dpr (j/get-in state [:viewport :dpr] 1.0)
             m-cur (j/get morph-ref :current)]
         (j/assoc-in! pts-mat [:uniforms :uDpr :value] dpr)
         (when (< m-cur 0.9999)
           (let [nxt (if paused? 1.0 (m/damp m-cur 1.0 8.5 dt))]
             (j/assoc! morph-ref :current nxt)
             (j/assoc-in! pts-mat [:uniforms :uMorph :value] nxt)
             (j/assoc-in! edge-mat [:uniforms :uMorph :value] nxt)))
         (when (and (:graph/auto-orbit? spec) (not paused?) (not pinned?))
           (when-let [^js grp (j/get group-ref :current)]
             (j/assoc-in! grp [:rotation :y]
                          (+ (j/get-in grp [:rotation :y]) (* 0.11 dt)))))))
     0)))

(defn- draw-hud-legend!
  [^js ctx]
  (dotimes [i 4]
    (let [c (nth data/eg2-clusters i) x (+ 24.0 (* i 152.0))]
      (j/assoc! ctx :fillStyle (:color c)) (.fillRect ctx x 106 14 14)
      (j/assoc! ctx :fillStyle "#cbd5e1"
                :font "600 16px system-ui, sans-serif" :textAlign "left")
      (.fillText ctx (:label c) (+ x 20) 118))))

(defn- draw-hud!
  [^js canvas ^js tex bundle spec]
  (let [^js ctx (.getContext canvas "2d")
        lay (str/upper-case (name (:graph/layout spec)))
        crv (case (:graph/edge-curve spec)
              :quadratic "QUAD" :cubic "CUBIC" :bundled "BUNDLED" "LINEAR")
        ds (case (:graph/dataset spec)
             :synthetic-small "SYNTH-64" :ego-hubs-500 "HUBS-500" "EG2-10K")]
    (.clearRect ctx 0 0 640 164)
    (j/assoc! ctx :fillStyle "rgba(5, 8, 20, 0.84)"
              :strokeStyle "rgba(56, 189, 248, 0.42)" :lineWidth 2)
    (.fillRect ctx 12 10 616 144) (.strokeRect ctx 13 11 614 142)
    (j/assoc! ctx :fillStyle "#38bdf8" :textAlign "center"
              :font "700 23px system-ui, sans-serif")
    (.fillText ctx "EMBEDDINGGEMMA 2 · 768D -> 3D GRAPH" 320 40)
    (j/assoc! ctx :fillStyle "#f8fafc" :font "600 18px ui-monospace, monospace")
    (.fillText ctx (str ds " · " lay " · " crv " · "
                        (.toLocaleString (:n-nodes bundle)) " nodes") 320 76)
    (draw-hud-legend! ctx) (j/assoc! tex :needsUpdate true)))

(defn- stage-hud
  [{:keys [bundle spec]}]
  (let [[c t] (react/useMemo
               #(let [cv (doto (.createElement js/document "canvas")
                           (j/assoc! :width 640 :height 164))
                      tx (doto (THREE/CanvasTexture. cv)
                           (j/assoc! :colorSpace THREE/SRGBColorSpace))]
                  [cv tx])
               #js [])]
    (r3f/use-dispose! t)
    (react/useEffect #(do (draw-hud! c t bundle spec) js/undefined)
                     #js [bundle spec])
    (hiccup/normalize-r3f-tree
     [:mesh {:position [-2.2 3.35 -3.6] :rotation [0.14 0.35 0]}
      [:plane-geometry {:args [4.2 1.08]}]
      [:mesh-basic-material {:map t :transparent true :depthWrite false}]])))

(defn- ego-highlight-overlay
  [{:keys [bundle spec centroids node-id]}]
  (let [{:keys [pos k geom]} (react/useMemo
                              #(ggeom/build-ego-curve-geom bundle spec
                                                           centroids node-id)
                              #js [bundle spec centroids node-id])]
    (r3f/use-dispose! geom)
    (hiccup/normalize-r3f-tree
     [:group
      [:mesh {:position pos}
       [:sphere-geometry {:args [0.11 16 16]}]
       [:mesh-basic-material {:color "#fde047"}]]
      (when (pos? k)
        [:line-segments {:geometry geom}
         [:line-basic-material {:color "#fde047" :transparent true
                                :opacity 0.92}]])])))

(defn- short-title
  [s]
  (if (> (count s) 28) (str (subs s 0 26) "...") s))

(defn- tooltip-card
  [title cinfo pinned? node-id deg score top-nbr-title top-cos]
  [:div.viz3d-tooltip {:style {:border-top (str "3px solid " (:color cinfo))}}
   [:div.viz3d-tooltip-header
    [:span.viz3d-tooltip-title title]
    [:span.viz3d-tooltip-region {:style {:color (:color cinfo)}}
     (str (:label cinfo) (when pinned? " · pinned"))]]
   [:dl.viz3d-tooltip-stats
    [:dt "Node / Deg"] [:dd (str "#" node-id " (" deg " nbrs)")]
    [:dt "Score"] [:dd (str score)]
    (when top-nbr-title
      [:<> [:dt "Top 1-NN"]
       [:dd (str (.toFixed (double top-cos) 3) " · "
                 (short-title top-nbr-title))]])]])

(defn- node-tooltip
  [bundle layout node-id pinned?]
  (when (and (number? node-id) (< node-id (:n-nodes bundle)))
    (let [coords (layout-xyz bundle layout)
          x (aget coords (* 3 node-id))
          y (+ (aget coords (+ (* 3 node-id) 1)) 0.34)
          z (aget coords (+ (* 3 node-id) 2))
          cid (aget (:clusters bundle) node-id)
          cinfo (nth data/eg2-clusters cid (first data/eg2-clusters))
          nbrs (aget (:adj bundle) node-id)
          top-nbr (when (pos? (alength nbrs)) (aget (aget nbrs 0) 0))
          top-cos (when (pos? (alength nbrs)) (aget (aget nbrs 0) 1))
          top-ttl (when (some? top-nbr) (aget (:titles bundle) top-nbr))]
      [r3f/html {:position [x y z] :center true :z-index-range [20 1]
                 :pointer-events "none" :style {:pointer-events "none"}}
       (r/as-element
        (tooltip-card (aget (:titles bundle) node-id) cinfo pinned?
                      node-id (alength nbrs) (aget (:scores bundle) node-id)
                      top-ttl top-cos))])))

(defn- use-points-threshold!
  [thr]
  (let [ray (r3f-lib/useThree (fn [^js s] (j/get s :raycaster)))]
    (react/useEffect
     (fn []
       (let [prev (j/get-in ray [:params :Points :threshold])]
         (j/assoc-in! ray [:params :Points :threshold] thr)
         (fn [] (j/assoc-in! ray [:params :Points :threshold] prev))))
     #js [ray thr])))

(defn- graph-scene-elements
  [geoms mats spec cen-map aid pin bundle set-hov! set-pin! grp-ref]
  (hiccup/normalize-r3f-tree
   [:group {:ref grp-ref}
    (when (:graph/show-edges? spec)
      [:line-segments {:geometry (:edge-geom geoms)
                       :material (:edge-mat mats) :frustumCulled false}])
    [:points
     {:geometry (:pts-geom geoms) :material (:pts-mat mats) :frustumCulled false
      :onPointerMove (fn [^js e] (.stopPropagation e)
                       (when-let [i (j/get e :index)] (set-hov! i)))
      :onPointerOut (fn [^js e] (.stopPropagation e) (set-hov! nil))
      :onClick (fn [^js e] (.stopPropagation e)
                 (when-let [i (j/get e :index)]
                   (set-pin! #(when-not (= % i) i))))}]
    (when (number? aid)
      [:<>
       [:f> ego-highlight-overlay
        {:bundle bundle :spec spec :centroids cen-map :node-id aid}]
       (node-tooltip bundle (:graph/layout spec) aid (some? pin))])]))

(defn- use-rig-refs
  [bundle]
  (let [mk #(merge (ggeom/build-pts-geom bundle)
                   (ggeom/build-instanced-edge-geom bundle))
        geoms (react/useMemo mk #js [bundle])
        mats (react/useMemo make-materials #js [])
        cen (react/useMemo #(ggeom/bundle-centroids bundle) #js [bundle])
        cf (react/useMemo #(js/Float32Array. (:manifold cen)) #js [cen])
        ct (react/useMemo #(js/Float32Array. (:manifold cen)) #js [cen])]
    (r3f/use-dispose! (:pts-geom geoms)) (r3f/use-dispose! (:edge-geom geoms))
    (r3f/use-dispose! (:pts-mat mats)) (r3f/use-dispose! (:edge-mat mats))
    {:cen cen
     :refs {:geoms geoms :mats mats :morph-ref (react/useRef 1.0)
            :group-ref (react/useRef nil) :cen-from cf :cen-to ct}}))

(defn- graph-rig
  [{:keys [bundle spec paused? solution-id]}]
  (let [{:keys [cen refs]} (use-rig-refs bundle)
        [hov set-hov!] (react/useState nil) [pin set-pin!] (react/useState nil)
        aid (let [c (or pin hov)]
              (when (and (number? c) (< c (:n-nodes bundle))) c))]
    (use-points-threshold! 0.18)
    (react/useEffect
     #(do (set-pin! (when (= solution-id :l13-ex3-ego-hubs-topology) 0))
          js/undefined)
     #js [solution-id (:n-nodes bundle)])
    (use-graph-sync! refs bundle cen spec paused?)
    (use-graph-frame! refs spec paused? (some? pin))
    [:group
     [:f> stage-hud {:bundle bundle :spec spec}]
     (graph-scene-elements (:geoms refs) (:mats refs) spec cen aid pin bundle
                           set-hov! set-pin! (:group-ref refs))]))

(defn- graph-rig-outer
  [{:keys [spec paused? solution-id]}]
  (let [bundle (use-eg2-dataset (:graph/dataset spec))]
    [:<>
     (hiccup/normalize-r3f-tree [:ambient-light {:intensity 0.7}])
     [:f> graph-rig {:bundle bundle :spec spec :paused? paused?
                     :solution-id solution-id}]]))

(defn scene
  "R3F scene component for Lesson 14: 3D Graph & EmbeddingGemma 2 (O(10k))."
  [{:keys [params paused?]}]
  [:f> graph-rig-outer {:spec (data/scene-spec params)
                        :paused? paused?
                        :solution-id (:lesson/solution params)}])
