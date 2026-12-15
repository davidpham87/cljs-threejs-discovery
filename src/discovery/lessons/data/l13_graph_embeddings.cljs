(ns discovery.lessons.data.l13-graph-embeddings
  "Pure CLJS metadata, synthetic community graph fallback, defaults, and
   scene-spec builder for Lesson 13: 3D Graph & EmbeddingGemma 2 (O(10k))."
  (:require [applied-science.js-interop :as j]
            [discovery.bezier :as bezier]
            [discovery.graph :as graph]
            [discovery.math :as m]))

(def cluster-palette
  "Eight sRGB swatches shared across all 8 semantic clusters."
  ["#38bdf8" "#f59e0b" "#34d399" "#a78bfa"
   "#f472b6" "#2dd4bf" "#fb7185" "#60a5fa"])

(def eg2-clusters
  "Metadata for 8 Spherical K-Means topics of google/embeddinggemma-2 LoTTE."
  [{:id 0 :key :c0 :label "RPG & Gaming" :color "#38bdf8" :count 2118}
   {:id 1 :key :c1 :label "Home & DIY" :color "#f59e0b" :count 1493}
   {:id 2 :key :c2 :label "English & Usage" :color "#34d399" :count 1473}
   {:id 3 :key :c3 :label "Science & Sci-Fi" :color "#a78bfa" :count 1330}
   {:id 4 :key :c4 :label "Stats & ML" :color "#f472b6" :count 1101}
   {:id 5 :key :c5 :label "Shell & OS" :color "#2dd4bf" :count 1032}
   {:id 6 :key :c6 :label "Photo & Music" :color "#fb7185" :count 864}
   {:id 7 :key :c7 :label "Servers & Net" :color "#60a5fa" :count 686}])

(def ^:private cluster-key->idx
  (into {} (map (juxt :key :id)) eg2-clusters))

(def ^:private synth-cluster-anchors
  [[1.8 1.2 1.4] [-1.9 1.1 1.2] [1.5 -1.4 -1.6] [-1.7 -1.2 -1.3]])

(defn- make-synth-nodes
  []
  (vec
   (for [i (range 64)]
     (let [cid (quot i 16)
           k (mod i 16)
           [ax ay az] (nth synth-cluster-anchors cid)
           ang (* m/two-pi (/ (double k) 16.0))
           r (+ 0.45 (* 0.08 (mod (* i 7) 5)))]
       {:id i :cluster cid
        :title (str (:label (nth eg2-clusters cid)) " · Concept #" (inc i))
        :score (+ 20 (mod (* i 37) 140))
        :init-pos [(+ ax (* r (js/Math.cos ang)))
                   (+ ay (* 0.35 (js/Math.sin (* 2.0 ang))))
                   (+ az (* r (js/Math.sin ang)))]
        :pca-raw [(+ (* 0.65 ax) (* 0.45 (js/Math.cos (* 3.0 ang))))
                  (+ (* 0.65 ay) (* 0.45 (js/Math.sin ang)))
                  (+ (* 0.65 az) (* 0.35 (js/Math.cos ang)))]}))))

(defn- make-synth-edges
  []
  (let [intra (for [cid (range 4) k (range 16)
                    step [1 3 5]
                    :let [u (+ (* cid 16) k)
                          v (+ (* cid 16) (mod (+ k step) 16))]
                    :when (< u v)]
                [u v (- 0.92 (* 0.03 step))])
        bridges [[0 16 0.66] [4 36 0.62] [18 50 0.64] [32 48 0.68]
                 [8 40 0.61] [24 56 0.63]]]
    (vec (distinct (concat intra bridges)))))

(def synthetic-concept-graph
  "Deterministic 64-node community graph relaxed by pure CLJS force layout."
  (let [nodes (make-synth-nodes)
        edges (make-synth-edges)
        man (graph/run-force-layout
             (mapv :init-pos nodes) edges 24 {:limit 3.3})
        pca (graph/normalize-coords-3d (mapv :pca-raw nodes) 3.3)
        sph (graph/project-to-sphere man 3.45)
        adj (graph/adjacency-index 64 edges)
        cids (mapv :cluster nodes)]
    {:n-nodes 64 :n-edges (count edges) :n-clusters 4
     :manifold-coords man :pca-coords pca :sphere-coords sph
     :clusters cids
     :degrees (mapv #(min 255 (* 38 (count (get adj %)))) (range 64))
     :edges edges :adj adj :titles (mapv :title nodes)
     :scores (mapv :score nodes)}))

(def defaults
  "Initial Lesson 14 control parameters."
  {:graph/dataset :embeddinggemma-10k
   :graph/layout :manifold
   :graph/min-cosine 0.72
   :graph/show-edges? true
   :graph/edge-curve :quadratic
   :graph/curve-strength 0.35
   :graph/curve-segments 14
   :graph/cluster-filter :all
   :graph/point-size 1.0
   :graph/node-opacity 0.90
   :graph/edge-opacity 0.55
   :graph/auto-orbit? true})

(def solution-overrides
  "Clickable exercise preset overrides mapped by :solution/id."
  {:l13-ex1-manifold-clusters
   {:graph/dataset :embeddinggemma-10k
    :graph/layout :manifold
    :graph/min-cosine 0.76
    :graph/show-edges? true
    :graph/edge-curve :quadratic
    :graph/curve-strength 0.30
    :graph/curve-segments 12
    :graph/cluster-filter :all
    :graph/point-size 1.15
    :graph/auto-orbit? true}
   :l13-ex2-pca-vs-sphere
   {:graph/dataset :embeddinggemma-10k
    :graph/layout :sphere
    :graph/min-cosine 0.80
    :graph/show-edges? true
    :graph/edge-curve :quadratic
    :graph/curve-strength 0.48
    :graph/curve-segments 16
    :graph/cluster-filter :c4
    :graph/point-size 1.25
    :graph/auto-orbit? false}
   :l13-ex3-ego-hubs-topology
   {:graph/dataset :ego-hubs-500
    :graph/layout :manifold
    :graph/min-cosine 0.70
    :graph/show-edges? true
    :graph/edge-curve :cubic
    :graph/curve-strength 0.45
    :graph/curve-segments 16
    :graph/cluster-filter :all
    :graph/point-size 1.35
    :graph/auto-orbit? false}
   :l13-ex4-bezier-bundled-arcs
   {:graph/dataset :ego-hubs-500
    :graph/layout :manifold
    :graph/min-cosine 0.68
    :graph/show-edges? true
    :graph/edge-curve :bundled
    :graph/curve-strength 0.80
    :graph/curve-segments 18
    :graph/cluster-filter :all
    :graph/point-size 1.20
    :graph/auto-orbit? false}})

(defn- layout-coords
  [g layout]
  (case layout
    :pca (:pca-coords g)
    :sphere (:sphere-coords g)
    (:manifold-coords g)))

(defn- clamp-unit
  [v fallback]
  (m/clamp (double (if (number? v) v fallback)) 0.0 1.0))

(defn- sanitize-graph-params
  [merged]
  (let [ec (if (#{:straight :quadratic :cubic :bundled}
                (:graph/edge-curve merged))
             (:graph/edge-curve merged) :quadratic)
        lay (if (#{:manifold :pca :sphere} (:graph/layout merged))
              (:graph/layout merged) :manifold)
        cs (m/clamp (double (or (:graph/curve-strength merged) 0.35)) 0.0 1.0)
        segs (m/clamp (int (or (:graph/curve-segments merged) 14)) 4 24)
        mc (m/clamp (double (or (:graph/min-cosine merged) 0.72)) 0.55 0.95)
        ps (m/clamp (double (or (:graph/point-size merged) 1.0)) 0.6 2.2)
        no (clamp-unit (:graph/node-opacity merged) 0.90)
        eo (clamp-unit (:graph/edge-opacity merged) 0.55)]
    {:layout lay :ec ec :cs cs :segs segs :min-cos mc :ps ps :no no :eo eo}))

(defn- build-spec-inv
  [g lay vis {:keys [ec cs segs no eo]}]
  (let [inv (graph/check-graph-invariants
             {:n-nodes (:n-nodes g) :coords (layout-coords g lay)
              :sphere-coords (:sphere-coords g) :edges (:edges g)
              :visible-edges vis :layout lay})
        bz (bezier/check-bezier-invariants
            ec [1.4 0.8 -0.6] [-1.2 -0.5 0.9]
            {:curvature cs :segments segs
             :c-src [1.6 1.0 -0.4] :c-dst [-1.4 -0.4 0.7]})]
    (assoc inv
           :edge-curve ec :curve-segments segs
           :opacity-bounded? (and (<= 0.0 no 1.0) (<= 0.0 eo 1.0))
           :bezier-valid? (every? true? (vals bz)))))

(def ^:private eg2-model-info
  {:model "google/embeddinggemma-2" :source "LoTTE Forum (10,097 × 768)"
   :edges 26000 :pca-variance [0.03201 0.02574 0.02065]
   :manifold-knn-retention 0.2703})

(defn- assemble-scene-spec
  [merged {:keys [layout ec cs segs min-cos ps no eo] :as san} cf cid g vis]
  {:graph/dataset (or (:graph/dataset merged) :embeddinggemma-10k)
   :graph/layout layout :graph/min-cosine min-cos
   :graph/show-edges? (boolean (:graph/show-edges? merged))
   :graph/edge-curve ec :graph/curve-strength cs :graph/curve-segments segs
   :graph/cluster-filter cf :graph/cluster-index cid :graph/point-size ps
   :graph/node-opacity no :graph/edge-opacity eo
   :graph/auto-orbit? (boolean (:graph/auto-orbit? merged))
   :graph/model-info eg2-model-info :graph/clusters eg2-clusters
   :graph/sample-preview (vec (take 5 (:titles g)))
   :graph/invariant-check (build-spec-inv g layout vis san)})

(defn scene-spec
  "Pure value compilation returning Lesson 14 render parameters and invariants."
  [params]
  (let [ovr (some-> (:lesson/solution params) solution-overrides)
        merged (merge defaults params ovr)
        san (sanitize-graph-params merged)
        cf (or (:graph/cluster-filter merged) :all)
        cid (if (= cf :all) -1 (get cluster-key->idx cf -1))
        g synthetic-concept-graph
        vis (graph/filter-edges (:edges g) (:min-cos san) (:clusters g) cid)]
    (assemble-scene-spec merged san cf cid g vis)))

(defn copy-xyz-idx!
  "Copies 3 float coordinates from old-i to new-i across flat XYZ arrays."
  [^js src-arr ^js dst-arr old-i new-i]
  (let [sb (* 3 old-i) db (* 3 new-i)]
    (aset dst-arr db (aget src-arr sb))
    (aset dst-arr (+ db 1) (aget src-arr (+ sb 1)))
    (aset dst-arr (+ db 2) (aget src-arr (+ sb 2)))))

(defn- flat-xyz
  [coords]
  (let [n (count coords)
        arr (js/Float32Array. (* 3 n))]
    (dotimes [i n]
      (let [[x y z] (nth coords i) b (* 3 i)]
        (aset arr b x) (aset arr (+ b 1) y) (aset arr (+ b 2) z)))
    arr))

(defn- build-adj-vec
  [n-nodes ^js src ^js dst ^js cos]
  (let [^js raw (make-array n-nodes)]
    (dotimes [i n-nodes] (aset raw i (array)))
    (dotimes [i (alength src)]
      (let [u (aget src i) v (aget dst i) w (aget cos i)
            ^js au (aget raw u) ^js av (aget raw v)]
        (.push au #js [v w])
        (.push av #js [u w])))
    (dotimes [i n-nodes]
      (let [^js a (aget raw i)]
        (.sort a (fn [^js x ^js y] (- (aget y 1) (aget x 1))))))
    raw))

(defn synth-to-bundle
  "Converts pure CLJS graph vectors into zero-copy typed arrays for WebGL."
  [g]
  (let [edges (:edges g) m (count edges)
        src (js/Uint16Array. m) dst (js/Uint16Array. m)
        cos (js/Float32Array. m)]
    (dotimes [i m]
      (let [[u v w] (nth edges i)]
        (aset src i u) (aset dst i v) (aset cos i w)))
    {:n-nodes (:n-nodes g) :n-edges m
     :manifold-xyz (flat-xyz (:manifold-coords g))
     :pca-xyz (flat-xyz (:pca-coords g))
     :sphere-xyz (flat-xyz (:sphere-coords g))
     :clusters (js/Uint8Array. (clj->js (:clusters g)))
     :degrees (js/Uint8Array. (clj->js (:degrees g)))
     :edge-src src :edge-dst dst :edge-cos cos
     :titles (into-array (:titles g)) :scores (into-array (:scores g))
     :adj (build-adj-vec (:n-nodes g) src dst cos)}))

(defn- collect-hub-edges
  [bundle ^js remap]
  (let [^js keep-e (array)]
    (dotimes [ei (:n-edges bundle)]
      (let [nu (aget remap (aget ^js (:edge-src bundle) ei))
            nv (aget remap (aget ^js (:edge-dst bundle) ei))]
        (when (and (>= nu 0) (>= nv 0))
          (.push keep-e #js [nu nv (aget ^js (:edge-cos bundle) ei)]))))
    (let [ec (alength keep-e)
          es (js/Uint16Array. ec) ed (js/Uint16Array. ec)
          ew (js/Float32Array. ec)]
      (dotimes [i ec]
        (let [^js e (aget keep-e i)]
          (aset es i (aget e 0)) (aset ed i (aget e 1))
          (aset ew i (aget e 2))))
      {:ec ec :es es :ed ed :ew ew})))

(defn- copy-ranked-nodes!
  [bundle ranked limit ^js remap out-maps]
  (let [{:keys [m-xyz p-xyz s-xyz clu deg titles scores]} out-maps
        ^js degs (:degrees bundle)]
    (dotimes [ni limit]
      (let [oi (nth ranked ni)]
        (aset remap oi ni)
        (copy-xyz-idx! (:manifold-xyz bundle) m-xyz oi ni)
        (copy-xyz-idx! (:pca-xyz bundle) p-xyz oi ni)
        (copy-xyz-idx! (:sphere-xyz bundle) s-xyz oi ni)
        (aset ^js clu ni (aget ^js (:clusters bundle) oi))
        (aset ^js deg ni (aget degs oi))
        (aset ^js titles ni (aget ^js (:titles bundle) oi))
        (aset ^js scores ni (aget ^js (:scores bundle) oi))))))

(defn slice-top-hubs
  "Extracts the top k highest-degree hub nodes and induced edges."
  [bundle k]
  (let [n (:n-nodes bundle) limit (min k n) ^js degs (:degrees bundle)
        ranked (->> (range n) (sort-by (fn [i] [(- (aget degs i)) i]))
                    (take limit) vec)
        remap (doto (js/Int32Array. n) (.fill -1))
        out {:m-xyz (js/Float32Array. (* 3 limit))
             :p-xyz (js/Float32Array. (* 3 limit))
             :s-xyz (js/Float32Array. (* 3 limit))
             :clu (js/Uint8Array. limit) :deg (js/Uint8Array. limit)
             :titles (make-array limit) :scores (make-array limit)}]
    (copy-ranked-nodes! bundle ranked limit remap out)
    (let [{:keys [ec es ed ew]} (collect-hub-edges bundle remap)]
      {:n-nodes limit :n-edges ec :manifold-xyz (:m-xyz out)
       :pca-xyz (:p-xyz out) :sphere-xyz (:s-xyz out)
       :clusters (:clu out) :degrees (:deg out)
       :edge-src es :edge-dst ed :edge-cos ew
       :titles (:titles out) :scores (:scores out)
       :adj (build-adj-vec limit es ed ew)})))

(defn decode-fetched-bundle
  "Decodes EG2G ArrayBuffer and joins parsed JSON metadata arrays."
  [^js buf ^js meta-js]
  (when-let [dec (graph/decode-eg2g-buffer buf)]
    (let [n (:n-nodes dec)
          adj (build-adj-vec n (:edge-src dec) (:edge-dst dec) (:edge-cos dec))]
      (assoc dec :titles (j/get meta-js :titles)
             :scores (j/get meta-js :scores) :adj adj
             :top-hub (j/get-in meta-js [:clusters 0 :hub_id] 0)))))
