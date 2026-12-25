(ns discovery.layouts.chord
  "Pure cross-platform (.cljc) circular chord angle and sub-arc ribbon slot
   solver. Guards ragged, non-sequential, negative, and non-finite matrices."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(defn- safe-entry
  [v]
  (if (and (p/finite? v) (pos? (double v))) (double v) 0.0))

(defn- normalize-matrix
  [raw]
  (if-not (sequential? raw)
    []
    (let [rows (vec (filter sequential? raw))
          n (reduce max (count rows) (map count rows))]
      (if (zero? n)
        []
        (mapv (fn [i]
                (let [row (if (< i (count rows)) (vec (nth rows i)) [])]
                  (mapv (fn [j]
                          (safe-entry (if (< j (count row)) (nth row j) 0.0)))
                        (range n))))
              (range n))))))

(defn- max-matrix-entry
  [mat]
  (reduce (fn [m row] (reduce max m row)) 0.0 mat))

(defn- scale-matrix
  [mat]
  (let [max-e (max-matrix-entry mat)]
    (if (and (p/finite? max-e) (pos? max-e))
      [max-e (mapv (fn [row] (mapv #(/ % max-e) row)) mat)]
      [1.0 mat])))

(defn- safe-start-angle
  [raw]
  (if (p/finite? raw)
    (mod (double raw) p/two-pi)
    0.0))

(defn- row-sum
  [row]
  (reduce + 0.0 row))

(defn- effective-pad
  [n raw-pad]
  (if (<= n 1)
    0.0
    (let [pad (if (and (p/finite? raw-pad) (pos? (double raw-pad)))
                (double raw-pad)
                0.0)
          max-pad (/ (* 0.85 p/two-pi) (double n))]
      (min pad max-pad))))

(defn- safe-raw-row-sum
  [raw-row norm-row max-e]
  (let [raw-sum (row-sum raw-row)]
    (if (p/finite? raw-sum)
      [raw-sum false]
      (let [scaled (* norm-row max-e)]
        [(if (p/finite? scaled) scaled norm-row) true]))))

(defn- group-spans
  [n totals raw-totals max-e pad start-a]
  (let [grand (reduce + 0.0 totals)
        avail (max 0.0 (- p/two-pi (* (double n) pad)))
        k (if (pos? grand) (/ avail grand) 0.0)
        eq-span (if (pos? n) (/ avail (double n)) 0.0)]
    (first
     (reduce
      (fn [[acc ang] i]
        (let [nv (nth totals i)
              rv (nth raw-totals i)
              span (if (pos? grand) (* nv k) eq-span)
              end-a (+ ang span)]
          [(conj acc {:index i :value rv :norm-value nv
                      :start-angle ang :end-angle end-a
                      :mid-angle (* 0.5 (+ ang end-a))})
           (+ end-a pad)]))
      [[] start-a]
      (range n)))))

(defn- decorate-groups
  [spans labels colors]
  (mapv (fn [{:keys [index] :as g}]
          (let [lbl (if (and (sequential? labels) (< index (count labels)))
                      (str (nth labels index))
                      (str "G" index))
                col (if (and (sequential? colors) (< index (count colors))
                             (string? (nth colors index)))
                      (nth colors index)
                      (color/category-color index))]
            (assoc g :id (str "group-" index) :label lbl :color col)))
        spans))

(defn- row-subarc-slots
  [i row a0 k]
  (let [n (count row)]
    (first
     (reduce
      (fn [[acc ang] j]
        (let [v (nth row j)
              end-a (+ ang (* v k))]
          [(conj acc {:index i :target-index j :value v
                      :start-angle ang :end-angle end-a
                      :mid-angle (* 0.5 (+ ang end-a))})
           end-a]))
      [[] a0]
      (range n)))))

(defn- subarc-slots
  [mat groups]
  (let [grand (reduce + 0.0 (map #(or (:norm-value %) (:value %)) groups))
        avail (reduce + 0.0
                      (map #(- (:end-angle %) (:start-angle %)) groups))
        k (if (pos? grand) (/ avail grand) 0.0)]
    (mapv (fn [i]
            (row-subarc-slots i (nth mat i)
                              (:start-angle (nth groups i)) k))
          (range (count mat)))))

(defn- build-chord-pair
  [mat slots groups i j]
  (let [vij (nth (nth mat i) j)
        vji (nth (nth mat j) i)]
    (when (or (pos? vij) (pos? vji))
      (let [s-slot (nth (nth slots i) j)
            t-slot (nth (nth slots j) i)
            col (:color (nth groups (if (>= vij vji) i j)))]
        {:id (str "chord-" i "-" j)
         :source-index i
         :target-index j
         :source-value vij
         :target-value vji
         :source s-slot
         :target t-slot
         :color col}))))

(defn- build-chords
  [mat slots groups]
  (let [n (count mat)]
    (vec (for [i (range n)
               j (range i n)
               :let [c (build-chord-pair mat slots groups i j)]
               :when c]
           c))))

(defn- safe-row-totals
  [mat totals max-e]
  (let [pairs (mapv #(safe-raw-row-sum (nth mat %) (nth totals %) max-e)
                    (range (count mat)))]
    [(mapv first pairs) (boolean (some second pairs))]))

(defn- compute-chord-body
  [mat opts]
  (let [n (count mat)
        [max-e wmat] (scale-matrix mat)
        totals (mapv row-sum wmat)
        [raw-totals row-ov?] (safe-row-totals mat totals max-e)
        pad (effective-pad n (or (:pad-angle opts) 0.04))
        start-a (safe-start-angle (:start-angle opts))
        spans (group-spans n totals raw-totals max-e pad start-a)
        groups (decorate-groups spans (:labels opts) (:colors opts))
        slots (subarc-slots wmat groups)
        norm-tot (reduce + 0.0 totals)
        scaled-tot (* norm-tot max-e)
        tot-ov? (not (p/finite? scaled-tot))]
    {:layout/groups groups :layout/chords (build-chords mat slots groups)
     :layout/pad-angle pad :layout/scale-base max-e
     :layout/total (if tot-ov? norm-tot scaled-tot)
     :layout/overflow? (or row-ov? tot-ov?)}))

(defn compute-chord
  "Computes outer arc spans and sub-arc ribbon slots for a flow matrix.
   opts: {:labels [...] :colors [...] :pad-angle 0.04 :start-angle 0.0}"
  ([matrix] (compute-chord matrix {}))
  ([matrix opts]
   (let [mat (normalize-matrix matrix)]
     (if (empty? mat)
       {:layout/groups [] :layout/chords [] :layout/pad-angle 0.0
        :layout/scale-base 1.0 :layout/total 0.0 :layout/overflow? false}
       (compute-chord-body mat opts)))))
