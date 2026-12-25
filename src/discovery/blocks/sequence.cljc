(ns discovery.blocks.sequence
  "Clean-room pure .cljc Sequence Diagram IR block.
   Accepts Mermaid sequenceDiagram text OR structured EDN AST map."
  (:require [discovery.color :as color]
            [discovery.ir :as ir]
            [discovery.layouts.sequence :as seq-layout]
            [discovery.mermaid.sequence :as seq-parse]
            [discovery.platform :as p]))

(def default-mermaid
  "Built-in Mermaid sequenceDiagram showcasing participants, activations,
   alt/loop frames, self-message, and notes."
  (str "sequenceDiagram\n"
       "  actor User as User\n"
       "  participant UI as Studio UI\n"
       "  participant IR as Plot IR\n"
       "  participant GL as WebGL\n"
       "  User->>UI: Select block\n"
       "  activate UI\n"
       "  UI->>IR: build-ir(data)\n"
       "  IR->>IR: validate-ir\n"
       "  alt Valid IR\n"
       "    IR-->>UI: Canonical map\n"
       "    UI->>GL: ir->render-plan\n"
       "    GL-->>User: SDF frame\n"
       "  else Invalid\n"
       "    IR--xUI: Errors\n"
       "  end\n"
       "  Note over UI,GL: Dual-target parity\n"
       "  deactivate UI\n"))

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

(defn- seq-or-empty
  [xs]
  (if (sequential? xs) xs []))

(defn- dedup-ast
  [ast]
  (-> ast
      (update :participants dedup-items "p-")
      (update :messages dedup-items "msg-")
      (update :notes dedup-items "note-")
      (update :activations seq-or-empty)
      (update :frames seq-or-empty)))

(defn- normalize-ast
  [data]
  (dedup-ast
   (cond
     (string? data) (seq-parse/parse data)
     (and (map? data) (string? (:mermaid data)))
     (seq-parse/parse (:mermaid data))
     (and (map? data) (sequential? (:participants data))) data
     :else (seq-parse/parse default-mermaid))))

(defn- participant-marks
  [p]
  (let [cx (:cx p)
        cy (+ (:y p) (* 0.5 (:h p)))
        fill (if (= (:kind p) :actor) "#1e3a5f" "#0f172a")
        stroke (if (= (:kind p) :actor) "#38bdf8" "#60a5fa")]
    [{:mark/id (str "part-box-" (:id p))
      :mark/kind :rect
      :mark/x (:x p) :mark/y (:y p) :mark/w (:w p) :mark/h (:h p)
      :mark/rx 0.012 :mark/z 0.04 :mark/depth 0.04
      :mark/fill fill :mark/stroke stroke :mark/stroke-width 1.6
      :mark/opacity 0.96
      :mark/meta {:node/id (:id p) :label (:label p)}}
     {:mark/id (str "part-lbl-" (:id p))
      :mark/kind :label
      :mark/x cx :mark/y cy :mark/z 0.10
      :mark/text (:label p) :mark/font-size 11.0
      :mark/fill "#f8fafc" :mark/anchor "middle"}]))

(defn- lifeline-mark
  [ll]
  {:mark/id (str "life-" (:id ll))
   :mark/kind :line
   :mark/x (:x ll) :mark/y (:y1 ll) :mark/x2 (:x ll) :mark/y2 (:y2 ll)
   :mark/z 0.0 :mark/z2 0.0
   :mark/stroke "#475569" :mark/stroke-width 1.2 :mark/opacity 0.72})

(defn- frame-branch-mark
  [fr i {:keys [y label]}]
  {:mark/id (str "frame-" (:id fr) "-br-" i) :mark/kind :line
   :mark/x (:x fr) :mark/y y :mark/x2 (+ (:x fr) (:w fr)) :mark/y2 y
   :mark/z 0.02 :mark/z2 0.02 :mark/stroke "#38bdf8"
   :mark/stroke-width 1.0 :mark/opacity 0.55 :mark/meta {:label label}})

(defn- frame-marks
  [fr]
  (let [lbl (if (seq (:label fr))
              (str (name (:kind fr)) " [" (:label fr) "]")
              (name (:kind fr)))
        base [{:mark/id (str "frame-" (:id fr) "-box") :mark/kind :rect
               :mark/x (:x fr) :mark/y (:y fr) :mark/w (:w fr) :mark/h (:h fr)
               :mark/z 0.01 :mark/depth 0.01 :mark/fill "#1e293b"
               :mark/stroke "#38bdf8" :mark/stroke-width 1.2 :mark/opacity 0.24}
              {:mark/id (str "frame-" (:id fr) "-lbl") :mark/kind :label
               :mark/x (+ (:x fr) 0.02)
               :mark/y (- (+ (:y fr) (:h fr)) 0.018) :mark/z 0.08
               :mark/text lbl :mark/font-size 9.5
               :mark/fill "#38bdf8" :mark/anchor "start"}]]
    (into base (map-indexed #(frame-branch-mark fr %1 %2) (:branches fr)))))

(defn- activation-mark
  [act]
  {:mark/id (:id act) :mark/kind :rect
   :mark/x (:x act) :mark/y (:y act) :mark/w (:w act) :mark/h (:h act)
   :mark/z 0.03 :mark/depth 0.03 :mark/fill "#0ea5e9"
   :mark/stroke "#e0f2fe" :mark/stroke-width 1.0 :mark/opacity 0.85})

(defn- msg-head-marks
  [msg col]
  (let [head (when-let [ah (:arrowhead msg)]
               {:mark/id (str "msg-" (:id msg) "-hd") :mark/kind :line
                :mark/points ah :mark/z 0.06 :mark/stroke col
                :mark/stroke-width 1.8 :mark/opacity 0.96})
        xs (map-indexed (fn [i pts]
                          {:mark/id (str "msg-" (:id msg) "-x-" i)
                           :mark/kind :line
                           :mark/points pts :mark/z 0.06
                           :mark/stroke "#f43f5e" :mark/stroke-width 2.0
                           :mark/opacity 0.96})
                        (:cross-lines msg))]
    (cond-> [] head (conj head) (seq xs) (into xs))))

(defn- message-marks
  [msg idx]
  (let [col (if (:dashed? msg) "#94a3b8" (color/category-color idx))
        base [{:mark/id (str "msg-" (:id msg) "-ln") :mark/kind :line
               :mark/points (:points msg) :mark/z 0.05 :mark/stroke col
               :mark/stroke-width (if (:dashed? msg) 1.4 2.0) :mark/opacity 0.94
               :mark/meta {:label (:text msg) :dashed? (:dashed? msg)}}
              {:mark/id (str "msg-" (:id msg) "-lbl") :mark/kind :label
               :mark/x (:label-x msg) :mark/y (:label-y msg) :mark/z 0.11
               :mark/text (or (:text msg) "") :mark/font-size 9.5
               :mark/fill "#e2e8f0" :mark/anchor "middle"}]]
    (into base (msg-head-marks msg col))))

(defn- note-marks
  [nt]
  [{:mark/id (str "note-" (:id nt) "-box") :mark/kind :rect
    :mark/x (:x nt) :mark/y (:y nt) :mark/w (:w nt) :mark/h (:h nt)
    :mark/rx 0.008 :mark/z 0.06 :mark/depth 0.02 :mark/fill "#fef08a"
    :mark/stroke "#ca8a04" :mark/stroke-width 1.1 :mark/opacity 0.92}
   {:mark/id (str "note-" (:id nt) "-lbl") :mark/kind :label
    :mark/x (+ (:x nt) (* 0.5 (:w nt))) :mark/y (+ (:y nt) (* 0.5 (:h nt)))
    :mark/z 0.12 :mark/text (:text nt) :mark/font-size 9.5
    :mark/fill "#1e293b" :mark/anchor "middle"}])

(defn- sequence-marks
  [lay msgs]
  (concat (mapcat frame-marks (:frames lay))
          (map lifeline-mark (:lifelines lay))
          (map activation-mark (:activations lay))
          (mapcat message-marks msgs (range))
          (mapcat note-marks (:notes lay))
          (mapcat participant-marks (:participants lay))))

(defn- step-messages
  [msgs lim]
  (cond
    (p/finite? lim)
    (let [n (long (max 0.0 (min (double (count msgs)) (double lim))))]
      (vec (take n msgs)))
    (and (number? lim) (not (p/nan? lim)) (neg? (double lim))) []
    :else msgs))

(defn build-ir
  "Builds canonical Plot IR for the sequence diagram block."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [ast (normalize-ast data)
         lay (seq-layout/layout ast)
         msgs (step-messages (:messages lay) (:step opts))]
     (ir/make-ir (or (:ir/id opts) "sequence") :sequence
                 (sequence-marks lay msgs)
                 {:depth 0.18
                  :meta {:sequence/participant-count (count (:participants lay))
                         :sequence/message-count (count (:messages lay))
                         :sequence/step-count (max 1 (count (:messages lay)))
                         :sequence/warnings (:warnings ast)}}))))
