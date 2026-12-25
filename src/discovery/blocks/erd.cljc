(ns discovery.blocks.erd
  "Clean-room pure .cljc Entity-Relationship Diagram (ERD) IR block.
   Accepts Mermaid erDiagram text OR structured EDN AST map."
  (:require [clojure.string :as str]
            [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.layouts.sugiyama :as sugiyama]
            [discovery.mermaid.erd :as erd-parse]
            [discovery.platform :as p]))

(def default-mermaid
  "Built-in Mermaid erDiagram showcasing PK/FK/UK attributes & cardinality."
  (str "erDiagram\n"
       "  PROJECT {\n"
       "    uuid id PK\n"
       "    string name \"Display name\"\n"
       "  }\n"
       "  BLOCK {\n"
       "    uuid id PK\n"
       "    uuid project_id FK\n"
       "    string kind UK\n"
       "  }\n"
       "  MARK {\n"
       "    uuid id PK\n"
       "    uuid block_id FK\n"
       "    string kind\n"
       "  }\n"
       "  RENDERER {\n"
       "    uuid id PK\n"
       "    string engine UK\n"
       "  }\n"
       "  PROJECT ||--o{ BLOCK : contains\n"
       "  BLOCK ||--|{ MARK : emits\n"
       "  BLOCK }o..o{ RENDERER : targets\n"))

(def default-data
  "Default structured input map wrapping default-mermaid."
  {:mermaid default-mermaid})

(defn- dedup-items
  [items prefix]
  (if-not (sequential? items)
    []
    (loop [xs (seq items) seen #{} i 0 out []]
      (if-not xs
        out
        (let [x (first xs)
              raw (when (map? x) (:id x))
              id (if (some? raw) raw (str prefix i))
              sk (str id)]
          (if (or (not (map? x)) (contains? seen sk))
            (recur (next xs) seen (inc i) out)
            (recur (next xs) (conj seen sk) (inc i)
                   (conj out (assoc x :id id)))))))))

(defn- dedup-ast
  [ast]
  (-> ast
      (update :entities dedup-items "ent-")
      (update :relations dedup-items "rel-")))

(defn- normalize-ast
  [data]
  (dedup-ast
   (cond
     (string? data) (erd-parse/parse data)
     (and (map? data) (string? (:mermaid data)))
     (erd-parse/parse (:mermaid data))
     (and (map? data) (sequential? (:entities data))) data
     :else (erd-parse/parse default-mermaid))))

(defn- attr-line-text
  [attr]
  (let [ks (when (seq (:keys attr)) (str " [" (str/join "," (:keys attr)) "]"))]
    (str (:type attr) " " (:name attr) ks)))

(defn- entity-attr-mark
  [ent hh ai attr]
  (let [ay (- (+ (:y ent) (:h ent)) hh 0.020 (* ai 0.024))]
    {:mark/id (str "ent-" (:id ent) "-a-" ai) :mark/kind :label
     :mark/x (+ (:x ent) 0.010) :mark/y (max (+ (:y ent) 0.012) ay)
     :mark/z 0.09 :mark/text (attr-line-text attr)
     :mark/font-size 8.8 :mark/fill "#e2e8f0" :mark/anchor "start"}))

(defn- entity-card-marks
  [ent idx]
  (let [ac (color/category-color idx) hh 0.036
        {:keys [id x y w h]} ent
        body [{:mark/id (str "ent-box-" id) :mark/kind :rect
               :mark/x x :mark/y y :mark/w w :mark/h h :mark/rx 0.008
               :mark/z 0.02 :mark/depth 0.03 :mark/fill "#0f172a"
               :mark/stroke ac :mark/stroke-width 1.6 :mark/opacity 0.96
               :mark/meta {:node/id id :label id}}
              {:mark/id (str "ent-hdr-" id) :mark/kind :rect
               :mark/x x :mark/y (- (+ y h) hh) :mark/w w :mark/h (min hh h)
               :mark/z 0.04 :mark/depth 0.03 :mark/fill ac :mark/stroke ac
               :mark/stroke-width 1.0 :mark/opacity 0.90}
              {:mark/id (str "ent-title-" id) :mark/kind :label
               :mark/x (+ x (* 0.5 w)) :mark/y (- (+ y h) (* 0.5 hh))
               :mark/z 0.10 :mark/text id :mark/font-size 10.5
               :mark/fill "#0f172a" :mark/anchor "middle"}]]
    (into body (map-indexed #(entity-attr-mark ent hh %1 %2)
                            (:attributes ent)))))

(defn- unit-dir
  [[ax ay] [bx by] fallback]
  (if (and (number? ax) (number? ay) (number? bx) (number? by))
    (let [dx (- bx ax) dy (- by ay) len (p/sqrt (+ (* dx dx) (* dy dy)))]
      (if (> len 1e-6) [(/ dx len) (/ dy len)] fallback))
    fallback))

(defn- foot-seg-mark
  [rel tag i seg]
  {:mark/id (str (:id rel) tag i) :mark/kind :line :mark/points seg
   :mark/z 0.06 :mark/stroke "#38bdf8" :mark/stroke-width 1.4
   :mark/opacity 0.92})

(defn- relation-foot-marks
  [rel]
  (let [pts (:points rel) p0 (first pts) p1 (second pts) pn (peek pts)
        pp (when (>= (count pts) 2) (nth pts (- (count pts) 2)))
        sa (sugiyama/crow-foot-markers (:from-card rel) p0
                                       (unit-dir p0 p1 [1.0 0.0]) 0.014)
        sb (sugiyama/crow-foot-markers (:to-card rel) pn
                                       (unit-dir pn pp [-1.0 0.0]) 0.014)]
    (concat (map-indexed #(foot-seg-mark rel "-fa-" %1 %2) sa)
            (map-indexed #(foot-seg-mark rel "-fb-" %1 %2) sb))))

(defn- relation-marks
  [rel]
  (let [pts (:points rel)
        mid-x (* 0.5 (+ (first (first pts)) (first (peek pts))))
        mid-y (* 0.5 (+ (second (first pts)) (second (peek pts))))
        base [{:mark/id (str (:id rel) "-ln")
               :mark/kind :line :mark/points pts :mark/z 0.01
               :mark/stroke (if (:dashed? rel) "#94a3b8" "#38bdf8")
               :mark/stroke-width 1.8 :mark/opacity 0.88
               :mark/meta {:label (:label rel) :dashed? (:dashed? rel)}}]]
    (cond-> (into base (relation-foot-marks rel))
      (seq (:label rel))
      (conj {:mark/id (str (:id rel) "-lbl")
             :mark/kind :label
             :mark/x mid-x :mark/y (min 0.96 (+ mid-y 0.025)) :mark/z 0.11
             :mark/text (:label rel)
             :mark/font-size 9.0 :mark/fill "#cbd5e1" :mark/anchor "middle"}))))

(defn build-ir
  "Builds canonical Plot IR for the ERD block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [ast (normalize-ast data)
         lay (sugiyama/layout-erd ast)
         marks (concat (mapcat relation-marks (:relations lay))
                       (mapcat entity-card-marks (:entities lay) (range)))]
     (ir/make-ir (or (:ir/id opts) "erd") :erd marks
                 {:depth 0.16
                  :meta {:erd/entity-count (count (:entities lay))
                         :erd/relation-count (count (:relations lay))
                         :erd/warnings (:warnings ast)}}))))
