(ns discovery.sketchbook.datasets-diagrams
  "Structured test.check dataset generators for Waves 4-5 blocks:
   d3graph, elasticgraph, radialgraph, sequence, erd, and flowgraph."
  (:require [clojure.test.check.generators :as gen]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- community-nodes
  [k-groups per-group]
  (vec
   (for [gi (range k-groups) ni (range per-group)]
     (gh/node-record (str "g" gi "n" ni) (str (inc gi) "." (inc ni))
                     (str "g" (inc gi))))))

(defn- community-edges
  [k-groups per-group bridges-n]
  (let [intra (for [gi (range k-groups) ni (range per-group)]
                (gh/edge-record (str "g" gi "n" ni)
                                (str "g" gi "n" (mod (inc ni) per-group)) 2.2))
        inter (for [bi (range bridges-n)
                    :let [g1 (mod bi k-groups)
                          g2 (mod (inc bi) k-groups)]]
                (gh/edge-record (str "g" g1 "n0") (str "g" g2 "n1") 1.5))]
    (gh/dedup-edges (concat intra inter))))

(defn- community-graph
  [k-groups per-group bridges-n]
  {:nodes (community-nodes k-groups per-group)
   :edges (community-edges k-groups per-group bridges-n)})

(defn- scale-free-graph
  [n-nodes w]
  (let [nodes (mapv #(gh/node-record (str "n" %) (str "H" %)
                                     (if (< % 2) "hub" "leaf"))
                    (range n-nodes))
        edges (for [i (range 1 n-nodes)
                    :let [p1 (if (< i 4) 0 (quot i 2))
                          p2 (if (< i 3) 0 (mod (* i 3) i))]]
                [(gh/edge-record (str "n" i) (str "n" p1) w)
                 (gh/edge-record (str "n" i) (str "n" p2) 1.2)])]
    {:nodes nodes :edges (gh/dedup-edges (apply concat edges))}))

(defn- ring-lattice-graph
  [n-nodes]
  (let [nodes (mapv #(gh/node-record (str "r" %) (str "R" (inc %))
                                     (str "seg" (quot % 4)))
                    (range n-nodes))
        edges (mapcat
               (fn [i]
                 [(gh/edge-record (str "r" i)
                                  (str "r" (mod (inc i) n-nodes)) 2.0)
                  (gh/edge-record (str "r" i)
                                  (str "r" (mod (+ i 2) n-nodes)) 1.1)])
               (range n-nodes))]
    {:nodes nodes :edges (gh/dedup-edges edges)}))

(defn- radial-islands
  []
  (gen/fmap
   (fn [n-extra]
     (let [base (scale-free-graph (+ 8 n-extra) 2.0)]
       {:nodes (into (:nodes base)
                     [(gh/node-record "isoA" "Isle A" "iso")
                      (gh/node-record "isoB" "Isle B" "iso")])
        :edges (into (:edges base) [(gh/edge-record "isoA" "isoB" 1.0)])}))
   (gen/choose 2 5)))

(defn- radial-tree-shortcut
  []
  (gen/fmap
   (fn [[src dst]]
     (let [nodes (mapv #(gh/node-record (str "t" %) (str "T" %)) (range 11))
           t-edges (for [i (range 1 11)]
                     (gh/edge-record (str "t" (quot (dec i) 2))
                                     (str "t" i) 1.5))
           shortcut (gh/edge-record (str "t" src) (str "t" dst) 2.4)]
       {:nodes nodes :edges (gh/dedup-edges (conj (vec t-edges) shortcut))}))
   (gen/tuple (gen/choose 3 6) (gen/choose 7 10))))

(defn- seq-oauth
  []
  (gen/elements
   [{:mermaid
     (str "sequenceDiagram\n"
          "participant U as User\nparticipant A as App\n"
          "participant I as IdP\nparticipant API as API\n"
          "U->>A: Sign in\nA->>I: Auth request\nI-->>A: Auth code\n"
          "A->>I: Token exchange\nI-->>A: JWT token\n"
          "A->>API: GET /data\nAPI-->>A: 200 JSON\n")}
    {:mermaid
     (str "sequenceDiagram\n"
          "participant C as Client\nparticipant G as Gateway\n"
          "participant S as Auth\n"
          "C->>G: Login\nG->>S: Verify\nS-->>G: Signed JWT\n"
          "G-->>C: Session OK\n")}]))

(defn- seq-retry
  []
  (gen/return
   {:mermaid
    (str "sequenceDiagram\n"
         "participant C as Caller\nparticipant B as Breaker\n"
         "participant D as Service\n"
         "C->>B: Request\nB->>D: Try 1\nD-->>B: 503 Timeout\n"
         "B->>D: Retry 2\nD-->>B: 200 OK\nB-->>C: Result\n")}))

(defn- seq-fanout
  []
  (gen/return
   {:mermaid
    (str "sequenceDiagram\n"
         "participant P as Producer\nparticipant Q as Queue\n"
         "participant W1 as Worker A\nparticipant W2 as Worker B\n"
         "P->>Q: Publish event\nQ->>W1: Dispatch A\nQ->>W2: Dispatch B\n"
         "W1-->>Q: Ack A\nW2-->>Q: Ack B\n")}))

(defn- erd-ecommerce
  []
  (gen/return
   {:mermaid
    (str "erDiagram\n"
         "CUSTOMER ||--o{ ORDER : places\n"
         "ORDER ||--|{ LINE_ITEM : contains\n"
         "PRODUCT ||--o{ LINE_ITEM : referenced\n"
         "CUSTOMER {\n  string id PK\n  string email UK\n}\n"
         "ORDER {\n  string id PK\n  string customer_id FK\n  float total\n}\n"
         "LINE_ITEM {\n  string id PK\n  string order_id FK\n"
         "  string product_id FK\n  int qty\n}\n"
         "PRODUCT {\n  string id PK\n  string sku UK\n  float price\n}\n")}))

(defn- erd-social
  []
  (gen/return
   {:mermaid
    (str "erDiagram\n"
         "USER ||--o{ POST : writes\n"
         "USER ||--o{ COMMENT : authors\n"
         "POST ||--o{ COMMENT : receives\n"
         "USER {\n  string id PK\n  string handle UK\n}\n"
         "POST {\n  string id PK\n  string user_id FK\n  string body\n}\n"
         "COMMENT {\n  string id PK\n  string post_id FK\n"
         "  string user_id FK\n}\n")}))

(defn- erd-warehouse
  []
  (gen/return
   {:mermaid
    (str "erDiagram\n"
         "FACT_EVENT }o--|| DIM_USER : by\n"
         "FACT_EVENT }o--|| DIM_TIME : at\n"
         "FACT_EVENT {\n  string id PK\n  string user_id FK\n"
         "  string time_id FK\n  float metric\n}\n"
         "DIM_USER {\n  string id PK\n  string segment\n}\n"
         "DIM_TIME {\n  string id PK\n  int day\n}\n")}))

(defn- flow-cicd
  []
  (gen/return
   {:mermaid
    (str "flowchart LR\n"
         "A[Commit] --> B[Lint]\nB --> C[Test]\nC --> D{Pass?}\n"
         "D -->|Yes| E[Build]\nD -->|No| F[Fix]\nE --> G[Deploy]\n")}))

(defn- flow-swimlane
  []
  (gen/return
   {:mermaid
    (str "flowchart LR\n"
         "subgraph Edge\n  A[Client] --> B[Gateway]\nend\n"
         "subgraph Core\n  B --> C[API]\n  C --> D[Worker]\nend\n"
         "subgraph Data\n  C --> E[(DB)]\n  D --> F[(Cache)]\nend\n")}))

(defn- flow-decision
  []
  (gen/return
   {:mermaid
    (str "flowchart TD\n"
         "S[Start] --> Q1{Valid IR?}\n"
         "Q1 -->|Yes| Q2{Size > 2k?}\nQ1 -->|No| E[Show Errors]\n"
         "Q2 -->|Yes| W[WebGL Ortho/3D]\nQ2 -->|No| V[2D SVG]\n")}))

(def presets-by-block
  "Map from Waves 4-5 block-id keyword to vector of 3 test.check presets."
  {:d3graph
   [(gh/make-preset :communities "Community Bridges"
                    "Three tight clusters with cross-links."
                    #(gen/fmap (fn [b] (community-graph 3 5 b))
                               (gen/choose 2 5)))
    (gh/make-preset :scale-free "Scale-Free Hub"
                    "Central hubs with branching leaves."
                    #(gen/fmap (fn [[n w]] (scale-free-graph n w))
                               (gen/tuple (gen/choose 10 16)
                                          (gh/gen-range 1.4 3.0))))
    (gh/make-preset :lattice "Ring Lattice"
                    "Circular 2-neighbor mesh topology."
                    #(gen/fmap ring-lattice-graph (gen/choose 10 14)))]
   :elasticgraph
   [(gh/make-preset :tri-mesh "Tri-Cluster Mesh"
                    "Three collapsible group hulls."
                    #(gen/fmap (fn [b] (community-graph 3 4 b))
                               (gen/choose 2 4)))
    (gh/make-preset :layered "Four-Group Chain"
                    "Sequential supernode groups with bridges."
                    #(gen/fmap (fn [b] (community-graph 4 3 b))
                               (gen/choose 3 5)))
    (gh/make-preset :star "Hub & Leaves"
                    "Grouped star network for hull folding."
                    #(gen/fmap (fn [n] (scale-free-graph n 2.2))
                               (gen/choose 11 15)))]
   :radialgraph
   [(gh/make-preset :ego "Ego Concentric"
                    "Layered hub network for BFS hop rings."
                    #(gen/fmap (fn [n] (scale-free-graph n 2.0))
                               (gen/choose 11 16)))
    (gh/make-preset :islands "Disconnected Islands"
                    "Main component plus isolated outer pair."
                    radial-islands)
    (gh/make-preset :shortcut "Tree + Shortcut"
                    "Binary tree with one long chord edge."
                    radial-tree-shortcut)]
   :sequence
   [(gh/make-preset :oauth "OAuth Handshake"
                    "Multi-party auth code & token exchange."
                    seq-oauth)
    (gh/make-preset :retry "Retry Circuit"
                    "Failure timeout followed by 200 retry."
                    seq-retry)
    (gh/make-preset :fanout "Event Fan-Out"
                    "Queue dispatching work to 2 consumers."
                    seq-fanout)]
   :erd
   [(gh/make-preset :ecommerce "E-Commerce Schema"
                    "Customer, Order, LineItem, Product."
                    erd-ecommerce)
    (gh/make-preset :social "Social Graph"
                    "User, Post, Comment relations."
                    erd-social)
    (gh/make-preset :warehouse "Analytics Star"
                    "Fact table linked to User & Time dims."
                    erd-warehouse)]
   :flowgraph
   [(gh/make-preset :cicd "CI/CD Pipeline"
                    "Linear build with pass/fail branch."
                    flow-cicd)
    (gh/make-preset :swimlane "Swimlane Services"
                    "Edge, Core & Data grouped subgraphs."
                    flow-swimlane)
    (gh/make-preset :decision "Render Decision Tree"
                    "Choosing 2D SVG vs WebGL Ortho/3D."
                    flow-decision)]})
