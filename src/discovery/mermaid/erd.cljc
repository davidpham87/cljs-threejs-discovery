(ns discovery.mermaid.erd
  "Pure cross-platform (.cljc) Mermaid erDiagram parser.
   Supports entities, PK/FK/UK attributes with comments, and crow's-foot
   cardinalities with solid/dashed relations. Malformed-line tolerant."
  (:require [clojure.string :as str]))

(def ^:private header-re #"^erDiagram\s*$")
(def ^:private entity-open-re #"^([A-Za-z_][A-Za-z0-9_-]*)\s*\{\s*$")
(def ^:private attr-re
  #"^(\S+)\s+(\S+)(?:\s+([A-Za-z,]+))?(?:\s+\"([^\"]*)\")?\s*$")
(def ^:private simple-rel-re
  (re-pattern
   (str "^([A-Za-z_][A-Za-z0-9_-]*)\\s+"
        "([|o}{]{1,2})(--|\\.\\.)([|o}{]{1,2})\\s+"
        "([A-Za-z_][A-Za-z0-9_-]*)"
        "(?:\\s*:\\s*(.+))?$")))

(defn- strip-comment
  [line]
  (let [idx (str/index-of line "%%")]
    (str/trim (if idx (subs line 0 idx) line))))

(defn- strip-quotes
  [s]
  (let [t (str/trim (or s ""))]
    (if (and (>= (count t) 2)
             (str/starts-with? t "\"")
             (str/ends-with? t "\""))
      (subs t 1 (dec (count t)))
      t)))

(defn- parse-cardinality
  [sym]
  (let [s (or sym "||")
        has-zero? (str/includes? s "o")
        has-many? (or (str/includes? s "{") (str/includes? s "}"))]
    (cond
      (and has-many? has-zero?) :zero-or-many
      has-many? :one-or-many
      has-zero? :zero-or-one
      :else :one)))

(defn- ensure-entity
  [state id]
  (if (contains? (:e-map state) id)
    state
    (-> state
        (update :e-order conj id)
        (assoc-in [:e-map id] {:id id :attributes []}))))

(defn- parse-keys
  [raw]
  (if-not (and (string? raw) (seq raw))
    []
    (->> (str/split raw #",")
         (map (comp str/upper-case str/trim))
         (filter #{"PK" "FK" "UK"})
         vec)))

(defn- parse-attr-line
  [state line-no line]
  (let [ent (:cur-entity state)]
    (if (= line "}")
      (assoc state :cur-entity nil)
      (if-let [[_ typ nm ks cmt] (re-matches attr-re line)]
        (update-in state [:e-map ent :attributes] conj
                   {:type typ
                    :name nm
                    :keys (parse-keys ks)
                    :comment (or cmt "")})
        (update state :warnings conj
                {:line line-no
                 :message (str "Malformed attribute: " line)})))))

(defn- add-relation
  [state from left-sym line-sym right-sym to label]
  (let [idx (count (:relations state))
        s1 (-> state
               (ensure-entity from)
               (ensure-entity to))]
    (update s1 :relations conj
            {:id (str "rel-" idx)
             :from from
             :to to
             :from-card (parse-cardinality left-sym)
             :to-card (parse-cardinality right-sym)
             :dashed? (= line-sym "..")
             :label (strip-quotes label)})))

(defn- parse-top-line
  [state line-no line]
  (cond
    (re-matches header-re line) (assoc state :has-header? true)
    (re-matches entity-open-re line)
    (let [[_ id] (re-matches entity-open-re line)]
      (-> state (ensure-entity id) (assoc :cur-entity id)))
    (re-matches #"^[A-Za-z_][A-Za-z0-9_-]*$" line)
    (ensure-entity state line)
    :else
    (if-let [[_ from ls dash rs to lbl] (re-matches simple-rel-re line)]
      (add-relation state from ls dash rs to lbl)
      (update state :warnings conj
              {:line line-no :message (str "Unrecognized line: " line)}))))

(defn- parse-line
  [state line-no raw]
  (let [line (strip-comment raw)]
    (cond
      (empty? line) state
      (:cur-entity state) (parse-attr-line state line-no line)
      :else (parse-top-line state line-no line))))

(def ^:private init-state
  {:has-header? false
   :cur-entity nil
   :e-order []
   :e-map {}
   :relations []
   :warnings []})

(defn- warn-unclosed
  [state line-count]
  (cond-> state
    (:cur-entity state)
    (update :warnings conj
            {:line line-count
             :message (str "Unclosed entity: " (:cur-entity state))})))

(defn parse
  "Parses a Mermaid erDiagram string into a deterministic EDN AST map.
   Malformed lines emit :warnings instead of throwing."
  [text]
  (if-not (string? text)
    {:type :erd :entities [] :relations []
     :warnings [{:line 0 :message "Input is not a string"}]}
    (let [lines (str/split text #"\r?\n")
          final (-> (reduce (fn [st [i l]] (parse-line st (inc i) l))
                            init-state (map-indexed vector lines))
                    (warn-unclosed (count lines)))]
      {:type :erd
       :entities (mapv #(get (:e-map final) %) (:e-order final))
       :relations (:relations final)
       :warnings (:warnings final)})))
