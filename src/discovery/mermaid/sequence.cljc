(ns discovery.mermaid.sequence
  "Pure cross-platform (.cljc) Mermaid sequenceDiagram parser.
   Tolerant of malformed lines (collects :warnings), deterministic output."
  (:require [clojure.string :as str]))

(def ^:private header-re #"^sequenceDiagram\s*$")
(def ^:private participant-re
  #"^(participant|actor)\s+(\S+)(?:\s+as\s+(.+))?$")
(def ^:private activate-re #"^(activate|deactivate)\s+(\S+)\s*$")
(def ^:private frame-open-re #"^(loop|alt|opt|par|critical|rect)\b\s*(.*)$")
(def ^:private frame-else-re #"^(else|and)\b\s*(.*)$")
(def ^:private frame-end-re #"^end\s*$")
(def ^:private note-re
  #"^[Nn]ote\s+(left of|right of|over)\s+([^:]+):\s*(.*)$")
(def ^:private msg-re
  #"^(\S+?)\s*(-->>|->>|-->|->|--x|-x|--\)|-\))\s*([+-]?)(\S+?)\s*:\s*(.*)$")

(defn- strip-comment
  [line]
  (let [idx (str/index-of line "%%")]
    (str/trim (if idx (subs line 0 idx) line))))

(defn- ensure-participant
  [state id label kind]
  (if (contains? (:p-map state) id)
    (cond-> state
      (and label (seq label))
      (assoc-in [:p-map id :label] (str/trim label))
      (= kind :actor)
      (assoc-in [:p-map id :kind] :actor))
    (-> state
        (update :p-order conj id)
        (assoc-in [:p-map id]
                  {:id id
                   :label (if (and label (seq label)) (str/trim label) id)
                   :kind (or kind :participant)}))))

(defn- arrow-meta
  [arrow]
  {:dashed? (str/starts-with? arrow "--")
   :head (cond
           (str/ends-with? arrow ">>") :solid
           (str/ends-with? arrow "x") :cross
           (str/ends-with? arrow ")") :async
           :else :open)})

(defn- push-warning
  [state line-no msg]
  (update state :warnings conj {:line line-no :message msg}))

(defn- handle-participant
  [state [_ kind id alias-s]]
  (ensure-participant state id alias-s (keyword kind)))

(defn- handle-activate
  [state [_ op id] msg-idx line-no]
  (let [s1 (ensure-participant state id nil :participant)]
    (if (= op "activate")
      (update-in s1 [:act-stacks id] (fnil conj []) msg-idx)
      (let [st (get-in s1 [:act-stacks id] [])]
        (if (empty? st)
          (push-warning s1 line-no (str "Unmatched deactivate: " id))
          (-> s1
              (update-in [:act-stacks id] pop)
              (update :activations conj
                      {:participant id
                       :start (peek st)
                       :end (max (peek st) (dec msg-idx))})))))))

(defn- handle-frame-open
  [state [_ kind label] msg-idx line-no]
  (update state :frame-stack conj
          {:kind (keyword kind)
           :label (str/trim (or label ""))
           :start msg-idx
           :line line-no
           :branches []}))

(defn- handle-frame-else
  [state [_ kw label] msg-idx line-no]
  (if (empty? (:frame-stack state))
    (push-warning state line-no "Unmatched else/and outside frame")
    (let [top (peek (:frame-stack state))
          kind (:kind top)
          bad? (or (and (= kw "else") (not= kind :alt))
                   (and (= kw "and") (not= kind :par)))
          top* (update top :branches conj
                       {:at msg-idx :label (str/trim (or label ""))})
          st1 (assoc state :frame-stack (conj (pop (:frame-stack state)) top*))]
      (if bad?
        (push-warning st1 line-no
                      (str "Unexpected " kw " inside " (name kind)))
        st1))))

(defn- handle-frame-end
  [state msg-idx line-no]
  (if (empty? (:frame-stack state))
    (push-warning state line-no "Unmatched end")
    (let [top (peek (:frame-stack state))
          closed (assoc top :end (max (:start top) (dec msg-idx)))]
      (-> state
          (update :frame-stack pop)
          (update :frames conj closed)))))

(defn- handle-note
  [state [_ pos targets txt] msg-idx]
  (let [ids (->> (str/split targets #",")
                 (map str/trim)
                 (remove empty?)
                 vec)
        s1 (reduce #(ensure-participant %1 %2 nil :participant) state ids)
        idx (count (:messages s1))]
    (-> s1
        (update :notes conj
                {:id (str "note-" (count (:notes s1)))
                 :pos (case (str/lower-case pos)
                        "left of" :left
                        "right of" :right
                        :over)
                 :participants ids
                 :text (str/trim (or txt ""))
                 :at idx})
        (assoc :last-msg (max msg-idx idx)))))

(defn- apply-msg-mod
  [state mod-ch tgt msg-idx line-no]
  (case mod-ch
    "+" (update-in state [:act-stacks tgt] (fnil conj []) msg-idx)
    "-" (let [st (get-in state [:act-stacks tgt] [])]
          (if (seq st)
            (-> state
                (update-in [:act-stacks tgt] pop)
                (update :activations conj
                        {:participant tgt :start (peek st) :end msg-idx}))
            (push-warning state line-no (str "Unmatched deactivate: " tgt))))
    state))

(defn- handle-message
  [state [_ from arrow mod-ch to txt] line-no]
  (let [msg-idx (count (:messages state))
        {:keys [dashed? head]} (arrow-meta arrow)
        s1 (-> state
               (ensure-participant from nil :participant)
               (ensure-participant to nil :participant))
        msg {:id (str "msg-" msg-idx)
             :index msg-idx
             :from from
             :to to
             :text (str/trim (or txt ""))
             :arrow arrow
             :dashed? dashed?
             :head head
             :self? (= from to)}]
    (-> s1
        (update :messages conj msg)
        (apply-msg-mod mod-ch to msg-idx line-no))))

(defn- parse-statement
  [state line-no line mi]
  (let [rules [[participant-re (fn [m] (handle-participant state m))]
               [activate-re (fn [m] (handle-activate state m mi line-no))]
               [frame-open-re (fn [m] (handle-frame-open state m mi line-no))]
               [frame-else-re (fn [m] (handle-frame-else state m mi line-no))]
               [frame-end-re (fn [_] (handle-frame-end state mi line-no))]
               [note-re (fn [m] (handle-note state m mi))]
               [msg-re (fn [m] (handle-message state m line-no))]]]
    (or (some (fn [[re f]] (when-let [m (re-matches re line)] (f m))) rules)
        (push-warning state line-no (str "Unrecognized line: " line)))))

(defn- parse-line
  [state line-no raw]
  (let [line (strip-comment raw)
        mi (count (:messages state))]
    (cond
      (empty? line) state
      (re-matches header-re line) (assoc state :has-header? true)
      :else (parse-statement state line-no line mi))))

(defn- close-dangling-acts
  [state end-i]
  (reduce-kv (fn [acc pid starts]
               (reduce (fn [a st]
                         (update a :activations conj
                                 {:participant pid :start st
                                  :end (max st end-i)}))
                       acc starts))
             state (:act-stacks state)))

(defn- close-dangling-frames
  [state end-i]
  (reduce (fn [acc fr]
            (-> acc
                (update :frames conj
                        (assoc fr :end (max (:start fr) end-i)))
                (push-warning (or (:line fr) (:start fr))
                              (str "Unclosed frame: " (name (:kind fr))))))
          state (reverse (:frame-stack state))))

(defn- close-dangling
  [state]
  (let [end-i (max 0 (dec (count (:messages state))))]
    (-> state
        (close-dangling-acts end-i)
        (close-dangling-frames end-i))))

(def ^:private init-state
  {:has-header? false :p-order [] :p-map {} :messages []
   :activations [] :act-stacks {} :frames [] :frame-stack []
   :notes [] :warnings []})

(defn parse
  "Parses a Mermaid sequenceDiagram string into a deterministic EDN AST map.
   Malformed lines emit :warnings instead of throwing."
  [text]
  (if-not (string? text)
    {:type :sequence :participants [] :messages [] :activations []
     :frames [] :notes []
     :warnings [{:line 0 :message "Input is not a string"}]}
    (let [lines (str/split text #"\r?\n")
          final (close-dangling
                 (reduce (fn [st [i l]] (parse-line st (inc i) l))
                         init-state (map-indexed vector lines)))]
      {:type :sequence
       :participants (mapv #(get (:p-map final) %) (:p-order final))
       :messages (:messages final)
       :activations (vec (sort-by (juxt :start :participant)
                                  (:activations final)))
       :frames (:frames final) :notes (:notes final)
       :warnings (:warnings final)})))
