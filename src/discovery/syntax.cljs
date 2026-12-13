(ns discovery.syntax
  "Pure ClojureScript / EDN / GLSL syntax tokenizer for colored code & EDN
   displays. Preserves exact string round-trip for all inputs.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [clojure.string :as str]))

(def ^:private special-words
  #{"ns" "def" "defn" "defn-" "defonce" "defmethod" "defmulti" "let" "fn"
    "if" "if-let" "when" "when-let" "cond" "cond->" "case" "do" "doseq"
    "dotimes" "for" "loop" "recur" "or" "and" "not" "str" "assoc" "assoc-in"
    "update" "merge" "map" "mapv" "mapcat" "into" "doto" "vec" "get" "get-in"
    "float" "vec2" "vec3" "vec4" "mat4" "void" "uniform" "varying"
    "in" "out" "return"})

(def ^:private boolean-words
  #{"true" "false" "nil" "js/undefined"})

(def ^:private plain-chars
  #{\space \tab \newline \return \,})

(def ^:private single-delims
  #{\( \) \[ \] \{ \} \' \^ \` \~ \@})

(def ^:private number-re
  #"^-?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?$")

(defn- boundary-char?
  [ch]
  (or (nil? ch)
      (contains? plain-chars ch)
      (contains? single-delims ch)
      (#{\" \; \#} ch)))

(defn- classify-word
  [w]
  (cond
    (str/starts-with? w ":") :keyword
    (contains? boolean-words w) :boolean
    (contains? special-words w) :special
    (re-matches number-re w) :number
    (or (str/starts-with? w ".")
        (str/starts-with? w "THREE/")
        (str/starts-with? w "js/")
        (str/starts-with? w "r3f/")
        (str/starts-with? w "j/")
        (str/starts-with? w "r/")) :interop
    :else :symbol))

(defn- scan-while
  [s i n pred]
  (loop [j i]
    (if (and (< j n) (pred (nth s j)))
      (recur (inc j))
      [{:tok/kind :plain :tok/text (subs s i j)} j])))

(defn- scan-comment
  [s i n]
  (loop [j i]
    (if (and (< j n) (not= (nth s j) \newline))
      (recur (inc j))
      [{:tok/kind :comment :tok/text (subs s i j)} j])))

(defn- scan-string
  [s i n]
  (loop [j (inc i)]
    (cond
      (>= j n) [{:tok/kind :string :tok/text (subs s i n)} n]
      (= (nth s j) \\) (recur (min n (+ j 2)))
      (= (nth s j) \") [{:tok/kind :string :tok/text (subs s i (inc j))}
                        (inc j)]
      :else (recur (inc j)))))

(defn- scan-word
  [s i n]
  (loop [j i]
    (let [ch (when (< j n) (nth s j))
          ch2 (when (< (inc j) n) (nth s (inc j)))]
      (if (and (< j n)
               (not (boundary-char? ch))
               (not (and (= ch \/) (= ch2 \/))))
        (recur (inc j))
        (let [w (subs s i j)]
          [{:tok/kind (classify-word w) :tok/text w} j])))))

(defn- scan-hash-or-delim
  [s i n]
  (let [ch (nth s i)
        ch2 (when (< (inc i) n) (nth s (inc i)))]
    (cond
      (and (= ch \#) (= ch2 \{))
      [{:tok/kind :delim :tok/text "#{"} (+ i 2)]
      (and (= ch \#) (<= (+ i 3) n) (= (subs s i (+ i 3)) "#js")
           (boundary-char? (when (< (+ i 3) n) (nth s (+ i 3)))))
      [{:tok/kind :delim :tok/text "#js"} (+ i 3)]
      (and (= ch \^) (<= (+ i 3) n) (= (subs s i (+ i 3)) "^js")
           (boundary-char? (when (< (+ i 3) n) (nth s (+ i 3)))))
      [{:tok/kind :interop :tok/text "^js"} (+ i 3)]
      (or (contains? single-delims ch) (= ch \#))
      [{:tok/kind :delim :tok/text (subs s i (inc i))} (inc i)]
      :else nil)))

(defn- next-token
  [s i n]
  (let [ch (nth s i)
        ch2 (when (< (inc i) n) (nth s (inc i)))]
    (cond
      (contains? plain-chars ch) (scan-while s i n #(contains? plain-chars %))
      (or (= ch \;) (and (= ch \/) (= ch2 \/))) (scan-comment s i n)
      (= ch \") (scan-string s i n)
      :else (or (scan-hash-or-delim s i n) (scan-word s i n)))))

(defn tokenize
  "Tokenizes ClojureScript, EDN, or GLSL source into typed {:tok/kind :tok/text}
   maps such that (apply str (map :tok/text (tokenize s))) equals (or s \"\")."
  [text]
  (let [s (or text "")
        n (count s)]
    (loop [i 0 out []]
      (if (>= i n)
        out
        (let [[tok nxt] (next-token s i n)]
          (recur nxt (conj out tok)))))))
