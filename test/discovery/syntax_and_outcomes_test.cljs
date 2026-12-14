(ns discovery.syntax-and-outcomes-test
  "Property and unit tests for discovery.syntax tokenizer invariants and
   end-of-lesson mastery outcomes across all 12 lessons."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.catalog :as catalog]
            [discovery.lessons.guides :as guides]
            [discovery.lessons.outcomes :as outcomes]
            [discovery.lessons.solutions :as solutions]
            [discovery.syntax :as syntax]))

(def ^:private pbt-fragments
  ["; comment line\n" "// glsl comment\n" "(defn- foo [^js x] "
   ":agg/resolved-layout " "::local-kw " "\"str \\\"escaped\\\"\""
   "\"unterminated" "-0.0005 " "1e-6 " "42 " "true " "false " "nil "
   "js/undefined " "THREE/SRGBColorSpace " "r3f/set-position! "
   ".-current " "#js [1 2] " "#{:a :b} " "^{:key :k} " "vec3 " "float "
   "Σ 98.4 u² ✓\n" "  , \t\n"])

(defn- gen-pbt-strings
  [seed cnt]
  (loop [s seed idx 0 out ["" nil "\"alone" ";" "//" "^js" "1." "-"]]
    (if (>= idx cnt)
      out
      (let [next-s (mod (+ (* 1664525 s) 1013904223) 4294967296)
            pick (fn [k] (nth pbt-fragments (mod (+ k idx) (count pbt-fragments))))
            txt (apply str (map #(pick (quot next-s (inc %))) (range 5)))]
        (recur next-s (inc idx) (conj out txt))))))

(deftest tokenizer-roundtrip-pbt-test
  (testing "tokenize concatenates back identically across 40+ edge inputs"
    (doseq [s (gen-pbt-strings 2026 36)]
      (let [toks (syntax/tokenize s)
            rebuilt (apply str (map :tok/text toks))]
        (is (= (or s "") rebuilt))
        (is (every? #(keyword? (:tok/kind %)) toks))
        (is (every? #(pos? (count (:tok/text %))) toks))))))

(defn- kinds-for
  [s]
  (into []
        (comp (remove #(= :plain (:tok/kind %)))
              (map (juxt :tok/kind :tok/text)))
        (syntax/tokenize s)))

(deftest token-classification-test
  (testing "classifies CLJS, EDN, GLSL, interop, strings, and comments"
    (let [res (kinds-for ";; note\n(defn f [^js m] [:box {:a 1.5 :ok? true}])")]
      (is (= [:comment ";; note"] (first res)))
      (is (some #{[:special "defn"]} res))
      (is (some #{[:interop "^js"]} res))
      (is (some #{[:keyword ":box"]} res))
      (is (some #{[:number "1.5"]} res))
      (is (some #{[:boolean "true"]} res))
      (is (some #{[:delim "("]} res))
      (is (some #{[:delim "#{"]} (kinds-for "#js #{:a 1}"))))
    (let [glsl (kinds-for "// wave\nuniform float uTime = -0.5;")]
      (is (some #{[:comment "// wave"]} glsl))
      (is (some #{[:special "uniform"]} glsl))
      (is (some #{[:special "float"]} glsl))
      (is (some #{[:number "-0.5"]} glsl)))))

(defn- has-colored-token?
  [toks]
  (some #(#{:keyword :special :delim :interop :number :boolean :string}
          (:tok/kind %))
        toks))

(deftest all-lesson-code-corpus-roundtrip-test
  (testing "every carry-out and solution code snippet tokenizes losslessly"
    (doseq [[lid guide] guides/guides
            :let [code (get-in guide [:polya/carry-out :code])]]
      (is (not (str/blank? code)) (str "Missing code on " lid))
      (let [toks (syntax/tokenize code)]
        (is (= code (apply str (map :tok/text toks))))
        (is (has-colored-token? toks))))
    (doseq [[sid sol] solutions/by-id
            :let [code (:solution/code sol)]]
      (is (not (str/blank? code)) (str "Missing solution code on " sid))
      (let [toks (syntax/tokenize code)]
        (is (= code (apply str (map :tok/text toks))))
        (is (has-colored-token? toks))))))

(deftest all-fifteen-lessons-outcomes-test
  (testing "every lesson 01-15 has >= 4 structured non-empty outcomes"
    (is (= 15 (count catalog/lessons)))
    (is (= (mapv #(str (when (< % 10) "0") %) (range 1 16))
           (mapv :lesson/number catalog/lessons)))
    (is (= catalog/valid-ids (set (keys outcomes/by-lesson))))
    (doseq [lesson catalog/lessons
            :let [lid (:lesson/id lesson)
                  outs (get-in lesson [:lesson/guide :polya/outcomes])]]
      (is (>= (count outs) 4) (str "Need >= 4 outcomes for " lid))
      (doseq [{:outcome/keys [skill check]} outs]
        (is (not (str/blank? skill)) (str "Blank skill on " lid))
        (is (not (str/blank? check)) (str "Blank check on " lid))))))
