(ns discovery.blocks.flowgraph
  "Clean-room pure .cljc Flowgraph / DAG IR block.
   Accepts Mermaid flowchart/graph text OR structured EDN AST map.
   Supports TD/LR/BT/RL orientation, shapes, and nested subgraphs."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.layouts.sugiyama :as sugiyama]
            [discovery.mermaid.flowchart :as fc-parse]))

(def default-mermaid
  "Built-in Mermaid flowchart showcasing nested subgraphs and shapes."
  (str "flowchart LR\n"
       "  subgraph ingest [Ingest Layer]\n"
       "    A([Mermaid Text]) --> B[Parser]\n"
       "  end\n"
       "  subgraph core [Pure Core]\n"
       "    B --> C{Valid?}\n"
       "    C -->|yes| D[Plot IR]\n"
       "    C -.->|warn| E(Fallback)\n"
       "  end\n"
       "  subgraph render [Targets]\n"
       "    D ==> F((SVG))\n"
       "    D ==> G((WebGL))\n"
       "  end\n"))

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
      (update :nodes dedup-items "n-")
      (update :edges dedup-items "edge-")
      (update :subgraphs dedup-items "sg-")))

(defn- normalize-ast
  [data]
  (dedup-ast
   (cond
     (string? data) (fc-parse/parse data)
     (and (map? data) (string? (:mermaid data)))
     (fc-parse/parse (:mermaid data))
     (and (map? data) (sequential? (:nodes data))) data
     :else (fc-parse/parse default-mermaid))))

(defn- subgraph-marks
  [sg idx]
  (let [accent (color/category-color (+ idx 4))]
    [{:mark/id (str "sg-box-" (:id sg))
      :mark/kind :rect
      :mark/x (:x sg) :mark/y (:y sg) :mark/w (:w sg) :mark/h (:h sg)
      :mark/rx 0.012 :mark/z 0.0 :mark/depth 0.01
      :mark/fill "#1e293b" :mark/stroke accent
      :mark/stroke-width 1.2 :mark/opacity 0.25}
     {:mark/id (str "sg-lbl-" (:id sg))
      :mark/kind :label
      :mark/x (+ (:x sg) 0.014) :mark/y (- (+ (:y sg) (:h sg)) 0.016)
      :mark/z 0.08 :mark/text (or (:title sg) (:id sg))
      :mark/font-size 9.5 :mark/fill accent :mark/anchor "start"}]))

(defn- diamond-poly
  [{:keys [cx cy w h]}]
  (let [hw (* 0.52 w) hh (* 0.58 h)]
    [[cx (min 0.98 (+ cy hh))]
     [(min 0.98 (+ cx hw)) cy]
     [cx (max 0.02 (- cy hh))]
     [(max 0.02 (- cx hw)) cy]]))

(defn- node-shape-mark
  [nd accent shape base-meta]
  (case shape
    :diamond {:mark/id (str "fn-" (:id nd)) :mark/kind :poly
              :mark/points (diamond-poly nd) :mark/z 0.03 :mark/depth 0.03
              :mark/fill "#1e293b" :mark/stroke accent
              :mark/stroke-width 1.8 :mark/opacity 0.96 :mark/meta base-meta}
    :circle {:mark/id (str "fn-" (:id nd)) :mark/kind :point
             :mark/x (:cx nd) :mark/y (:cy nd) :mark/z 0.04
             :mark/r (max 0.024 (* 0.42 (min (:w nd) (:h nd))))
             :mark/fill accent :mark/stroke "#0f172a"
             :mark/stroke-width 1.6 :mark/opacity 0.96 :mark/meta base-meta}
    {:mark/id (str "fn-" (:id nd)) :mark/kind :rect
     :mark/x (:x nd) :mark/y (:y nd) :mark/w (:w nd) :mark/h (:h nd)
     :mark/rx (if (#{:round :stadium} shape) 0.024 0.006)
     :mark/z 0.03 :mark/depth 0.03 :mark/fill "#0f172a" :mark/stroke accent
     :mark/stroke-width 1.8 :mark/opacity 0.96 :mark/meta base-meta}))

(defn- node-marks
  [nd idx]
  (let [accent (color/category-color idx)
        shape (:shape nd :rect)
        base-meta {:node/id (:id nd) :label (:label nd) :shape shape}]
    [(node-shape-mark nd accent shape base-meta)
     {:mark/id (str "fl-" (:id nd)) :mark/kind :label
      :mark/x (:cx nd) :mark/y (:cy nd) :mark/z 0.10
      :mark/text (or (:label nd) (:id nd)) :mark/font-size 10.0
      :mark/fill (if (= shape :circle) "#0f172a" "#f8fafc")
      :mark/anchor "middle"}]))

(defn- edge-marks
  [e]
  (let [pts (:points e)
        sw (case (:style e) :thick 2.8 :dashed 1.4 1.8)
        col (case (:style e) :thick "#38bdf8" :dashed "#fbbf24" "#94a3b8")
        ln {:mark/id (str "fe-" (:id e))
            :mark/kind :line :mark/points pts :mark/z 0.02
            :mark/stroke col :mark/stroke-width sw :mark/opacity 0.90
            :mark/meta {:label (:label e) :style (:style e)}}]
    (if (and (seq (:label e)) (>= (count pts) 2))
      (let [p0 (nth pts (quot (count pts) 2))
            p1 (nth pts (dec (quot (count pts) 2)))]
        [ln {:mark/id (str "fel-" (:id e))
             :mark/kind :label
             :mark/x (* 0.5 (+ (first p0) (first p1)))
             :mark/y (min 0.97 (+ 0.018 (* 0.5 (+ (second p0) (second p1)))))
             :mark/z 0.11 :mark/text (:label e)
             :mark/font-size 8.8 :mark/fill "#cbd5e1" :mark/anchor "middle"}])
      [ln])))

(defn build-ir
  "Builds canonical Plot IR for the flowgraph DAG block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [ast (normalize-ast data)
         lay (or (:layout opts)
                 (sugiyama/layout-dag ast {:direction (:direction opts)}))
         marks (concat (mapcat subgraph-marks (:subgraphs lay) (range))
                       (mapcat edge-marks (:edges lay))
                       (mapcat node-marks (:nodes lay) (range)))]
     (ir/make-ir (or (:ir/id opts) "flowgraph") :flowgraph marks
                 {:depth 0.16
                  :meta {:flowgraph/direction (:direction lay)
                         :flowgraph/node-count (count (:nodes lay))
                         :flowgraph/edge-count (count (:edges lay))
                         :flowgraph/subgraph-count (count (:subgraphs lay))
                         :flowgraph/warnings (:warnings ast)}}))))
