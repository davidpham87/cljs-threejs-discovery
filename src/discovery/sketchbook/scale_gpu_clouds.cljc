(ns discovery.sketchbook.scale-gpu-clouds
  "Pure .cljc test.check-seeded 5k/100k GPU point-cloud generators whose
   structural complexity grows with sample size n while keeping patterns crisp
   across scatter, particles, movingbubbles, circlepacking, treemap, and maps."
  (:require [clojure.string :as str]
            [clojure.test.check.generators :as gen]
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

(defn- scale-t
  [n]
  (gh/clamp (/ (- (p/log (max 1000.0 (double n))) (p/log 5000.0))
               (- (p/log 100000.0) (p/log 5000.0)))
            0.0 1.0))

(defn- lerp-int [lo hi t] (long (p/round (+ lo (* t (- hi lo))))))
(defn- cat-rgb [idx] (color/hex->rgb (color/category-color idx)))

(defn- sample-tc
  [block-id preset-id seed]
  (let [g (gen/tuple (gh/gen-range 0.06 0.10) (gh/gen-range 0.05 0.09)
                     (gh/gen-range 0.06 0.10) (gh/gen-range 0.05 0.09)
                     (gh/gen-range 0.06 0.10) (gh/gen-range 0.05 0.09)
                     (gh/gen-range 0.0 1.0))]
    (gh/generate-at-seed g (long (+ (long seed) (hash [block-id preset-id])))
                         20)))

;; --- 1. Scatter (:rings / :spirals / :clusters) -----------------------------

(defn- build-scatter-clusters
  [k t tc]
  (let [shrink (/ 0.55 (+ 1.0 (* 0.85 t)))
        ring-n (max 1 (dec k))]
    (mapv (fn [cid]
            (let [sx (* shrink (nth tc (mod (* 2 cid) 6)))
                  sy (* shrink (nth tc (inc (mod (* 2 cid) 6))))
                  [cr cg cb] (cat-rgb cid)]
              (if (zero? cid)
                [0.0 0.0 sx sy cr cg cb]
                (let [a (* p/two-pi (/ (double (dec cid)) (double ring-n)))]
                  [(* 0.33 (p/cos a)) (* 0.33 (p/sin a)) sx sy cr cg cb]))))
          (range k))))

(defn- plan-scatter
  [preset-id t pt-sz tc]
  (case preset-id
    :spirals
    (let [arms (lerp-int 3 5 t)
          turns (+ 1.5 (* 1.0 t))
          c (* arms (long (p/round (* 2.0 turns))))]
      {:arms arms :sweep (* turns p/two-pi) :jit (/ 0.017 (+ 1.0 (* 0.85 t)))
       :pt-sz pt-sz :complexity c
       :label (str arms " arms · " (p/format-num turns 1) " turns")})
    :clusters
    (let [k (lerp-int 5 9 t)]
      {:centers (build-scatter-clusters k t tc) :k k :pt-sz pt-sz
       :complexity k :label (str k " clusters")})
    (let [k (lerp-int 5 9 t)
          dr (/ 0.36 (double (max 1 (dec k))))]
      {:k k :dr dr :jit (* 0.17 dr) :pt-sz pt-sz
       :complexity k :label (str k " rings")})))

(defn- pt-scatter-spirals
  [{:keys [arms sweep jit pt-sz]} i u1 u2 u3]
  (let [arm (mod i arms)
        ang (+ (* arm (/ p/two-pi (double arms))) (* sweep u1))
        rad (+ 0.04 (* 0.40 u1) (* jit (gauss u2 u3)))
        [cr cg cb] (cat-rgb arm)]
    [(* rad (p/cos ang)) (* rad (p/sin ang)) (* 0.26 (- u1 0.5))
     cr cg cb pt-sz]))

(defn- pt-scatter-clusters
  [{:keys [centers k pt-sz]} i u1 u2 u3 u4]
  (let [cid (mod i k)
        [cx cy sx sy cr cg cb] (nth centers cid)]
    [(+ cx (* sx (gauss u1 u2))) (+ cy (* sy (gauss u3 u4)))
     (* 0.16 (- (/ (double cid) (double (max 1 (dec k)))) 0.5))
     cr cg cb pt-sz]))

(defn- pt-scatter-rings
  [{:keys [k dr jit pt-sz]} i u1 u2 u3]
  (let [ring (mod i k)
        rad (+ 0.08 (* ring dr) (* jit (gauss u2 u3)))
        ang (* p/two-pi u1)
        [cr cg cb] (cat-rgb ring)]
    [(* rad (p/cos ang)) (* rad (p/sin ang))
     (* 0.16 (- (/ (double ring) (double (max 1 (dec k)))) 0.5))
     cr cg cb pt-sz]))

(defn- pt-scatter
  [preset-id plan i u1 u2 u3 u4]
  (case preset-id
    :spirals (pt-scatter-spirals plan i u1 u2 u3)
    :clusters (pt-scatter-clusters plan i u1 u2 u3 u4)
    (pt-scatter-rings plan i u1 u2 u3)))

;; --- 2. Moving Bubbles (:funnel / :cyclic / :burst) -------------------------

(defn- build-bubble-foci
  [preset-id k]
  (mapv (fn [idx]
          (let [[cr cg cb] (cat-rgb idx)
                frac (/ (double idx) (double (max 1 (dec k))))]
            (case preset-id
              :funnel [(- (* 0.78 frac) 0.39)
                       (* 0.16 (p/sin (* 1.6 (double idx)))) cr cg cb]
              :burst (if (zero? idx)
                       [0.0 0.0 cr cg cb]
                       (let [a (* p/two-pi (/ (double (dec idx))
                                              (double (max 1 (dec k)))))]
                         [(* 0.34 (p/cos a)) (* 0.34 (p/sin a)) cr cg cb]))
              (let [a (* p/two-pi (/ (double idx) (double k)))]
                [(* 0.32 (p/cos a)) (* 0.32 (p/sin a)) cr cg cb]))))
        (range k)))

(defn- plan-bubbles
  [preset-id t pt-sz]
  (let [k (lerp-int 6 10 t)]
    {:foci (build-bubble-foci preset-id k) :k k
     :spread (/ 0.028 (+ 1.0 (* 0.60 t))) :pt-sz pt-sz
     :complexity k :label (str k " foci")}))

(defn- pt-bubbles
  [preset-id {:keys [foci k spread pt-sz]} i u1 u2 u3 u4]
  (let [[a b] (case preset-id
                :cyclic (let [x (mod i k)] [x (mod (inc x) k)])
                :burst (let [sat (inc (mod i (max 1 (dec k))))]
                         (if (< u1 0.58)
                           [0 sat]
                           [sat (inc (mod sat (max 1 (dec k))))]))
                (let [x (mod i (max 1 (dec k)))] [x (inc x)]))
        [ax ay cr cg cb] (nth foci a)
        [bx by _ _ _] (nth foci b)
        bridge? (< u1 0.40)
        x (if bridge? (+ ax (* u2 (- bx ax))) ax)
        y (if bridge? (+ ay (* u2 (- by ay))) ay)]
    [(+ x (* spread (gauss u2 u3))) (+ y (* spread (gauss u3 u4)))
     (* 0.05 (gauss u1 u4)) cr cg cb pt-sz]))

;; --- 3. Circle Packing (:continents / :orbital / :archipelago) --------------

(defn- build-continent-discs
  [t]
  (let [n-c (lerp-int 3 5 t)
        per (lerp-int 4 5 t)
        r-sub (- 0.095 (* 0.022 t))
        d-rad (- 0.044 (* 0.013 t))]
    (vec (for [ci (range n-c)
               :let [ca (* p/two-pi (/ (double ci) (double n-c)))
                     cx (* 0.26 (p/cos ca)) cy (* 0.26 (p/sin ca))
                     [cr cg cb] (cat-rgb ci)]
               si (range per)
               :let [sa (* p/two-pi (/ (double si) (double per)))
                     dx (+ cx (* r-sub (p/cos sa)))
                     dy (+ cy (* r-sub (p/sin sa)))]]
           [dx dy d-rad cr cg cb]))))

(defn- build-orbital-discs
  [t]
  (let [shells (lerp-int 2 3 t)
        specs (take shells [[0.205 6 0.038] [0.305 10 0.030] [0.405 14 0.024]])
        [c0 g0 b0] (cat-rgb 0)]
    (into [[0.0 0.0 0.115 c0 g0 b0]]
          (for [[si [rad cnt dr]] (map-indexed vector specs)
                mi (range cnt)
                :let [a (+ (* 0.3 si) (* p/two-pi (/ (double mi) (double cnt))))
                      [cr cg cb] (cat-rgb (inc (+ si mi)))]]
            [(* rad (p/cos a)) (* rad (p/sin a)) dr cr cg cb]))))

(defn- build-archipelago-discs
  [t]
  (let [side (lerp-int 4 6 t)
        step (/ 0.84 (double side))
        rad (* 0.38 step)]
    (vec (for [r (range side) c (range side)
               :let [k (+ c (* r side))
                     cx (+ -0.42 (* (+ 0.5 c) step))
                     cy (+ -0.42 (* (+ 0.5 r) step))
                     [cr cg cb] (cat-rgb k)]]
           [cx cy rad cr cg cb]))))

(defn- plan-pack
  [preset-id t pt-sz]
  (let [discs (case preset-id
                :orbital (build-orbital-discs t)
                :archipelago (build-archipelago-discs t)
                (build-continent-discs t))
        cnt (count discs)
        lbl (case preset-id
              :orbital (str cnt " discs · " (lerp-int 2 3 t) " shells")
              :archipelago (let [s (lerp-int 4 6 t)]
                             (str cnt " islands (" s "×" s ")"))
              (str cnt " discs · " (lerp-int 3 5 t) " regions"))]
    {:discs discs :k cnt :pt-sz pt-sz :complexity cnt :label lbl}))

(defn- pt-pack
  [{:keys [discs k pt-sz]} i u1 u2]
  (let [[cx cy rad cr cg cb] (nth discs (mod i k))
        r (* rad (p/sqrt u1))
        a (* p/two-pi u2)]
    [(+ cx (* r (p/cos a))) (+ cy (* r (p/sin a)))
     (* 0.06 (- 1.0 u1)) cr cg cb pt-sz]))

;; --- 4. Treemap (:pareto / :quarters / :micro) ------------------------------

(defn- build-pareto-boxes
  [t]
  (let [rows (lerp-int 4 9 t)
        gap (- 0.014 (* 0.004 t))
        rh (/ (- 0.84 (* gap (dec rows))) (double rows))
        [r0 g0 b0] (cat-rgb 0)]
    (into [[-0.44 -0.42 0.44 0.84 0 r0 g0 b0]]
          (for [row (range rows) col (range 2)
                :let [idx (inc (+ col (* 2 row)))
                      bw (if (zero? col) 0.21 0.19)
                      x0 (if (zero? col) (+ 0.02 gap) (+ 0.24 gap))
                      y0 (+ -0.42 (* row (+ rh gap)))
                      [cr cg cb] (cat-rgb idx)]]
            [x0 y0 bw rh idx cr cg cb]))))

(defn- build-quarters-boxes
  [t]
  (let [sc (lerp-int 2 4 t)
        gap (- 0.012 (* 0.004 t))
        qw 0.42 qh 0.40
        cw (/ (- qw (* gap (dec sc))) (double sc))
        ch (/ (- qh gap) 2.0)]
    (vec (for [qy (range 2) qx (range 2)
               :let [q (+ qx (* 2 qy))
                     ox (+ -0.44 (* qx (+ qw 0.04)))
                     oy (+ -0.42 (* qy (+ qh 0.04)))
                     [cr cg cb] (cat-rgb q)]
               sy (range 2) sx (range sc)]
           [(+ ox (* sx (+ cw gap))) (+ oy (* sy (+ ch gap)))
            cw ch q cr cg cb]))))

(defn- build-micro-boxes
  [t]
  (let [cols (lerp-int 4 6 t)
        rows (lerp-int 3 5 t)
        gap (- 0.012 (* 0.004 t))
        cw (/ (- 0.88 (* gap (dec cols))) (double cols))
        ch (/ (- 0.84 (* gap (dec rows))) (double rows))]
    (vec (for [r (range rows) c (range cols)
               :let [idx (+ c (* r cols))
                     [cr cg cb] (cat-rgb idx)]]
           [(+ -0.44 (* c (+ cw gap))) (+ -0.42 (* r (+ ch gap)))
            cw ch idx cr cg cb]))))

(defn- plan-treemap
  [preset-id t pt-sz]
  (let [boxes (case preset-id
                :quarters (build-quarters-boxes t)
                :micro (build-micro-boxes t)
                (build-pareto-boxes t))
        cnt (count boxes)]
    {:boxes boxes :k cnt :pt-sz (* 0.9 pt-sz)
     :complexity cnt :label (str cnt " tiles")}))

(defn- pt-treemap
  [preset-id {:keys [boxes k pt-sz]} i u1 u2 u3]
  (let [idx (if (= preset-id :pareto)
              (if (< u1 0.48) 0 (inc (mod i (max 1 (dec k)))))
              (mod i k))
        [x0 y0 w h ci cr cg cb] (nth boxes idx)]
    [(+ x0 (* w u2)) (+ y0 (* h u3))
     (* 0.08 (/ (double (inc (mod ci 8))) 8.0)) cr cg cb pt-sz]))

;; --- 5. Maps (:gradient / :hotspot / :bimodal) ------------------------------

(defn- map-basin-val
  [preset-id r c rows cols]
  (let [idx (+ c (* r cols))
        frac (/ (double idx) (double (max 1 (dec (* rows cols)))))]
    (case preset-id
      :hotspot (if (or (= idx (quot (* rows cols) 3))
                       (and (>= (* rows cols) 12)
                            (= idx (* 2 (quot (* rows cols) 3)))))
                 0.96 0.18)
      :bimodal (if (even? (+ r c)) 0.90 0.16)
      (+ 0.14 (* 0.82 frac)))))

(defn- plan-maps
  [preset-id t pt-sz]
  (let [cols 4
        rows (lerp-int 2 4 t)
        k (* rows cols)
        regs (vec (for [r (range rows) c (range cols)
                        :let [cx (+ -0.33 (* 0.22 c) (* 0.025 (p/sin (+ r c))))
                              cy (+ -0.28 (* (/ 0.56 (max 1 (dec rows))) r))
                              val (map-basin-val preset-id r c rows cols)
                              [cr cg cb] (color/viridis val)]]
                    [cx cy val cr cg cb]))]
    {:regions regs :k k :sig (/ 0.042 (+ 1.0 (* 0.72 t)))
     :pt-sz pt-sz :complexity k :label (str k " basins")}))

(defn- pt-maps
  [preset-id {:keys [regions k sig pt-sz]} i u1 u2 u3 u4]
  (let [hot0 (quot k 3)
        hot1 (* 2 hot0)
        reg (if (and (= preset-id :hotspot) (< u4 0.42))
              (if (and (>= k 12) (odd? i)) hot1 hot0)
              (mod i k))
        [cx cy val cr cg cb] (nth regions reg)]
    [(+ cx (* sig (gauss u1 u2))) (+ cy (* sig (gauss u2 u3)))
     (* 0.18 val) cr cg cb pt-sz]))

;; --- 6. Particles (:ir-3d / :ok-go / :fn-cl) with GPU aFrom -> position -----

(defn- stack-glyph-lines
  [lines]
  (if (= 1 (count lines))
    (particles/sample-pattern (first lines))
    (let [n-l (count lines)]
      (vec (mapcat
            (fn [li word]
              (let [pts (particles/sample-pattern word)
                    y-off (if (zero? li) 0.22 -0.22)]
                (mapv (fn [[x y z]]
                        [x (+ 0.5 (* 0.44 (- y 0.5)) y-off) z])
                      pts)))
            (range n-l) lines)))))

(defn- particle-spec
  [preset-id n]
  (let [hi? (>= n 50000)
        [from-ls to-ls]
        (case preset-id
          :ok-go (if hi? [["OKGO" "FAST"] ["NODE" "GPU"]] [["OKGO"] ["NODE"]])
          :fn-cl (if hi? [["FUNC" "PURE"] ["CLJC" "DATA"]] [["FUNC"] ["CLJC"]])
          (if hi? [["IR3D" "CLJS"] ["WEBGL" "3D"]] [["IR3D"] ["WEBGL"]]))
        n-gl (reduce + (map count to-ls))]
    {:from-lines from-ls :to-lines to-ls
     :tag (str (str/join "/" from-ls) " -> " (str/join "/" to-ls))
     :complexity n-gl
     :label (str n-gl " glyphs" (when hi? " · 2 rows"))
     :jit (if hi? 0.0045 0.009) :pt-sz (if hi? 0.006 0.009)}))

(defn- write-particle!
  [i [fx fy fz] [tx ty tz] jx jy [cr cg cb] ps pos frm col sz]
  #?(:cljs
     (let [o (* 3 i)]
       (aset frm o (+ (- fx 0.5) jx)) (aset frm (+ o 1) (+ (- fy 0.5) jy))
       (aset frm (+ o 2) fz)
       (aset pos o (+ (- tx 0.5) jx)) (aset pos (+ o 1) (+ (- ty 0.5) jy))
       (aset pos (+ o 2) tz)
       (aset col o cr) (aset col (+ o 1) cg) (aset col (+ o 2) cb)
       (aset sz i ps))))

(defn- fill-particles-cljs!
  [n seed f-pts t-pts jit ps pos frm col sz]
  (let [nf (count f-pts) nt (count t-pts)]
    (loop [i 0 s (long seed)]
      (when (< i n)
        (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2) s4 (lcg s3)
              jx (* jit (gauss (unit s1) (unit s2)))
              jy (* jit (gauss (unit s3) (unit s4)))
              rgb (color/plasma (/ (double (mod i nt)) (max 1 nt)))]
          (write-particle! i (nth f-pts (mod i nf)) (nth t-pts (mod i nt))
                           jx jy rgb ps pos frm col sz)
          (recur (inc i) s4))))))

(defn- gen-particles-buf
  [preset-id n seed t0]
  (let [{:keys [from-lines to-lines tag complexity label jit pt-sz]}
        (particle-spec preset-id n)
        f-pts (stack-glyph-lines from-lines)
        t-pts (stack-glyph-lines to-lines)]
    #?(:cljs
       (let [pos (js/Float32Array. (* 3 n)) frm (js/Float32Array. (* 3 n))
             col (js/Float32Array. (* 3 n)) sz (js/Float32Array. n)]
         (fill-particles-cljs! n seed f-pts t-pts jit pt-sz pos frm col sz)
         {:mode :gpu-cloud :count n :positions pos :from-positions frm
          :colors col :sizes sz :gpu-bytes (* 40 n) :gen-ms (- (now-ms) t0)
          :complexity complexity :complexity-label label
          :preset-tag (str tag " · " label)})
       :clj {:mode :gpu-cloud :count n :gpu-bytes (* 40 n)
             :complexity complexity :complexity-label label
             :sample (vec (take 8 t-pts)) :preset-tag (str tag " · " label)
             :gen-ms (- (now-ms) t0)})))

;; --- Cloud dispatcher -------------------------------------------------------

(defn- build-cloud-plan
  [block-id preset-id n tc]
  (let [t (scale-t n)
        pt-sz (+ 0.0105 (* -0.004 t))]
    (case block-id
      :scatter (plan-scatter preset-id t pt-sz tc)
      :movingbubbles (plan-bubbles preset-id t pt-sz)
      :circlepacking (plan-pack preset-id t pt-sz)
      :treemap (plan-treemap preset-id t pt-sz)
      (plan-maps preset-id t pt-sz))))

(defn- sample-cloud-pt
  [block-id preset-id plan i s1 s2 s3 s4]
  (let [u1 (unit s1) u2 (unit s2) u3 (unit s3) u4 (unit s4)]
    (case block-id
      :scatter (pt-scatter preset-id plan i u1 u2 u3 u4)
      :movingbubbles (pt-bubbles preset-id plan i u1 u2 u3 u4)
      :circlepacking (pt-pack plan i u1 u2)
      :treemap (pt-treemap preset-id plan i u1 u2 u3)
      (pt-maps preset-id plan i u1 u2 u3 u4))))

(defn- fill-cloud-cljs!
  [block-id preset-id plan n seed pos col sz]
  #?(:cljs
     (loop [i 0 s (long seed)]
       (when (< i n)
         (let [s1 (lcg s) s2 (lcg s1) s3 (lcg s2) s4 (lcg s3)
               [x y z r g b ps] (sample-cloud-pt block-id preset-id plan i
                                                 s1 s2 s3 s4)
               o (* 3 i)]
           (aset pos o x) (aset pos (+ o 1) y) (aset pos (+ o 2) z)
           (aset col o r) (aset col (+ o 1) g) (aset col (+ o 2) b)
           (aset sz i ps)
           (recur (inc i) s4))))))

#?(:cljs
   (defn- build-cloud-cljs
     [block-id preset-id plan n seed tag t0]
     (let [pos (js/Float32Array. (* 3 n)) col (js/Float32Array. (* 3 n))
           sz (js/Float32Array. n)]
       (fill-cloud-cljs! block-id preset-id plan n seed pos col sz)
       {:mode :gpu-cloud :count n :positions pos :colors col :sizes sz
        :gpu-bytes (* 28 n) :gen-ms (- (now-ms) t0)
        :complexity (:complexity plan) :complexity-label (:label plan)
        :preset-tag tag})))

(defn gen-cloud-buf
  "Builds :gpu-cloud buffer of size n with sample-scaled structural complexity."
  [block-id preset-id n seed]
  (let [t0 (now-ms)]
    (if (= block-id :particles)
      (gen-particles-buf preset-id n seed t0)
      (let [tc (sample-tc block-id preset-id seed)
            plan (build-cloud-plan block-id preset-id n tc)
            tag (str (name (or preset-id :default)) " · " (:label plan))]
        #?(:cljs (build-cloud-cljs block-id preset-id plan n seed tag t0)
           :clj {:mode :gpu-cloud :count n :gpu-bytes (* 28 n)
                 :complexity (:complexity plan) :complexity-label (:label plan)
                 :sample (sample-cloud-pt block-id preset-id plan 0 11 23 37 53)
                 :preset-tag tag :gen-ms (- (now-ms) t0)})))))
