(ns discovery.sketchbook.scale-gpu-fields
  "Pure .cljc test.check-seeded 5k/100k GPU generators whose structural
   complexity (blocks, peaks, harmonics, series, communities, layers, tiers,
   rings) grows monotonically with sample size n."
  (:require [clojure.test.check.generators :as gen]
            [discovery.color :as color]
            [discovery.platform :as p]
            [discovery.sketchbook.gen-helpers :as gh]))

(defn- lcg [s] (mod (+ (* 1664525 (long s)) 1013904223) 4294967296))
(defn- unit [s] (/ (double s) 4294967296.0))
(defn- gauss [u1 u2]
  (* (p/sqrt (* -2.0 (p/log (max 1e-6 u1)))) (p/cos (* 2.0 p/pi u2))))
(defn- now-ms []
  #?(:cljs (if (exists? js/performance) (.now js/performance) (.now js/Date))
     :clj (/ (double (System/nanoTime)) 1e6)))

(defn- scale-t
  [n]
  (gh/clamp (/ (- (p/log (max 1000.0 (double n))) (p/log 5000.0))
               (- (p/log 100000.0) (p/log 5000.0)))
            0.0 1.0))

(defn- lerp-int [lo hi t] (long (p/round (+ lo (* t (- hi lo))))))

(defn- tc-field-params
  [block-id preset-id seed]
  (let [g (gen/tuple (gh/gen-range 0.7 1.3) (gh/gen-range 0.0 p/two-pi)
                     (gh/gen-range 0.30 0.62) (gen/choose 1 4)
                     (gh/gen-range 0.72 0.94) (gh/gen-range 0.08 0.24))]
    (gh/generate-at-seed g (long (+ (long seed) (hash [block-id preset-id])))
                         20)))

;; --- Heatmap & Matrix (:gpu-matrix) -----------------------------------------

(defn- matrix-complexity
  [block-id preset-id n]
  (let [t (scale-t n)]
    (if (= block-id :matrix)
      (case preset-id
        :checker (let [k (lerp-int 8 16 t)]
                   {:k k :label (str k "×" k " blocks")})
        :hub (let [k (lerp-int 2 4 t)] {:k k :label (str k " hubs")})
        (let [k (lerp-int 3 6 t)] {:k k :label (str k " bands")}))
      (let [k (lerp-int 5 10 t)]
        {:k k :label (case preset-id
                       :block-diag (str k "×" k " blocks")
                       :hotspots (str k " peaks")
                       (str k " harmonics"))}))))

(defn- hotspot-centers
  [k cut]
  (mapv (fn [j]
          (let [a (+ (* 2.39996 (double j)) (* 2.0 cut))
                r (* 0.34 (p/sqrt (/ (+ 0.5 (double j)) (double k))))]
            [(+ 0.5 (* r (p/cos a))) (+ 0.5 (* r (p/sin a)))]))
        (range k)))

(defn- heatmap-hotspots-val
  [u v centers k]
  (let [sharp (* -14.0 (double k))
        peak (reduce (fn [acc [px py]]
                       (let [du (- u px) dv (- v py)]
                         (max acc (p/exp (* sharp (+ (* du du) (* dv dv)))))))
                     0.0 centers)]
    (gh/clamp (+ 0.07 (* 0.92 peak)) 0.02 0.99)))

(defn- heatmap-val
  [preset-id u v k centers [freq phase _ _ hi lo]]
  (case preset-id
    :block-diag (if (= (int (* u (double k))) (int (* v (double k)))) hi lo)
    :hotspots (heatmap-hotspots-val u v centers k)
    (let [w1 (p/sin (+ phase (* freq p/pi (double k) (+ u v))))
          w2 (p/cos (* 0.5 freq p/pi (double k) (- u v)))]
      (gh/clamp (+ 0.5 (* 0.34 w1) (* 0.14 w2)) 0.02 0.99))))

(defn- matrix-hub-hit?
  [r c side k bw]
  (loop [j 1]
    (if (> j k)
      false
      (let [h-pos (quot (* j side) (inc k))]
        (if (or (< (p/abs (- r h-pos)) bw) (< (p/abs (- c h-pos)) bw))
          true
          (recur (inc j)))))))

(defn- matrix-val
  [preset-id r c side k [freq phase _ _ hi _]]
  (let [u (/ (double r) (max 1.0 (double (dec side))))
        v (/ (double c) (max 1.0 (double (dec side))))
        blk (max 1 (quot side (max 2 k)))]
    (case preset-id
      :checker (if (= (quot r blk) (quot c blk))
                 0.96
                 (if (even? (+ (quot r blk) (quot c blk))) hi (- 1.0 hi)))
      :hub (let [bw (max 1 (quot side (* 7 k)))]
             (cond (= r c) 0.98
                   (matrix-hub-hit? r c side k bw) 0.88
                   (even? (+ (quot r blk) (quot c blk))) 0.30
                   :else 0.54))
      (let [c1 (p/cos (+ (* freq (double k) p/pi (- u v)) phase))
            c2 (p/cos (* 2.0 freq (double k) p/pi (+ u v)))]
        (gh/clamp (+ 0.5 (* 0.35 c1) (* 0.14 c2)) 0.02 0.99)))))

(defn- fill-matrix-cljs!
  [block-id preset-id side k centers ramp params rgba]
  #?(:cljs
     (let [denom (max 1.0 (double (dec side)))]
       (dotimes [r side]
         (dotimes [c side]
           (let [u (/ (double r) denom) v (/ (double c) denom)
                 raw (if (= block-id :matrix)
                       (matrix-val preset-id r c side k params)
                       (heatmap-val preset-id u v k centers params))
                 [cr cg cb] (if (= ramp :rd-bu)
                              (color/rd-bu (gh/clamp raw 0.0 1.0))
                              (color/viridis (gh/clamp raw 0.0 1.0)))
                 o (* 4 (+ c (* r side)))]
             (aset rgba o (js/Math.round (* 255.0 cr)))
             (aset rgba (+ o 1) (js/Math.round (* 255.0 cg)))
             (aset rgba (+ o 2) (js/Math.round (* 255.0 cb)))
             (aset rgba (+ o 3) 255)))))))

(defn- matrix-sample
  [block-id preset-id side k centers params]
  (if (= block-id :matrix)
    (matrix-val preset-id 1 4 side k params)
    (heatmap-val preset-id 0.25 0.75 k centers params)))

(defn gen-matrix-buf
  "Builds :gpu-matrix RGBA DataTexture with n-scaled block/peak complexity."
  [block-id preset-id n seed]
  (let [params (tc-field-params block-id preset-id seed)
        {:keys [k label]} (matrix-complexity block-id preset-id n)
        centers (hotspot-centers k (nth params 2))
        side (if (>= n 50000) 316 71)
        ramp (if (= block-id :matrix) :rd-bu :viridis)
        t0 (now-ms)
        base {:mode :gpu-matrix :count (* side side) :side side :complexity k
              :complexity-label label :gpu-bytes (* 4 side side)
              :preset-tag (str (name (or preset-id :default)) " · " label)}]
    #?(:cljs
       (let [rgba (js/Uint8Array. (* 4 side side))]
         (fill-matrix-cljs! block-id preset-id side k centers ramp params rgba)
         (assoc base :rgba rgba :gen-ms (- (now-ms) t0)))
       :clj (assoc base :gen-ms (- (now-ms) t0)
                   :sample (matrix-sample block-id preset-id side k centers
                                          params)))))

;; --- Timeseries (:seasonal / :shift / :damped) ------------------------------

(defn- ts-y
  [preset-id si n-s t-x freq-m [freq phase cut _ _ _]]
  (let [base (+ -0.38 (* (/ 0.76 (double (max 1 (dec n-s)))) (double si)))
        amp (/ 0.26 (double n-s))
        stagger (gh/clamp (+ cut (* 0.04 (- si (* 0.5 n-s)))) 0.2 0.8)]
    (case preset-id
      :shift (+ base (if (< t-x stagger)
                       (* 0.4 amp t-x)
                       (+ (* 1.15 amp) (* 0.3 amp t-x))))
      :damped (+ base (* 1.3 amp (p/exp (* -3.2 t-x))
                         (p/sin (+ phase (* freq freq-m 22.0 t-x)
                                   (* 0.7 si)))))
      (+ base (* 0.6 amp t-x)
         (* amp (p/sin (+ phase (* freq freq-m 12.0 t-x) si)))))))

(defn- write-seg!
  [pos col o t0 t1 y0 y1 z0 [cr cg cb]]
  #?(:cljs
     (do (aset pos o (- t0 0.5)) (aset pos (+ o 1) y0) (aset pos (+ o 2) z0)
         (aset pos (+ o 3) (- t1 0.5)) (aset pos (+ o 4) y1)
         (aset pos (+ o 5) z0)
         (aset col o cr) (aset col (+ o 1) cg) (aset col (+ o 2) cb)
         (aset col (+ o 3) cr) (aset col (+ o 4) cg) (aset col (+ o 5) cb))))

(defn- fill-lines-cljs!
  [preset-id n-s per-s freq-m params pos col]
  (dotimes [si n-s]
    (let [rgb (color/hex->rgb (color/category-color si))
          z0 (* 0.04 (- si (* 0.5 (dec n-s))))
          base (* si (dec per-s))]
      (dotimes [k (dec per-s)]
        (let [t0 (/ (double k) (dec per-s))
              t1 (/ (double (inc k)) (dec per-s))]
          (write-seg! pos col (* 6 (+ base k)) t0 t1
                      (ts-y preset-id si n-s t0 freq-m params)
                      (ts-y preset-id si n-s t1 freq-m params) z0 rgb))))))

(defn gen-lines-buf
  "Builds :gpu-lines LineSegments with n-scaled track count (6 -> 10 series)."
  [block-id preset-id n seed]
  (let [params (tc-field-params block-id preset-id seed)
        st (scale-t n) n-s (lerp-int 6 10 st) freq-m (+ 1.0 (* 0.75 st))
        per-s (max 2 (quot n n-s)) segs (* n-s (dec per-s))
        lbl (str n-s " series")
        tag (str (name (or preset-id :default)) " · " lbl)
        t0 (now-ms)
        base {:mode :gpu-lines :count (* n-s per-s) :segments segs
              :complexity n-s :complexity-label lbl :gpu-bytes (* 48 segs)
              :preset-tag tag}]
    #?(:cljs
       (let [pos (js/Float32Array. (* 6 segs))
             col (js/Float32Array. (* 6 segs))]
         (fill-lines-cljs! preset-id n-s per-s freq-m params pos col)
         (assoc base :positions pos :colors col :gen-ms (- (now-ms) t0)))
       :clj (assoc base :sample (ts-y preset-id 0 n-s 0.72 freq-m params)
                   :gen-ms (- (now-ms) t0)))))

;; --- Networks (d3graph / elasticgraph / radialgraph) ------------------------

(defn- graph-complexity
  [block-id preset-id n]
  (let [t (scale-t n)]
    (if (= block-id :radialgraph)
      (let [k (lerp-int 12 24 t)] {:k k :t t :label (str k " layers")})
      (case preset-id
        :layered (let [k (lerp-int 6 12 t)]
                   {:k k :t t :label (str k " layers")})
        (:scale-free :star)
        (let [k (lerp-int 8 16 t)] {:k k :t t :label (str k " tiers")})
        :lattice (let [k (lerp-int 2 4 t)] {:k k :t t :label (str k " rings")})
        (let [k (lerp-int 5 9 t)] {:k k :t t :label (str k " communities")})))))

(defn- node-radial-ego
  [i n-nodes layers t u1 u2 u3]
  (let [rel (p/pow (/ (double i) (double n-nodes)) 0.65)
        lvl (if (zero? i) 0 (inc (min (dec layers) (int (* (dec layers) rel)))))
        r (* 0.45 (/ (double lvl) (double layers)))
        jit (/ 0.008 (+ 1.0 (* 0.6 t)))
        a (+ (* p/two-pi u1) (* 0.35 lvl))
        [cr cg cb] (color/turbo (/ (double lvl) (double layers)))]
    [(+ (* r (p/cos a)) (* jit (gauss u2 u3)))
     (+ (* r (p/sin a)) (* jit (gauss u3 u1)))
     (* 0.14 (- (/ (double lvl) (double layers)) 0.5)) cr cg cb]))

(defn- island-slot
  [i n-nodes t]
  (let [c1 (long (* 0.74 n-nodes))
        c2 (if (>= t 0.5) (long (* 0.87 n-nodes)) n-nodes)]
    (cond (< i c1) [0 0 c1 0.28 -0.13 -0.04]
          (< i c2) [1 c1 c2 0.10 0.33 0.26]
          :else [2 c2 n-nodes 0.09 0.31 -0.28])))

(defn- node-radial-islands
  [i n-nodes layers t u1 u2 u3]
  (let [[isl lo hi rad cx cy] (island-slot i n-nodes t)
        l-max (max 5 (if (zero? isl) (- layers 2) (quot layers 3)))
        rel (/ (double (- i lo)) (max 1.0 (double (- hi lo))))
        lvl (min l-max (int (* l-max (p/pow rel 0.7))))
        r (* rad (/ (double (inc lvl)) (double (inc l-max))))
        a (* p/two-pi u2)
        [cr cg cb] (case isl
                     1 (color/plasma 0.85)
                     2 (color/turbo 0.88)
                     (color/viridis (/ (double lvl) (double l-max))))]
    [(+ cx (* r (p/cos a))) (+ cy (* r (p/sin a)))
     (* 0.08 (gauss u3 u1)) cr cg cb]))

(defn- node-radial-shortcut
  [i n-nodes layers t u1 u2 u3]
  (let [den (max 1.0 (p/log (inc (double n-nodes))))
        frac (/ (p/log (inc (double i))) den)
        lvl (if (zero? i) 0 (inc (min (dec layers)
                                      (int (* (dec layers) frac)))))
        r (* 0.45 (/ (double lvl) (double layers)))
        slots (max 1 (inc (* lvl 12)))
        jit (/ 0.036 (+ 1.0 (* 0.6 t)))
        a (+ (* p/two-pi (/ (double (mod i slots)) (double slots)))
             (* jit (gauss u1 u2)))
        [cr cg cb] (color/viridis (/ (double lvl) (double layers)))]
    [(* r (p/cos a)) (* r (p/sin a))
     (* 0.10 (- (/ (double lvl) (double layers)) 0.5)) cr cg cb]))

(defn- node-scale-star
  [i k t u1 u2 u3]
  (let [hubs (* 2 k)
        ring (if (< i hubs) 0 (inc (mod i k)))
        r (* 0.44 (/ (double ring) (double k)))
        jit (/ 0.014 (+ 1.0 (* 0.65 t)))
        a (* p/two-pi u1)
        [cr cg cb] (color/turbo (/ (double ring) (double k)))]
    [(+ (* r (p/cos a)) (* jit (gauss u2 u3)))
     (+ (* r (p/sin a)) (* jit (gauss u3 u1)))
     (* 0.14 (- (/ (double ring) (double k)) 0.5)) cr cg cb]))

(defn- node-lattice
  [i n-nodes k t u1 u2 u3]
  (let [ring (mod i k)
        pos-in-r (quot i k)
        per-r (max 1 (quot n-nodes k))
        a (* p/two-pi (/ (double pos-in-r) (double per-r)))
        r (+ 0.15 (* (/ 0.29 (double (max 1 (dec k)))) (double ring))
             (* (/ 0.015 (+ 1.0 (* 0.6 t))) (gauss u1 u2)))
        [cr cg cb] (color/hex->rgb (color/category-color ring))]
    [(* r (p/cos a)) (* r (p/sin a)) (* 0.06 (gauss u2 u3)) cr cg cb]))

(defn- node-clusters
  [preset-id i n-nodes k t u1 u2 u3]
  (case preset-id
    :lattice (node-lattice i n-nodes k t u1 u2 u3)
    :layered (let [g (mod i k)
                   x-base (+ -0.42 (* (/ 0.84 (double (max 1 (dec k)))) g))
                   sig (/ 0.16 (double k))
                   [cr cg cb] (color/hex->rgb (color/category-color g))]
               [(+ x-base (* sig (gauss u1 u2)))
                (* 0.17 (gauss u2 u3)) (* 0.07 (gauss u3 u1)) cr cg cb])
    (let [g (mod i k) ga (* g (/ p/two-pi (double k)))
          sig (/ 0.056 (+ 1.0 (* 0.65 t)))
          [cr cg cb] (color/hex->rgb (color/category-color g))]
      [(+ (* 0.30 (p/cos ga)) (* sig (gauss u1 u2)))
       (+ (* 0.30 (p/sin ga)) (* sig (gauss u2 u3)))
       (* 0.07 (gauss u3 u1)) cr cg cb])))

(defn- graph-node-xyz
  [preset-id i n-nodes k t u1 u2 u3]
  (case preset-id
    :ego (node-radial-ego i n-nodes k t u1 u2 u3)
    :islands (node-radial-islands i n-nodes k t u1 u2 u3)
    :shortcut (node-radial-shortcut i n-nodes k t u1 u2 u3)
    (:scale-free :star) (node-scale-star i k t u1 u2 u3)
    (node-clusters preset-id i n-nodes k t u1 u2 u3)))

(defn- target-grouped
  [a n-nodes groups keep-p u1 u2]
  (let [g (mod a groups)
        ng (if (< u1 keep-p) g (mod (inc g) groups))
        per (max 1 (quot n-nodes groups))]
    (min (dec n-nodes) (+ ng (* groups (mod (long (* u2 per)) per))))))

(defn- target-islands
  [a n-nodes t u1 u2]
  (let [c1 (long (* 0.74 n-nodes))
        c2 (if (>= t 0.5) (long (* 0.87 n-nodes)) n-nodes)]
    (cond (>= a c2) (+ c2 (quot (max 0 (dec (- a c2))) 2))
          (>= a c1) (+ c1 (quot (max 0 (dec (- a c1))) 2))
          (and (pos? a) (< u1 0.82)) (quot (dec a) 2)
          :else (mod (long (* u2 c1)) (max 1 c1)))))

(defn- pick-edge-target
  [preset-id i n-nodes k t u1 u2]
  (let [a (mod i n-nodes)]
    (case preset-id
      :lattice (if (< u1 0.78)
                 (mod (+ a (* k (inc (mod (long (* u2 3.0)) 3)))) n-nodes)
                 (mod (+ a 1) n-nodes))
      (:scale-free :star) (let [hubs (min (* 2 k) n-nodes)]
                            (if (< u1 0.55)
                              (mod (long (* u2 hubs)) hubs)
                              (mod (+ a 1 (long (* u2 16.0))) n-nodes)))
      :ego (if (and (pos? a) (< u1 0.85))
             (quot (dec a) 2)
             (mod (+ a 1 (mod (long (* u2 8.0)) 8)) n-nodes))
      :islands (target-islands a n-nodes t u1 u2)
      :layered (target-grouped a n-nodes k 0.80 u1 u2)
      :shortcut (if (< u1 0.12)
                  (mod (long (* u2 n-nodes)) n-nodes)
                  (max 0 (quot (dec a) 2)))
      (target-grouped a n-nodes k 0.86 u1 u2))))

(defn- fill-graph-nodes!
  [preset-id n-nodes k t seed npos ncol nsz]
  #?(:cljs
     (let [pt-sz (if (>= n-nodes 50000) 0.0068 0.0115)]
       (loop [i 0 s (long seed)]
         (when (< i n-nodes)
           (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2)
                 [x y z cr cg cb] (graph-node-xyz preset-id i n-nodes k t
                                                  (unit s1) (unit s2) (unit s3))
                 o (* 3 i)]
             (aset npos o x) (aset npos (+ o 1) y) (aset npos (+ o 2) z)
             (aset ncol o cr) (aset ncol (+ o 1) cg) (aset ncol (+ o 2) cb)
             (aset nsz i pt-sz)
             (recur (inc i) s3)))))))

(defn- write-edge-seg!
  [npos epos ecol i a b shortcut?]
  #?(:cljs
     (let [ao (* 3 a) bo (* 3 b) eo (* 6 i)]
       (aset epos eo (aget npos ao))
       (aset epos (+ eo 1) (aget npos (inc ao)))
       (aset epos (+ eo 2) (aget npos (+ ao 2)))
       (aset epos (+ eo 3) (aget npos bo))
       (aset epos (+ eo 4) (aget npos (inc bo)))
       (aset epos (+ eo 5) (aget npos (+ bo 2)))
       (if shortcut?
         (do (aset ecol eo 0.96) (aset ecol (+ eo 1) 0.62)
             (aset ecol (+ eo 2) 0.05) (aset ecol (+ eo 3) 0.96)
             (aset ecol (+ eo 4) 0.35) (aset ecol (+ eo 5) 0.45))
         (do (aset ecol eo 0.22) (aset ecol (+ eo 1) 0.56)
             (aset ecol (+ eo 2) 0.88) (aset ecol (+ eo 3) 0.54)
             (aset ecol (+ eo 4) 0.36) (aset ecol (+ eo 5) 0.96))))))

(defn- fill-graph-edges!
  [preset-id n-nodes n-edges k t seed npos epos ecol]
  #?(:cljs
     (loop [i 0 s (long (+ seed 991))]
       (when (< i n-edges)
         (let [s1 (lcg s) s2 (lcg s1)
               u1 (unit s1) u2 (unit s2)
               a (mod i n-nodes)
               raw (pick-edge-target preset-id i n-nodes k t u1 u2)
               b (if (= a raw) (mod (inc a) n-nodes) raw)
               sc? (and (= preset-id :shortcut) (< u1 0.12))]
           (write-edge-seg! npos epos ecol i a b sc?)
           (recur (inc i) s2))))))

#?(:cljs
   (defn- gen-graph-cljs
     [block-id preset-id n-nodes n-edges {:keys [k t label]} seed t0]
     (let [npos (js/Float32Array. (* 3 n-nodes))
           ncol (js/Float32Array. (* 3 n-nodes))
           nsz (js/Float32Array. n-nodes)
           epos (js/Float32Array. (* 6 n-edges))
           ecol (js/Float32Array. (* 6 n-edges))]
       (fill-graph-nodes! preset-id n-nodes k t seed npos ncol nsz)
       (fill-graph-edges! preset-id n-nodes n-edges k t seed npos epos ecol)
       {:mode :gpu-graph :count n-nodes :node-count n-nodes
        :edge-count n-edges :complexity k :complexity-label label
        :layers (when (or (= block-id :radialgraph) (= preset-id :layered)) k)
        :positions npos :colors ncol :sizes nsz
        :edge-positions epos :edge-colors ecol
        :gpu-bytes (+ (* 28 n-nodes) (* 48 n-edges))
        :gen-ms (- (now-ms) t0)
        :preset-tag (str (name (or preset-id :default)) " · " label)})))

(defn gen-graph-buf
  "Builds :gpu-graph buffers with full n nodes/edges and scaled complexity."
  [block-id preset-id n seed]
  (let [n-nodes (max 2 (long n))
        n-edges (if (>= n-nodes 50000) n-nodes (* 2 n-nodes))
        cx (graph-complexity block-id preset-id n-nodes)
        t0 (now-ms)]
    #?(:cljs (gen-graph-cljs block-id preset-id n-nodes n-edges cx seed t0)
       :clj {:mode :gpu-graph :count n-nodes :node-count n-nodes
             :edge-count n-edges :complexity (:k cx)
             :complexity-label (:label cx)
             :layers (when (or (= block-id :radialgraph) (= preset-id :layered))
                       (:k cx))
             :sample (graph-node-xyz preset-id 12 n-nodes (:k cx) (:t cx)
                                     0.3 0.6 0.4)
             :gpu-bytes (+ (* 28 n-nodes) (* 48 n-edges))
             :gen-ms (- (now-ms) t0)})))

;; --- Image Slider (:baseline / :swapped / :labels) --------------------------

(defn- write-px!
  [arr o [r g b]]
  #?(:cljs
     (do (aset arr o (js/Math.round (* 255.0 r)))
         (aset arr (+ o 1) (js/Math.round (* 255.0 g)))
         (aset arr (+ o 2) (js/Math.round (* 255.0 b)))
         (aset arr (+ o 3) 255))))

(defn- slider-px-rgb
  [preset-id u v bands freq phase]
  (let [bf (double bands)
        grid (+ 0.5 (* 0.44 (p/sin (* 3.5 bf u)) (p/cos (* 3.5 bf v))))
        diag (+ 0.5 (* 0.44 (p/sin (+ phase (* freq 3.8 bf (+ u v))))))
        dx (- u 0.5) dy (- v 0.5)
        ring (+ 0.5 (* 0.44 (p/sin (* 5.5 bf
                                      (p/sqrt (+ (* dx dx) (* dy dy)))))))]
    (case preset-id
      :swapped [(color/turbo diag) (color/viridis grid)]
      :labels [(color/plasma ring) (color/turbo diag)]
      [(color/viridis grid) (color/turbo diag)])))

(defn- fill-tex-pair!
  [preset-id w h bands [freq phase _ _ _ _] rgba-a rgba-b]
  (dotimes [y h]
    (dotimes [x w]
      (let [u (/ (double x) w) v (/ (double y) h)
            [rgb-a rgb-b] (slider-px-rgb preset-id u v bands freq phase)
            o (* 4 (+ x (* y w)))]
        (write-px! rgba-a o rgb-a)
        (write-px! rgba-b o rgb-b)))))

(defn gen-texture-buf
  "Builds :gpu-texture RGBA pair with n-scaled resolution and frequency bands."
  [block-id preset-id n seed]
  (let [params (tc-field-params block-id preset-id seed)
        [w h] (if (>= n 50000) [400 250] [100 50])
        bands (lerp-int 4 8 (scale-t n))
        lbl (str bands " bands · " w "×" h)
        tag (str (name (or preset-id :baseline)) " · " lbl)
        t0 (now-ms)]
    #?(:cljs
       (let [ra (js/Uint8Array. (* 4 w h)) rb (js/Uint8Array. (* 4 w h))]
         (fill-tex-pair! preset-id w h bands params ra rb)
         {:mode :gpu-texture :count (* w h) :w w :h h :rgba-a ra :rgba-b rb
          :complexity bands :complexity-label lbl
          :gpu-bytes (* 8 w h) :gen-ms (- (now-ms) t0) :preset-tag tag})
       :clj {:mode :gpu-texture :count (* w h) :w w :h h
             :complexity bands :complexity-label lbl :preset-tag tag
             :sample (slider-px-rgb preset-id 0.3 0.7 bands (first params)
                                    (second params))
             :gpu-bytes (* 8 w h) :gen-ms (- (now-ms) t0)})))
