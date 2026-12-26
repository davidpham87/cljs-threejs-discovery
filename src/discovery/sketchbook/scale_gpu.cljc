(ns discovery.sketchbook.scale-gpu
  "Pure cross-platform (.cljc) test.check-seeded typed-buffer generators for
   the 13 GPU-direct blocks at 5k and 100k scale. Zero React/Three/DOM."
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

(defn- sample-tc-params
  [block-id seed]
  (let [g (gen/tuple (gh/gen-range 0.5 2.4) (gh/gen-range 0.0 p/two-pi)
                     (gh/gen-range 0.03 0.10) (gen/choose 2 6))]
    (gh/generate-at-seed g (long (+ (long seed) (hash block-id))) 20)))

(defn- ramp-rgb
  [ramp t]
  (case ramp
    :viridis (color/viridis t)
    :plasma (color/plasma t)
    :rd-bu (color/rd-bu t)
    (color/turbo t)))

(defn- pt-scatter
  [preset-id i u1 u2 u3 u4 [freq phase spread arms]]
  (let [arm (mod i (max 2 arms))
        r (if (= preset-id :rings)
            (+ 0.14 (* 0.12 (mod i 3)) (* spread 0.5 (gauss u3 u4)))
            (+ 0.04 (* 0.42 (p/pow u2 0.8))))
        a (+ (* arm (/ p/two-pi (max 2 arms)))
             (if (= preset-id :spirals) (* freq 2.8 r) phase)
             (* 0.25 (gauss u3 u4)))
        [cr cg cb] (ramp-rgb :turbo (min 1.0 (* 2.1 r)))]
    [(* r (p/cos a)) (* r (p/sin a)) (* 0.14 (gauss u2 u3)) cr cg cb 0.01]))

(defn- pt-particles
  [i u1 u2 u3 u4 [freq phase _ _]]
  (let [row (mod i 5)
        ct (/ (double (mod (quot i 5) 20)) 19.0)
        x (- (* 0.82 ct) 0.41)
        y (+ (- (* 0.12 row) 0.24) (* 0.025 (p/sin (+ phase (* freq x 6.0)))))
        z (* 0.09 (p/cos (+ phase (* x 5.0))) (gauss u1 u2))
        [cr cg cb] (ramp-rgb :plasma ct)]
    [(+ x (* 0.012 (gauss u2 u3))) (+ y (* 0.012 (gauss u3 u4)))
     z cr cg cb 0.009]))

(defn- pt-bubbles
  [i u1 u2 u3 u4 [_ phase spread _]]
  (let [st (mod i 5)
        ang (+ phase (* st (/ p/two-pi 5.0)))
        [cr cg cb] (color/hex->rgb (color/category-color st))]
    [(+ (* 0.30 (p/cos ang)) (* spread (gauss u1 u2)))
     (+ (* 0.30 (p/sin ang)) (* spread (gauss u2 u3)))
     (* 0.08 (gauss u3 u4)) cr cg cb 0.011]))

(defn- pt-pack
  [i u1 u2 _ _ _]
  (let [grp (mod i 7)
        ga (* grp (/ p/two-pi 7.0))
        gr (if (zero? grp) 0.0 0.28)
        r (* (if (zero? grp) 0.16 0.11) (p/sqrt u1))
        a (* p/two-pi u2)
        [cr cg cb] (ramp-rgb :viridis (/ (double grp) 6.0))]
    [(+ (* gr (p/cos ga)) (* r (p/cos a)))
     (+ (* gr (p/sin ga)) (* r (p/sin a)))
     (* 0.06 (- 1.0 u1)) cr cg cb 0.009]))

(defn- pt-treemap
  [i u1 u2 _ _ _]
  (let [gx (mod i 4) gy (mod (quot i 4) 3)
        [cr cg cb] (ramp-rgb :viridis (/ (double (+ gx (* 4 gy))) 11.0))]
    [(+ -0.44 (* 0.22 gx) (* 0.19 u1))
     (+ -0.38 (* 0.26 gy) (* 0.22 u2))
     (* 0.10 (/ (double (inc gx)) 4.0)) cr cg cb 0.009]))

(defn- pt-maps
  [i u1 u2 u3 u4 [_ _ spread _]]
  (let [reg (mod i 6)
        rcx (nth [-0.36 -0.14 0.12 0.34 -0.22 0.24] reg)
        rcy (nth [0.18 0.12 0.24 0.08 -0.20 -0.16] reg)
        [cr cg cb] (ramp-rgb :turbo (/ (double reg) 5.0))]
    [(+ rcx (* spread (gauss u1 u2))) (+ rcy (* spread (gauss u2 u3)))
     (* 0.05 u4) cr cg cb 0.009]))

(defn- cloud-pt
  [block-id preset-id i s1 s2 s3 s4 params]
  (let [u1 (unit s1) u2 (unit s2) u3 (unit s3) u4 (unit s4)]
    (case block-id
      :scatter (pt-scatter preset-id i u1 u2 u3 u4 params)
      :particles (pt-particles i u1 u2 u3 u4 params)
      :movingbubbles (pt-bubbles i u1 u2 u3 u4 params)
      :circlepacking (pt-pack i u1 u2 u3 u4 params)
      :treemap (pt-treemap i u1 u2 u3 u4 params)
      (pt-maps i u1 u2 u3 u4 params))))

(defn- fill-cloud-typed!
  [block-id preset-id n seed params pos col sz]
  #?(:cljs
     (loop [i 0 s (long seed)]
       (when (< i n)
         (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2) s4 (lcg s3)
               [x y z r g b ps] (cloud-pt block-id preset-id i s1 s2 s3 s4
                                          params)
               o (* 3 i)]
           (aset pos o x) (aset pos (+ o 1) y) (aset pos (+ o 2) z)
           (aset col o r) (aset col (+ o 1) g) (aset col (+ o 2) b)
           (aset sz i ps)
           (recur (inc i) s4))))))

(defn gen-cloud-buf
  "Builds :gpu-cloud buffer of exact size n using test.check params."
  [block-id preset-id n seed]
  (let [params (sample-tc-params block-id seed)
        t0 (now-ms)]
    #?(:cljs
       (let [pos (js/Float32Array. (* 3 n))
             col (js/Float32Array. (* 3 n))
             sz (js/Float32Array. n)]
         (fill-cloud-typed! block-id preset-id n seed params pos col sz)
         {:mode :gpu-cloud :count n :positions pos :colors col :sizes sz
          :gpu-bytes (* 28 n) :gen-ms (- (now-ms) t0) :tc-params params})
       :clj
       {:mode :gpu-cloud :count n :gpu-bytes (* 28 n)
        :sample (cloud-pt block-id preset-id 0 11 23 37 53 params)
        :gen-ms (- (now-ms) t0) :tc-params params})))

(defn- matrix-val
  [block-id r c side [freq phase _ _]]
  (let [u (/ (double r) (max 1.0 (double (dec side))))
        v (/ (double c) (max 1.0 (double (dec side))))]
    (if (= block-id :matrix)
      (* 0.5 (+ 1.0 (p/cos (+ (* freq (- u v) p/two-pi) phase))))
      (+ 0.5 (* 0.45 (p/sin (+ phase (* freq 6.0 u)))
                (p/cos (* freq 6.0 v)))))))

(defn- gen-matrix-cljs
  [block-id side ramp t0 params]
  #?(:cljs
     (let [rgba (js/Uint8Array. (* 4 side side))]
       (dotimes [r side]
         (dotimes [c side]
           (let [t (gh/clamp (matrix-val block-id r c side params) 0.0 1.0)
                 [cr cg cb] (ramp-rgb ramp t)
                 o (* 4 (+ c (* r side)))]
             (aset rgba o (js/Math.round (* 255.0 cr)))
             (aset rgba (+ o 1) (js/Math.round (* 255.0 cg)))
             (aset rgba (+ o 2) (js/Math.round (* 255.0 cb)))
             (aset rgba (+ o 3) 255))))
       {:mode :gpu-matrix :count (* side side) :side side :rgba rgba
        :gpu-bytes (* 4 side side) :gen-ms (- (now-ms) t0) :tc-params params})))

(defn gen-matrix-buf
  "Builds :gpu-matrix RGBA DataTexture buffer (71x71=~5k, 316x316=~100k)."
  [block-id _preset-id n seed]
  (let [params (sample-tc-params block-id seed)
        side (if (>= n 50000) 316 71)
        ramp (if (= block-id :matrix) :rd-bu :viridis)
        t0 (now-ms)]
    #?(:cljs (gen-matrix-cljs block-id side ramp t0 params)
       :clj {:mode :gpu-matrix :count (* side side) :side side
             :gpu-bytes (* 4 side side) :gen-ms (- (now-ms) t0)
             :tc-params params})))

(defn- write-series-seg!
  [pos col o t0 t1 y0 y1 z0 [cr cg cb]]
  #?(:cljs
     (do (aset pos o (- t0 0.5)) (aset pos (+ o 1) y0) (aset pos (+ o 2) z0)
         (aset pos (+ o 3) (- t1 0.5)) (aset pos (+ o 4) y1)
         (aset pos (+ o 5) z0)
         (aset col o cr) (aset col (+ o 1) cg) (aset col (+ o 2) cb)
         (aset col (+ o 3) cr) (aset col (+ o 4) cg) (aset col (+ o 5) cb))))

(defn- fill-lines-cljs!
  [n-series per-s [freq phase _ _] pos col]
  (dotimes [si n-series]
    (let [rgb (color/hex->rgb (color/category-color si))
          yoff (- (* 0.20 si) 0.30)
          z0 (* 0.06 (- si 1.5))
          base (* si (dec per-s))]
      (dotimes [k (dec per-s)]
        (let [t0 (/ (double k) (dec per-s))
              t1 (/ (double (inc k)) (dec per-s))
              y0 (+ yoff (* 0.14 (p/sin (+ phase (* freq 8.0 t0) si))))
              y1 (+ yoff (* 0.14 (p/sin (+ phase (* freq 8.0 t1) si))))]
          (write-series-seg! pos col (* 6 (+ base k)) t0 t1 y0 y1 z0 rgb))))))

(defn gen-lines-buf
  "Builds :gpu-lines LineSegments buffer across 4 series totaling n points."
  [block-id _preset-id n seed]
  (let [params (sample-tc-params block-id seed)
        n-s 4 per-s (max 2 (quot n n-s))
        segs (* n-s (dec per-s))
        t0 (now-ms)]
    #?(:cljs
       (let [pos (js/Float32Array. (* 6 segs))
             col (js/Float32Array. (* 6 segs))]
         (fill-lines-cljs! n-s per-s params pos col)
         {:mode :gpu-lines :count (* n-s per-s) :segments segs
          :positions pos :colors col :gpu-bytes (* 48 segs)
          :gen-ms (- (now-ms) t0) :tc-params params})
       :clj {:mode :gpu-lines :count (* n-s per-s) :segments segs
             :gpu-bytes (* 48 segs) :gen-ms (- (now-ms) t0)
             :tc-params params})))

(defn- graph-node-xyz
  [block-id i u1 u2 u3 phase spread]
  (let [ga (+ phase (* (mod i 5) (/ p/two-pi 5.0)))
        rad (+ 0.08 (* 0.09 (mod i 5)))]
    (if (= block-id :radialgraph)
      [(* rad (p/cos (+ ga (* 1.3 u2))))
       (* rad (p/sin (+ ga (* 1.3 u2))))
       (* 0.10 (gauss u3 u1))]
      [(+ (* 0.26 (p/cos ga)) (* spread 1.3 (gauss u1 u2)))
       (+ (* 0.26 (p/sin ga)) (* spread 1.3 (gauss u2 u3)))
       (* 0.12 (gauss u3 u1))])))

(defn- fill-graph-nodes!
  [block-id n-nodes seed [_ phase spread _] npos ncol nsz]
  #?(:cljs
     (loop [i 0 s (long seed)]
       (when (< i n-nodes)
         (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2)
               [x y z] (graph-node-xyz block-id i (unit s1) (unit s2)
                                       (unit s3) phase spread)
               [cr cg cb] (color/hex->rgb (color/category-color (mod i 5)))
               o (* 3 i)]
           (aset npos o x) (aset npos (+ o 1) y) (aset npos (+ o 2) z)
           (aset ncol o cr) (aset ncol (+ o 1) cg) (aset ncol (+ o 2) cb)
           (aset nsz i 0.015)
           (recur (inc i) s3))))))

(defn- write-edge-seg!
  [npos epos ecol i a b]
  #?(:cljs
     (let [ao (* 3 a) bo (* 3 b) eo (* 6 i)]
       (aset epos eo (aget npos ao))
       (aset epos (+ eo 1) (aget npos (inc ao)))
       (aset epos (+ eo 2) (aget npos (+ ao 2)))
       (aset epos (+ eo 3) (aget npos bo))
       (aset epos (+ eo 4) (aget npos (inc bo)))
       (aset epos (+ eo 5) (aget npos (+ bo 2)))
       (aset ecol eo 0.22) (aset ecol (+ eo 1) 0.56) (aset ecol (+ eo 2) 0.88)
       (aset ecol (+ eo 3) 0.54) (aset ecol (+ eo 4) 0.36)
       (aset ecol (+ eo 5) 0.96))))

(defn- fill-graph-edges!
  [n-nodes n-edges seed npos epos ecol]
  #?(:cljs
     (loop [i 0 s (long (+ seed 991))]
       (when (< i n-edges)
         (let [s1 (lcg s)
               a (mod i n-nodes)
               raw (mod (long (* (unit s1) n-nodes)) n-nodes)
               b (if (= a raw) (mod (inc a) n-nodes) raw)]
           (write-edge-seg! npos epos ecol i a b)
           (recur (inc i) s1))))))

#?(:cljs
   (defn- gen-graph-cljs
     [block-id n-nodes n-edges seed params t0]
     (let [npos (js/Float32Array. (* 3 n-nodes))
           ncol (js/Float32Array. (* 3 n-nodes))
           nsz (js/Float32Array. n-nodes)
           epos (js/Float32Array. (* 6 n-edges))
           ecol (js/Float32Array. (* 6 n-edges))]
       (fill-graph-nodes! block-id n-nodes seed params npos ncol nsz)
       (fill-graph-edges! n-nodes n-edges seed npos epos ecol)
       {:mode :gpu-graph :count n-edges :node-count n-nodes
        :positions npos :colors ncol :sizes nsz
        :edge-positions epos :edge-colors ecol
        :gpu-bytes (+ (* 28 n-nodes) (* 48 n-edges))
        :gen-ms (- (now-ms) t0) :tc-params params})))

(defn gen-graph-buf
  "Builds :gpu-graph Points + LineSegments buffers with exact n edges."
  [block-id _preset-id n-edges seed]
  (let [params (sample-tc-params block-id seed)
        n-nodes (if (>= n-edges 50000) 4000 500)
        t0 (now-ms)]
    #?(:cljs (gen-graph-cljs block-id n-nodes n-edges seed params t0)
       :clj {:mode :gpu-graph :count n-edges :node-count n-nodes
             :gpu-bytes (+ (* 28 n-nodes) (* 48 n-edges))
             :gen-ms (- (now-ms) t0) :tc-params params})))

(defn- write-px!
  [arr o [r g b]]
  #?(:cljs
     (do (aset arr o (js/Math.round (* 255.0 r)))
         (aset arr (+ o 1) (js/Math.round (* 255.0 g)))
         (aset arr (+ o 2) (js/Math.round (* 255.0 b)))
         (aset arr (+ o 3) 255))))

(defn- fill-tex-pair!
  [w h [freq phase _ _] rgba-a rgba-b]
  (dotimes [y h]
    (dotimes [x w]
      (let [u (/ (double x) w) v (/ (double y) h)
            va (+ 0.5 (* 0.45 (p/sin (+ phase (* freq 10.0 u)))
                         (p/cos (* freq 10.0 v))))
            dx (- u 0.5) dy (- v 0.5)
            vb (+ 0.5 (* 0.45 (p/sin (* 18.0 (p/sqrt (+ (* dx dx) (* dy dy)))))))
            o (* 4 (+ x (* y w)))]
        (write-px! rgba-a o (color/viridis va))
        (write-px! rgba-b o (color/turbo vb))))))

(defn gen-texture-buf
  "Builds :gpu-texture RGBA pair (100x50=5k or 400x250=100k pixels)."
  [block-id _preset-id n seed]
  (let [params (sample-tc-params block-id seed)
        [w h] (if (>= n 50000) [400 250] [100 50])
        t0 (now-ms)]
    #?(:cljs
       (let [ra (js/Uint8Array. (* 4 w h))
             rb (js/Uint8Array. (* 4 w h))]
         (fill-tex-pair! w h params ra rb)
         {:mode :gpu-texture :count (* w h) :w w :h h :rgba-a ra :rgba-b rb
          :gpu-bytes (* 8 w h) :gen-ms (- (now-ms) t0) :tc-params params})
       :clj {:mode :gpu-texture :count (* w h) :w w :h h
             :gpu-bytes (* 8 w h) :gen-ms (- (now-ms) t0)
             :tc-params params})))
