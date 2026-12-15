(ns discovery.cosmograph-spec
  "Pure ClojureScript Cosmograph & cosmos.gl specification compiler, coordinate
   projector, typed-palette helper, and topology invariant verifier. Zero host,
   DOM, React, Three.js, or @cosmos.gl/graph imports."
  (:require [clojure.string :as str]
            [discovery.math :as m]))

(def default-space-size
  "Canonical cosmos.gl world coordinate span [0, 4096]."
  4096.0)

(def point-shape-codes
  "PointShape enum integers defined by @cosmos.gl/graph."
  {:circle 0 :square 1 :triangle 2 :diamond 3
   :pentagon 4 :hexagon 5 :star 6})

(def link-style-codes
  "LinkStyle stroke enum integers defined by @cosmos.gl/graph."
  {:solid 0 :dashed 1 :dotted 2})

(def cosmograph-stack
  "Three-tier Cosmograph ecosystem architecture from open GPU kernel to analytics."
  [{:layer/id :cosmos-gl
    :layer/pkg "@cosmos.gl/graph@3.6.1"
    :layer/license "MIT (OpenJS)"
    :layer/role "2D WebGL2/luma.gl GPU force physics & rendering (live here)"}
   {:layer/id :cosmograph-cosmos
    :layer/pkg "@cosmograph/cosmos@2.6.1"
    :layer/license "CC-BY-NC-4.0"
    :layer/role "Adds 3D orbit force layout (spaceDimensions: 3) & depth cueing"}
   {:layer/id :cosmograph-lib
    :layer/pkg "@cosmograph/cosmograph@2.6.1"
    :layer/license "CC-BY-NC-4.0"
    :layer/role "DuckDB-WASM SQL cross-filtering, Parquet, Timeline & vgplot"}])

(def library-comparison
  "Feature comparison from cosmograph.app/library/ plus studio L14 engine."
  [{:engine "Cosmograph (@cosmograph/cosmograph)" :gpu-sim-50k true :render-1m true
    :dim-3d true :cluster-force true :collision-force true :duckdb-sql true}
   {:engine "@cosmos.gl/graph (MIT, Lesson 15)" :gpu-sim-50k true :render-1m true
    :dim-3d false :cluster-force true :collision-force true :duckdb-sql false}
   {:engine "Three.js + Shader (Lesson 14)" :gpu-sim-50k false :render-1m true
    :dim-3d true :cluster-force false :collision-force false :duckdb-sql false}
   {:engine "Sigma.js (WebGL)" :gpu-sim-50k false :render-1m true
    :dim-3d false :cluster-force false :collision-force false :duckdb-sql false}
   {:engine "react-force-graph-3d" :gpu-sim-50k false :render-1m false
    :dim-3d true :cluster-force false :collision-force true :duckdb-sql false}])

(defn hex->rgba-unit
  "Converts '#rrggbb' hex string and alpha [0..1] to normalized [r g b a]."
  [hex alpha]
  (let [s (str/replace (or hex "#94a3b8") #"^#" "")
        r (/ (js/parseInt (subs s 0 2) 16) 255.0)
        g (/ (js/parseInt (subs s 2 4) 16) 255.0)
        b (/ (js/parseInt (subs s 4 6) 16) 255.0)
        a (m/clamp (double (or alpha 1.0)) 0.0 1.0)]
    [(if (js/Number.isNaN r) 0.58 r)
     (if (js/Number.isNaN g) 0.64 g)
     (if (js/Number.isNaN b) 0.72 b)
     a]))

(defn scale-coord
  "Maps centered [-bound, +bound] coordinate into [0, spaceSize] world units."
  [v center half-span coord-bound]
  (let [b (max 1e-6 (double coord-bound))
        norm (m/clamp (/ (double v) b) -1.25 1.25)]
    (+ center (* half-span norm))))

(defn project-coords-2d
  "Projects [x y z] coords into [0, space-sz] 2D coords [x' y']."
  [coords-3d space-sz coord-bound]
  (let [s (double (or space-sz default-space-size))
        c (* 0.5 s)
        hs (* 0.34 s)]
    (mapv (fn [[x y _]]
            [(scale-coord x c hs coord-bound)
             (scale-coord y c hs coord-bound)])
          coords-3d)))

(defn cluster-anchors-2d
  "Places n cluster anchors symmetrically around [2048, 2048] inside space-sz."
  [n-clusters space-sz]
  (let [n (max 1 (int n-clusters))
        c (* 0.5 (double (or space-sz default-space-size)))
        rad (* 0.56 c)]
    (mapv (fn [k]
            (let [ang (* m/two-pi (/ (double k) (double n)))]
              [(+ c (* rad (js/Math.cos ang)))
               (+ c (* rad (js/Math.sin ang)))]))
          (range n))))

(defn filter-edges-for-cosmos
  "Returns edges [u v cos] with cosine >= min-cos."
  [edges min-cos]
  (let [cut (double (or min-cos 0.7))]
    (filterv (fn [[_ _ w]] (>= (double w) cut)) edges)))

(defn- config-forces
  [params]
  (let [dense? (= (:cosmos/dataset params) :embeddinggemma-10k)]
    {:simulationRepulsion (m/clamp (double (or (:cosmos/repulsion params) 1.2))
                                   0.2 3.0)
     :simulationRepulsionSamples (if dense? 8 32)
     :simulationRepulsionQuality (if dense? "fast" "auto")
     :simulationGravity 0.2
     :simulationCenter 0.05
     :simulationLinkSpring (m/clamp
                            (double (or (:cosmos/link-spring params) 1.0))
                            0.2 2.5)
     :simulationLinkDistance 12
     :simulationFriction 0.85
     :simulationDecay 3200}))

(defn- config-constraints
  [params]
  {:simulationCluster (m/clamp (double (or (:cosmos/cluster-force params) 0.35))
                               0.0 1.0)
   :simulationAttractor (m/clamp (double (or (:cosmos/attractor-force params) 0.0))
                                 0.0 1.0)
   :simulationCollision (m/clamp (double (or (:cosmos/collision params) 0.0))
                                 0.0 1.0)
   :simulationCollisionPadding 1.5})

(defn- clamp-unit
  [v fallback]
  (m/clamp (double (if (number? v) v fallback)) 0.0 1.0))

(defn- config-points
  [params]
  (let [pt-op (clamp-unit (:cosmos/point-opacity params) 0.95)]
    {:backgroundColor "#050814"
     :pointDefaultShape (get point-shape-codes (:cosmos/point-shape params) 0)
     :pointSizeScale 1.0
     :pointOpacity pt-op
     :pointDefaultStrokeWidth 0.8
     :pointDefaultStrokeColor "auto"
     :pointStrokeContrast 0.08
     :pointGreyoutOpacity (min 0.12 (* 0.15 pt-op))
     :renderHoveredPointRing true
     :hoveredPointRingColor "#f8fafc"
     :focusedPointRingColor "#fde047"}))

(defn- config-links
  [params]
  (let [curved? (boolean (:cosmos/curved-links? params))
        link-op (clamp-unit (:cosmos/link-opacity params) 0.40)
        dense? (and (= (:cosmos/dataset params) :embeddinggemma-10k)
                    (not curved?)
                    (>= link-op 0.99))
        cdist (m/clamp (double (or (:cosmos/curve-distance params) 0.5))
                       0.0 1.5)
        cw (m/clamp (double (or (:cosmos/curve-weight params) 0.8)) 0.1 2.0)
        csegs (m/clamp (int (or (:cosmos/curve-segments params) 19)) 5 25)]
    {:renderLinks true :linkDefaultWidth 1.0 :linkOpacity link-op
     :linkDefaultStyle (get link-style-codes (:cosmos/link-style params) 0)
     :linkColorInterpolateFromEndpoints true :linkBlending (not dense?)
     :curvedLinks curved? :curvedLinkSegments csegs :curvedLinkWeight cw
     :curvedLinkControlPointDistance cdist}))

(defn compile-graph-config
  "Compiles pure Lesson 14 EDN parameters into GraphConfigInterface map."
  [params]
  (merge
   {:enableSimulation (boolean (:cosmos/sim-running? params))
    :enableDrag true
    :enableZoom true
    :scalePointsOnZoom true
    :fitViewOnInit true
    :fitViewDelay 150
    :fitViewPadding 0.14
    :transitionDuration 250
    :rescalePositions false
    :randomSeed 42}
   (config-forces params)
   (config-constraints params)
   (config-points params)
   (config-links params)))

(defn- pairwise-anchors-ok?
  [anchors min-sep]
  (let [n (count anchors)]
    (if (< n 2)
      true
      (every? true?
              (for [i (range n) j (range (inc i) n)
                    :let [[ax ay] (nth anchors i)
                          [bx by] (nth anchors j)
                          dx (- ax bx) dy (- ay by)]]
                (>= (+ (* dx dx) (* dy dy)) (* min-sep min-sep)))))))

(defn- rgba-valid?
  [rgba-colors]
  (every? (fn [rgba]
            (and (= 4 (count rgba))
                 (every? #(and (number? %) (<= 0.0 % 1.0)) rgba)))
          rgba-colors))

(defn- links-valid?
  [links n-nodes]
  (every? (fn [[u v w]]
            (and (integer? u) (integer? v)
                 (<= 0 u (dec n-nodes)) (<= 0 v (dec n-nodes))
                 (<= -1.0 (double w) 1.0)))
          links))

(defn- active-forces
  [cfg]
  (cond-> [:many-body :link-spring :gravity]
    (pos? (double (:simulationCluster cfg 0))) (conj :clustering)
    (pos? (double (:simulationAttractor cfg 0))) (conj :attractor)
    (pos? (double (:simulationCollision cfg 0))) (conj :collision)))

(defn- bezier-cfg-ok?
  [cfg]
  (and (<= 0.0 (double (:curvedLinkControlPointDistance cfg 0.5)) 1.5)
       (<= 0.1 (double (:curvedLinkWeight cfg 0.8)) 2.0)
       (<= 5 (int (:curvedLinkSegments cfg 19)) 25)))

(defn- opacity-cfg-ok?
  [cfg]
  (and (<= 0.0 (double (:pointOpacity cfg 0.95)) 1.0)
       (<= 0.0 (double (:linkOpacity cfg 0.40)) 1.0)))

(defn check-cosmos-invariants
  "Verifies coordinate scaling, cluster separation, RGBA range, and config."
  [{:keys [config coords-2d anchors rgba-colors links n-nodes seed-layout]}]
  (let [in-space? (every? (fn [[x y]] (and (<= -512.0 x 4608.0)
                                           (<= -512.0 y 4608.0)))
                          coords-2d)
        forces-ok? (and (<= 0.2 (:simulationRepulsion config) 3.0)
                        (<= 0.0 (:simulationCluster config) 1.0)
                        (<= 0.0 (:simulationCollision config) 1.0)
                        (<= 0.0 (:simulationAttractor config) 1.0))]
    {:engine "@cosmos.gl/graph@3.6.1 (MIT WebGL2)"
     :seed-layout seed-layout :n-nodes n-nodes :n-visible-links (count links)
     :active-forces (active-forces config) :coords-in-space? in-space?
     :anchors-separated? (pairwise-anchors-ok? anchors 400.0)
     :rgba-in-unit-range? (rgba-valid? rgba-colors) :forces-bounded? forces-ok?
     :links-valid? (links-valid? links n-nodes)
     :bezier-params-bounded? (bezier-cfg-ok? config)
     :opacity-bounded? (opacity-cfg-ok? config)}))
