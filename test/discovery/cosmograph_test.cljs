(ns discovery.cosmograph-test
  "Unit & property-based tests for discovery.cosmograph-spec and Lesson 15
   (Cosmograph & @cosmograph/cosmos) buffer builders and catalog integration."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.catalog :as catalog]
            [discovery.cosmograph-spec :as cosmos]
            [discovery.lessons.data.l13-graph-embeddings :as d13]
            [discovery.lessons.data.l14-cosmograph :as d14]
            [discovery.lessons.solutions :as solutions]
            [discovery.state :as state]))

(defn- approx=
  ([a b] (approx= a b 1e-4))
  ([a b eps] (<= (js/Math.abs (- (double a) (double b))) eps)))

(defn- next-rng
  [s]
  (let [n (mod (+ (* 1664525 s) 1013904223) 4294967296)]
    [n (/ n 4294967296.0)]))

(defn- gen-3d-coords
  [seed cnt]
  (loop [s seed i 0 out []]
    (if (>= i cnt)
      [s out]
      (let [[s1 u1] (next-rng s) [s2 u2] (next-rng s1)
            [s3 u3] (next-rng s2)]
        (recur s3 (inc i)
               (conj out [(- (* 7.2 u1) 3.6)
                          (- (* 7.2 u2) 3.6)
                          (- (* 7.2 u3) 3.6)]))))))

(deftest cosmograph-projection-and-hex-pbt-test
  (testing "30 randomized 3D inputs project inside [0, 4096]^3 and match 2D XY"
    (loop [seed 1337 idx 0]
      (when (< idx 30)
        (let [[next-s coords] (gen-3d-coords seed (+ 8 (mod idx 15)))
              c2d (cosmos/project-coords-2d
                   coords cosmos/default-space-size 3.6)
              c3d (cosmos/project-coords-3d
                   coords cosmos/default-space-size 3.6)]
          (is (= (count coords) (count c2d) (count c3d)))
          (dotimes [k (count coords)]
            (let [[x2 y2] (nth c2d k)
                  [x3 y3 z3] (nth c3d k)]
              (is (<= 0.0 x3 cosmos/default-space-size))
              (is (<= 0.0 y3 cosmos/default-space-size))
              (is (<= 0.0 z3 cosmos/default-space-size))
              (is (approx= x2 x3 1e-6))
              (is (approx= y2 y3 1e-6))))
          (recur next-s (inc idx))))))
  (testing "hex->rgba-unit produces valid normalized [0..1] 4-vectors"
    (doseq [hex ["#38bdf8" "#f59e0b" "#f472b6" "#050814" "invalid"]]
      (let [rgba (cosmos/hex->rgba-unit hex 0.85)]
        (is (= 4 (count rgba)))
        (is (every? #(and (number? %) (<= 0.0 % 1.0)) rgba))))))

(defn- dist-sq
  [pa pb]
  (reduce + (map (fn [a b] (let [d (- (double a) (double b))] (* d d)))
                 pa pb)))

(deftest cosmograph-anchors-edges-and-config-test
  (testing "8 2D/3D cluster anchors sit inside [200, 3896] with separation"
    (let [a2d (cosmos/cluster-anchors-2d 8 cosmos/default-space-size)
          a3d (cosmos/cluster-anchors-3d 8 cosmos/default-space-size)
          zs (mapv #(nth % 2) a3d)]
      (is (= 8 (count a2d)))
      (is (= 8 (count a3d)))
      (is (> (- (apply max zs) (apply min zs)) 1000.0))
      (doseq [[x y z] a3d]
        (is (<= 200.0 x 3896.0))
        (is (<= 200.0 y 3896.0))
        (is (<= 200.0 z 3896.0)))
      (doseq [i (range 8) j (range (inc i) 8)]
        (is (>= (dist-sq (take 2 (nth a3d i)) (take 2 (nth a3d j)))
                (* 400.0 400.0)))
        (is (>= (dist-sq (nth a3d i) (nth a3d j)) (* 400.0 400.0))))))
  (testing "filter-edges-for-cosmos is monotonic in threshold"
    (let [edges [[0 1 0.91] [1 2 0.74] [2 3 0.61]]
          lo (cosmos/filter-edges-for-cosmos edges 0.60)
          hi (cosmos/filter-edges-for-cosmos edges 0.75)]
      (is (>= (count lo) (count hi)))
      (is (= [[0 1 0.91]] hi))))
  (testing "compile-graph-config clamps physics, Bézier, and 3D camera params"
    (let [cfg (cosmos/compile-graph-config
               {:cosmos/sim-running? true :cosmos/cluster-force 9.0
                :cosmos/repulsion 0.01 :cosmos/curved-links? true
                :cosmos/curve-distance 4.0 :cosmos/curve-weight -1.0
                :cosmos/curve-segments 99 :cosmos/link-style :dashed
                :cosmos/point-shape :star :cosmos/space-mode :3d
                :cosmos/sphere-shading? true :cosmos/depth-fade 2.5
                :cosmos/camera-fov 120.0})]
      (is (= 1.0 (:simulationCluster cfg)))
      (is (= 0.2 (:simulationRepulsion cfg)))
      (is (true? (:curvedLinks cfg)))
      (is (= 1.5 (:curvedLinkControlPointDistance cfg)))
      (is (= 0.1 (:curvedLinkWeight cfg)))
      (is (= 25 (:curvedLinkSegments cfg)))
      (is (= 1 (:linkDefaultStyle cfg)))
      (is (= 6 (:pointDefaultShape cfg)))
      (is (nil? (:spaceSize cfg)))
      (is (= 3 (:spaceDimensions cfg)))
      (is (true? (:pointSphereShading cfg)))
      (is (= 1.0 (:pointDepthFade cfg)))
      (is (= 85.0 (:cameraFov cfg)))
      (is (true? (:cameraRotationInertia cfg))))))

(deftest l14-buffers-spec-and-catalog-test
  (testing "build-cosmos-buffers outputs stride-3 Float32Arrays & adj"
    (let [bundle (d13/synth-to-bundle d13/synthetic-concept-graph)
          spec (d14/scene-spec {:cosmos/seed-layout :pca-2d
                                :cosmos/min-cosine 0.70})
          bufs (d14/build-cosmos-buffers bundle spec)
          n (:n-nodes bundle)]
      (is (= 3 (:dimensions bufs)))
      (is (= (* 3 n) (alength (:positions bufs))))
      (is (= (* 3 n) (alength (:attractors bufs))))
      (is (= (* 4 n) (alength (:colors bufs))))
      (is (= n (alength (:sizes bufs))))
      (is (= (* 2 (:n-kept bufs)) (alength (:links bufs))))
      (is (= 24 (alength (:cluster-positions bufs))))))
  (testing "Lesson 15 legacy contract, hash routing, and 5 solutions pass"
    (let [legacy (d14/scene-spec {})
          legacy-cfg (cosmos/compile-graph-config {})]
      (is (= :2d (:cosmos/space-mode legacy)))
      (is (= 2 (:spaceDimensions (:cosmos/config legacy))))
      (is (= 2 (:spaceDimensions legacy-cfg)))
      (is (false? (:pointSphereShading legacy-cfg)))
      (is (approx= 0.35 (:pointDepthFade legacy-cfg) 1e-6))
      (is (= 45.0 (:cameraFov legacy-cfg)))
      (is (= 8 (count (:cosmos/anchors-2d legacy))))
      (is (= 8 (count (:cosmos/anchors-3d legacy))))
      (is (= 0.5 (:cosmos/curve-distance legacy)))
      (is (approx= 0.95 (:cosmos/point-opacity legacy) 1e-6))
      (is (approx= 0.40 (:cosmos/link-opacity legacy) 1e-6))
      (is (true? (get-in legacy [:cosmos/invariant-check :opacity-bounded?])))
      (is (true? (get-in legacy [:cosmos/invariant-check
                                 :bezier-params-bounded?])))
      (is (true? (get-in legacy [:cosmos/invariant-check
                                 :camera-3d-bounded?]))))
    (is (contains? catalog/valid-ids :15-cosmograph-gpu-graph))
    (is (= :cosmos-gl (:lesson/stage-engine
                       (get catalog/by-id :15-cosmograph-gpu-graph))))
    (is (= :15-cosmograph-gpu-graph
           (state/parse-lesson-hash "#15-cosmograph-gpu-graph" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= :15-cosmograph-gpu-graph
           (state/parse-lesson-hash "#14-cosmograph-gpu-graph" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= 5 (count (get solutions/by-lesson :15-cosmograph-gpu-graph))))
    (doseq [sid [:l14-ex1-gpu-clustering-10k :l14-ex2-collision-curved
                 :l14-ex3-stats-ml-ego-focus :l14-ex4-rational-bezier-arcs
                 :l14-ex5-3d-orbit-cosmos]]
      (let [inv (:cosmos/invariant-check
                 (d14/scene-spec {:lesson/solution sid}))]
        (is (every? true? (vals (select-keys inv [:coords-in-space?
                                                  :anchors-separated?
                                                  :rgba-in-unit-range?
                                                  :forces-bounded?
                                                  :links-valid?
                                                  :bezier-params-bounded?
                                                  :opacity-bounded?
                                                  :camera-3d-bounded?]))))))))

(deftest l15-opacity-config-and-clamping-test
  (testing "point & link opacity preserve 0.0, clamp bounds, and keep blending"
    (let [zcfg (cosmos/compile-graph-config
                {:cosmos/point-opacity 0.0 :cosmos/link-opacity -0.5})
          dcfg (cosmos/compile-graph-config
                {:cosmos/dataset :embeddinggemma-10k :cosmos/curved-links? false
                 :cosmos/link-opacity 0.25 :cosmos/point-opacity 2.5})]
      (is (= 0.0 (:pointOpacity zcfg)))
      (is (= 0.0 (:pointGreyoutOpacity zcfg)))
      (is (= 0.0 (:linkOpacity zcfg)))
      (is (= 1.0 (:pointOpacity dcfg)))
      (is (approx= 0.25 (:linkOpacity dcfg) 1e-6))
      (is (true? (:linkBlending dcfg))))
    (loop [seed 8081 i 0]
      (when (< i 24)
        (let [[s1 u1] (next-rng seed) [s2 u2] (next-rng s1)
              raw-p (if (zero? (mod i 6)) nil (- (* 3.0 u1) 1.0))
              raw-l (if (zero? (mod i 5)) nil (- (* 3.0 u2) 1.0))
              sp (d14/scene-spec {:cosmos/point-opacity raw-p
                                  :cosmos/link-opacity raw-l})]
          (is (<= 0.0 (:cosmos/point-opacity sp) 1.0))
          (is (<= 0.0 (:cosmos/link-opacity sp) 1.0))
          (is (true? (get-in sp [:cosmos/invariant-check :opacity-bounded?])))
          (recur s2 (inc i)))))))

(deftest l15-space-3d-clamping-pbt-test
  (testing "3D config preserves 0.0 depth fade and clamps bounds across 28 runs"
    (let [zcfg (cosmos/compile-graph-config
                {:cosmos/space-mode :3d :cosmos/depth-fade 0.0
                 :cosmos/camera-fov 10.0 :cosmos/sphere-shading? true})]
      (is (= 3 (:spaceDimensions zcfg)))
      (is (= 0.0 (:pointDepthFade zcfg)))
      (is (= 25.0 (:cameraFov zcfg)))
      (is (true? (:pointSphereShading zcfg))))
    (loop [seed 4242 i 0]
      (when (< i 28)
        (let [[s1 u1] (next-rng seed) [s2 u2] (next-rng s1)
              mode (if (even? i) :3d :2d)
              raw-df (case (mod i 7) 0 nil 1 0.0 (- (* 3.0 u1) 1.0))
              raw-fov (when (pos? (mod i 5)) (* 140.0 u2))
              sp (d14/scene-spec {:cosmos/space-mode mode
                                  :cosmos/sphere-shading? (= 0 (mod i 3))
                                  :cosmos/depth-fade raw-df
                                  :cosmos/camera-fov raw-fov})
              cfg (:cosmos/config sp)]
          (is (contains? #{2 3} (:spaceDimensions cfg)))
          (is (= (if (= mode :3d) 3 2) (:spaceDimensions cfg)))
          (is (<= 0.0 (:cosmos/depth-fade sp) 1.0))
          (is (<= 25.0 (:cosmos/camera-fov sp) 85.0))
          (when (= 0.0 raw-df) (is (= 0.0 (:pointDepthFade cfg))))
          (is (true? (get-in sp [:cosmos/invariant-check :camera-3d-bounded?])))
          (recur s2 (inc i)))))))
