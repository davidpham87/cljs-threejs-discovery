(ns discovery.cosmograph-test
  "Unit & property-based tests for discovery.cosmograph-spec and Lesson 15
   (Cosmograph & @cosmos.gl/graph) buffer builders and catalog integration."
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
  (testing "30 randomized 3D inputs project inside [0, 4096] 2D cosmos space"
    (loop [seed 1337 idx 0]
      (when (< idx 30)
        (let [[next-s coords] (gen-3d-coords seed (+ 8 (mod idx 15)))
              c2d (cosmos/project-coords-2d
                   coords cosmos/default-space-size 3.6)]
          (is (= (count coords) (count c2d)))
          (doseq [[x y] c2d]
            (is (<= 0.0 x cosmos/default-space-size))
            (is (<= 0.0 y cosmos/default-space-size)))
          (recur next-s (inc idx))))))
  (testing "hex->rgba-unit produces valid normalized [0..1] 4-vectors"
    (doseq [hex ["#38bdf8" "#f59e0b" "#f472b6" "#050814" "invalid"]]
      (let [rgba (cosmos/hex->rgba-unit hex 0.85)]
        (is (= 4 (count rgba)))
        (is (every? #(and (number? %) (<= 0.0 % 1.0)) rgba))))))

(deftest cosmograph-anchors-edges-and-config-test
  (testing "8 cluster anchors sit on symmetric circle with large separation"
    (let [anchors (cosmos/cluster-anchors-2d 8 cosmos/default-space-size)]
      (is (= 8 (count anchors)))
      (doseq [[x y] anchors]
        (is (<= 200.0 x 3896.0))
        (is (<= 200.0 y 3896.0)))))
  (testing "filter-edges-for-cosmos is monotonic in threshold"
    (let [edges [[0 1 0.91] [1 2 0.74] [2 3 0.61]]
          lo (cosmos/filter-edges-for-cosmos edges 0.60)
          hi (cosmos/filter-edges-for-cosmos edges 0.75)]
      (is (>= (count lo) (count hi)))
      (is (= [[0 1 0.91]] hi))))
  (testing "compile-graph-config clamps physics & rational Bézier params"
    (let [cfg (cosmos/compile-graph-config
               {:cosmos/sim-running? true :cosmos/cluster-force 9.0
                :cosmos/repulsion 0.01 :cosmos/curved-links? true
                :cosmos/curve-distance 4.0 :cosmos/curve-weight -1.0
                :cosmos/curve-segments 99 :cosmos/link-style :dashed
                :cosmos/point-shape :star})]
      (is (= 1.0 (:simulationCluster cfg)))
      (is (= 0.2 (:simulationRepulsion cfg)))
      (is (true? (:curvedLinks cfg)))
      (is (= 1.5 (:curvedLinkControlPointDistance cfg)))
      (is (= 0.1 (:curvedLinkWeight cfg)))
      (is (= 25 (:curvedLinkSegments cfg)))
      (is (= 1 (:linkDefaultStyle cfg)))
      (is (= 6 (:pointDefaultShape cfg)))
      (is (nil? (:spaceSize cfg)))
      (is (nil? (:spaceDimensions cfg))))))

(deftest l14-buffers-spec-and-catalog-test
  (testing "build-cosmos-buffers outputs stride-2 Float32Arrays & adj"
    (let [bundle (d13/synth-to-bundle d13/synthetic-concept-graph)
          spec (d14/scene-spec {:cosmos/seed-layout :pca-2d
                                :cosmos/min-cosine 0.70})
          bufs (d14/build-cosmos-buffers bundle spec)
          n (:n-nodes bundle)]
      (is (= (* 2 n) (alength (:positions bufs))))
      (is (= (* 2 n) (alength (:attractors bufs))))
      (is (= (* 4 n) (alength (:colors bufs))))
      (is (= n (alength (:sizes bufs))))
      (is (= (* 2 (:n-kept bufs)) (alength (:links bufs))))
      (is (= 16 (alength (:cluster-positions bufs))))))
  (testing "Lesson 15 legacy contract, hash routing, and 4 solutions pass"
    (let [legacy (d14/scene-spec {})]
      (is (= 0.5 (:cosmos/curve-distance legacy)))
      (is (approx= 0.95 (:cosmos/point-opacity legacy) 1e-6))
      (is (approx= 0.40 (:cosmos/link-opacity legacy) 1e-6))
      (is (true? (get-in legacy [:cosmos/invariant-check :opacity-bounded?])))
      (is (true? (get-in legacy [:cosmos/invariant-check
                                 :bezier-params-bounded?]))))
    (is (contains? catalog/valid-ids :15-cosmograph-gpu-graph))
    (is (= :cosmos-gl (:lesson/stage-engine
                       (get catalog/by-id :15-cosmograph-gpu-graph))))
    (is (= :15-cosmograph-gpu-graph
           (state/parse-lesson-hash "#15-cosmograph-gpu-graph" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= :15-cosmograph-gpu-graph
           (state/parse-lesson-hash "#14-cosmograph-gpu-graph" catalog/valid-ids
                                    catalog/legacy-hash-aliases)))
    (is (= 4 (count (get solutions/by-lesson :15-cosmograph-gpu-graph))))
    (doseq [sid [:l14-ex1-gpu-clustering-10k :l14-ex2-collision-curved
                 :l14-ex3-stats-ml-ego-focus :l14-ex4-rational-bezier-arcs]]
      (let [inv (:cosmos/invariant-check
                 (d14/scene-spec {:lesson/solution sid}))]
        (is (every? true? (vals (select-keys inv [:coords-in-space?
                                                  :anchors-separated?
                                                  :rgba-in-unit-range?
                                                  :forces-bounded?
                                                  :links-valid?
                                                  :bezier-params-bounded?
                                                  :opacity-bounded?]))))))))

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
