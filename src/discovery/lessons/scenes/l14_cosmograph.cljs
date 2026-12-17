(ns discovery.lessons.scenes.l14-cosmograph
  "Thin host boundary embedding @cosmograph/cosmos (2D/3D WebGL2/luma.gl GPU
   force graph engine) inside the Discovery Studio stage for Lesson 15."
  (:require ["@cosmograph/cosmos" :refer [Graph]]
            ["react" :as react]
            [applied-science.js-interop :as j]
            [discovery.lessons.data.l13-graph-embeddings :as d13]
            [discovery.lessons.data.l14-cosmograph :as data]))

(defonce ^:private remote-cache (atom {:status :idle :bundle nil}))

(defn- fetch-eg2!
  [set-ver!]
  (swap! remote-cache assoc :status :loading)
  (-> (js/Promise.all
       #js [(-> (js/fetch "data/embeddinggemma2_lotte_10k.bin")
                (.then (fn [^js r] (when (.-ok r) (.arrayBuffer r)))))
            (-> (js/fetch "data/embeddinggemma2_lotte_10k_meta.json")
                (.then (fn [^js r] (when (.-ok r) (.json r)))))])
      (.then (fn [^js res]
               (if-let [b (d13/decode-fetched-bundle (aget res 0) (aget res 1))]
                 (do (reset! remote-cache {:status :ready :bundle b})
                     (set-ver! inc))
                 (swap! remote-cache assoc :status :error))))
      (.catch (fn [_] (swap! remote-cache assoc :status :error)))))

(defn- use-cosmos-bundle
  [dataset-kw]
  (let [[ver set-ver!] (react/useState 0)
        synth (react/useMemo
               #(d13/synth-to-bundle d13/synthetic-concept-graph) #js [])]
    (react/useEffect
     (fn []
       (when (and (not= dataset-kw :synthetic-small)
                  (= :idle (:status @remote-cache))
                  (exists? js/fetch))
         (fetch-eg2! set-ver!))
       js/undefined)
     #js [dataset-kw])
    (let [raw (:bundle @remote-cache)]
      (react/useMemo
       #(cond (= dataset-kw :synthetic-small) synth
              (nil? raw) synth
              (= dataset-kw :ego-hubs-500) (d13/slice-top-hubs raw 500)
              :else raw)
       #js [dataset-kw raw ver]))))

(defn- make-init-config
  [spec set-hover! set-pinned!]
  (let [base (clj->js (:cosmos/config spec))]
    (j/assoc! base
              "onPointMouseOver" (fn [idx] (set-hover! idx))
              "onPointMouseOut" (fn [] (set-hover! nil))
              "onPointClick" (fn [idx]
                               (set-pinned! #(if (= % idx) nil idx)))
              "onBackgroundClick" (fn [] (set-pinned! nil)))
    base))

(defn- compute-highlight-state
  [bundle buffers spec pinned-idx]
  (let [n (:n-nodes bundle)
        cidx (:cosmos/cluster-index spec)]
    (cond
      (and (some? pinned-idx) (< pinned-idx n))
      (let [^js nbrs (aget ^js (:adj bundle) pinned-idx)
            pts (doto #js [pinned-idx]
                  (#(dotimes [k (min 12 (alength nbrs))]
                      (.push % (aget (aget nbrs k) 0)))))]
        {:focus pinned-idx :pts pts
         :links (aget ^js (:link-by-node buffers) pinned-idx)})
      (>= cidx 0)
      (let [^js pts (data/cluster-highlight-ids bundle cidx)]
        {:focus (when (and pts (pos? (alength pts))) (aget pts 0))
         :pts pts :links nil})
      :else {:focus nil :pts nil :links nil})))

(defn- upload-buffers!
  [^js g bufs sim-active? dim3?]
  (when g
    (let [dim (:dimensions bufs 3)]
      (.setPointPositions g (:positions bufs)
                          #js {"dimensions" dim "dontRescale" true})
      (.setPointAttractors g (:attractors bufs) #js {"dimensions" dim})
      (.setPointColors g (:colors bufs))
      (.setPointSizes g (:sizes bufs))
      (.setLinks g (:links bufs))
      (.setPointClusters g (:point-clusters bufs))
      (.setClusterPositions g (:cluster-positions bufs)
                            #js {"dimensions" dim})
      (.render g (if sim-active? 1.0 0.0) 0)
      (if sim-active? (.start g 1.0) (.pause g))
      (.fitView g (if dim3? 0 250) 0.14))))

(defn- sync-highlight-and-config!
  [^js g bundle bufs spec paused? pinned-idx]
  (when (and g bufs)
    (let [{:keys [focus pts links]} (compute-highlight-state
                                     bundle bufs spec pinned-idx)
          active? (and (:cosmos/sim-running? spec) (not paused?))
          cfg (clj->js (assoc (:cosmos/config spec) :enableSimulation active?))]
      (j/assoc! cfg
                "focusedPointIndex" (if (some? focus) focus js/undefined)
                "highlightedPointIndices" (or pts js/undefined)
                "highlightedLinkIndices" (or links js/undefined))
      (.setConfigPartial g cfg))))

(defn- sync-sim-state!
  [^js g sim-active?]
  (when g
    (if sim-active?
      (if (j/get g :isSimulationRunning)
        (.unpause g)
        (.start g 0.55))
      (.pause g))))

(defn- use-mount-graph!
  [mount-ref graph-ref init-spec set-hover! set-pinned!]
  (react/useEffect
   (fn []
     (let [el (j/get mount-ref :current)]
       (if el
         (let [^js g (Graph. el (make-init-config init-spec set-hover!
                                                  set-pinned!))]
           (j/assoc! graph-ref :current g)
           (some-> (j/get g :ready) (.catch (fn [_] nil)))
           (fn []
             (.destroy g)
             (j/assoc! graph-ref :current nil)))
         js/undefined)))
   #js []))

(defn- use-buffer-upload!
  [graph-ref bufs set-pinned! sim-active? dim3?]
  (react/useEffect
   (fn []
     (set-pinned! nil)
     (when-let [^js g (j/get graph-ref :current)]
       (upload-buffers! g bufs sim-active? dim3?))
     js/undefined)
   #js [bufs]))

(defn- use-config-and-sim!
  [{:keys [graph-ref bundle bufs spec paused? pinned-idx]}]
  (let [sim-active? (and (:cosmos/sim-running? spec) (not paused?))
        prev-sim (react/useRef sim-active?)]
    (react/useEffect
     #(do (sync-highlight-and-config! (j/get graph-ref :current) bundle
                                      bufs spec paused? pinned-idx)
          js/undefined)
     #js [spec paused? pinned-idx bundle bufs])
    (react/useEffect
     #(do (when (not= (j/get prev-sim :current) sim-active?)
            (j/assoc! prev-sim :current sim-active?)
            (sync-sim-state! (j/get graph-ref :current) sim-active?))
          js/undefined)
     #js [sim-active?])))

(defn- apply-space-transition!
  [^js g space-mode sim-active?]
  (if (= space-mode :3d)
    (when (j/get g :is3D)
      (.setCameraState g #js {"azimuth" 0.45 "polar" 1.15} 0)
      (.fitView g 450 0.14)
      (when sim-active? (.start g 0.55)))
    (when (not (j/get g :is3D))
      (.fitView g 350 0.14)
      (when sim-active? (.start g 0.45)))))

(defn- use-space-mode-transition!
  [graph-ref space-mode sim-active?]
  (let [prev-mode (react/useRef space-mode)]
    (react/useEffect
     (fn []
       (let [changed? (not= (j/get prev-mode :current) space-mode)]
         (j/assoc! prev-mode :current space-mode)
         (if changed?
           (let [active (atom true)]
             (when-let [^js g (j/get graph-ref :current)]
               (some-> (j/get g :ready)
                       (.then #(when (and @active (j/get graph-ref :current))
                                 (apply-space-transition! g space-mode
                                                          sim-active?)))))
             #(reset! active false))
           js/undefined)))
     #js [space-mode])))

(defn- use-view-reset!
  [graph-ref view-reset-token]
  (react/useEffect
   #(do (when (pos? (or view-reset-token 0))
          (when-let [^js g (j/get graph-ref :current)]
            (.fitView g 350 0.14)))
        js/undefined)
   #js [view-reset-token]))

(defn- hud-seed-label
  [spec dim3?]
  (if (= :pca-2d (:cosmos/seed-layout spec))
    (if dim3? "PCA-3D" "PCA-2D")
    (if dim3? "MANIFOLD-3D" "MANIFOLD-XY")))

(defn- cosmos-hud-bar
  [bundle bufs spec paused?]
  (let [sim? (and (:cosmos/sim-running? spec) (not paused?))
        dim3? (= :3d (:cosmos/space-mode spec))
        seed (hud-seed-label spec dim3?)]
    [:div.cosmos-hud-bar {:aria-live "polite"}
     [:span.cosmos-hud-tag "@cosmograph/cosmos · WebGL2 · CC-BY-NC-4.0"]
     [:span.cosmos-hud-stat
      (str (.toLocaleString (:n-nodes bundle)) " nodes · "
           (.toLocaleString (:n-kept bufs)) " links · "
           (if dim3? "3D Orbit" "2D Flat") " · " seed " · "
           (if sim? "GPU Sim Live" "Paused")
           (when (:cosmos/sphere-shading? spec) " · Spheres")
           (when (:cosmos/curved-links? spec) " · Bézier")
           (when dim3? " · Drag=Orbit · Shift+Drag=Pan"))]]))

(defn- cosmos-legend
  [active-cid]
  (into [:div.cosmos-legend {:aria-label "EmbeddingGemma topic legend"}]
        (mapv (fn [{:keys [id label color]}]
                (let [dim? (and (>= active-cid 0) (not= id active-cid))]
                  ^{:key id}
                  [:span.cosmos-legend-item
                   {:style {:opacity (if dim? 0.35 1.0)}}
                   [:span.cosmos-legend-dot {:style {:background-color color}}]
                   label]))
              d13/eg2-clusters)))

(defn- neighbor-rows
  [bundle idx]
  (let [^js nbrs (aget ^js (:adj bundle) idx)
        cnt (min 2 (alength nbrs))]
    (mapv (fn [k]
            (let [^js pair (aget nbrs k)
                  ni (aget pair 0) w (aget pair 1)]
              ^{:key k}
              [:div.viz3d-tooltip-row
               [:span.viz3d-tooltip-label (str "Nbr #" (inc k))]
               [:span.viz3d-tooltip-value
                (str (subs (str (aget ^js (:titles bundle) ni)) 0 26)
                     " (" (.toFixed w 2) ")")]]))
          (range cnt))))

(defn- cosmos-tooltip
  [bundle idx pinned?]
  (when (and bundle (some? idx) (< idx (:n-nodes bundle)))
    (let [cid (aget ^js (:clusters bundle) idx)
          cinfo (nth d13/eg2-clusters cid (first d13/eg2-clusters))
          title (aget ^js (:titles bundle) idx)
          score (aget ^js (:scores bundle) idx)]
      [:div.viz3d-tooltip.cosmos-tooltip-dock
       [:div.viz3d-tooltip-header
        [:span.viz3d-tooltip-title title]
        [:span.viz3d-tooltip-region {:style {:color (:color cinfo)}}
         (str (:label cinfo) (when pinned? " · Pinned"))]]
       [:dl.viz3d-tooltip-stats
        [:dt "Node / Score"]
        [:dd (str "#" idx " · score " (or score 0))]
        [:dt "Neighbors"]
        [:dd (alength (aget ^js (:adj bundle) idx))]]
       (into [:<>] (neighbor-rows bundle idx))])))

(defn- cosmos-stage-view
  [mount-ref bundle bufs spec paused? active-idx pinned?]
  [:div.cosmos-stage-host
   [:div.cosmos-canvas-mount {:ref mount-ref}]
   [:div.cosmos-bottom-overlays
    [cosmos-hud-bar bundle bufs spec paused?]
    [cosmos-legend (:cosmos/cluster-index spec)]]
   [cosmos-tooltip bundle active-idx pinned?]])

(defn- use-cosmos-lifecycle!
  [{:keys [mount-ref graph-ref bundle bufs spec paused?
           pinned-idx set-hover! set-pinned! view-reset-token]}]
  (let [mode (:cosmos/space-mode spec)
        sim? (and (:cosmos/sim-running? spec) (not paused?))]
    (use-mount-graph! mount-ref graph-ref spec set-hover! set-pinned!)
    (use-config-and-sim! {:graph-ref graph-ref :bundle bundle :bufs bufs
                          :spec spec :paused? paused? :pinned-idx pinned-idx})
    (use-buffer-upload! graph-ref bufs set-pinned! sim? (= :3d mode))
    (use-space-mode-transition! graph-ref mode sim?)
    (use-view-reset! graph-ref view-reset-token)))

(defn- cosmos-stage-inner
  [{:keys [params paused? view-reset-token]}]
  (let [spec (react/useMemo #(data/scene-spec params) #js [params])
        bundle (use-cosmos-bundle (:cosmos/dataset spec))
        bufs (react/useMemo #(data/build-cosmos-buffers bundle spec)
                            #js [bundle (:cosmos/seed-layout spec)
                                 (:cosmos/min-cosine spec)])
        mount-ref (react/useRef nil)
        graph-ref (react/useRef nil)
        [hover-idx set-hover!] (react/useState nil)
        [pinned-idx set-pinned!] (react/useState nil)]
    (use-cosmos-lifecycle!
     {:mount-ref mount-ref :graph-ref graph-ref :bundle bundle :bufs bufs
      :spec spec :paused? paused? :pinned-idx pinned-idx
      :set-hover! set-hover! :set-pinned! set-pinned!
      :view-reset-token view-reset-token})
    (cosmos-stage-view mount-ref bundle bufs spec paused?
                       (or hover-idx pinned-idx) (some? pinned-idx))))

(defn scene
  "Mounts Lesson 15 @cosmograph/cosmos DOM + WebGL2 host component."
  [props]
  [:f> cosmos-stage-inner props])
