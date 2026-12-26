(ns discovery.sketchbook.massive
  "High-scale (5k / 100k) structured point-cloud datasets demonstrating
   WebGL GPU scaling (1 draw call) vs SVG DOM limits. Pure .cljc math with
   zero-GC Float32Array packing on CLJS."
  (:require [discovery.color :as color]
            [discovery.platform :as p]))

(def presets
  "Ordered vector of high-scale WebGL-only dataset preset descriptors."
  [{:preset/id :galaxy
    :preset/label "Spiral Galaxy"
    :preset/summary "4 logarithmic arms, dense core bulge, and halo dust."}
   {:preset/id :torus
    :preset/label "Toroidal Helix"
    :preset/summary "Phase-colored 3D torus knot shell."}
   {:preset/id :clusters
    :preset/label "8-Cluster Cloud"
    :preset/summary "Anisotropic Gaussian clouds with bridge filaments."}])

(def scales
  "Supported massive WebGL benchmark sizes."
  [{:scale/id :5k :scale/count 5000 :scale/label "5k"}
   {:scale/id :100k :scale/count 100000 :scale/label "100k"}])

(defn count-for-scale
  "Returns point count for scale keyword (:5k or :100k)."
  [scale-id]
  (if (= scale-id :100k) 100000 5000))

(defn- lcg-next
  [s]
  (let [n (mod (+ (* 1664525 (long s)) 1013904223) 4294967296)]
    n))

(defn- lcg-unit
  [s]
  (/ (double s) 4294967296.0))

(defn- box-muller-x
  [u1 u2]
  (* (p/sqrt (* -2.0 (p/log (max 1e-6 u1))))
     (p/cos (* 2.0 p/pi u2))))

(defn- sample-galaxy
  [i s1 s2 s3 s4]
  (let [u1 (lcg-unit s1) u2 (lcg-unit s2)
        u3 (lcg-unit s3) u4 (lcg-unit s4)
        arm (mod i 4)
        rad (if (< u1 0.14)
              (* 0.08 (p/sqrt u2))
              (+ 0.03 (* 0.43 (p/pow u2 0.78))))
        ang (+ (* arm p/half-pi) (* 4.4 rad) (* 0.36 (box-muller-x u3 u4)))
        x (+ 0.5 (* rad (p/cos ang)))
        y (+ 0.5 (* rad (p/sin ang)))
        z (* 0.18 (p/exp (* -4.5 rad)) (box-muller-x u2 u3))
        [r g b] (color/turbo (min 1.0 (* 2.1 rad)))]
    [x y z r g b (if (< rad 0.12) 0.014 0.008)]))

(defn- sample-torus
  [i s1 s2 s3 s4]
  (let [u1 (lcg-unit s1) u2 (lcg-unit s2)
        u3 (lcg-unit s3) u4 (lcg-unit s4)
        t (* 2.0 p/pi u1)
        phi (* 2.0 p/pi (+ (* 3.0 u1) (* 0.14 (box-muller-x u2 u3))))
        r-min (+ 0.10 (* 0.025 (box-muller-x u3 u4)))
        ring (+ 0.30 (* r-min (p/cos phi)))
        x (+ 0.5 (* ring (p/cos t)))
        y (+ 0.5 (* ring (p/sin t)))
        z (* r-min (p/sin phi) 1.5)
        [r g b] (color/viridis (/ (+ (p/sin (+ phi t)) 1.0) 2.0))]
    [x y z r g b (if (zero? (mod i 11)) 0.013 0.008)]))

(def ^:private cluster-centers
  [[0.22 0.28 -0.14] [0.78 0.30 0.12] [0.30 0.74 0.16] [0.74 0.72 -0.15]
   [0.50 0.18 0.22]  [0.50 0.80 -0.20] [0.20 0.52 0.02] [0.80 0.52 -0.02]])

(defn- sample-clusters
  [i s1 s2 s3 s4]
  (let [u1 (lcg-unit s1) u2 (lcg-unit s2)
        u3 (lcg-unit s3) u4 (lcg-unit s4)
        cid (mod i 8)
        [cx cy cz] (nth cluster-centers cid)
        bridge? (< u1 0.08)
        [nx ny] (nth cluster-centers (mod (inc cid) 8))
        x (if bridge? (+ cx (* u2 (- nx cx)))
              (+ cx (* 0.055 (box-muller-x u2 u3))))
        y (if bridge? (+ cy (* u2 (- ny cy)))
              (+ cy (* 0.055 (box-muller-x u3 u4))))
        z (+ cz (* 0.055 (box-muller-x u4 u2)))
        [r g b] (color/plasma (/ (double cid) 7.0))]
    [x y z r g b (if bridge? 0.006 0.010)]))

(defn- sampler-for
  [preset-id]
  (case preset-id
    :torus sample-torus
    :clusters sample-clusters
    sample-galaxy))

(defn- now-ms
  []
  #?(:cljs (if (exists? js/performance) (.now js/performance) (.now js/Date))
     :clj (/ (double (System/nanoTime)) 1e6)))

#?(:cljs
   (defn- fill-typed!
     [n seed sampler pos col sz]
     (loop [i 0 s (long (or seed 42))]
       (when (< i n)
         (let [s1 (lcg-next s) s2 (lcg-next s1)
               s3 (lcg-next s2) s4 (lcg-next s3)
               [x y z r g b pt-sz] (sampler i s1 s2 s3 s4)
               b (* 3 i)]
           (aset pos b (- x 0.5))
           (aset pos (+ b 1) (- y 0.5))
           (aset pos (+ b 2) z)
           (aset col b r)
           (aset col (+ b 1) g)
           (aset col (+ b 2) b)
           (aset sz i pt-sz)
           (recur (inc i) s4))))))

#?(:clj
   (defn- gen-buffer-clj
     [preset-id n seed sampler t0]
     (let [pts (loop [i 0 s (long (or seed 42)) out (transient [])]
                 (if (>= i n)
                   (persistent! out)
                   (let [s1 (lcg-next s) s2 (lcg-next s1)
                         s3 (lcg-next s2) s4 (lcg-next s3)]
                     (recur (inc i) s4
                            (conj! out (sampler i s1 s2 s3 s4))))))]
       {:preset-id preset-id :count n :seed (long seed)
        :points pts :gpu-bytes (* 4 (* 7 n)) :gen-ms (- (now-ms) t0)})))

#?(:cljs
   (defn- gen-buffer-cljs
     [preset-id n seed sampler t0]
     (let [pos (js/Float32Array. (* 3 n))
           col (js/Float32Array. (* 3 n))
           sz (js/Float32Array. n)]
       (fill-typed! n seed sampler pos col sz)
       {:preset-id preset-id :count n :seed (long seed)
        :positions pos :colors col :sizes sz
        :gpu-bytes (* 4 (* 7 n)) :gen-ms (- (now-ms) t0)})))

(defn generate-buffer
  "Generates a structured high-scale point cloud. Returns typed Float32Arrays
   on CLJS (zero GC churn) and plain vectors on JVM Clojure."
  [preset-id count-n seed]
  (let [n (max 1 (long count-n))
        sampler (sampler-for preset-id)
        t0 (now-ms)]
    #?(:cljs (gen-buffer-cljs preset-id n seed sampler t0)
       :clj (gen-buffer-clj preset-id n seed sampler t0))))

(defn estimate-svg-metrics
  "Estimates SVG DOM cost for n circles (~95 bytes each, 1 DOM node/point)."
  [count-n]
  (let [n (max 0 (long count-n))]
    {:dom-nodes n
     :est-bytes (* n 95)
     :est-mb (/ (double (* n 95)) 1048576.0)
     :safe-auto? (<= n 1500)
     :opt-in-ok? (<= n 5000)}))
