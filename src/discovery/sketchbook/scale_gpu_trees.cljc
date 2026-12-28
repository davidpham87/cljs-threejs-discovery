(ns discovery.sketchbook.scale-gpu-trees
  "Pure .cljc test.check-seeded 5k/100k GPU graph generators for :tree,
   :sequence, and :flowgraph with n-scaled layers, lifelines, and decisions."
  (:require [discovery.color :as color]
            [discovery.platform :as p]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- lcg [s] (mod (+ (* 1664525 (long s)) 1013904223) 4294967296))
(defn- unit [s] (/ (double s) 4294967296.0))
(defn- now-ms []
  #?(:cljs (if (exists? js/performance) (.now js/performance) (.now js/Date))
     :clj (/ (double (System/nanoTime)) 1e6)))

(defn- scale-t
  [n]
  (gh/clamp (/ (- (p/log (max 1000.0 (double n))) (p/log 5000.0))
               (- (p/log 100000.0) (p/log 5000.0)))
            0.0 1.0))

(defn- lerp-int [lo hi t] (long (p/round (+ lo (* t (- hi lo))))))

(defn- tc-rate
  [preset-id seed lo hi]
  (gh/generate-at-seed (gh/gen-range lo hi)
                       (long (+ (long seed) (hash preset-id))) 16))

(defn- write-node!
  [npos ncol nsz i [x y z cr cg cb] sz]
  #?(:cljs
     (let [o (* 3 i)]
       (aset npos o x) (aset npos (+ o 1) y) (aset npos (+ o 2) z)
       (aset ncol o cr) (aset ncol (+ o 1) cg) (aset ncol (+ o 2) cb)
       (aset nsz i sz))))

(defn- write-edge!
  [npos epos ecol i a b [cr cg cb]]
  #?(:cljs
     (let [ao (* 3 a) bo (* 3 b) eo (* 6 i)]
       (aset epos eo (aget npos ao)) (aset epos (+ eo 1) (aget npos (inc ao)))
       (aset epos (+ eo 2) (aget npos (+ ao 2)))
       (aset epos (+ eo 3) (aget npos bo))
       (aset epos (+ eo 4) (aget npos (inc bo)))
       (aset epos (+ eo 5) (aget npos (+ bo 2)))
       (aset ecol eo cr) (aset ecol (+ eo 1) cg) (aset ecol (+ eo 2) cb)
       (aset ecol (+ eo 3) cr) (aset ecol (+ eo 4) cg)
       (aset ecol (+ eo 5) cb))))

;; --- 1. Tree (:balanced / :spine / :bushy) ----------------------------------

(defn- tree-layers
  [preset-id n]
  (let [t (scale-t n)]
    (case preset-id
      :spine (lerp-int 60 180 t)
      :bushy (lerp-int 10 20 t)
      (max 4 (int (p/ceil (/ (p/log (inc (double n))) (p/log 2.0))))))))

(defn- tree-node-balanced
  [i layers]
  (let [lvl (if (zero? i) 0 (int (p/floor (/ (p/log (inc (double i)))
                                             (p/log 2.0)))))
        start (dec (long (p/pow 2.0 lvl)))
        span (max 1.0 (p/pow 2.0 lvl))
        u (/ (+ 0.5 (double (- i start))) span)
        v (/ (double lvl) (double (max 1 (dec layers))))
        [cr cg cb] (color/viridis v)]
    [(- (* 0.88 u) 0.44) (- 0.42 (* 0.84 v)) (* 0.12 (- v 0.5)) cr cg cb]))

(defn- tree-node-spine
  [i n layers t u1]
  (let [spine-n (min (dec n) layers)]
    (if (< i spine-n)
      (let [v (/ (double i) (double (max 1 (dec spine-n))))
            [cr cg cb] (color/plasma 0.15)]
        [0.0 (- 0.44 (* 0.88 v)) 0.08 cr cg cb])
      (let [k (- i spine-n)
            anchor (mod k spine-n)
            side (if (even? k) 1.0 -1.0)
            hop (+ 1.0 (double (mod (quot k spine-n) 14)))
            jit (/ 0.014 (+ 1.0 (* 0.7 t)))
            v (/ (double anchor) (double (max 1 (dec spine-n))))
            [cr cg cb] (color/viridis (min 1.0 (/ hop 14.0)))]
        [(* side (+ 0.03 (* 0.40 (/ hop 14.0))))
         (+ (- 0.44 (* 0.88 v)) (* jit (- u1 0.5)))
         (* 0.06 side) cr cg cb]))))

(defn- tree-node-bushy
  [i n layers t u1]
  (let [den (max 1.0 (p/log (inc (double n))))
        frac (/ (p/log (inc (double i))) den)
        lvl (if (zero? i) 0 (inc (min (dec layers)
                                      (int (* (dec layers) frac)))))
        r (* 0.45 (/ (double lvl) (double layers)))
        slots (max 1 (* 8 (inc lvl)))
        jit (/ 0.05 (+ 1.0 (* 0.8 t)))
        a (+ (* p/two-pi (/ (double (mod i slots)) (double slots)))
             (* jit (- u1 0.5)))
        [cr cg cb] (color/turbo (/ (double lvl) (double layers)))]
    [(* r (p/cos a)) (* r (p/sin a))
     (* 0.14 (- (/ (double lvl) (double layers)) 0.5)) cr cg cb]))

(defn- tree-parent
  [preset-id i n layers]
  (case preset-id
    :spine (let [sp (min (dec n) layers)]
             (if (< i sp)
               (max 0 (dec i))
               (let [k (- i sp) row (quot k sp)]
                 (if (zero? row) (mod k sp) (- i sp)))))
    :bushy (quot (dec i) 4)
    (quot (dec i) 2)))

(defn- tree-node-xyz
  [preset-id i n layers t u1]
  (case preset-id
    :spine (tree-node-spine i n layers t u1)
    :bushy (tree-node-bushy i n layers t u1)
    (tree-node-balanced i layers)))

#?(:cljs
   (defn- fill-tree-buffers!
     [preset-id n layers t seed npos ncol nsz epos ecol]
     (let [pt-sz (+ 0.011 (* -0.0042 t))]
       (loop [i 0 s (long seed)]
         (when (< i n)
           (let [s1 (lcg s)]
             (write-node! npos ncol nsz i
                          (tree-node-xyz preset-id i n layers t (unit s1))
                          pt-sz)
             (recur (inc i) s1))))
       (dotimes [e (dec n)]
         (let [child (inc e) par (tree-parent preset-id child n layers)]
           (write-edge! npos epos ecol e par child [0.28 0.68 0.92]))))))

#?(:cljs
   (defn- gen-tree-cljs
     [preset-id n layers t seed t0]
     (let [ne (dec n) lbl (str layers " layers")
           npos (js/Float32Array. (* 3 n)) ncol (js/Float32Array. (* 3 n))
           nsz (js/Float32Array. n)
           epos (js/Float32Array. (* 6 ne)) ecol (js/Float32Array. (* 6 ne))]
       (fill-tree-buffers! preset-id n layers t seed npos ncol nsz epos ecol)
       {:mode :gpu-graph :count n :node-count n :edge-count ne :layers layers
        :complexity layers :complexity-label lbl
        :positions npos :colors ncol :sizes nsz
        :edge-positions epos :edge-colors ecol
        :gpu-bytes (+ (* 28 n) (* 48 ne)) :gen-ms (- (now-ms) t0)
        :preset-tag (str (name preset-id) " · " lbl)})))

(defn gen-tree-buf
  "Builds :gpu-graph buffers for :tree with n-scaled nodes, edges, and layers."
  [preset-id n seed]
  (let [cnt (max 4 (long n))
        t (scale-t cnt)
        layers (tree-layers preset-id cnt)
        lbl (str layers " layers")
        t0 (now-ms)]
    #?(:cljs (gen-tree-cljs preset-id cnt layers t seed t0)
       :clj {:mode :gpu-graph :count cnt :node-count cnt :edge-count (dec cnt)
             :layers layers :complexity layers :complexity-label lbl
             :sample (tree-node-xyz preset-id 9 cnt layers t 0.4)
             :gpu-bytes (+ (* 28 cnt) (* 48 (dec cnt)))
             :gen-ms (- (now-ms) t0)})))

;; --- 2. Sequence (:oauth / :retry / :fanout) --------------------------------

(defn- seq-cols
  [preset-id n]
  (let [t (scale-t n)]
    (case preset-id
      :retry (lerp-int 5 8 t)
      :fanout (lerp-int 8 16 t)
      (lerp-int 6 10 t))))

(defn- seq-msg-pair
  [preset-id i cols u1 rate]
  (case preset-id
    :retry (let [err? (< u1 rate)
                 a (if err? (min (dec cols) 2) (mod i (max 2 (dec cols))))
                 b (if err? (max 0 (dec a)) (inc a))]
             [a b (if err? :err :ok)])
    :fanout (let [ack? (odd? i)
                  w (+ 2 (mod (quot i 2) (max 1 (- cols 2))))]
              (if ack? [w 1 :ok] [1 w :call]))
    (let [deny? (< u1 (* 0.5 rate))
          a (mod i (max 2 (dec cols)))
          b (if deny? (max 0 (dec a)) (inc a))]
      [a b (if deny? :err (if (even? i) :call :ok))])))

(defn- seq-rgb [kind]
  (case kind :err [0.96 0.34 0.48] :ok [0.20 0.84 0.60] [0.24 0.74 0.96]))

(defn- seq-col-x [c cols]
  (- (* 0.84 (/ (double c) (double (max 1 (dec cols))))) 0.42))

#?(:cljs
   (defn- fill-seq-buffers!
     [preset-id n cols t seed rate npos ncol nsz epos ecol]
     (let [pt-sz (+ 0.010 (* -0.0038 t))]
       (loop [i 0 s (long seed) decs 0]
         (if (>= i n)
           decs
           (let [s1 (lcg s)
                 [ca cb kind] (seq-msg-pair preset-id i cols (unit s1) rate)
                 y (- 0.44 (* 0.88 (/ (double i) (double (max 1 (dec n))))))
                 [cr cg cb-c] (seq-rgb kind)
                 z (if (= kind :err) 0.08 0.0)
                 a-idx (* 2 i)]
             (write-node! npos ncol nsz a-idx
                          [(seq-col-x ca cols) y z cr cg cb-c] pt-sz)
             (write-node! npos ncol nsz (inc a-idx)
                          [(seq-col-x cb cols) y z cr cg cb-c] pt-sz)
             (write-edge! npos epos ecol i a-idx (inc a-idx) [cr cg cb-c])
             (recur (inc i) s1 (if (= kind :err) (inc decs) decs))))))))

#?(:cljs
   (defn- gen-sequence-cljs
     [preset-id n cols t seed rate t0]
     (let [nn (* 2 n) lbl (str cols " lifelines")
           npos (js/Float32Array. (* 3 nn)) ncol (js/Float32Array. (* 3 nn))
           nsz (js/Float32Array. nn)
           epos (js/Float32Array. (* 6 n)) ecol (js/Float32Array. (* 6 n))
           decs (fill-seq-buffers! preset-id n cols t seed rate
                                   npos ncol nsz epos ecol)]
       {:mode :gpu-graph :count n :node-count nn :edge-count n
        :layers cols :complexity cols :complexity-label lbl
        :decision-count decs :positions npos :colors ncol :sizes nsz
        :edge-positions epos :edge-colors ecol
        :gpu-bytes (+ (* 28 nn) (* 48 n)) :gen-ms (- (now-ms) t0)
        :preset-tag (str (name preset-id) " · " lbl)})))

(defn gen-sequence-buf
  "Builds :gpu-graph buffers for :sequence with n-scaled messages & lifelines."
  [preset-id n seed]
  (let [cnt (max 4 (long n))
        t (scale-t cnt)
        cols (seq-cols preset-id cnt)
        lbl (str cols " lifelines")
        rate (tc-rate preset-id seed 0.18 0.36)
        t0 (now-ms)]
    #?(:cljs (gen-sequence-cljs preset-id cnt cols t seed rate t0)
       :clj {:mode :gpu-graph :count cnt :node-count (* 2 cnt) :edge-count cnt
             :layers cols :complexity cols :complexity-label lbl
             :decision-count (long (* cnt rate))
             :sample (seq-msg-pair preset-id 7 cols 0.2 rate)
             :gpu-bytes (+ (* 28 (* 2 cnt)) (* 48 cnt))
             :gen-ms (- (now-ms) t0)})))

;; --- 3. Flowgraph (:cicd / :swimlane / :decision) ---------------------------

(defn- flow-layers
  [preset-id n]
  (let [t (scale-t n)]
    (case preset-id
      :swimlane (lerp-int 4 8 t)
      :decision (max 4 (int (p/ceil (/ (p/log (inc (double n))) (p/log 2.0)))))
      (lerp-int 10 18 t))))

(defn- flow-node-swimlane
  [i n layers t u1]
  (let [lane (mod i layers)
        col-t (/ (double (quot i layers)) (double (max 1 (quot n layers))))
        dec? (zero? (mod i 5))
        jit (/ 0.036 (+ 1.0 (* 0.8 t)))
        [cr cg cb] (if dec? [0.98 0.72 0.14]
                       (color/hex->rgb (color/category-color lane)))]
    [(- (* 0.88 col-t) 0.44)
     (+ (- (* 0.82 (/ (double lane) (double (max 1 (dec layers))))) 0.41)
        (* jit (- u1 0.5)))
     (if dec? 0.09 (* 0.04 lane)) cr cg cb dec?]))

(defn- flow-node-xyz
  [preset-id i n layers t u1]
  (case preset-id
    :decision (let [[x y z] (tree-node-balanced i layers)
                    dec? (< i (quot n 2))
                    [cr cg cb] (if dec? [0.98 0.72 0.14] [0.22 0.80 0.62])]
                [x y (if dec? 0.08 z) cr cg cb dec?])
    :swimlane (flow-node-swimlane i n layers t u1)
    (let [stage (mod i layers)
          row-t (/ (double (quot i layers)) (double (max 1 (quot n layers))))
          dec? (zero? (mod i 4))
          [cr cg cb] (if dec? [0.98 0.72 0.14]
                         (color/turbo (/ (double stage) (double layers))))]
      [(- (* 0.88 (/ (double stage) (double (max 1 (dec layers))))) 0.44)
       (- (* 0.84 row-t) 0.42)
       (if dec? 0.08 0.0) cr cg cb dec?])))

(defn- flow-edge-spec
  [preset-id e layers u1 rate]
  (let [child (inc e)]
    (case preset-id
      :decision (let [par (quot (dec child) 2)
                      yes? (odd? child)]
                  [par child (if yes? [0.20 0.86 0.58] [0.96 0.34 0.48])])
      :swimlane (let [src (max 0 (- child layers))
                      cross? (< u1 rate)
                      a (if cross? (max 0 (dec child)) src)]
                  [a child (if cross? [0.96 0.68 0.18] [0.26 0.74 0.96])])
      (let [par (max 0 (- child (if (zero? (mod child layers)) layers 1)))
            retry? (< u1 rate)]
        [par child (if retry? [0.96 0.34 0.48] [0.22 0.84 0.62])]))))

#?(:cljs
   (defn- fill-flow-nodes!
     [preset-id n layers t seed pt-sz npos ncol nsz]
     (loop [i 0 s (long seed) dc 0]
       (if (>= i n)
         dc
         (let [s1 (lcg s)
               [x y z r g b d?] (flow-node-xyz preset-id i n layers t
                                               (unit s1))]
           (write-node! npos ncol nsz i [x y z r g b]
                        (if d? (* 1.35 pt-sz) pt-sz))
           (recur (inc i) s1 (if d? (inc dc) dc)))))))

#?(:cljs
   (defn- fill-flow-edges!
     [preset-id ne layers seed rate npos epos ecol]
     (loop [e 0 s (long (+ seed 777))]
       (when (< e ne)
         (let [s1 (lcg s)
               [a b rgb] (flow-edge-spec preset-id e layers (unit s1) rate)]
           (write-edge! npos epos ecol e a b rgb)
           (recur (inc e) s1))))))

(defn- flow-label
  [preset-id layers]
  (case preset-id
    :swimlane (str layers " lanes")
    :decision (str layers " decision depths")
    (str layers " stages")))

#?(:cljs
   (defn- gen-flow-cljs
     [preset-id n layers t seed rate t0]
     (let [ne (dec n) pt-sz (+ 0.011 (* -0.0042 t))
           lbl (flow-label preset-id layers)
           npos (js/Float32Array. (* 3 n)) ncol (js/Float32Array. (* 3 n))
           nsz (js/Float32Array. n)
           epos (js/Float32Array. (* 6 ne)) ecol (js/Float32Array. (* 6 ne))
           decs (fill-flow-nodes! preset-id n layers t seed pt-sz
                                  npos ncol nsz)]
       (fill-flow-edges! preset-id ne layers seed rate npos epos ecol)
       {:mode :gpu-graph :count n :node-count n :edge-count ne
        :layers layers :complexity layers :complexity-label lbl
        :decision-count decs :positions npos :colors ncol :sizes nsz
        :edge-positions epos :edge-colors ecol
        :gpu-bytes (+ (* 28 n) (* 48 ne)) :gen-ms (- (now-ms) t0)
        :preset-tag (str (name preset-id) " · " lbl " · " decs " decisions")})))

(defn gen-flow-buf
  "Builds :gpu-graph buffers for :flowgraph with n-scaled stages & decisions."
  [preset-id n seed]
  (let [cnt (max 4 (long n))
        t (scale-t cnt)
        layers (flow-layers preset-id cnt)
        lbl (flow-label preset-id layers)
        rate (tc-rate preset-id seed 0.14 0.30)
        t0 (now-ms)]
    #?(:cljs (gen-flow-cljs preset-id cnt layers t seed rate t0)
       :clj {:mode :gpu-graph :count cnt :node-count cnt :edge-count (dec cnt)
             :layers layers :complexity layers :complexity-label lbl
             :decision-count (quot cnt 2)
             :sample (flow-node-xyz preset-id 7 cnt layers t rate)
             :gpu-bytes (+ (* 28 cnt) (* 48 (dec cnt)))
             :gen-ms (- (now-ms) t0)})))
