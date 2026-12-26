(ns discovery.sketchbook.scale-gpu-fields
  "Pure .cljc test.check-seeded 5k/100k GPU generators faithfully following
   every Dataset Structure preset for heatmap, matrix, timeseries, d3graph,
   elasticgraph, radialgraph, and imageslider."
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

(defn- tc-field-params
  [block-id preset-id seed]
  (let [g (gen/tuple (gh/gen-range 0.6 1.4) (gh/gen-range 0.0 p/two-pi)
                     (gh/gen-range 0.30 0.62) (gen/choose 1 4)
                     (gh/gen-range 0.68 0.94) (gh/gen-range 0.08 0.26))]
    (gh/generate-at-seed g (long (+ (long seed) (hash [block-id preset-id])))
                         20)))

;; --- Heatmap & Matrix (:gpu-matrix) -----------------------------------------

(defn- heatmap-val
  [preset-id u v [freq phase cut _ hi lo]]
  (case preset-id
    :block-diag (if (= (int (* u 3.0)) (int (* v 3.0))) hi lo)
    :hotspots (let [d0 (+ (* (- u 0.28) (- u 0.28)) (* (- v 0.30) (- v 0.30)))
                    d1 (+ (* (- u cut) (- u cut)) (* (- v 0.72) (- v 0.72)))]
                (gh/clamp (+ 0.08 (p/exp (* -18.0 d0))
                             (* 0.85 (p/exp (* -16.0 d1)))) 0.02 0.99))
    (+ 0.5 (* 0.44 (p/sin (+ phase (* freq 10.0 (+ u v))))))))

(defn- matrix-val
  [preset-id r c side [freq phase _ hub hi _]]
  (let [u (/ (double r) (max 1.0 (double (dec side))))
        v (/ (double c) (max 1.0 (double (dec side))))
        blk (max 1 (quot side 6))]
    (case preset-id
      :checker (if (= (quot r blk) (quot c blk))
                 0.96
                 (if (even? (+ (quot r blk) (quot c blk))) hi (- 1.0 hi)))
      :hub (let [h-row (quot (* hub side) 6)]
             (cond (= r c) 0.98
                   (or (< (p/abs (- r h-row)) (max 2 (quot blk 2)))
                       (< (p/abs (- c h-row)) (max 2 (quot blk 2)))) 0.88
                   (even? (+ (quot r blk) (quot c blk))) 0.32
                   :else 0.54))
      (* 0.5 (+ 1.0 (p/cos (+ (* freq (- u v) p/two-pi) phase)))))))

(defn- fill-matrix-cljs!
  [block-id preset-id side ramp params rgba]
  #?(:cljs
     (let [denom (max 1.0 (double (dec side)))]
       (dotimes [r side]
         (dotimes [c side]
           (let [u (/ (double r) denom) v (/ (double c) denom)
                 raw (if (= block-id :matrix)
                       (matrix-val preset-id r c side params)
                       (heatmap-val preset-id u v params))
                 [cr cg cb] (if (= ramp :rd-bu)
                              (color/rd-bu (gh/clamp raw 0.0 1.0))
                              (color/viridis (gh/clamp raw 0.0 1.0)))
                 o (* 4 (+ c (* r side)))]
             (aset rgba o (js/Math.round (* 255.0 cr)))
             (aset rgba (+ o 1) (js/Math.round (* 255.0 cg)))
             (aset rgba (+ o 2) (js/Math.round (* 255.0 cb)))
             (aset rgba (+ o 3) 255)))))))

(defn gen-matrix-buf
  "Builds :gpu-matrix RGBA DataTexture matching heatmap/matrix preset."
  [block-id preset-id n seed]
  (let [params (tc-field-params block-id preset-id seed)
        side (if (>= n 50000) 316 71)
        ramp (if (= block-id :matrix) :rd-bu :viridis)
        t0 (now-ms)]
    #?(:cljs
       (let [rgba (js/Uint8Array. (* 4 side side))]
         (fill-matrix-cljs! block-id preset-id side ramp params rgba)
         {:mode :gpu-matrix :count (* side side) :side side :rgba rgba
          :gpu-bytes (* 4 side side) :gen-ms (- (now-ms) t0)
          :preset-tag (name (or preset-id :default))})
       :clj {:mode :gpu-matrix :count (* side side) :side side
             :sample (if (= block-id :matrix)
                       (matrix-val preset-id 1 4 side params)
                       (heatmap-val preset-id 0.25 0.75 params))
             :gpu-bytes (* 4 side side) :gen-ms (- (now-ms) t0)})))

;; --- Timeseries (:seasonal / :shift / :damped) ------------------------------

(defn- ts-y
  [preset-id si t [freq phase cut _ _ _]]
  (let [base (- (* 0.20 si) 0.30)]
    (case preset-id
      :shift (+ base (if (< t cut) (* 0.06 t) (+ 0.16 (* 0.04 si) (* 0.04 t))))
      :damped (+ base (* 0.16 (p/exp (* -3.8 t))
                         (p/sin (+ phase (* freq 26.0 t) (* 0.8 si)))))
      (+ base (* 0.18 t) (* 0.09 (p/sin (+ phase (* freq 12.0 t) si)))))))

(defn- write-seg!
  [pos col o t0 t1 y0 y1 z0 [cr cg cb]]
  #?(:cljs
     (do (aset pos o (- t0 0.5)) (aset pos (+ o 1) y0) (aset pos (+ o 2) z0)
         (aset pos (+ o 3) (- t1 0.5)) (aset pos (+ o 4) y1)
         (aset pos (+ o 5) z0)
         (aset col o cr) (aset col (+ o 1) cg) (aset col (+ o 2) cb)
         (aset col (+ o 3) cr) (aset col (+ o 4) cg) (aset col (+ o 5) cb))))

(defn- fill-lines-cljs!
  [preset-id n-s per-s params pos col]
  (dotimes [si n-s]
    (let [rgb (color/hex->rgb (color/category-color si))
          z0 (* 0.06 (- si 1.5))
          base (* si (dec per-s))]
      (dotimes [k (dec per-s)]
        (let [t0 (/ (double k) (dec per-s))
              t1 (/ (double (inc k)) (dec per-s))]
          (write-seg! pos col (* 6 (+ base k)) t0 t1
                      (ts-y preset-id si t0 params)
                      (ts-y preset-id si t1 params) z0 rgb))))))

(defn gen-lines-buf
  "Builds :gpu-lines LineSegments matching :seasonal / :shift / :damped."
  [block-id preset-id n seed]
  (let [params (tc-field-params block-id preset-id seed)
        n-s 4 per-s (max 2 (quot n n-s))
        segs (* n-s (dec per-s))
        t0 (now-ms)]
    #?(:cljs
       (let [pos (js/Float32Array. (* 6 segs))
             col (js/Float32Array. (* 6 segs))]
         (fill-lines-cljs! preset-id n-s per-s params pos col)
         {:mode :gpu-lines :count (* n-s per-s) :segments segs
          :positions pos :colors col :gpu-bytes (* 48 segs)
          :gen-ms (- (now-ms) t0) :preset-tag (name (or preset-id :default))})
       :clj {:mode :gpu-lines :count (* n-s per-s) :segments segs
             :sample (ts-y preset-id 0 0.72 params)
             :gpu-bytes (* 48 segs) :gen-ms (- (now-ms) t0)})))

;; --- Networks (d3graph / elasticgraph / radialgraph) ------------------------

(defn- radial-layers-for
  [n]
  (if (>= n 50000) 24 12))

(defn- node-radial-ego
  [i n-nodes layers u1 u2 u3]
  (let [rel (p/pow (/ (double i) (double n-nodes)) 0.65)
        lvl (if (zero? i) 0 (inc (min (dec layers) (int (* (dec layers) rel)))))
        r (* 0.45 (/ (double lvl) (double layers)))
        a (+ (* p/two-pi u1) (* 0.35 lvl))
        [cr cg cb] (color/turbo (/ (double lvl) (double layers)))]
    [(+ (* r (p/cos a)) (* 0.008 (gauss u2 u3)))
     (+ (* r (p/sin a)) (* 0.008 (gauss u3 u1)))
     (* 0.14 (- (/ (double lvl) (double layers)) 0.5)) cr cg cb]))

(defn- node-radial-islands
  [i n-nodes layers u1 u2 u3]
  (let [cut (long (* 0.84 n-nodes))
        iso? (>= i cut)
        l-max (max 6 (if iso? (quot layers 3) (- layers 2)))
        rel (if iso? (/ (double (- i cut)) (max 1.0 (double (- n-nodes cut))))
                (/ (double i) (max 1.0 (double cut))))
        lvl (min l-max (int (* l-max (p/pow rel 0.7))))
        r (* (if iso? 0.09 0.30) (/ (double (inc lvl)) (double (inc l-max))))
        a (* p/two-pi u2)
        [cx cy] (if iso? [0.34 0.28] [-0.10 -0.04])
        [cr cg cb] (if iso? (color/plasma 0.85)
                       (color/viridis (/ (double lvl) (double l-max))))]
    [(+ cx (* r (p/cos a))) (+ cy (* r (p/sin a)))
     (* 0.09 (gauss u3 u1)) cr cg cb]))

(defn- node-radial-shortcut
  [i n-nodes layers u1 u2 u3]
  (let [den (max 1.0 (p/log (inc (double n-nodes))))
        frac (/ (p/log (inc (double i))) den)
        lvl (if (zero? i) 0 (inc (min (dec layers)
                                      (int (* (dec layers) frac)))))
        r (* 0.45 (/ (double lvl) (double layers)))
        slots (max 1 (inc (* lvl 12)))
        a (+ (* p/two-pi (/ (double (mod i slots)) (double slots)))
             (* 0.04 (gauss u1 u2)))
        [cr cg cb] (color/viridis (/ (double lvl) (double layers)))]
    [(* r (p/cos a)) (* r (p/sin a))
     (* 0.10 (- (/ (double lvl) (double layers)) 0.5)) cr cg cb]))

(defn- node-scale-star
  [i u1 u2 u3]
  (let [ring (if (< i 12) 0 (inc (mod i 5)))
        r (* 0.085 ring) a (* p/two-pi u1)
        [cr cg cb] (color/turbo (/ (double ring) 5.0))]
    [(+ (* r (p/cos a)) (* 0.02 (gauss u2 u3)))
     (+ (* r (p/sin a)) (* 0.02 (gauss u3 u1)))
     (* 0.09 (- ring 2.5)) cr cg cb]))

(defn- node-clusters
  [preset-id i n-nodes u1 u2 u3]
  (case preset-id
    :lattice (let [a (* p/two-pi (/ (double i) (double n-nodes)))
                   r (+ 0.34 (* 0.035 (gauss u1 u2)))
                   [cr cg cb] (color/hex->rgb
                               (color/category-color (mod (quot i 25) 6)))]
               [(* r (p/cos a)) (* r (p/sin a)) (* 0.07 (gauss u2 u3))
                cr cg cb])
    :layered (let [g (mod i 4)
                   [cr cg cb] (color/hex->rgb (color/category-color g))]
               [(+ -0.34 (* 0.23 g) (* 0.045 (gauss u1 u2)))
                (* 0.18 (gauss u2 u3)) (* 0.08 (gauss u3 u1)) cr cg cb])
    (let [g (mod i 3) ga (* g (/ p/two-pi 3.0))
          [cr cg cb] (color/hex->rgb (color/category-color g))]
      [(+ (* 0.25 (p/cos ga)) (* 0.068 (gauss u1 u2)))
       (+ (* 0.25 (p/sin ga)) (* 0.068 (gauss u2 u3)))
       (* 0.08 (gauss u3 u1)) cr cg cb])))

(defn- graph-node-xyz
  [preset-id i n-nodes layers u1 u2 u3]
  (case preset-id
    :ego (node-radial-ego i n-nodes layers u1 u2 u3)
    :islands (node-radial-islands i n-nodes layers u1 u2 u3)
    :shortcut (node-radial-shortcut i n-nodes layers u1 u2 u3)
    (:scale-free :star) (node-scale-star i u1 u2 u3)
    (node-clusters preset-id i n-nodes u1 u2 u3)))

(defn- target-grouped
  [a n-nodes groups keep-p u1 u2]
  (let [g (mod a groups)
        ng (if (< u1 keep-p) g (mod (inc g) groups))
        k (max 1 (quot n-nodes groups))]
    (min (dec n-nodes) (+ ng (* groups (mod (long (* u2 k)) k))))))

(defn- target-islands
  [a n-nodes u1 u2]
  (let [cut (long (* 0.84 n-nodes))]
    (if (>= a cut)
      (+ cut (quot (max 0 (dec (- a cut))) 2))
      (if (and (pos? a) (< u1 0.82))
        (quot (dec a) 2)
        (mod (long (* u2 cut)) (max 1 cut))))))

(defn- pick-edge-target
  [preset-id i n-nodes u1 u2]
  (let [a (mod i n-nodes)]
    (case preset-id
      :lattice (mod (+ a 1 (mod (long (* u1 5.0)) 5)) n-nodes)
      (:scale-free :star) (if (< u1 0.55)
                            (mod (long (* u2 12.0)) (min 12 n-nodes))
                            (mod (+ a 1 (long (* u2 16.0))) n-nodes))
      :ego (if (and (pos? a) (< u1 0.85))
             (quot (dec a) 2)
             (mod (+ a 1 (mod (long (* u2 8.0)) 8)) n-nodes))
      :islands (target-islands a n-nodes u1 u2)
      :layered (target-grouped a n-nodes 4 0.82 u1 u2)
      :shortcut (if (< u1 0.12)
                  (mod (long (* u2 n-nodes)) n-nodes)
                  (max 0 (quot (dec a) 2)))
      (target-grouped a n-nodes 3 0.86 u1 u2))))

(defn- fill-graph-nodes!
  [preset-id n-nodes layers seed npos ncol nsz]
  #?(:cljs
     (let [pt-sz (if (>= n-nodes 50000) 0.008 0.013)]
       (loop [i 0 s (long seed)]
         (when (< i n-nodes)
           (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2)
                 [x y z cr cg cb] (graph-node-xyz preset-id i n-nodes layers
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
  [preset-id n-nodes n-edges seed npos epos ecol]
  #?(:cljs
     (loop [i 0 s (long (+ seed 991))]
       (when (< i n-edges)
         (let [s1 (lcg s) s2 (lcg s1)
               u1 (unit s1) u2 (unit s2)
               a (mod i n-nodes)
               raw (pick-edge-target preset-id i n-nodes u1 u2)
               b (if (= a raw) (mod (inc a) n-nodes) raw)
               sc? (and (= preset-id :shortcut) (< u1 0.12))]
           (write-edge-seg! npos epos ecol i a b sc?)
           (recur (inc i) s2))))))

#?(:cljs
   (defn- gen-graph-cljs
     [block-id preset-id n-nodes n-edges layers seed t0]
     (let [npos (js/Float32Array. (* 3 n-nodes))
           ncol (js/Float32Array. (* 3 n-nodes))
           nsz (js/Float32Array. n-nodes)
           epos (js/Float32Array. (* 6 n-edges))
           ecol (js/Float32Array. (* 6 n-edges))]
       (fill-graph-nodes! preset-id n-nodes layers seed npos ncol nsz)
       (fill-graph-edges! preset-id n-nodes n-edges seed npos epos ecol)
       {:mode :gpu-graph :count n-nodes :node-count n-nodes
        :edge-count n-edges
        :layers (when (= block-id :radialgraph) layers)
        :positions npos :colors ncol :sizes nsz
        :edge-positions epos :edge-colors ecol
        :gpu-bytes (+ (* 28 n-nodes) (* 48 n-edges))
        :gen-ms (- (now-ms) t0)
        :preset-tag (str (name (or preset-id :default))
                         (when (= block-id :radialgraph)
                           (str " · " layers " layers")))})))

(defn gen-graph-buf
  "Builds :gpu-graph buffers with full 5k/100k nodes & edges (12/24 layers
   for radialgraph)."
  [block-id preset-id n seed]
  (let [n-nodes (max 2 (long n))
        n-edges (if (>= n-nodes 50000) n-nodes (* 2 n-nodes))
        layers (radial-layers-for n-nodes)
        t0 (now-ms)]
    #?(:cljs (gen-graph-cljs block-id preset-id n-nodes n-edges layers seed t0)
       :clj {:mode :gpu-graph :count n-nodes :node-count n-nodes
             :edge-count n-edges
             :layers (when (= block-id :radialgraph) layers)
             :sample (graph-node-xyz preset-id 12 n-nodes layers 0.3 0.6 0.4)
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
  [preset-id u v freq phase]
  (let [grid (+ 0.5 (* 0.44 (p/sin (* 14.0 u)) (p/cos (* 14.0 v))))
        diag (+ 0.5 (* 0.44 (p/sin (+ phase (* freq 16.0 (+ u v))))))
        dx (- u 0.5) dy (- v 0.5)
        ring (+ 0.5 (* 0.44 (p/sin (* 22.0 (p/sqrt (+ (* dx dx) (* dy dy)))))))]
    (case preset-id
      :swapped [(color/turbo diag) (color/viridis grid)]
      :labels [(color/plasma ring) (color/turbo diag)]
      [(color/viridis grid) (color/turbo diag)])))

(defn- fill-tex-pair!
  [preset-id w h [freq phase _ _ _ _] rgba-a rgba-b]
  (dotimes [y h]
    (dotimes [x w]
      (let [u (/ (double x) w) v (/ (double y) h)
            [rgb-a rgb-b] (slider-px-rgb preset-id u v freq phase)
            o (* 4 (+ x (* y w)))]
        (write-px! rgba-a o rgb-a)
        (write-px! rgba-b o rgb-b)))))

(defn gen-texture-buf
  "Builds :gpu-texture RGBA pair (5k or 100k px) matching imageslider preset."
  [block-id preset-id n seed]
  (let [params (tc-field-params block-id preset-id seed)
        [w h] (if (>= n 50000) [400 250] [100 50])
        t0 (now-ms)]
    #?(:cljs
       (let [ra (js/Uint8Array. (* 4 w h))
             rb (js/Uint8Array. (* 4 w h))]
         (fill-tex-pair! preset-id w h params ra rb)
         {:mode :gpu-texture :count (* w h) :w w :h h :rgba-a ra :rgba-b rb
          :gpu-bytes (* 8 w h) :gen-ms (- (now-ms) t0)
          :preset-tag (name (or preset-id :baseline))})
       :clj {:mode :gpu-texture :count (* w h) :w w :h h
             :sample (slider-px-rgb preset-id 0.3 0.7 (first params)
                                    (second params))
             :gpu-bytes (* 8 w h) :gen-ms (- (now-ms) t0)})))
