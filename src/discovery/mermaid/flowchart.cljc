(ns discovery.mermaid.flowchart
  "Pure cross-platform (.cljc) Mermaid flowchart/graph parser.
   Supports TD/LR/BT/RL, node shapes, edge styles/labels, nested subgraphs,
   comments, and malformed-line tolerance with deterministic output."
  (:require [clojure.string :as str]))

(def ^:private header-re #"(?i)^(?:flowchart|graph)\s+(TD|TB|LR|BT|RL)\s*$")
(def ^:private subgraph-re
  #"^subgraph\s+([A-Za-z0-9_-]+)(?:\s*\[([^\]]+)\])?\s*$")
(def ^:private subgraph-title-re #"^subgraph\s+(.+)$")
(def ^:private end-re #"^end\s*$")
(def ^:private edge-ops
  ["<-->" "-.->" ".->" "-->" "---" "==>" "===" "--o" "--x"])
(def ^:private reserved-words
  #{"subgraph" "end" "flowchart" "graph" "classDef" "class"
    "style" "linkStyle" "click" "direction"})
(def ^:private spaced-end-re
  #"^(.+?)\s+(-->|---|==>|-\.->|\.->)(?:\s|$)")
(def ^:private spaced-end-search-re
  #"\s+(-->|---|==>|-\.->|\.->)(?:\s|$)")

(def ^:private shape-patterns
  [[#"^([A-Za-z0-9_-]+)\(\[([^\]]*)\]\)$" :stadium]
   [#"^([A-Za-z0-9_-]+)\(\(([^)]*)\)\)$" :circle]
   [#"^([A-Za-z0-9_-]+)\[([^\]]*)\]$" :rect]
   [#"^([A-Za-z0-9_-]+)\(([^)]*)\)$" :round]
   [#"^([A-Za-z0-9_-]+)\{([^}]*)\}$" :diamond]
   [#"^([A-Za-z0-9_-]+)$" :rect]])

(defn- strip-comment
  [line]
  (let [idx (str/index-of line "%%")]
    (str/trim (if idx (subs line 0 idx) line))))

(defn- norm-dir
  [d]
  (case (str/upper-case (or d "TD"))
    "TB" :td
    "TD" :td
    "LR" :lr
    "BT" :bt
    "RL" :rl
    :td))

(defn- parse-node-token
  [tok]
  (let [s (str/trim (or tok ""))]
    (when (and (seq s) (not (contains? reserved-words s)))
      (loop [pats shape-patterns]
        (when-let [[re shp] (first pats)]
          (if-let [[_ id lbl] (re-matches re s)]
            (when-not (contains? reserved-words id)
              {:id id :label (if (seq (str/trim (or lbl "")))
                               (str/trim lbl) id)
               :shape shp})
            (recur (rest pats))))))))

(defn- ensure-node
  [state {:keys [id label shape]}]
  (let [sg (peek (:sg-stack state))]
    (if (contains? (:n-map state) id)
      (cond-> state
        (and (not= label id) (seq label))
        (assoc-in [:n-map id :label] label)
        (and (not= shape :rect) (= :rect (get-in state [:n-map id :shape])))
        (assoc-in [:n-map id :shape] shape)
        (and sg (nil? (get-in state [:n-map id :subgraph])))
        (assoc-in [:n-map id :subgraph] sg))
      (-> state
          (update :n-order conj id)
          (assoc-in [:n-map id]
                    {:id id :label label :shape shape :subgraph sg})))))

(defn- edge-style
  [op]
  (case op
    "---" {:style :solid :head :none}
    "===" {:style :thick :head :none}
    "==>" {:style :thick :head :arrow}
    "-.->" {:style :dashed :head :arrow}
    ".->" {:style :dashed :head :arrow}
    "--o" {:style :solid :head :circle}
    "--x" {:style :solid :head :cross}
    "<-->" {:style :solid :head :both}
    {:style :solid :head :arrow}))

(defn- add-edge
  [state lhs-tok op lbl rhs-tok]
  (let [lhs (parse-node-token lhs-tok)
        rhs (parse-node-token rhs-tok)]
    (if-not (and lhs rhs)
      (update state :warnings conj
              {:line (:line state)
               :message (str "Bad edge: " lhs-tok " " rhs-tok)})
      (let [{:keys [style head]} (edge-style op)
            idx (count (:edges state))]
        (-> state
            (ensure-node lhs)
            (ensure-node rhs)
            (update :edges conj
                    {:id (str "edge-" idx)
                     :from (:id lhs)
                     :to (:id rhs)
                     :label (str/trim (or lbl ""))
                     :style style
                     :head head}))))))

(defn- unique-sg-id
  [state base-id]
  (let [used (set (map :id (:subgraphs state)))]
    (if-not (contains? used base-id)
      base-id
      (loop [i 2]
        (let [cand (str base-id "-" i)]
          (if (contains? used cand) (recur (inc i)) cand))))))

(defn- open-subgraph
  [state id title]
  (let [parent (peek (:sg-stack state))
        sg-id (unique-sg-id state (str/trim id))
        clean-t (if (and title (seq (str/trim title)))
                  (str/trim title)
                  sg-id)]
    (-> state
        (update :sg-stack conj sg-id)
        (update :subgraphs conj
                {:id sg-id :title clean-t :parent parent
                 :depth (count (:sg-stack state))}))))

(defn- handle-subgraph
  [state line]
  (if-let [[_ id title] (re-matches subgraph-re line)]
    (open-subgraph state id title)
    (let [[_ title] (re-matches subgraph-title-re line)
          id (str "sg-" (count (:subgraphs state)))]
      (open-subgraph state id title))))

(defn- close-subgraph
  [state line-no]
  (if (empty? (:sg-stack state))
    (update state :warnings conj
            {:line line-no :message "Unmatched end"})
    (update state :sg-stack pop)))

(defn- step-depth
  [depth ch]
  (cond
    (or (= ch \[) (= ch \() (= ch \{)) (inc depth)
    (or (= ch \]) (= ch \)) (= ch \})) (max 0 (dec depth))
    :else depth))

(defn- char-at
  [s i]
  #?(:clj (.charAt ^String s (int i))
     :cljs (.charAt s i)))

(defn- match-pipe-label
  [s pos]
  (let [ws (loop [j pos]
             (if (and (< j (count s)) (= \space (char-at s j)))
               (recur (inc j)) j))]
    (if (and (< ws (count s)) (= \| (char-at s ws)))
      (let [end-p (str/index-of s "|" (inc ws))]
        (if end-p
          [(subs s (inc ws) end-p) (inc end-p)]
          ["" ws]))
      ["" ws])))

(defn- starts-at?
  [s i tok]
  (let [tlen (count tok)]
    (and (<= (+ i tlen) (count s))
         #?(:clj (.regionMatches ^String s (int i) ^String tok 0 (int tlen))
            :cljs (= (.slice s i (+ i tlen)) tok)))))

(defn- match-spaced-edge
  [s i spaced?]
  (when (and spaced? (some #(starts-at? s i %) ["-- " "== " "-. "]))
    (when-let [[m lbl op] (re-find spaced-end-re (subs s (+ i 3)))]
      [op (str/trim lbl) (+ i 3 (count m))])))

(defn- match-edge-at
  [s i spaced?]
  (let [ch (char-at s i)]
    (when (or (= ch \-) (= ch \=) (= ch \<) (= ch \.))
      (or (some (fn [op]
                  (when (starts-at? s i op)
                    (let [[lbl nxt] (match-pipe-label s (+ i (count op)))]
                      [op lbl nxt])))
                edge-ops)
          (match-spaced-edge s i spaced?)))))

(defn- split-edge-chain
  [line]
  (let [n (count line)
        spaced? (boolean (re-find spaced-end-search-re line))]
    (loop [i 0 start 0 depth 0 has-lhs? false nodes [] ops []]
      (if (>= i n)
        (when (seq ops)
          {:nodes (conj nodes (subs line start n)) :ops ops})
        (let [hit (when (and (zero? depth) has-lhs?)
                    (match-edge-at line i spaced?))]
          (if-let [[op lbl nxt] hit]
            (recur nxt nxt 0 false (conj nodes (str/trim (subs line start i)))
                   (conj ops [op lbl]))
            (let [ch (char-at line i)]
              (recur (inc i) start (step-depth depth ch)
                     (or has-lhs? (not (or (= ch \space) (= ch \tab))))
                     nodes ops))))))))

(defn- parse-statement
  [st line-no line]
  (if-let [{:keys [nodes ops]} (split-edge-chain line)]
    (reduce (fn [acc [lhs rhs [op lbl]]]
              (add-edge acc lhs op lbl rhs))
            st
            (map vector nodes (rest nodes) ops))
    (if-let [nd (parse-node-token line)]
      (ensure-node st nd)
      (update st :warnings conj
              {:line line-no
               :message (str "Unrecognized line: " line)}))))

(defn- parse-line
  [state line-no raw]
  (let [st (assoc state :line line-no)
        line (strip-comment raw)]
    (cond
      (empty? line) st
      (re-matches header-re line)
      (assoc st :direction (norm-dir (second (re-matches header-re line))))
      (re-matches subgraph-title-re line) (handle-subgraph st line)
      (re-matches end-re line) (close-subgraph st line-no)
      :else (parse-statement st line-no line))))

(def ^:private init-state
  {:direction :td
   :n-order []
   :n-map {}
   :edges []
   :subgraphs []
   :sg-stack []
   :warnings []})

(defn- warn-unclosed-sg
  [state line-count]
  (cond-> state
    (seq (:sg-stack state))
    (update :warnings conj {:line line-count :message "Unclosed subgraph"})))

(defn parse
  "Parses a Mermaid flowchart/graph string into a deterministic EDN AST map.
   Malformed lines emit :warnings instead of throwing."
  [text]
  (if-not (string? text)
    {:type :flowchart :direction :td :nodes [] :edges [] :subgraphs []
     :warnings [{:line 0 :message "Input is not a string"}]}
    (let [lines (str/split text #"\r?\n")
          final (-> (reduce (fn [st [i l]] (parse-line st (inc i) l))
                            init-state (map-indexed vector lines))
                    (warn-unclosed-sg (count lines)))]
      {:type :flowchart :direction (:direction final)
       :nodes (mapv #(get (:n-map final) %) (:n-order final))
       :edges (:edges final) :subgraphs (:subgraphs final)
       :warnings (:warnings final)})))
