(ns discovery.wave4-networks-test
  "Unit & seeded PBT tests for Wave 4 networks: graph analytics (PageRank,
   HITS, degree, closeness, betweenness, BFS hops, components, convex hull,
   supernodes), cosmos_ir, d3graph, elasticgraph, radialgraph, and 17-block
   dual-target parity."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.blocks.catalog :as bcat]
            [discovery.blocks.d3graph :as d3graph]
            [discovery.blocks.elasticgraph :as elasticgraph]
            [discovery.blocks.radialgraph :as radialgraph]
            [discovery.cosmograph-spec :as cosmos]
            [discovery.ir :as ir]
            [discovery.layouts.graph-centrality :as cent]
            [discovery.layouts.graph-core :as gc]
            [discovery.layouts.graph-hull :as gh]
            [discovery.layouts.graph-layout :as gl]
            [discovery.pbt :as pbt]
            [discovery.platform :as p]
            [discovery.render.cosmos-ir :as cosmos-ir]
            [discovery.render.r3f-plan :as r3f-plan]
            [discovery.render.svg :as svg]))

(defn- gen-random-graph
  [rng directed?]
  (let [[r1 n] (pbt/gen-int rng 2 12)
        ids (mapv #(str "n" %) (range n))
        [r2 gids] (pbt/gen-vector r1 n #(pbt/gen-element % ["g0" "g1" "g2"]))
        nodes (mapv (fn [id gid] {:id id :group gid}) ids gids)
        [r3 m] (pbt/gen-int r2 0 (* n 2))
        [r4 edges] (pbt/gen-vector
                    r3 m
                    (fn [rx]
                      (let [[ra u] (pbt/gen-element rx ids)
                            [rb v] (pbt/gen-element ra ids)
                            [rc w] (pbt/gen-double rb 0.1 5.0)]
                        [rc {:source u :target v :weight w}])))]
    [r4 (gc/canonicalize-graph {:nodes nodes :edges edges}
                               {:directed? directed?})]))

(defn- gen-points-2d
  [rng]
  (let [[r1 n] (pbt/gen-int rng 0 25)]
    (pbt/gen-vector r1 n
                    (fn [rx]
                      (let [[ra x] (pbt/gen-double rx -5.0 5.0)
                            [rb y] (pbt/gen-double ra -5.0 5.0)]
                        [rb [x y]])))))

(defn- approx=
  [a b eps]
  (and (p/finite? a) (p/finite? b) (<= (p/abs (- (double a) (double b))) eps)))

(defn- l2-norm
  [scores]
  (p/sqrt (reduce + 0.0 (map #(* (double %) (double %)) (vals scores)))))

(defn- make-cycle
  [n]
  (gc/canonicalize-graph
   {:nodes (mapv #(str "c" %) (range n))
    :edges (mapv (fn [i] [(str "c" i) (str "c" (mod (inc i) n))]) (range n))}
   {:directed? false}))

(defn- make-star
  [n]
  (gc/canonicalize-graph
   {:nodes (mapv #(str "s" %) (range n))
    :edges (mapv (fn [i] ["s0" (str "s" i)]) (range 1 n))}
   {:directed? false}))

(deftest canonicalize-and-edge-cases-test
  (testing "handles empty, nil IDs, keyword/string IDs, parallel, bad weights"
    (let [g0 (gc/canonicalize-graph nil)
          g1 (gc/canonicalize-graph
              {:nodes [nil :a "a" :ns/b {:id :c :group :g1}]
               :edges [[:a :ns/b 2.0]
                       ["a" :ns/b 3.0]
                       [:a :ns/b -5.0]
                       [:a :ns/b ##NaN]
                       [:a :ns/b ##Inf]
                       [nil :a 1.0]
                       [:a :a 1.0]]})]
      (is (empty? (:node-ids g0)))
      (is (empty? (:edges g0)))
      (is (= ["a" "c" "ns/b"] (:node-ids g1)))
      (is (= 5.0 (:weight (first (filter #(and (= "a" (:source %))
                                               (= "ns/b" (:target %)))
                                         (:edges g1))))))))
  (testing "singleton and empty metrics return clean bounded values"
    (let [empty-g (gc/canonicalize-graph {:nodes [] :edges []})
          single-g (gc/canonicalize-graph {:nodes [:solo] :edges []})]
      (is (= {} (cent/pagerank empty-g)))
      (is (= {:hubs {} :authorities {}} (cent/hits empty-g)))
      (is (= {} (cent/closeness-centrality empty-g)))
      (is (= {} (cent/betweenness-centrality empty-g)))
      (is (= {"solo" 1.0} (cent/pagerank single-g)))
      (is (= {"solo" 0.0} (cent/closeness-centrality single-g)))
      (is (= {"solo" 0.0} (cent/betweenness-centrality single-g)))
      (is (= {"solo" 0.0} (get (cent/degree-centrality single-g) :total))))))

(deftest pagerank-and-hits-pbt-test
  (testing "PageRank sums to 1.0 within 1e-6 (including dangling nodes)"
    (let [res (pbt/check-prop
               "pagerank-sum-1" 40 4201 #(gen-random-graph % true)
               (fn [g]
                 (let [pr (cent/pagerank g)
                       total (reduce + 0.0 (vals pr))]
                   (and (approx= total 1.0 1e-6)
                        (every? #(and (p/finite? %) (>= % 0.0))
                                (vals pr))))))
          dangling-g (gc/canonicalize-graph
                      {:nodes ["a" "b" "c"]
                       :edges [["a" "b"] ["a" "c"]]}
                      {:directed? true})
          dpr (cent/pagerank dangling-g)]
      (is (:passed? res) (pr-str res))
      (is (approx= (reduce + 0.0 (vals dpr)) 1.0 1e-6))))
  (testing "HITS non-negative, finite, L2-normalized, and symmetric"
    (let [res (pbt/check-prop
               "hits-l2-norm" 40 4202 #(gen-random-graph % true)
               (fn [g]
                 (let [{:keys [hubs authorities]} (cent/hits g)]
                   (and (approx= (l2-norm hubs) 1.0 1e-5)
                        (approx= (l2-norm authorities) 1.0 1e-5)
                        (every? #(and (p/finite? %) (>= % 0.0)) (vals hubs))
                        (every? #(and (p/finite? %) (>= % 0.0))
                                (vals authorities))))))
          cyc-h (cent/hits (make-cycle 6))
          vals-h (vals (:hubs cyc-h))]
      (is (:passed? res) (pr-str res))
      (is (every? #(approx= % (first vals-h) 1e-5) vals-h)))))

(deftest centrality-symmetry-and-bounds-test
  (testing "cycle symmetry and star center dominance"
    (let [cyc (make-cycle 6)
          cd (get (cent/degree-centrality cyc) :total)
          cc (cent/closeness-centrality cyc)
          cb (cent/betweenness-centrality cyc)
          star (make-star 6)
          sb (cent/betweenness-centrality star)
          sd (get (cent/degree-centrality star) :total)]
      (is (every? #(approx= % (first (vals cd)) 1e-6) (vals cd)))
      (is (every? #(approx= % (first (vals cc)) 1e-6) (vals cc)))
      (is (every? #(approx= % (first (vals cb)) 1e-6) (vals cb)))
      (is (approx= (get sd "s0") 1.0 1e-6))
      (is (approx= (get sb "s0") 1.0 1e-6))
      (is (approx= (get sb "s1") 0.0 1e-6))))
  (testing "all centralities bounded in [0..1] over random graphs"
    (let [res (pbt/check-prop
               "centrality-unit-bounds" 40 4203 #(gen-random-graph % false)
               (fn [g]
                 (let [dg (cent/degree-centrality g)
                       cl (cent/closeness-centrality g)
                       bt (cent/betweenness-centrality g)
                       ok? #(and (p/finite? %) (<= 0.0 % 1.0))]
                   (and (every? ok? (vals (:total dg)))
                        (every? ok? (vals (:in dg)))
                        (every? ok? (vals (:out dg)))
                        (every? ok? (vals cl))
                        (every? ok? (vals bt))))))]
      (is (:passed? res) (pr-str res)))))

(deftest bfs-components-hull-and-supernode-pbt-test
  (testing "BFS hop monotonicity and component partitioning"
    (let [res (pbt/check-prop
               "bfs-hop-mono-and-comps" 40 4204 #(gen-random-graph % false)
               (fn [g]
                 (let [fid (first (:node-ids g))
                       {:keys [hops]} (gc/bfs-hop-rings g fid)
                       comps (gc/connected-components g)
                       flat (mapcat identity comps)
                       mono? (every? (fn [{:keys [source target]}]
                                       (let [hu (get hops source)
                                             hv (get hops target)]
                                         (if (and (some? hu) (some? hv))
                                           (<= (p/abs (- hu hv)) 1)
                                           (and (nil? hu) (nil? hv)))))
                                     (:edges g))]
                   (and mono?
                        (= (set flat) (set (:node-ids g)))
                        (= (count flat) (count (:node-ids g)))))))]
      (is (:passed? res) (pr-str res))))
  (testing "convex hull handles degenerate cases and contains all points"
    (is (= [] (gh/convex-hull [])))
    (is (= [[1.0 2.0]] (gh/convex-hull [[1.0 2.0] [1.0 2.0]])))
    (is (= [[0.0 0.0] [2.0 2.0]]
           (gh/convex-hull [[0.0 0.0] [1.0 1.0] [2.0 2.0]])))
    (let [res (pbt/check-prop
               "hull-contains-all" 50 4205 gen-points-2d
               (fn [pts]
                 (let [h (gh/convex-hull pts)]
                   (every? #(gh/point-in-hull? % h 1e-6) pts))))]
      (is (:passed? res) (pr-str res))))
  (testing "supernode collapse conserves node membership and total weight"
    (let [res (pbt/check-prop
               "supernode-conservation" 40 4206 #(gen-random-graph % false)
               (fn [g]
                 (let [c (gh/collapse-groups g #{"g0" "g2"})
                       mem (mapcat (fn [nd]
                                     (if (:supernode? nd)
                                       (:member-ids nd)
                                       [(:id nd)]))
                                   (:nodes c))
                       raw-w (reduce + 0.0 (map :weight (:edges g)))
                       sum-out (reduce + 0.0 (map :weight (:edges c)))]
                   (and (= (set mem) (set (:node-ids g)))
                        (= (count mem) (count (:node-ids g)))
                        (approx= (:total-weight c) raw-w 1e-6)
                        (approx= (+ (:inter-weight c) (:intra-weight c))
                                 raw-w 1e-6)
                        (approx= sum-out (:inter-weight c) 1e-6)))))]
      (is (:passed? res) (pr-str res)))))

(deftest network-blocks-behavior-and-cosmos-ir-test
  (testing "d3graph respects :pinned overrides and cosmos_ir pure spec"
    (let [ir-p (d3graph/build-ir d3graph/default-data
                                 {:pinned {"api" [0.22 0.78]}})
          api-m (first (filter #(= "node-api" (:mark/id %)) (:ir/marks ir-p)))
          spec (cosmos-ir/ir->cosmos-spec ir-p)
          empty-spec (cosmos-ir/ir->cosmos-spec {})
          bufs (cosmos-ir/spec->cosmos-buffers spec)]
      (is (approx= (:mark/x api-m) 0.22 1e-6))
      (is (approx= (:mark/y api-m) 0.78 1e-6))
      (is (= :cosmos-gl (get-in ir-p [:ir/meta :backend-hint])))
      (is (= 14 (:n-nodes spec)))
      (is (= 16 (:n-links spec)))
      (is (= 1 (count (:fixed-indices spec))))
      (is (= 0 (:n-nodes empty-spec)))
      (is (= (* 2 14) (.-length (:pointPositions bufs))))
      (is (= (* 4 14) (.-length (:pointColors bufs))))))
  (testing "radialgraph re-roots cleanly via :focus"
    (let [ir-a (radialgraph/build-ir radialgraph/default-data {:focus "n6"})
          n6 (first (filter #(= "n-n6" (:mark/id %)) (:ir/marks ir-a)))
          unreach (get-in ir-a [:ir/meta :radial/unreachable])]
      (is (= "n6" (get-in ir-a [:ir/meta :radial/focus])))
      (is (approx= (:mark/x n6) 0.5 1e-6))
      (is (approx= (:mark/y n6) 0.5 1e-6))
      (is (= ["iso1" "iso2"] unreach))))
  (testing "elasticgraph collapses groups into supernodes and emits hulls"
    (let [ir-exp (elasticgraph/build-ir elasticgraph/default-data {})
          ir-col (elasticgraph/build-ir elasticgraph/default-data
                                        {:collapsed-groups #{"data"}})
          exp-hulls (filter #(= :poly (:mark/kind %)) (:ir/marks ir-exp))
          col-hulls (filter #(= :poly (:mark/kind %)) (:ir/marks ir-col))]
      (is (= 3 (count exp-hulls)))
      (is (= 2 (count col-hulls)))
      (is (< (get-in ir-col [:ir/meta :elastic/node-count])
             (get-in ir-exp [:ir/meta :elastic/node-count]))))))

(deftest all-17-blocks-dual-target-parity-test
  (testing "all 17 catalog blocks validate & match across SVG/2D/3D"
    (is (>= (count bcat/blocks) 17))
    (doseq [bid bcat/block-ids]
      (let [plot-ir (bcat/build-default bid)
            rep (ir/validate-ir plot-ir)
            ir-ids (set (map ir/canonical-id (ir/ir-mark-ids plot-ir)))
            ir-cnt (ir/ir-mark-count plot-ir)
            svg-tree (svg/render-ir plot-ir {:y-flip? true :background "#000"})
            s-stats (svg/svg-stats svg-tree)
            p2d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-2d})
            p3d (r3f-plan/ir->render-plan plot-ir {:engine :r3f-3d})
            det-ir (bcat/build-default bid)]
        (is (:valid? rep) (str bid " errors: " (:errors rep)))
        (is (= plot-ir det-ir) (str bid " determinism"))
        (is (pos? ir-cnt) (str bid))
        (is (= ir-cnt (:mark-count s-stats)) (str bid " svg count"))
        (is (= ir-ids (:mark-ids s-stats)) (str bid " svg ids"))
        (is (= ir-cnt (:mark-count p2d)) (str bid " r3f-2d count"))
        (is (= ir-ids (:mark-ids p2d)) (str bid " r3f-2d ids"))
        (is (= ir-cnt (:mark-count p3d)) (str bid " r3f-3d count"))
        (is (= ir-ids (:mark-ids p3d)) (str bid " r3f-3d ids"))))))

(defn- make-diamond-chain
  [stages]
  (let [nodes (mapcat (fn [i]
                        (let [s (str "s" i)]
                          (if (< i stages)
                            [s (str "a" i) (str "b" i)]
                            [s])))
                      (range (inc stages)))
        edges (mapcat (fn [i]
                        (let [s (str "s" i)
                              a (str "a" i)
                              b (str "b" i)
                              nx (str "s" (inc i))]
                          [[s a] [s b] [a nx] [b nx]]))
                      (range stages))]
    (gc/canonicalize-graph {:nodes (vec nodes) :edges (vec edges)}
                           {:directed? true})))

(deftest hull-scale-and-collinear-regression-test
  (testing "scale-invariant hulls at 1e-7, 1e-300, 1e155, 1e308"
    (let [s-tiny [[0.0 0.0] [1e-7 0.0] [1e-7 1e-7] [0.0 1e-7]]
          t-sub [[0.0 0.0] [1e-300 0.0] [0.5e-300 1e-300]]
          s-big [[0.0 0.0] [1e155 1e155] [2e155 0.0] [1e155 2e155]]
          s-max [[-1e308 -1e308] [1e308 -1e308] [1e308 1e308] [-1e308 1e308]]]
      (is (= 4 (count (gh/convex-hull s-tiny))))
      (is (= 3 (count (gh/convex-hull t-sub))))
      (is (every? #(gh/point-in-hull? % (gh/convex-hull s-big)) s-big))
      (is (every? #(gh/point-in-hull? % (gh/convex-hull s-max)) s-max))
      (is (every? (fn [[x y]] (and (p/finite? x) (p/finite? y)))
                  (gh/pad-hull s-big 0.05)))
      (is (every? (fn [[x y]] (and (p/finite? x) (p/finite? y)))
                  (gh/pad-hull s-max 0.05)))
      (is (false? (gh/point-in-hull? [nil 0] [[0 0] [1 1]])))))
  (testing "2-member and collinear 3+ elasticgraph hulls enclose members"
    (let [two {:nodes [{:id "a" :group "p"} {:id "b" :group "p"}]
               :edges [{:source "a" :target "b"}]}
          ir-2 (elasticgraph/build-ir two {})
          h2 (first (filter #(= :poly (:mark/kind %)) (:ir/marks ir-2)))
          pts2 (filter #(= :point (:mark/kind %)) (:ir/marks ir-2))
          col3 {:nodes [{:id "x1" :group "c"} {:id "x2" :group "c"}
                        {:id "x3" :group "c"}]}
          ir-c (elasticgraph/build-ir
                col3 {:pinned {"x1" [0.2 0.2] "x2" [0.5 0.5] "x3" [0.8 0.8]}})
          hc (first (filter #(= :poly (:mark/kind %)) (:ir/marks ir-c)))
          ptsc (filter #(= :point (:mark/kind %)) (:ir/marks ir-c))]
      (is (every? #(gh/point-in-hull? [(:mark/x %) (:mark/y %)]
                                      (:mark/points h2) 1e-6) pts2))
      (is (every? #(gh/point-in-hull? [(:mark/x %) (:mark/y %)]
                                      (:mark/points hc) 1e-6) ptsc)))))

(deftest collapse-groups-and-centrality-regression-test
  (testing "collapse-groups rejects scalars/strings, avoids collisions, finite"
    (let [g (gc/canonicalize-graph
             {:nodes [{:id "a" :group "data"} {:id "b" :group "data"}
                      {:id "group:data" :group "other"}]
              :edges [{:source "a" :target "group:data" :weight 1e308}
                      {:source "b" :target "group:data" :weight 1e308}]}
             {:directed? false})
          c-num (gh/collapse-groups g 42)
          c-kw (gh/collapse-groups g :g)
          c-str (gh/collapse-groups g "data")
          c-col (gh/collapse-groups g #{"data"})
          ir-col (elasticgraph/build-ir g {:collapsed-groups #{"data"}})
          ids (map :id (:nodes c-col))]
      (is (empty? (:collapsed-groups c-num)))
      (is (empty? (:collapsed-groups c-kw)))
      (is (empty? (:collapsed-groups c-str)))
      (is (= (count ids) (count (distinct ids))))
      (is (:valid? (ir/validate-ir ir-col)))
      (is (p/finite? (:total-weight c-col)))
      (is (p/finite? (:inter-weight c-col)))))
  (testing "centrality guards damping/max-iter, diamond overflow, closeness"
    (let [dp3 (gc/canonicalize-graph {:nodes ["n0" "n1" "n2"]
                                      :edges [["n0" "n1"] ["n1" "n2"]]}
                                     {:directed? true})
          pr-nan (cent/pagerank dp3 {:damping ##NaN})
          pr-str (cent/pagerank dp3 {:damping "0.85"})
          pr-nil (cent/pagerank dp3 {:max-iter nil})
          ht-nil (cent/hits dp3 {:max-iter nil})
          all-d (cent/compute-all-metrics dp3 {:directed? true})
          dia (make-diamond-chain 1050)
          dia-cb (cent/betweenness-centrality dia {:directed? true})]
      (is (approx= (reduce + 0.0 (vals pr-nan)) 1.0 1e-6))
      (is (approx= (reduce + 0.0 (vals pr-str)) 1.0 1e-6))
      (is (every? p/finite? (vals pr-nil)))
      (is (every? p/finite? (vals (:hubs ht-nil))))
      (is (approx= (get-in all-d [:closeness "n2"]) 0.0 1e-6))
      (is (approx= (get-in all-d [:closeness "n1"]) 0.5 1e-6))
      (is (every? p/finite? (vals dia-cb))))))

(deftest layout-blocks-and-cosmos-regression-test
  (testing "graph-layout guards empty radial, ghost edges, steps, pad, pins"
    (let [g (gc/canonicalize-graph
             {:nodes ["a" "b"] :edges [{:source "a" :target "b"}]})
          ghost {:node-ids ["a" "b"]
                 :edges [{:source "a" :target "ghost" :weight 1.0}]}
          p1 (gl/apply-pins {"a" [0.5 0.5]}
                            (array-map :a [0.1 0.1] "a" [0.9 0.9]))
          p2 (gl/apply-pins {"a" [0.5 0.5]}
                            (array-map "a" [0.9 0.9] :a [0.1 0.1]))
          p-bad (gl/layout-force-2d g {:steps "bad" :pad ##NaN})
          p-neg (gl/layout-force-2d g {:steps ##Inf :pad -0.5})
          p-big (gl/layout-force-2d g {:steps nil :pad 0.6})
          sup8 {:nodes (mapv #(hash-map :id (str "m" %) :group "g") (range 8))}
          ir-s (elasticgraph/build-ir
                sup8 {:collapsed-groups #{"g"}
                      :pinned {"group:g" [0.0 0.0]}})]
      (is (= {} (gl/layout-radial-hops {})))
      (is (map? (gl/layout-force-2d ghost)))
      (is (= p1 p2))
      (is (every? #(and (p/finite? (first %)) (p/finite? (second %)))
                  (vals p-bad)))
      (is (every? #(and (<= 0.0 (first %) 1.0) (<= 0.0 (second %) 1.0))
                  (concat (vals p-neg) (vals p-big))))
      (is (:valid? (ir/validate-ir ir-s)))))
  (testing "d3graph rejects invalid pins; cosmograph_spec guards NaN"
    (let [ir-inv (d3graph/build-ir d3graph/default-data
                                   {:pinned {"api" [##NaN ##Inf]}})
          api-m (first (filter #(= "node-api" (:mark/id %))
                               (:ir/marks ir-inv)))
          cfg (cosmos/compile-graph-config
               {:cosmos/repulsion ##NaN :cosmos/point-opacity ##NaN})]
      (is (empty? (get-in ir-inv [:ir/meta :d3graph/pinned-ids])))
      (is (false? (get-in api-m [:mark/meta :node/pinned?])))
      (is (p/finite? (:simulationRepulsion cfg)))
      (is (p/finite? (:pointOpacity cfg)))))
  (testing "cosmos_ir contracts: spaceSize, 2d/3d stride, fixedIndices, OOB"
    (let [ir-d (d3graph/build-ir d3graph/default-data
                                 {:pinned {"api" [0.22 0.78]
                                           "ui" [##NaN 0.5]}})
          s2 (cosmos-ir/ir->cosmos-spec ir-d {:space-size 1024})
          b2 (cosmos-ir/spec->cosmos-buffers s2)
          s3 (cosmos-ir/ir->cosmos-spec ir-d {:space-mode :3d})
          b3 (cosmos-ir/spec->cosmos-buffers s3)
          bad-buf (cosmos-ir/spec->cosmos-buffers
                   {:nodes [{:id "a" :pos [0 0 0] :rgba [1 1 1 1] :size 1e37}]
                    :links [{:source-idx -1 :target-idx 99 :weight 1.0}]
                    :fixed-indices [0 99 -2]})]
      (is (= 1024.0 (get-in s2 [:config :spaceSize])))
      (is (= (* 2 14) (.-length (:pointPositions b2))))
      (is (= (* 3 14) (.-length (:pointPositions b3))))
      (is (= 3 (:dimensions b3)))
      (is (js/Array.isArray (:fixedIndices b2)))
      (is (= 1 (.-length (:fixedIndices b2))))
      (is (= 0 (:n-links bad-buf)))
      (is (= 1 (.-length (:fixedIndices bad-buf))))
      (is (p/finite? (aget (:pointSizes bad-buf) 0)))))
  (testing "elasticgraph :show-hulls? false and radialgraph unknown :focus"
    (let [ir-nh (elasticgraph/build-ir elasticgraph/default-data
                                       {:show-hulls? false})
          ir-uf (radialgraph/build-ir radialgraph/default-data
                                      {:focus "does-not-exist"})]
      (is (empty? (filter #(= :poly (:mark/kind %)) (:ir/marks ir-nh))))
      (is (:valid? (ir/validate-ir ir-uf)))
      (is (some? (get-in ir-uf [:ir/meta :radial/focus]))))))

(deftest hull-thin-collinear-and-pad-zero-test
  (testing "thin, mixed-scale, and concave quad hulls preserve extreme vertices"
    (let [h-thin (gh/convex-hull [[0 0] [0 1] [1e-16 0]])
          h-mix (gh/convex-hull [[0 0] [4.9e-324 0] [0 1e308]])
          h-mid (gh/convex-hull [[0 0] [0 10] [1e-14 5] [0 5]])
          h-quad (gh/convex-hull [[0 0] [1e155 1e155] [2e155 0] [1e155 2e155]])
          h-sq (gh/convex-hull [[0 0] [1e-300 0] [1e-300 1e-300] [0 1e-300]])]
      (is (= 3 (count h-thin)))
      (is (= 3 (count h-mix)))
      (is (= 3 (count h-mid)))
      (is (= 3 (count h-quad)))
      (is (= 4 (count h-sq)))))
  (testing "collinear 3+ hull and pad=0 2-pt hull reject exterior points"
    (let [col [[0 0] [1 0] [2 0]]
          diag [[0 0] [1 1] [2 2]]
          cap [[0.2 0.5] [0.8 0.5] [0.8 0.5] [0.2 0.5]]
          p0 (gh/pad-hull [[0.2 0.5] [0.8 0.5]] 0.0)]
      (is (false? (gh/point-in-hull? [1000.0 0.0] col)))
      (is (false? (gh/point-in-hull? [1.5e308 1.5e308] diag)))
      (is (false? (gh/point-in-hull? [0.95 0.5] cap)))
      (is (= 2 (count p0)))
      (is (false? (gh/point-in-hull? [0.95 0.5] p0)))
      (is (true? (gh/point-in-hull? [0.5 0.5] p0))))))

(deftest radial-guards-and-cosmos-dedup-test
  (testing "layout-radial-hops guards nil/NaN radii and filters nil members"
    (let [hop {:focus "a" :max-hop 1
               :rings {0 [nil "a"] 1 [nil "b"]}
               :unreachable [nil "iso"]}
          r1 (gl/layout-radial-hops hop {:max-r nil :outer-r nil})
          r2 (gl/layout-radial-hops hop {:max-r ##NaN :outer-r "bad"})]
      (is (false? (contains? r1 nil)))
      (is (false? (contains? r2 nil)))
      (is (= #{"a" "b" "iso"} (set (keys r1))))
      (is (every? #(and (p/finite? (first %)) (p/finite? (second %)))
                  (concat (vals r1) (vals r2))))))
  (testing "cosmos_ir dedups nodes, drops non-positive/NaN weights, options"
    (let [mk-nd (fn [id x] {:mark/id id :mark/kind :point :mark/x x :mark/y 0.5
                            :mark/meta {:node/id id}})
          mk-ed (fn [id s t w] {:mark/id id :mark/kind :line
                                :mark/meta {:edge/source s :edge/target t
                                            :edge/weight w}})
          raw-ir {:ir/marks [(mk-nd "a" 0.2) (mk-nd "a" 0.8) (mk-nd "b" 0.6)
                             (mk-ed "e1" "a" "b" 2.0)
                             (mk-ed "e2" "a" "b" 0.0)
                             (mk-ed "e3" "a" "b" -1.0)
                             (mk-ed "e4" "a" "b" ##NaN)]}
          spec (cosmos-ir/ir->cosmos-spec raw-ir)
          bufs (cosmos-ir/spec->cosmos-buffers spec)]
      (is (= 2 (:n-nodes spec)))
      (is (= 1 (:n-links spec)))
      (is (= {:dimensions 2 :dontRescale true}
             (:pointPositionsOptions bufs))))))
