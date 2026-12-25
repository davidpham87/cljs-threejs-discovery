(ns discovery.aggregation-check
  "Pure cross-platform (.cljc) invariant verification for unit aggregation.
   Zero Three.js, React, or DOM imports."
  (:require [discovery.aggregation-layout :as layout]
            [discovery.platform :as p]))

(defn- strictly-stacked-group?
  [group-tokens]
  (let [ordered (vec (sort-by :token/stack-idx group-tokens))]
    (every? (fn [i]
              (let [a (nth ordered i)
                    b (nth ordered (inc i))]
                (< (:token/y-max a) (:token/y-min b))))
            (range (max 0 (dec (count ordered)))))))

(defn- pairwise-min-dist?
  [pts min-dist]
  (let [n (count pts)
        min-sq (* min-dist min-dist)]
    (every? identity
            (for [i (range n) j (range (inc i) n)]
              (let [a (nth pts i)
                    b (nth pts j)
                    dx (- (:x a) (:x b))
                    dz (- (:z a) (:z b))]
                (>= (+ (* dx dx) (* dz dz)) (- min-sq 1e-7)))))))

(defn- same-color-stacks?
  [tokens d-eff]
  (let [by-stack (vals (group-by :token/stack-key tokens))
        by-cell (vals (group-by :token/cell-id tokens))]
    (and (every? #(= 1 (count (distinct (map :token/color-val %)))) by-stack)
         (every? (fn [ctoks]
                   (let [reps (mapv (comp first val)
                                    (group-by :token/stack-key ctoks))
                         pts (mapv #(hash-map :x (:token/x %) :z (:token/z %))
                                   reps)]
                     (pairwise-min-dist? pts (* 1.05 d-eff))))
                 by-cell))))

(defn- center-is-max?
  [cells tokens]
  (let [c-map (into {} (map (juxt :cell/id identity)) cells)]
    (every? (fn [[cid ctoks]]
              (let [cell (get c-map cid)
                    subs (mapv (comp first val)
                               (group-by :token/stack-key ctoks))
                    c-sub (first (filter #(zero? (:token/sub-rank %)) subs))
                    max-t (reduce max 0.0 (map :token/sub-total subs))]
                (and c-sub
                     (< (p/abs (- (:cell/x cell) (:token/x c-sub))) 1e-6)
                     (< (p/abs (- (:cell/z cell) (:token/z c-sub))) 1e-6)
                     (>= (:token/sub-total c-sub) (- max-t 1e-9)))))
            (group-by :token/cell-id tokens))))

(defn- finite-bounded-tokens?
  [tokens]
  (every? (fn [t]
            (and (p/finite? (:token/x t))
                 (p/finite? (:token/y t))
                 (p/finite? (:token/z t))
                 (pos? (:token/height t))
                 (<= (:token/y-max t) 4.3)))
          tokens))

(defn- min-cell-separation
  [shape-spec stack-mode]
  (let [diam (:shape/diameter shape-spec)]
    (if (= stack-mode :radial-cluster)
      (let [d-eff (* 0.5 diam)]
        (* 1.20 (+ (* 2.0 (layout/sub-cluster-radius 4 d-eff)) d-eff)))
      (* 1.35 diam))))

(defn- core-counts
  [observations cells tokens resolved-layout stack-mode cell-pts]
  (let [cell-sum (reduce + 0.0 (map :cell/total cells))
        tok-sum (reduce + 0.0 (map :token/weight tokens))]
    {:token-count (count tokens)
     :obs-count (count observations)
     :cell-count (count cell-pts)
     :resolved-layout resolved-layout
     :stack-mode stack-mode
     :grand-total tok-sum
     :sum-conserved? (< (p/abs (- cell-sum tok-sum)) 1e-6)
     :count-conserved? (= (count observations) (count tokens))}))

(defn- radial-checks
  [cells tokens shape-spec stack-mode]
  (let [cluster? (= stack-mode :radial-cluster)
        d-eff (* 0.5 (:shape/diameter shape-spec))]
    {:same-color-stacks? (or (not cluster?) (same-color-stacks? tokens d-eff))
     :center-is-max? (or (not cluster?) (center-is-max? cells tokens))}))

(defn check-invariants
  "Verifies conservation of total sum/count, strict stacking, unstacked radial
   color dispersion (when enabled), non-overlapping facets, and bounds."
  [observations cells tokens resolved-layout shape-spec & [stack-mode-opt]]
  (let [stack-mode (or stack-mode-opt :stacked)
        by-stack (vals (group-by :token/stack-key tokens))
        cell-pts (mapv #(hash-map :x (:cell/x %) :z (:cell/z %))
                       (filterv #(pos? (:cell/count %)) cells))
        min-sep (min-cell-separation shape-spec stack-mode)]
    (merge
     (core-counts observations cells tokens resolved-layout stack-mode cell-pts)
     (radial-checks cells tokens shape-spec stack-mode)
     {:strictly-stacked? (every? strictly-stacked-group? by-stack)
      :non-overlapping-cells? (pairwise-min-dist? cell-pts min-sep)
      :finite-bounded? (finite-bounded-tokens? tokens)})))
