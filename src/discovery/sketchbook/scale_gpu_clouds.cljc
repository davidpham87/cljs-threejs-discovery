(ns discovery.sketchbook.scale-gpu-clouds
  "Pure .cljc test.check-seeded 5k/100k GPU point-cloud generators faithfully
   following every Dataset Structure preset for scatter, particles,
   movingbubbles, circlepacking, treemap, and maps."
  (:require [clojure.test.check.generators :as gen]
            [discovery.blocks.particles :as particles]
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

(defn- sample-tc
  [block-id preset-id seed]
  (let [g (gen/tuple (gh/gen-range 0.05 0.11) (gh/gen-range 0.04 0.10)
                     (gh/gen-range 0.05 0.11) (gh/gen-range 0.04 0.10)
                     (gh/gen-range 0.05 0.11) (gh/gen-range 0.04 0.10)
                     (gh/gen-range 0.0 1.0))]
    (gh/generate-at-seed g (long (+ (long seed) (hash [block-id preset-id])))
                         20)))

;; --- 1. Scatter (:rings / :spirals / :clusters) -----------------------------

(defn- pt-scatter-rings
  [i u1 u2 u3]
  (let [ring (mod i 3)
        rad (+ (nth [0.14 0.28 0.41] ring) (* 0.022 (gauss u2 u3)))
        ang (* p/two-pi u1)
        [cr cg cb] (color/hex->rgb (color/category-color ring))]
    [(* rad (p/cos ang)) (* rad (p/sin ang)) (* 0.10 (- ring 1.0))
     cr cg cb 0.011]))

(defn- pt-scatter-spirals
  [i u1 u2 u3]
  (let [arm (mod i 2)
        ang (+ (* arm p/pi) (* 3.2 u1))
        rad (+ 0.05 (* 0.40 u1) (* 0.02 (gauss u2 u3)))
        [cr cg cb] (color/hex->rgb (color/category-color arm))]
    [(* rad (p/cos ang)) (* rad (p/sin ang)) (* 0.28 (- u1 0.5))
     cr cg cb 0.011]))

(defn- pt-scatter-clusters
  [i u1 u2 u3 u4 [sx0 sy0 sx1 sy1 sx2 sy2 _]]
  (let [cid (mod i 3)
        [cx cy sx sy] (case cid
                        0 [-0.24 -0.20 sx0 sy0]
                        1 [0.18 0.22 sx1 sy1]
                        [0.22 -0.22 sx2 sy2])
        [cr cg cb] (color/hex->rgb (color/category-color cid))]
    [(+ cx (* sx (gauss u1 u2))) (+ cy (* sy (gauss u3 u4)))
     (* 0.11 (- cid 1.0)) cr cg cb 0.011]))

(defn- pt-scatter
  [preset-id i u1 u2 u3 u4 tc]
  (case preset-id
    :spirals (pt-scatter-spirals i u1 u2 u3)
    :clusters (pt-scatter-clusters i u1 u2 u3 u4 tc)
    (pt-scatter-rings i u1 u2 u3)))

;; --- 2. Moving Bubbles (:funnel / :cyclic / :burst) -------------------------

(def ^:private bubble-foci
  [[-0.30 0.22 "#94a3b8"] [0.00 0.30 "#38bdf8"] [0.30 0.20 "#a78bfa"]
   [0.15 -0.24 "#34d399"] [-0.16 -0.24 "#f59e0b"]])

(defn- lerp2 [ax ay bx by t] [(+ ax (* t (- bx ax))) (+ ay (* t (- by ay)))])

(defn- pt-bubbles-stream
  [a b u1 u2 u3 u4 spread]
  (let [[ax ay c1] (nth bubble-foci a)
        [bx by _] (nth bubble-foci b)
        [x y] (if (< u1 0.38)
                (lerp2 ax ay bx by u2)
                [ax ay])
        [cr cg cb] (color/hex->rgb c1)]
    [(+ x (* spread (gauss u2 u3))) (+ y (* spread (gauss u3 u4)))
     (* 0.06 (gauss u1 u4)) cr cg cb 0.011]))

(defn- pt-bubbles
  [preset-id i u1 u2 u3 u4 _tc]
  (case preset-id
    :cyclic (let [a (mod i 5)]
              (pt-bubbles-stream a (mod (inc a) 5) u1 u2 u3 u4 0.036))
    :burst (let [a (if (< u1 0.55) 0 (if (even? i) 2 3))
                 b (if (zero? a) (if (even? i) 2 3) 4)]
             (pt-bubbles-stream a b u2 u3 u4 u1 0.034))
    (let [a (mod i 4)]
      (pt-bubbles-stream a (inc a) u1 u2 u3 u4 0.038))))

;; --- 3. Circle Packing (:continents / :orbital / :archipelago) --------------

(def ^:private continent-discs
  [[-0.24 0.14 0.10 0] [-0.14 0.22 0.11 0] [-0.28 0.02 0.07 0]
   [0.20 0.16 0.11 1]  [0.30 0.04 0.09 1]  [0.14 0.02 0.08 1]
   [-0.04 -0.20 0.12 2] [0.12 -0.24 0.09 2]])

(defn- disc-pt
  [cx cy rad col-idx u1 u2]
  (let [r (* rad (p/sqrt u1))
        a (* p/two-pi u2)
        [cr cg cb] (color/hex->rgb (color/category-color col-idx))]
    [(+ cx (* r (p/cos a))) (+ cy (* r (p/sin a)))
     (* 0.07 (- 1.0 u1)) cr cg cb 0.010]))

(defn- pt-pack
  [preset-id i u1 u2 _u3 _u4 _tc]
  (case preset-id
    :orbital (if (zero? (mod i 3))
               (disc-pt 0.0 0.0 0.18 0 u1 u2)
               (let [sat (mod i 7)
                     sa (* sat (/ p/two-pi 7.0))]
                 (disc-pt (* 0.30 (p/cos sa)) (* 0.30 (p/sin sa))
                          0.075 (inc sat) u1 u2)))
    :archipelago (let [k (mod i 9)
                       cx (+ -0.28 (* 0.28 (mod k 3)))
                       cy (+ -0.26 (* 0.26 (quot k 3)))]
                   (disc-pt cx cy 0.105 k u1 u2))
    (let [[cx cy rad ci] (nth continent-discs (mod i (count continent-discs)))]
      (disc-pt cx cy rad ci u1 u2))))

;; --- 4. Treemap (:pareto / :quarters / :micro) ------------------------------

(def ^:private treemap-boxes
  {:pareto [[-0.44 -0.40 0.50 0.80 0] [0.08 -0.40 0.36 0.38 1]
            [0.08 0.00 0.17 0.18 2]   [0.27 0.00 0.17 0.18 3]
            [0.08 0.20 0.11 0.20 4]   [0.21 0.20 0.11 0.20 5]
            [0.34 0.20 0.10 0.20 6]]
   :quarters [[-0.44 -0.40 0.20 0.38 0] [-0.22 -0.40 0.20 0.38 0]
              [0.02 -0.40 0.20 0.38 1]  [0.24 -0.40 0.20 0.38 1]
              [-0.44 0.02 0.20 0.38 2]  [-0.22 0.02 0.20 0.38 2]
              [0.02 0.02 0.20 0.38 3]   [0.24 0.02 0.20 0.38 3]]
   :micro [[-0.44 -0.40 0.20 0.24 0] [-0.22 -0.40 0.20 0.24 0]
           [-0.44 -0.14 0.42 0.16 1] [0.02 -0.40 0.42 0.20 2]
           [0.02 -0.18 0.20 0.20 3]  [0.24 -0.18 0.20 0.20 4]
           [-0.44 0.06 0.88 0.34 5]]})

(defn- pt-treemap
  [preset-id i u1 u2 _u3 _u4 _tc]
  (let [boxes (get treemap-boxes preset-id (:pareto treemap-boxes))
        idx (if (= preset-id :pareto)
              (if (< u1 0.52) 0 (inc (mod i (dec (count boxes)))))
              (mod i (count boxes)))
        [x0 y0 w h ci] (nth boxes idx)
        [cr cg cb] (color/hex->rgb (color/category-color ci))]
    [(+ x0 (* w u2)) (+ y0 (* h (unit (lcg (+ i 17)))))
     (* 0.09 (/ (double (inc ci)) 7.0)) cr cg cb 0.009]))

;; --- 5. Maps (:gradient / :hotspot / :bimodal) ------------------------------

(def ^:private map-regions
  [[-0.32 0.12] [-0.14 0.14] [0.02 0.22]
   [0.22 0.14] [-0.20 -0.16] [0.18 -0.14]])

(defn- map-intensity
  [preset-id reg]
  (case preset-id
    :hotspot (if (= reg 2) 0.96 0.18)
    :bimodal (if (even? reg) 0.90 0.16)
    (nth [0.20 0.42 0.95 0.32 0.68 0.56] reg)))

(defn- pt-maps
  [preset-id i u1 u2 u3 u4 _tc]
  (let [reg (if (and (= preset-id :hotspot) (< u4 0.45)) 2 (mod i 6))
        [cx cy] (nth map-regions reg)
        val (map-intensity preset-id reg)
        [cr cg cb] (color/viridis val)]
    [(+ cx (* 0.055 (gauss u1 u2))) (+ cy (* 0.048 (gauss u2 u3)))
     (* 0.18 val) cr cg cb 0.010]))

;; --- 6. Particles (:ir-3d / :ok-go / :fn-cl) with GPU aFrom -> position -----

(defn- particle-pair
  [preset-id seed]
  (let [pairs (case preset-id
                :ok-go [{:from "OK" :to "GO"} {:from "UP" :to "HI"}]
                :fn-cl [{:from "FN" :to "CL"} {:from "ED" :to "IR"}]
                [{:from "IR" :to "3D"} {:from "2D" :to "3D"}])]
    (gh/generate-at-seed (gen/elements pairs) (long seed) 10)))

(defn- write-particle!
  [i [fx fy fz] [tx ty tz] jx jy [cr cg cb] pos frm col sz]
  #?(:cljs
     (let [o (* 3 i)]
       (aset frm o (+ (- fx 0.5) jx)) (aset frm (+ o 1) (+ (- fy 0.5) jy))
       (aset frm (+ o 2) fz)
       (aset pos o (+ (- tx 0.5) jx)) (aset pos (+ o 1) (+ (- ty 0.5) jy))
       (aset pos (+ o 2) tz)
       (aset col o cr) (aset col (+ o 1) cg) (aset col (+ o 2) cb)
       (aset sz i 0.010))))

(defn- fill-particles-cljs!
  [n seed from-pts to-pts pos frm col sz]
  (let [nf (count from-pts) nt (count to-pts)]
    (loop [i 0 s (long seed)]
      (when (< i n)
        (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2) s4 (lcg s3)
              jx (* 0.013 (gauss (unit s1) (unit s2)))
              jy (* 0.013 (gauss (unit s3) (unit s4)))
              rgb (color/plasma (/ (double (mod i nt)) (max 1 nt)))]
          (write-particle! i (nth from-pts (mod i nf)) (nth to-pts (mod i nt))
                           jx jy rgb pos frm col sz)
          (recur (inc i) s4))))))

(defn- gen-particles-buf
  [preset-id n seed t0]
  (let [{:keys [from to]} (particle-pair preset-id seed)
        f-pts (particles/sample-pattern from)
        t-pts (particles/sample-pattern to)]
    #?(:cljs
       (let [pos (js/Float32Array. (* 3 n))
             frm (js/Float32Array. (* 3 n))
             col (js/Float32Array. (* 3 n))
             sz (js/Float32Array. n)]
         (fill-particles-cljs! n seed f-pts t-pts pos frm col sz)
         {:mode :gpu-cloud :count n :positions pos :from-positions frm
          :colors col :sizes sz :gpu-bytes (* 40 n) :gen-ms (- (now-ms) t0)
          :preset-tag (str from " -> " to)})
       :clj {:mode :gpu-cloud :count n :gpu-bytes (* 40 n)
             :sample (vec (take 8 t-pts)) :preset-tag (str from " -> " to)
             :gen-ms (- (now-ms) t0)})))

(defn- sample-cloud-pt
  [block-id preset-id i s1 s2 s3 s4 tc]
  (let [u1 (unit s1) u2 (unit s2) u3 (unit s3) u4 (unit s4)]
    (case block-id
      :scatter (pt-scatter preset-id i u1 u2 u3 u4 tc)
      :movingbubbles (pt-bubbles preset-id i u1 u2 u3 u4 tc)
      :circlepacking (pt-pack preset-id i u1 u2 u3 u4 tc)
      :treemap (pt-treemap preset-id i u1 u2 u3 u4 tc)
      (pt-maps preset-id i u1 u2 u3 u4 tc))))

(defn- fill-cloud-cljs!
  [block-id preset-id n seed tc pos col sz]
  #?(:cljs
     (loop [i 0 s (long seed)]
       (when (< i n)
         (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2) s4 (lcg s3)
               [x y z r g b ps] (sample-cloud-pt block-id preset-id i
                                                 s1 s2 s3 s4 tc)
               o (* 3 i)]
           (aset pos o x) (aset pos (+ o 1) y) (aset pos (+ o 2) z)
           (aset col o r) (aset col (+ o 1) g) (aset col (+ o 2) b)
           (aset sz i ps)
           (recur (inc i) s4))))))

(defn gen-cloud-buf
  "Builds :gpu-cloud buffer of exact size n matching block-id & preset-id."
  [block-id preset-id n seed]
  (let [t0 (now-ms)]
    (if (= block-id :particles)
      (gen-particles-buf preset-id n seed t0)
      (let [tc (sample-tc block-id preset-id seed)]
        #?(:cljs
           (let [pos (js/Float32Array. (* 3 n))
                 col (js/Float32Array. (* 3 n))
                 sz (js/Float32Array. n)]
             (fill-cloud-cljs! block-id preset-id n seed tc pos col sz)
             {:mode :gpu-cloud :count n :positions pos :colors col :sizes sz
              :gpu-bytes (* 28 n) :gen-ms (- (now-ms) t0)
              :preset-tag (name (or preset-id :default))})
           :clj {:mode :gpu-cloud :count n :gpu-bytes (* 28 n)
                 :sample (sample-cloud-pt block-id preset-id 0 11 23 37 53 tc)
                 :preset-tag (name (or preset-id :default))
                 :gen-ms (- (now-ms) t0)})))))
