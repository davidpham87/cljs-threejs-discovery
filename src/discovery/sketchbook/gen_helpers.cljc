(ns discovery.sketchbook.gen-helpers
  "Pure cross-platform (.cljc) test.check generator combinators for structured
   Sketchbook datasets. Zero React, Three.js, or DOM imports."
  (:require [clojure.test.check :as tc]
            [clojure.test.check.generators :as gen]
            #?(:clj [clojure.test.check.properties :as prop]
               :cljs [clojure.test.check.properties :as prop
                      :include-macros true])
            [clojure.test.check.random :as tc-rand]
            [clojure.test.check.rose-tree :as rose]
            [discovery.color :as color]
            [discovery.platform :as p]))

(defn clamp
  "Clamps numeric x into [lo, hi]."
  [x lo hi]
  (max (double lo) (min (double hi) (double x))))

(defn clamp01
  "Clamps numeric x into [0.02, 0.98] for clean plot margins."
  [x]
  (clamp x 0.02 0.98))

(defn round2
  "Rounds x to 2 decimal places."
  [x]
  (/ (p/round (* 100.0 (double x))) 100.0))

(defn gen-unit
  "Uniform test.check generator in [0.001, 0.999]."
  []
  (gen/double* {:min 0.001 :max 0.999 :NaN? false :infinite? false}))

(defn gen-range
  "Uniform test.check generator in [lo, hi]."
  [lo hi]
  (gen/double* {:min (double lo) :max (double hi)
                :NaN? false :infinite? false}))

(defn gen-normal
  "Box-Muller standard normal generator built from test.check doubles."
  []
  (gen/fmap
   (fn [[u1 u2]]
     (* (p/sqrt (* -2.0 (p/log (max 1e-6 (double u1)))))
        (p/cos (* 2.0 p/pi (double u2)))))
   (gen/tuple (gen-unit) (gen-unit))))

(defn gen-gauss
  "Gaussian generator with mean mu and std sigma, clamped to [lo, hi]."
  [mu sigma lo hi]
  (gen/fmap #(clamp (+ (double mu) (* (double sigma) %)) lo hi)
            (gen-normal)))

(defn generate-at-seed
  "Samples a deterministic value from test.check generator g at seed & size."
  ([g seed] (generate-at-seed g seed 24))
  ([g seed size]
   (let [rng (tc-rand/make-random (long seed))
         sz (max 1 (long size))]
     (rose/root (gen/call-gen g rng sz)))))

(defn check-dataset-prop
  "Runs real clojure.test.check quick-check over generator g and pred-fn."
  [g pred-fn trials seed]
  (let [n (max 1 (long trials))
        res (tc/quick-check
             n
             (prop/for-all [sample g] (boolean (pred-fn sample)))
             :seed (long seed)
             :max-size 20)]
    {:pass? (boolean (:pass? res))
     :num-tests (long (or (:num-tests res) 0))
     :seed (long (or (:seed res) seed))
     :shrunk (some-> res :shrunk :smallest first)
     :fail (first (:fail res))}))

(defn palette
  "Returns n deterministic categorical hex colors."
  [n]
  (mapv color/category-color (range (max 1 (long n)))))

(defn edge-key
  "Canonical undirected key string for edge endpoints."
  [a b]
  (if (<= (compare (str a) (str b)) 0)
    (str a "->" b)
    (str b "->" a)))

(defn dedup-edges
  "Deduplicates edges by undirected endpoint pair and drops self-loops."
  [edges]
  (loop [xs (seq edges) seen #{} out []]
    (if-not xs
      out
      (let [e (first xs)
            s (:source e)
            t (:target e)
            k (edge-key s t)]
        (if (or (= s t) (contains? seen k))
          (recur (next xs) seen out)
          (recur (next xs) (conj seen k) (conj out e)))))))

(defn node-record
  "Builds a standard graph node map."
  ([id label] {:id (str id) :label (str label)})
  ([id label group] {:id (str id) :label (str label) :group (str group)}))

(defn edge-record
  "Builds a weighted graph edge map."
  [src dst w]
  {:source (str src) :target (str dst) :weight (round2 (max 0.5 (double w)))})

(defn make-preset
  "Constructs a standardized Sketchbook dataset preset descriptor map."
  [id label summary gen-fn]
  {:preset/id id
   :preset/label label
   :preset/summary summary
   :preset/gen gen-fn})
