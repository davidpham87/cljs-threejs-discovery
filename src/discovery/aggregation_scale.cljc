(ns discovery.aggregation-scale
  "Pure cross-platform (.cljc) statistical & Hamilton-apportioned aggregation
   compiler for high-volume unit point clouds (4,000 and 1,000,000 points).
   Zero Three.js, React, or DOM imports."
  (:require [discovery.aggregation :as agg]
            [discovery.math :as m]
            [discovery.platform :as p]))

(def ^:private region-freqs
  {:asia (/ 5.0 16.0) :europe (/ 4.0 16.0)
   :americas (/ 4.0 16.0) :africa (/ 3.0 16.0)})

(def ^:private sector-freqs
  {:solar (/ 5.0 15.0) :wind (/ 4.0 15.0)
   :storage (/ 3.0 15.0) :grid (/ 3.0 15.0)})

(def ^:private quarter-freqs
  {:q4 (/ 4.0 13.0) :q3 (/ 4.0 13.0) :q2 (/ 3.0 13.0) :q1 (/ 2.0 13.0)})

(def ^:private tier-freqs
  {:core (/ 4.0 11.0) :pro (/ 4.0 11.0) :enterprise (/ 3.0 11.0)})

(def ^:private reg-bonus {:asia 0.28 :europe 0.20 :americas 0.14 :africa 0.04})
(def ^:private sec-bonus {:solar 0.22 :wind 0.14 :storage 0.10 :grid 0.02})

(def ^:private bucket-specs
  (vec
   (for [[idx [r s q t]]
         (map-indexed vector
                      (for [r [:asia :europe :americas :africa]
                            s [:solar :wind :storage :grid]
                            q [:q4 :q3 :q2 :q1]
                            t [:core :pro :enterprise]]
                        [r s q t]))]
     (let [pr (* (region-freqs r) (sector-freqs s)
                 (quarter-freqs q) (tier-freqs t))
           mean-u (m/clamp (+ 0.86 (reg-bonus r) (sec-bonus s)) 0.65 2.25)]
       {:id idx :region r :sector s :quarter q :tier t
        :prob pr :mean-units mean-u}))))

(defn exact-joint-buckets
  "Distributes exact integer total-n across 192 joint categorical buckets via
   deterministic Hamilton largest-remainder apportionment."
  [total-n]
  (let [n (max 1 (long total-n))
        with-q (mapv (fn [b]
                       (let [exact (* n (:prob b))
                             fl (long (p/floor exact))]
                         (assoc b :base fl :rem (- exact fl))))
                     bucket-specs)
        rem-n (- n (reduce + 0 (map :base with-q)))
        extra-ids (->> with-q
                       (sort-by (fn [b] [(- (:rem b)) (:id b)]))
                       (take (max 0 rem-n))
                       (map :id)
                       set)]
    (mapv (fn [b]
            (let [cnt (+ (:base b) (if (contains? extra-ids (:id b)) 1 0))]
              (assoc b :count cnt :sum (* cnt (:mean-units b)))))
          with-q)))

(defn- axis-vals [dim ord] (if (or (nil? dim) (= dim :none)) [:all] (vec ord)))
(defn- axis-val [item dim] (if (or (nil? dim) (= dim :none)) :all (get item dim)))
(defn- cell-kw [c r] (keyword (str (name c) "--" (name r))))

(defn- group-scale-cells
  [buckets {:keys [col-dim row-dim col-order row-order metric]}]
  (let [cols (axis-vals col-dim col-order)
        rows (axis-vals row-dim row-order)
        grouped (group-by (fn [b] [(axis-val b col-dim)
                                   (axis-val b row-dim)]) buckets)]
    (vec
     (for [[ri r] (map-indexed vector rows)
           [ci c] (map-indexed vector cols)]
       (let [bs (get grouped [c r] [])
             cnt (reduce + 0 (map :count bs))
             tot (if (= metric :count)
                   (double cnt)
                   (reduce + 0.0 (map :sum bs)))]
         {:cell/id (cell-kw c r) :cell/col c :cell/row r
          :cell/col-idx ci :cell/row-idx ri
          :cell/buckets bs :cell/count cnt :cell/total tot})))))

(defn- bucket-color-groups
  [cell {:keys [color-dim color-order metric stack-mode]}]
  (let [ranks (zipmap color-order (range))
        by-c (group-by #(axis-val % color-dim) (:cell/buckets cell))
        groups (for [[cval bs] by-c
                     :let [cnt (reduce + 0 (map :count bs))
                           tot (if (= metric :count)
                                 (double cnt)
                                 (reduce + 0.0 (map :sum bs)))]
                     :when (pos? cnt)]
                 {:cval cval :count cnt :total tot :cidx (get ranks cval 0)})]
    (vec (if (= stack-mode :radial-cluster)
           (sort-by (fn [g] [(- (:total g)) (- (:count g)) (:cidx g)]) groups)
           (sort-by :cidx groups)))))

(defn- max-stack-weight
  [cell-groups stack-mode]
  (let [totals (if (= stack-mode :radial-cluster)
                 (for [{:keys [groups]} cell-groups g groups] (:total g))
                 (for [{:keys [groups]} cell-groups]
                   (reduce + 0.0 (map :total groups))))]
    (max 1e-6 (reduce max 0.0 totals))))

(defn- radial-sub-pos
  [cell idx k d-eff]
  (let [cx (:cell/x cell)
        cz (:cell/z cell)]
    (if (zero? idx)
      [cx cz]
      (let [r (agg/sub-cluster-radius k d-eff)
            ang (+ (/ m/pi 3.0) (* m/two-pi (/ (double (dec idx)) (dec k))))]
        [(+ cx (* r (p/cos ang))) (+ cz (* r (p/sin ang)))]))))

(defn- build-cluster-segments
  [cell groups opts scale d-eff]
  (let [k (count groups)
        palette (:color-palette opts)]
    (vec
     (map-indexed
      (fn [idx g]
        (let [[sx sz] (radial-sub-pos cell idx k d-eff)
              h (max 0.015 (* (:total g) scale))]
          {:seg/cell-id (:cell/id cell)
           :seg/stack-key [(:cell/id cell) (:cval g)]
           :seg/sub-rank idx :seg/color-idx (:cidx g) :seg/color-val (:cval g)
           :seg/color (get palette (:cval g) "#38bdf8")
           :seg/count (:count g) :seg/total (:total g)
           :seg/x sx :seg/z sz :seg/y-min 0.08 :seg/y-max (+ 0.08 h)}))
      groups))))

(defn- build-stacked-segments
  [cell groups opts scale]
  (let [palette (:color-palette opts)]
    (loop [i 0 y 0.08 out []]
      (if (>= i (count groups))
        out
        (let [g (nth groups i)
              h (max 0.015 (* (:total g) scale))
              y2 (+ y h)]
          (recur (inc i) (+ y2 0.015)
                 (conj out {:seg/cell-id (:cell/id cell)
                            :seg/stack-key (:cell/id cell)
                            :seg/sub-rank 0 :seg/color-idx (:cidx g)
                            :seg/color-val (:cval g)
                            :seg/color (get palette (:cval g) "#38bdf8")
                            :seg/count (:count g) :seg/total (:total g)
                            :seg/x (:cell/x cell) :seg/z (:cell/z cell)
                            :seg/y-min y :seg/y-max y2})))))))

(defn- attach-point-ranges
  [segments]
  (loop [i 0 pt 0 out []]
    (if (>= i (count segments))
      out
      (let [s (nth segments i)
            cnt (:seg/count s)]
        (recur (inc i) (+ pt cnt)
               (conj out (assoc s :seg/idx i :seg/point-start pt
                                :seg/point-count cnt)))))))

(defn- segs-strictly-stacked?
  [segments]
  (every? (fn [grp]
            (let [ord (vec (sort-by :seg/y-min grp))]
              (every? #(< (:seg/y-max (nth ord %))
                          (:seg/y-min (nth ord (inc %))))
                      (range (dec (count ord))))))
          (vals (group-by :seg/stack-key segments))))

(defn- center-seg-is-max?
  [occ segments]
  (let [cmap (into {} (map (juxt :cell/id identity)) occ)]
    (every? (fn [[cid segs]]
              (let [c (get cmap cid)
                    cs (first (filter #(zero? (:seg/sub-rank %)) segs))
                    mx (reduce max 0.0 (map :seg/total segs))]
                (and cs
                     (< (p/abs (- (:cell/x c) (:seg/x cs))) 1e-6)
                     (>= (:seg/total cs) (- mx 1e-9)))))
            (group-by :seg/cell-id segments))))

(defn- pairwise-cell-sep?
  [occ min-d]
  (let [n (count occ)
        min-sq (* min-d min-d)]
    (every? identity
            (for [i (range n) j (range (inc i) n)]
              (let [a (nth occ i)
                    b (nth occ j)
                    dx (- (:cell/x a) (:cell/x b))
                    dz (- (:cell/z a) (:cell/z b))]
                (>= (+ (* dx dx) (* dz dz)) (- min-sq 1e-7)))))))

(defn- scale-core-invs
  [n cells segments resolved stack-mode occ]
  (let [tok-n (reduce + 0 (map :seg/point-count segments))
        cell-sum (reduce + 0.0 (map :cell/total cells))
        seg-sum (reduce + 0.0 (map :seg/total segments))]
    {:point-count n :obs-count n :token-count tok-n
     :segment-count (count segments) :cell-count (count occ)
     :resolved-layout resolved :stack-mode stack-mode :grand-total seg-sum
     :sum-conserved? (< (p/abs (- cell-sum seg-sum)) 1e-4)
     :count-conserved? (and (= n tok-n)
                            (= n (reduce + 0 (map :seg/count segments))))}))

(defn- scale-min-sep
  [shape-spec stack-mode]
  (let [diam (:shape/diameter shape-spec)]
    (if (= stack-mode :radial-cluster)
      (let [de (* 0.5 diam)]
        (* 1.20 (+ (* 2.0 (agg/sub-cluster-radius 4 de)) de)))
      (* 1.35 diam))))

(defn- check-scale-invariants
  [n cells segments resolved shape-spec stack-mode]
  (let [by-stk (vals (group-by :seg/stack-key segments))
        occ (filterv #(pos? (:cell/count %)) cells)
        cluster? (= stack-mode :radial-cluster)
        same-c? #(every? (fn [g] (= 1 (count (distinct (map :seg/color-val g))))) %)]
    (merge
     (scale-core-invs n cells segments resolved stack-mode occ)
     {:strictly-stacked? (segs-strictly-stacked? segments)
      :same-color-stacks? (or (not cluster?) (same-c? by-stk))
      :center-is-max? (or (not cluster?) (center-seg-is-max? occ segments))
      :non-overlapping-cells? (pairwise-cell-sep? occ (scale-min-sep shape-spec stack-mode))
      :finite-bounded? (every? #(and (pos? (- (:seg/y-max %) (:seg/y-min %)))
                                     (<= (:seg/y-max %) 4.3))
                               segments)})))

(defn- place-scale-cells
  [cells resolved {:keys [col-dim row-dim col-order row-order dim-labels]}
   {:keys [grid-step radial-pad]}]
  (if (= resolved :radial)
    (agg/place-radial-cells cells radial-pad)
    (agg/place-grid-cells cells (axis-vals col-dim col-order)
                          (axis-vals row-dim row-order)
                          dim-labels grid-step)))

(defn- build-all-segments
  [cells opts scale]
  (let [d-eff (* 0.5 (get-in opts [:shape-spec :shape/diameter] 0.54))
        c-groups (for [c cells :when (pos? (:cell/count c))]
                   {:cell c :groups (bucket-color-groups c opts)})
        s-fac (/ 3.50 (or scale 1.0))]
    (->> c-groups
         (mapcat (fn [{:keys [cell groups]}]
                   (if (= (:stack-mode opts) :radial-cluster)
                     (build-cluster-segments cell groups opts s-fac d-eff)
                     (build-stacked-segments cell groups opts s-fac))))
         vec attach-point-ranges)))

(defn- prepare-scale-layout
  [n opts]
  (let [shape-id (or (:shape opts) :disc)
        shape-spec (get agg/shape-specs shape-id (:disc agg/shape-specs))
        stack-mode (or (:stack-mode opts) :stacked)
        opts* (assoc opts :stack-mode stack-mode :shape-spec shape-spec)
        cells (group-scale-cells (exact-joint-buckets n) opts*)
        grand-tot (reduce + 0.0 (map :cell/total cells))
        occ (count (filter #(pos? (:cell/count %)) cells))
        res (agg/resolve-layout-mode (:layout-mode opts*) grand-tot occ opts*)
        placed (place-scale-cells cells res opts* (agg/stack-mode-spec stack-mode))]
    {:shape-id shape-id :shape-spec shape-spec :stack-mode stack-mode
     :opts* opts* :grand-tot grand-tot :occ occ :res res :placed placed}))

(defn compile-scale-aggregation
  "Compiles N (e.g. 4,000 or 1,000,000) statistical observations into
   non-overlapping cells and <= 64 compact GPU-ready segments."
  [n opts]
  (let [{:keys [shape-id shape-spec stack-mode opts* grand-tot occ res placed]}
        (prepare-scale-layout n opts)
        c-groups (for [c (:cells placed) :when (pos? (:cell/count c))]
                   {:cell c :groups (bucket-color-groups c opts*)})
        m-w (max-stack-weight c-groups stack-mode)
        segs (build-all-segments (:cells placed) opts* m-w)
        clean (mapv #(dissoc % :cell/buckets) (:cells placed))
        inv (check-scale-invariants n clean segs res shape-spec stack-mode)]
    {:agg/layout-mode (or (:layout-mode opts*) :auto)
     :agg/resolved-layout res :agg/stack-mode stack-mode
     :agg/shape shape-id :agg/shape-spec shape-spec
     :agg/metric (or (:metric opts*) :sum) :agg/grand-total grand-tot
     :agg/cell-count occ :agg/height-scale (/ 3.50 m-w) :agg/cells clean
     :agg/tokens [] :agg/segments segs :agg/col-headers (:col-headers placed)
     :agg/row-headers (:row-headers placed)
     :agg/radial-rings (:radial-rings placed) :agg/invariant-check inv}))
