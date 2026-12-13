(ns discovery.lessons.scenes.l13-graph-embeddings
  "Lesson 13 R3F scene: Real 10,097-node google/embeddinggemma-2 semantic
   k-NN graph in 2 primary WebGL draw calls (Points + LineSegments) with GPU
   Manifold <-> PCA <-> Sphere morphing, raycast picking, and ego overlay."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            ["three" :as THREE]
            [applied-science.js-interop :as j]
            [clojure.string :as str]
            [discovery.graph :as graph]
            [discovery.hiccup :as hiccup]
            [discovery.lessons.data.l13-graph-embeddings :as data]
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
     (fn []
       (when (and (not= dataset-kw :synthetic-small)
                  (= :idle (:status @remote-cache))
                  (exists? js/fetch))
         (fetch-eg2-remote! set-ver!))
       js/undefined)
     #js [dataset-kw])
    (let [raw (:bundle @remote-cache)]
      (react/useMemo
       #(cond (= dataset-kw :synthetic-small) synth
              (nil? raw) synth
              (= dataset-kw :ego-hubs-500) (data/slice-top-hubs raw 500)
              :else raw)
       #js [dataset-kw raw ver]))))

(defn- layout-xyz
  [bundle layout]
  (case layout
    :pca (:pca-xyz bundle)
    :sphere (:sphere-xyz bundle)
    (:manifold-xyz bundle)))

(defn- fill-edge-coords!
  [^js out ^js coords ^js src ^js dst]
  (dotimes [i (alength src)]
    (data/copy-xyz-idx! coords out (aget src i) (* 2 i))
    (data/copy-xyz-idx! coords out (aget dst i) (inc (* 2 i)))))

(defn- build-pts-geom
  [bundle]
  (let [n (:n-nodes bundle)
        pos (js/Float32Array. (:manifold-xyz bundle))
        from (js/Float32Array. (:manifold-xyz bundle))
        cd (js/Float32Array. (* 2 n))
        pg (THREE/BufferGeometry.)]
    (dotimes [i n]
      (let [b (* 2 i)]
        (aset cd b (aget (:clusters bundle) i))
        (aset cd (+ b 1) (/ (aget (:degrees bundle) i) 255.0))))
    (doto pg (.setAttribute "position" (THREE/BufferAttribute. pos 3))
      (.setAttribute "aFrom" (THREE/BufferAttribute. from 3))
      (.setAttribute "aClusterDeg" (THREE/BufferAttribute. cd 2))
      (.computeBoundingSphere))
    {:pts-geom pg :pts-pos pos :pts-from from}))

(defn- fill-edge-meta!
  [^js emeta bundle]
  (dotimes [i (:n-edges bundle)]
    (let [cu (aget (:clusters bundle) (aget (:edge-src bundle) i))
          cv (aget (:clusters bundle) (aget (:edge-dst bundle) i))
          w (aget (:edge-cos bundle) i) b (* 6 i)]
      (dotimes [k 2]
        (let [o (+ b (* 3 k))]
          (aset emeta o cu) (aset emeta (+ o 1) cv) (aset emeta (+ o 2) w))))))

(defn- build-edge-geom
  [bundle]
  (let [ne (:n-edges bundle)
        epos (js/Float32Array. (* 6 ne)) efrom (js/Float32Array. (* 6 ne))
        emeta (js/Float32Array. (* 6 ne)) eg (THREE/BufferGeometry.)]
    (fill-edge-coords! epos (:manifold-xyz bundle)
                       (:edge-src bundle) (:edge-dst bundle))
    (.set efrom epos)
    (fill-edge-meta! emeta bundle)
    (doto eg (.setAttribute "position" (THREE/BufferAttribute. epos 3))
      (.setAttribute "aFrom" (THREE/BufferAttribute. efrom 3))
      (.setAttribute "aEdgeMeta" (THREE/BufferAttribute. emeta 3))
      (.computeBoundingSphere))
    {:edge-geom eg :edge-pos epos :edge-from efrom}))

(defn- build-geometries
  [bundle]
  (merge (build-pts-geom bundle) (build-edge-geom bundle)))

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
                          "uPalette" (js-obj "value" (make-palette-arr)))}))

(defn- make-materials [] {:pts-mat (make-pts-mat) :edge-mat (make-edge-mat)})

(defn- blend-into-from!
  [^js from-arr ^js to-arr alpha]
  (let [n (alength from-arr)
        inv (- 1.0 (double alpha))]
    (dotimes [i n]
      (aset from-arr i (+ (* inv (aget from-arr i))
                          (* alpha (aget to-arr i)))))))

(defn- sync-morph-target!
  [{:keys [geoms mats morph-ref]} bundle layout paused?]
  (let [{:keys [pts-geom pts-pos pts-from edge-geom edge-pos edge-from]} geoms
        {:keys [pts-mat edge-mat]} mats
        target (layout-xyz bundle layout)
        m-cur (if paused? 1.0 (j/get morph-ref :current))
        m0 (if paused? 1.0 0.0)]
    (blend-into-from! pts-from pts-pos m-cur) (.set pts-pos target)
    (blend-into-from! edge-from edge-pos m-cur)
    (fill-edge-coords! edge-pos target (:edge-src bundle) (:edge-dst bundle))
    (doseq [^js g [pts-geom edge-geom]]
      (j/assoc! (.getAttribute g "aFrom") :needsUpdate true)
      (j/assoc! (.getAttribute g "position") :needsUpdate true)
      (.computeBoundingSphere g))
    (j/assoc! morph-ref :current m0)
    (j/assoc-in! pts-mat [:uniforms :uMorph :value] m0)
    (j/assoc-in! edge-mat [:uniforms :uMorph :value] m0)))

(defn- use-layout-morph-sync!
  [refs bundle layout paused?]
  (react/useEffect
   #(do (sync-morph-target! refs bundle layout paused?) js/undefined)
   #js [bundle layout paused?]))

(defn- use-graph-sync!
  [refs bundle spec paused?]
  (let [{:keys [pts-mat edge-mat]} (:mats refs)]
    (use-layout-morph-sync! refs bundle (:graph/layout spec) paused?)
    (react/useEffect
     (fn []
       (let [pu (j/get pts-mat :uniforms) eu (j/get edge-mat :uniforms)
             cidx (double (:graph/cluster-index spec))]
         (j/assoc-in! pu [:uPointScale :value] (:graph/point-size spec))
         (j/assoc-in! pu [:uActiveCluster :value] cidx)
         (j/assoc-in! eu [:uMinCos :value] (:graph/min-cosine spec))
         (j/assoc-in! eu [:uActiveCluster :value] cidx))
       js/undefined)
     #js [spec])))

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
        ds (case (:graph/dataset spec)
             :synthetic-small "SYNTH-64" :ego-hubs-500 "HUBS-500" "EG2-10K")]
    (.clearRect ctx 0 0 640 164)
    (j/assoc! ctx :fillStyle "rgba(5, 8, 20, 0.84)"
              :strokeStyle "rgba(56, 189, 248, 0.42)" :lineWidth 2)
    (.fillRect ctx 12 10 616 144) (.strokeRect ctx 13 11 614 142)
    (j/assoc! ctx :fillStyle "#38bdf8"
              :font "700 23px system-ui, sans-serif" :textAlign "center")
    (.fillText ctx "EMBEDDINGGEMMA 2 · 768D -> 3D GRAPH" 320 40)
    (j/assoc! ctx :fillStyle "#f8fafc" :font "600 19px ui-monospace, monospace")
    (.fillText ctx (str ds " · " lay " · " (.toLocaleString (:n-nodes bundle))
                        " nodes · " (.toLocaleString (:n-edges bundle)) " edges")
               320 76)
    (draw-hud-legend! ctx)
    (j/assoc! tex :needsUpdate true)))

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

(defn- build-ego-line-geom
  [bundle layout node-id]
  (let [coords (layout-xyz bundle layout)
        cx (aget coords (* 3 node-id))
        cy (aget coords (+ (* 3 node-id) 1))
        cz (aget coords (+ (* 3 node-id) 2))
        nbrs (aget (:adj bundle) node-id)
        k (min 12 (alength nbrs))
        arr (js/Float32Array. (* 6 k))]
    (dotimes [i k]
      (let [nbr (aget (aget nbrs i) 0) b (* 6 i)]
        (aset arr b cx) (aset arr (+ b 1) cy) (aset arr (+ b 2) cz)
        (data/copy-xyz-idx! coords arr nbr (inc (* 2 i)))))
    {:pos [cx cy cz] :k k
     :geom (doto (THREE/BufferGeometry.)
             (.setAttribute "position" (THREE/BufferAttribute. arr 3)))}))

(defn- ego-highlight-overlay
  [{:keys [bundle layout node-id]}]
  (let [{:keys [pos k geom]} (react/useMemo
                              #(build-ego-line-geom bundle layout node-id)
                              #js [bundle layout node-id])]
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
      [:<>
       [:dt "Top 1-NN"]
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
  [geoms mats spec aid pin bundle set-hov! set-pin! grp-ref]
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
       [:f> ego-highlight-overlay {:bundle bundle :layout (:graph/layout spec)
                                   :node-id aid}]
       (node-tooltip bundle (:graph/layout spec) aid (some? pin))])]))

(defn- graph-rig
  [{:keys [bundle spec paused? solution-id]}]
  (let [geoms (react/useMemo #(build-geometries bundle) #js [bundle])
        mats (react/useMemo make-materials #js [])
        refs {:geoms geoms :mats mats :morph-ref (react/useRef 1.0)
              :group-ref (react/useRef nil)}
        [hov set-hov!] (react/useState nil) [pin set-pin!] (react/useState nil)
        aid (let [c (or pin hov)]
              (when (and (number? c) (< c (:n-nodes bundle))) c))]
    (use-points-threshold! 0.18)
    (r3f/use-dispose! (:pts-geom geoms)) (r3f/use-dispose! (:edge-geom geoms))
    (r3f/use-dispose! (:pts-mat mats)) (r3f/use-dispose! (:edge-mat mats))
    (react/useEffect
     #(do (set-pin! (when (= solution-id :l13-ex3-ego-hubs-topology) 0))
          js/undefined)
     #js [solution-id (:n-nodes bundle)])
    (use-graph-sync! refs bundle spec paused?)
    (use-graph-frame! refs spec paused? (some? pin))
    [:group
     [:f> stage-hud {:bundle bundle :spec spec}]
     (graph-scene-elements geoms mats spec aid pin bundle set-hov! set-pin!
                           (:group-ref refs))]))

(defn- graph-rig-outer
  [{:keys [spec paused? solution-id]}]
  (let [bundle (use-eg2-dataset (:graph/dataset spec))]
    [:<>
     (hiccup/normalize-r3f-tree [:ambient-light {:intensity 0.7}])
     [:f> graph-rig {:bundle bundle :spec spec :paused? paused?
                     :solution-id solution-id}]]))

(defn scene
  "R3F scene component for Lesson 13: 3D Graph & EmbeddingGemma 2 (O(10k))."
  [{:keys [params paused?]}]
  [:f> graph-rig-outer {:spec (data/scene-spec params)
                        :paused? paused?
                        :solution-id (:lesson/solution params)}])
