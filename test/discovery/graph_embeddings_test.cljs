(ns discovery.graph-embeddings-test
  "Unit & property tests for discovery.graph, discovery.bezier, and Lesson 14."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.bezier :as bezier]
            [discovery.catalog :as catalog]
            [discovery.graph :as graph]
            [discovery.lessons.data.l13-graph-embeddings :as d13]
            [discovery.lessons.solutions :as solutions]
            [discovery.state :as state]))

(defn- approx=
  ([a b] (approx= a b 1e-3))
  ([a b eps] (<= (js/Math.abs (- (double a) (double b))) eps)))

(defn- next-rng
  [s]
  (let [n (mod (+ (* 1664525 s) 1013904223) 4294967296)]
    [n (/ n 4294967296.0)]))

(defn- rand-pts-3d
  [seed cnt]
  (loop [i 0 s seed out []]
    (if (>= i cnt)
      [out s]
      (let [[sa x] (next-rng s) [sb y] (next-rng sa) [sc z] (next-rng sb)]
        (recur (inc i) sc (conj out [(- (* 7.0 x) 3.5) (- (* 7.0 y) 3.5)
                                     (- (* 7.0 z) 3.5)]))))))

(defn- gen-random-graph
  [seed idx]
  (let [n (+ 6 (* 3 (mod idx 7)))
        [s1 u1] (next-rng seed)
        [coords s2] (rand-pts-3d s1 n)
        edges (vec (for [i (range (dec n))]
                     [i (inc i) (+ 0.25 (* 0.7 (mod (+ u1 (* 0.13 i)) 1.0)))]))
        clu (mapv #(mod % 8) (range n))
        deg (mapv #(mod (* 31 %) 255) (range n))]
    [s2 {:manifold-xyz coords :pca-xyz coords :clusters clu
         :degrees deg :edges edges :n-clusters 8 :coord-scale 4.0}]))

(deftest eg2g-binary-roundtrip-pbt-test
  (testing "24 randomized graphs round-trip through EG2G encode/decode"
    (loop [seed 4242 i 0]
      (when (< i 24)
        (let [[next-s g] (gen-random-graph seed i)
              dec (graph/decode-eg2g-buffer (graph/encode-eg2g-buffer g))
              m-xyz (:manifold-xyz dec)]
          (is (some? dec))
          (is (= (count (:manifold-xyz g)) (:n-nodes dec)))
          (is (= (count (:edges g)) (:n-edges dec)))
          (dotimes [k (count (:manifold-xyz g))]
            (let [[ox oy oz] (nth (:manifold-xyz g) k) b (* 3 k)]
              (is (approx= ox (aget m-xyz b) 5e-4))
              (is (approx= oy (aget m-xyz (+ b 1)) 5e-4))
              (is (approx= oz (aget m-xyz (+ b 2)) 5e-4))))
          (is (= (:clusters g) (vec (array-seq (:clusters dec)))))
          (is (nil? (graph/decode-eg2g-header (js/ArrayBuffer. 8))))
          (recur next-s (inc i)))))))

(deftest sphere-projection-cosine-filter-and-ego-test
  (testing "project-to-sphere preserves exact target norm including origin"
    (let [pts [[0.0 0.0 0.0] [3.0 -4.0 1.2] [-0.2 0.5 0.9]]
          sph (graph/project-to-sphere pts 3.45)]
      (doseq [[x y z] sph]
        (is (approx= 3.45 (js/Math.sqrt (+ (* x x) (* y y) (* z z))) 1e-6)))))
  (testing "filter-edges is monotonic in min-cosine and respects cluster"
    (let [edges [[0 1 0.90] [1 2 0.72] [2 3 0.65] [0 3 0.85]]
          clu [0 0 1 0]]
      (is (>= (count (graph/filter-edges edges 0.60 clu -1))
              (count (graph/filter-edges edges 0.80 clu -1))))
      (is (= #{[0 1 0.90] [0 3 0.85]}
             (set (graph/filter-edges edges 0.80 clu -1))))
      (is (= #{[0 1 0.90] [0 3 0.85]}
             (set (graph/filter-edges edges 0.60 clu 0))))))
  (testing "adjacency-index and ego-subgraph preserve symmetry"
    (let [adj (graph/adjacency-index 3 [[0 1 0.88] [1 2 0.75] [0 2 0.62]])]
      (is (contains? (set (map :id (:ego/neighbors (graph/ego-subgraph adj 0))))
                     1))
      (is (contains? (set (map :id (:ego/neighbors (graph/ego-subgraph adj 1))))
                     0)))))

(deftest bezier-curves-and-bundling-pbt-test
  (testing "30 random 3D edges satisfy Bézier invariants across 4 modes"
    (loop [seed 9091 i 0]
      (when (< i 30)
        (let [[pts next-s] (rand-pts-3d seed 4)
              [p0 p1 cs cd] pts]
          (doseq [m [:straight :quadratic :cubic :bundled] h [0.0 0.4 0.85]]
            (let [inv (bezier/check-bezier-invariants
                       m p0 p1 {:curvature h :segments 12 :c-src cs :c-dst cd})]
              (is (every? true? (vals inv)))))
          (let [q (bezier/eval-quadratic p0 cs p1 0.37)
                rq (bezier/eval-rational-quadratic p0 cs p1 1.0 0.37)]
            (dotimes [k 3] (is (approx= (nth q k) (nth rq k) 1e-6))))
          (recur next-s (inc i))))))
  (testing "flat Float32 centroids match pure vector centroids"
    (let [b (d13/synth-to-bundle d13/synthetic-concept-graph)
          pure-c (bezier/compute-cluster-centroids
                  (:manifold-coords d13/synthetic-concept-graph)
                  (:clusters d13/synthetic-concept-graph) 4)
          flat-c (bezier/compute-centroids-flat
                  (:manifold-xyz b) (:clusters b) (:n-nodes b) 4)]
      (dotimes [k 4]
        (let [[px py pz] (nth pure-c k) o (* 3 k)]
          (is (approx= px (aget flat-c o) 1e-4))
          (is (approx= py (aget flat-c (+ o 1)) 1e-4))
          (is (approx= pz (aget flat-c (+ o 2)) 1e-4)))))))

(deftest force-layout-and-l14-scene-spec-test
  (testing "all layouts & legacy contract satisfy graph + bezier invariants"
    (let [legacy (d13/scene-spec {})]
      (is (= :quadratic (:graph/edge-curve legacy)))
      (is (approx= 0.9 (:graph/node-opacity legacy) 1e-6))
      (is (approx= 0.55 (:graph/edge-opacity legacy) 1e-6))
      (is (true? (get-in legacy [:graph/invariant-check :opacity-bounded?])))
      (is (true? (get-in legacy [:graph/invariant-check :bezier-valid?]))))
    (doseq [lay [:manifold :pca :sphere]
            ds [:embeddinggemma-10k :ego-hubs-500 :synthetic-small]]
      (let [inv (:graph/invariant-check
                 (d13/scene-spec {:graph/layout lay :graph/dataset ds}))]
        (is (= lay (:layout inv)))
        (is (every? true? (vals (select-keys inv [:coords-finite?
                                                  :sphere-normalized?
                                                  :edges-valid?
                                                  :cosines-bounded?
                                                  :opacity-bounded?
                                                  :bezier-valid?])))))))
  (testing "catalog entry, hash routing, legacy alias, and 4 solutions pass"
    (is (contains? catalog/valid-ids :14-graph-embeddinggemma2))
    (is (= :14-graph-embeddinggemma2
           (state/parse-lesson-hash
            "#13-graph-embeddinggemma2" catalog/valid-ids
            catalog/legacy-hash-aliases)))
    (is (= 4 (count (get solutions/by-lesson :14-graph-embeddinggemma2))))
    (doseq [sid [:l13-ex1-manifold-clusters :l13-ex2-pca-vs-sphere
                 :l13-ex3-ego-hubs-topology :l13-ex4-bezier-bundled-arcs]]
      (let [inv (:graph/invariant-check
                 (d13/scene-spec {:lesson/solution sid}))]
        (is (true? (:bezier-valid? inv)))
        (is (true? (:opacity-bounded? inv)))
        (is (true? (:coords-finite? inv)))))))

(deftest l14-opacity-clamping-pbt-test
  (testing "explicit 0.0 and 24 random opacities clamp cleanly to [0.0, 1.0]"
    (let [zeroed (d13/scene-spec {:graph/node-opacity 0.0
                                  :graph/edge-opacity 0.0})]
      (is (= 0.0 (:graph/node-opacity zeroed)))
      (is (= 0.0 (:graph/edge-opacity zeroed)))
      (is (true? (get-in zeroed [:graph/invariant-check :opacity-bounded?]))))
    (loop [seed 7001 i 0]
      (when (< i 24)
        (let [[s1 u1] (next-rng seed) [s2 u2] (next-rng s1)
              raw-n (if (zero? (mod i 6)) nil (- (* 3.0 u1) 1.0))
              raw-e (if (zero? (mod i 5)) nil (- (* 3.0 u2) 1.0))
              sp (d13/scene-spec {:graph/node-opacity raw-n
                                  :graph/edge-opacity raw-e})]
          (is (<= 0.0 (:graph/node-opacity sp) 1.0))
          (is (<= 0.0 (:graph/edge-opacity sp) 1.0))
          (is (true? (get-in sp [:graph/invariant-check :opacity-bounded?])))
          (recur s2 (inc i)))))))
