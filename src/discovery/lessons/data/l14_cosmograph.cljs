(ns discovery.lessons.data.l14-cosmograph
  "Pure ClojureScript defaults, solution overrides, typed-array buffer builder,
   and scene-spec compiler for Lesson 15 (Cosmograph & @cosmograph/cosmos).
   Zero DOM, React, Reagent, Three.js, or @cosmograph/cosmos imports."
  (:require [discovery.cosmograph-spec :as cosmos]
            [discovery.lessons.data.l13-graph-embeddings :as d13]
            [discovery.math :as m]))

(def ^:private cluster-key->idx
  (into {} (map (juxt :key :id)) d13/eg2-clusters))

(def defaults
  "Initial Lesson 15 parameter map."
  {:cosmos/dataset :ego-hubs-500
   :cosmos/space-mode :2d
   :cosmos/seed-layout :manifold-xy
   :cosmos/sim-running? true
   :cosmos/sphere-shading? false
   :cosmos/depth-fade 0.35
   :cosmos/camera-fov 45
   :cosmos/cluster-force 0.35
   :cosmos/attractor-force 0.0
   :cosmos/collision 0.0
   :cosmos/repulsion 1.2
   :cosmos/link-spring 1.0
   :cosmos/curved-links? false
   :cosmos/curve-distance 0.5
   :cosmos/curve-weight 0.8
   :cosmos/curve-segments 19
   :cosmos/link-style :solid
   :cosmos/point-shape :circle
   :cosmos/point-opacity 0.95
   :cosmos/link-opacity 0.40
   :cosmos/min-cosine 0.72
   :cosmos/cluster-filter :all})

(def solution-overrides
  "Clickable exercise preset overrides keyed by :solution/id."
  {:l14-ex1-gpu-clustering-10k
   {:cosmos/dataset :embeddinggemma-10k
    :cosmos/seed-layout :manifold-xy :cosmos/sim-running? true
    :cosmos/cluster-force 0.65 :cosmos/attractor-force 0.0
    :cosmos/collision 0.0 :cosmos/repulsion 1.4 :cosmos/link-spring 1.0
    :cosmos/curved-links? false :cosmos/curve-distance 0.5
    :cosmos/curve-weight 0.8 :cosmos/curve-segments 19
    :cosmos/link-style :solid :cosmos/point-shape :circle
    :cosmos/min-cosine 0.76 :cosmos/cluster-filter :all}
   :l14-ex2-collision-curved
   {:cosmos/dataset :ego-hubs-500
    :cosmos/seed-layout :pca-2d :cosmos/sim-running? true
    :cosmos/cluster-force 0.20 :cosmos/attractor-force 0.35
    :cosmos/collision 0.85 :cosmos/repulsion 1.0 :cosmos/link-spring 1.0
    :cosmos/curved-links? true :cosmos/curve-distance 0.65
    :cosmos/curve-weight 0.9 :cosmos/curve-segments 19
    :cosmos/link-style :dashed :cosmos/point-shape :hexagon
    :cosmos/min-cosine 0.72 :cosmos/cluster-filter :all}
   :l14-ex3-stats-ml-ego-focus
   {:cosmos/dataset :ego-hubs-500
    :cosmos/seed-layout :manifold-xy :cosmos/sim-running? true
    :cosmos/cluster-force 0.45 :cosmos/attractor-force 0.15
    :cosmos/collision 0.25 :cosmos/repulsion 1.1 :cosmos/link-spring 1.0
    :cosmos/curved-links? true :cosmos/curve-distance 0.55
    :cosmos/curve-weight 0.85 :cosmos/curve-segments 19
    :cosmos/link-style :solid :cosmos/point-shape :star
    :cosmos/min-cosine 0.74 :cosmos/cluster-filter :c4}
   :l14-ex4-rational-bezier-arcs
   {:cosmos/dataset :ego-hubs-500
    :cosmos/seed-layout :manifold-xy :cosmos/sim-running? true
    :cosmos/cluster-force 0.20 :cosmos/attractor-force 0.35
    :cosmos/collision 0.35 :cosmos/repulsion 0.9 :cosmos/link-spring 1.0
    :cosmos/curved-links? true :cosmos/curve-distance 1.05
    :cosmos/curve-weight 1.5 :cosmos/curve-segments 23
    :cosmos/link-style :solid :cosmos/point-shape :diamond
    :cosmos/min-cosine 0.72 :cosmos/cluster-filter :all}
   :l14-ex5-3d-orbit-cosmos
   {:cosmos/dataset :ego-hubs-500
    :cosmos/space-mode :3d
    :cosmos/seed-layout :manifold-xy
    :cosmos/sim-running? true
    :cosmos/sphere-shading? true
    :cosmos/depth-fade 0.40
    :cosmos/camera-fov 50
    :cosmos/cluster-force 0.15
    :cosmos/attractor-force 0.20
    :cosmos/collision 0.35
    :cosmos/repulsion 2.2
    :cosmos/link-spring 1.0
    :cosmos/curved-links? true
    :cosmos/curve-distance 0.45
    :cosmos/curve-weight 0.85
    :cosmos/curve-segments 15
    :cosmos/link-style :solid
    :cosmos/point-shape :circle
    :cosmos/point-opacity 0.95
    :cosmos/link-opacity 0.45
    :cosmos/min-cosine 0.72
    :cosmos/cluster-filter :all}})

(defn- clamp-unit
  [v fallback]
  (m/clamp (double (if (number? v) v fallback)) 0.0 1.0))

(defn- sanitize-space-3d
  [merged]
  (let [fov-raw (:cosmos/camera-fov merged)
        fov (m/clamp (double (if (number? fov-raw) fov-raw 45.0)) 25.0 85.0)]
    {:cosmos/space-mode (if (= :3d (:cosmos/space-mode merged)) :3d :2d)
     :cosmos/sphere-shading? (boolean (:cosmos/sphere-shading? merged))
     :cosmos/depth-fade (clamp-unit (:cosmos/depth-fade merged) 0.35)
     :cosmos/camera-fov fov}))

(defn- sanitize-params
  [merged]
  (let [cd (m/clamp (double (or (:cosmos/curve-distance merged) 0.5)) 0.0 1.5)
        cw (m/clamp (double (or (:cosmos/curve-weight merged) 0.8)) 0.1 2.0)
        cs (m/clamp (int (or (:cosmos/curve-segments merged) 19)) 5 25)
        po (clamp-unit (:cosmos/point-opacity merged) 0.95)
        lo (clamp-unit (:cosmos/link-opacity merged) 0.40)
        mc (m/clamp (double (or (:cosmos/min-cosine merged) 0.72)) 0.58 0.92)]
    (merge merged
           (sanitize-space-3d merged)
           {:cosmos/min-cosine mc :cosmos/curve-distance cd
            :cosmos/curve-weight cw :cosmos/curve-segments cs
            :cosmos/point-opacity po :cosmos/link-opacity lo
            :cosmos/seed-layout (or (:cosmos/seed-layout merged) :manifold-xy)
            :cosmos/dataset (or (:cosmos/dataset merged) :ego-hubs-500)
            :cosmos/cluster-filter (or (:cosmos/cluster-filter merged) :all)
            :cosmos/point-shape (or (:cosmos/point-shape merged) :circle)
            :cosmos/link-style (or (:cosmos/link-style merged) :solid)})))

(defn- compute-spec-invariants
  [merged cfg]
  (let [g d13/synthetic-concept-graph
        seed (:cosmos/seed-layout merged)
        src (if (= seed :pca-2d) (:pca-coords g) (:manifold-coords g))
        c3d (cosmos/project-coords-3d src cosmos/default-space-size 3.6)
        anchors-2d (cosmos/cluster-anchors-2d 8 cosmos/default-space-size)
        anchors-3d (cosmos/cluster-anchors-3d 8 cosmos/default-space-size)
        rgba (mapv #(cosmos/hex->rgba-unit % 0.92) d13/cluster-palette)
        vis (cosmos/filter-edges-for-cosmos (:edges g)
                                            (:cosmos/min-cosine merged))]
    {:anchors-2d anchors-2d
     :anchors-3d anchors-3d
     :inv (cosmos/check-cosmos-invariants
           {:config cfg :coords-3d c3d :anchors anchors-3d
            :rgba-colors rgba :links vis :n-nodes (:n-nodes g)
            :seed-layout seed})}))

(defn scene-spec
  "Compiles Lesson 15 parameters into pure Cosmograph config, comparison,
   cluster metadata, and live 2D/3D geometry/force invariants."
  [params]
  (let [ovr (when-let [s (:lesson/solution params)] (get solution-overrides s))
        merged (sanitize-params (merge defaults params ovr))
        cfg (cosmos/compile-graph-config merged)
        {:keys [anchors-2d anchors-3d inv]} (compute-spec-invariants merged cfg)
        cf (:cosmos/cluster-filter merged)
        cidx (if (= cf :all) -1 (get cluster-key->idx cf -1))]
    (assoc merged
           :cosmos/cluster-index cidx
           :cosmos/config cfg
           :cosmos/anchors-2d anchors-2d
           :cosmos/anchors-3d anchors-3d
           :cosmos/stack-layers cosmos/cosmograph-stack
           :cosmos/comparison cosmos/library-comparison
           :cosmos/clusters d13/eg2-clusters
           :cosmos/invariant-check inv)))

(defn- fill-positions-and-attractors
  [^js xyz-3d n-nodes]
  (let [pos (js/Float32Array. (* 3 n-nodes))
        attr (js/Float32Array. (* 3 n-nodes))
        c (* 0.5 cosmos/default-space-size)
        hs (* 0.34 cosmos/default-space-size)]
    (dotimes [i n-nodes]
      (let [b (* 3 i)
            x (cosmos/scale-coord (aget xyz-3d b) c hs 3.6)
            y (cosmos/scale-coord (aget xyz-3d (+ b 1)) c hs 3.6)
            z (cosmos/scale-coord (aget xyz-3d (+ b 2)) c hs 3.6)]
        (aset pos b x) (aset pos (+ b 1) y) (aset pos (+ b 2) z)
        (aset attr b x) (aset attr (+ b 1) y) (aset attr (+ b 2) z)))
    [pos attr]))

(defn- fill-colors-and-sizes
  [palette-rgba ^js clusters ^js degrees n-nodes]
  (let [cols (js/Float32Array. (* 4 n-nodes))
        szs (js/Float32Array. n-nodes)
        pt-cl (make-array n-nodes)]
    (dotimes [i n-nodes]
      (let [cid (mod (aget clusters i) (count palette-rgba))
            [r g b a] (nth palette-rgba cid)
            cb (* 4 i) deg (/ (aget degrees i) 255.0)]
        (aset cols cb r) (aset cols (+ cb 1) g)
        (aset cols (+ cb 2) b) (aset cols (+ cb 3) a)
        (aset szs i (+ 3.6 (* 7.8 deg)))
        (aset pt-cl i cid)))
    [cols szs pt-cl]))

(defn- build-links-and-adj
  [bundle min-cos]
  (let [ne (:n-edges bundle) n (:n-nodes bundle)
        ^js es (:edge-src bundle) ^js ed (:edge-dst bundle)
        ^js ec (:edge-cos bundle)
        ^js kept (array) ^js by-node (make-array n)]
    (dotimes [i n] (aset by-node i (array)))
    (dotimes [ei ne]
      (when (>= (aget ec ei) min-cos)
        (let [li (alength kept) u (aget es ei) v (aget ed ei)]
          (.push kept #js [u v])
          (.push (aget by-node u) li)
          (.push (aget by-node v) li))))
    (let [m (alength kept) links (js/Float32Array. (* 2 m))]
      (dotimes [k m]
        (let [^js pair (aget kept k) b (* 2 k)]
          (aset links b (aget pair 0)) (aset links (+ b 1) (aget pair 1))))
      {:links links :n-kept m :link-by-node by-node})))

(defn- build-anchors-flat
  []
  (let [anchors (cosmos/cluster-anchors-3d 8 cosmos/default-space-size)
        out (make-array (* 3 (count anchors)))]
    (dotimes [i (count anchors)]
      (let [[x y z] (nth anchors i) b (* 3 i)]
        (aset out b x) (aset out (+ b 1) y) (aset out (+ b 2) z)))
    out))

(defn build-cosmos-buffers
  "Builds stride-3 typed WebGL buffers and cluster/link indices for Cosmos."
  [bundle spec]
  (let [n (:n-nodes bundle)
        src-xyz (if (= :pca-2d (:cosmos/seed-layout spec))
                  (:pca-xyz bundle)
                  (:manifold-xyz bundle))
        [pos attr] (fill-positions-and-attractors src-xyz n)
        pal (mapv #(cosmos/hex->rgba-unit % 0.92) d13/cluster-palette)
        [cols szs pt-cl] (fill-colors-and-sizes pal (:clusters bundle)
                                                (:degrees bundle) n)
        link-data (build-links-and-adj bundle (:cosmos/min-cosine spec))]
    (assoc link-data
           :n-nodes n :dimensions 3
           :positions pos :attractors attr
           :colors cols :sizes szs
           :point-clusters pt-cl
           :cluster-positions (build-anchors-flat))))

(defn cluster-highlight-ids
  "Returns JS array of node indices in cluster cidx, or nil when cidx < 0."
  [bundle cidx]
  (when (and bundle (>= cidx 0))
    (let [n (:n-nodes bundle)
          ^js cl (:clusters bundle)
          ^js out (array)]
      (dotimes [i n]
        (when (= (aget cl i) cidx) (.push out i)))
      out)))
