(ns discovery.layouts.sequence
  "Pure cross-platform (.cljc) sequence diagram layout.
   Computes participant headers, lifelines, message arrows/arrowheads,
   self-message loops, activation bars, loop/alt/opt frames, and notes
   normalized into [0..1]^2 using discovery.text-metrics."
  (:require [discovery.platform :as p]
            [discovery.text-metrics :as tm]))

(defn- clamp01
  [v]
  (if (p/finite? v)
    (max 0.0 (min 1.0 (double v)))
    0.0))

(defn- safe-idx
  [v]
  (if (p/finite? v)
    (int (max 0.0 (min 2147483647.0 (double v))))
    0))

(defn- dedup-participants
  [participants]
  (loop [ps participants seen #{} out []]
    (if-let [p (first ps)]
      (let [id (:id p)]
        (if (or (nil? id) (contains? seen id))
          (recur (rest ps) seen out)
          (recur (rest ps) (conj seen id) (conj out p))))
      out)))

(defn- col-x
  [idx n pad-x]
  (if (<= n 1)
    0.5
    (let [span (- 1.0 (* 2.0 pad-x))]
      (+ pad-x (* span (/ (double idx) (double (dec n))))))))

(defn- header-size
  [label n]
  (let [[tw th] (tm/unit-text-size (or label "") {:font-size 11.0
                                                   :pad-x 10.0
                                                   :pad-y 6.0})
        max-w (if (<= n 1) 0.24 (min 0.22 (/ 0.80 (double n))))]
    [(max 0.08 (min max-w tw))
     (max 0.055 (min 0.095 th))]))

(defn- layout-participants
  [participants pad-x header-y]
  (let [n (count participants)]
    (mapv (fn [idx {:keys [id label kind]}]
            (let [cx (col-x idx n pad-x)
                  [w h] (header-size label n)
                  x (clamp01 (- cx (* 0.5 w)))]
              {:id id
               :label (or label id)
               :kind (or kind :participant)
               :col idx
               :cx cx
               :x x
               :y header-y
               :w (min w (- 1.0 x))
               :h h}))
          (range n)
          participants)))

(defn- message-y
  [idx m-count top-y bot-y]
  (if (<= m-count 1)
    (* 0.5 (+ top-y bot-y))
    (+ top-y (* (- bot-y top-y)
                (/ (double idx) (double (dec m-count)))))))

(defn- arrowhead-pts
  [x1 x2 y head-sz]
  (if (>= x2 x1)
    [[(- x2 head-sz) (+ y (* 0.55 head-sz))]
     [x2 y]
     [(- x2 head-sz) (- y (* 0.55 head-sz))]]
    [[(+ x2 head-sz) (+ y (* 0.55 head-sz))]
     [x2 y]
     [(+ x2 head-sz) (- y (* 0.55 head-sz))]]))

(defn- cross-head-pts
  [x y sz]
  [[[(- x sz) (- y sz)] [(+ x sz) (+ y sz)]]
   [[(- x sz) (+ y sz)] [(+ x sz) (- y sz)]]])

(defn- layout-self-msg
  [msg cx y step-h]
  (let [loop-w 0.055
        loop-h (max 0.018 (min 0.045 (* 0.55 (p/abs step-h))))
        y2 (max 0.08 (min 0.96 (- y loop-h)))
        pts [[cx y]
             [(clamp01 (+ cx loop-w)) y]
             [(clamp01 (+ cx loop-w)) y2]
             [cx y2]]
        ah (arrowhead-pts (+ cx loop-w) cx y2 0.012)]
    (merge msg
           {:x1 cx :y1 y :x2 cx :y2 y2
            :points pts
            :arrowhead ah
            :cross-lines (when (= (:head msg) :cross)
                           (cross-head-pts cx y2 0.008))
            :label-x (clamp01 (+ cx (* 0.55 loop-w)))
            :label-y (clamp01 (+ y 0.016))})))

(defn- layout-one-msg
  [idx n x-by-id top-y bot-y step-h msg]
  (let [y (message-y idx n top-y bot-y)
        x1 (get x-by-id (:from msg) 0.5)
        x2 (get x-by-id (:to msg) 0.5)]
    (if (:self? msg)
      (layout-self-msg msg x1 y step-h)
      (merge msg
             {:x1 x1 :y1 y :x2 x2 :y2 y :points [[x1 y] [x2 y]]
              :arrowhead (when (not= (:head msg) :cross)
                           (arrowhead-pts x1 x2 y 0.014))
              :cross-lines (when (= (:head msg) :cross)
                             (cross-head-pts x2 y 0.009))
              :label-x (* 0.5 (+ x1 x2))
              :label-y (clamp01 (+ y 0.020))}))))

(defn- layout-messages
  [messages x-by-id top-y bot-y]
  (let [n (count messages)
        span (p/abs (- top-y bot-y))
        step-h (if (<= n 1) 0.10 (/ span (double (dec n))))]
    (mapv #(layout-one-msg %1 n x-by-id top-y bot-y step-h %2)
          (range n)
          messages)))

(defn- activation-box
  [idx {:keys [participant start end]} x-by-id m-count top-y bot-y half-step]
  (let [bar-w 0.016
        cx (get x-by-id participant 0.5)
        ys (message-y (safe-idx start) (max 1 m-count) top-y bot-y)
        ye (message-y (safe-idx end) (max 1 m-count) top-y bot-y)
        raw-y0 (max 0.08 (min 0.84 (- (min ys ye) half-step)))
        raw-y1 (max 0.08 (min 0.85 (+ (max ys ye) half-step)))
        h (max 0.01 (- raw-y1 raw-y0))
        y0 (max 0.08 (min raw-y0 (- 0.85 h)))]
    {:id (str "act-" idx "-" participant) :participant participant
     :x (clamp01 (- cx (* 0.5 bar-w))) :y y0 :w bar-w :h h}))

(defn- layout-activations
  [activations x-by-id m-count top-y bot-y]
  (let [span (p/abs (- top-y bot-y))
        half-step (if (<= m-count 1) 0.04 (* 0.35 (/ span (dec m-count))))]
    (mapv #(activation-box %1 %2 x-by-id m-count top-y bot-y half-step)
          (range (count activations))
          activations)))

(defn- frame-branches
  [branches m-count top-y bot-y]
  (mapv (fn [{:keys [at label]}]
          {:y (clamp01 (+ (message-y (safe-idx at) (max 1 m-count) top-y bot-y)
                          0.032))
           :label (or label "")})
        (or branches [])))

(defn- layout-frames
  [frames xs m-count top-y bot-y]
  (let [min-x (if (seq xs) (max 0.03 (- (reduce min xs) 0.075)) 0.06)
        max-x (if (seq xs) (min 0.97 (+ (reduce max xs) 0.075)) 0.94)
        w (max 0.12 (- max-x min-x))]
    (mapv (fn [idx {:keys [kind label start end branches]}]
            (let [ys (message-y (safe-idx start) (max 1 m-count) top-y bot-y)
                  ye (message-y (safe-idx end) (max 1 m-count) top-y bot-y)
                  y-top (clamp01 (+ (max ys ye) 0.048))
                  y-bot (clamp01 (- (min ys ye) 0.034))]
              {:id (str "frame-" idx)
               :kind (or kind :loop)
               :label (or label "")
               :x min-x
               :y y-bot
               :w w
               :h (max 0.05 (- y-top y-bot))
               :branches (frame-branches branches m-count top-y bot-y)}))
          (range (count frames))
          frames)))

(defn- note-anchor-x
  [pos pids x-by-id w]
  (let [xs (mapv #(get x-by-id % 0.5) (seq pids))
        lo (if (seq xs) (reduce min xs) 0.5)
        hi (if (seq xs) (reduce max xs) 0.5)
        mid (* 0.5 (+ lo hi))]
    (case pos
      :left (clamp01 (- lo w 0.02))
      :right (clamp01 (+ hi 0.02))
      (clamp01 (- mid (* 0.5 w))))))

(defn- layout-notes
  [notes x-by-id m-count top-y bot-y]
  (mapv (fn [{:keys [id pos participants text at]}]
          (let [[tw th] (tm/unit-text-size (or text "") {:font-size 10.0
                                                         :pad-x 8.0
                                                         :pad-y 5.0})
                w (max 0.09 (min 0.24 tw))
                h (max 0.042 (min 0.085 th))
                x (note-anchor-x pos participants x-by-id w)
                raw-y (- (message-y (safe-idx at) (max 1 m-count)
                                    top-y bot-y)
                         (* 0.5 h))
                y (max 0.08 (min 0.92 (clamp01 raw-y)))]
            {:id id
             :text (or text "")
             :x (min x (- 0.98 w))
             :y (max 0.08 (min y (- 0.96 h)))
             :w w
             :h h}))
        notes))

(defn layout
  "Computes normalized [0..1]^2 geometry for a parsed sequenceDiagram AST."
  [ast]
  (let [parts (dedup-participants (vec (or (:participants ast) [])))
        msgs (vec (or (:messages ast) []))
        pad-x (if (<= (count parts) 2) 0.24 0.11)
        top-y 0.78 bot-y 0.15
        p-items (layout-participants parts pad-x 0.87)
        x-by-id (into {} (map (juxt :id :cx)) p-items)
        xs (mapv :cx p-items)
        n (count msgs)]
    {:participants p-items
     :lifelines (mapv (fn [{:keys [id cx]}]
                        {:id id :x cx :y1 0.86 :y2 0.08}) p-items)
     :messages (layout-messages msgs x-by-id top-y bot-y)
     :activations (layout-activations (:activations ast) x-by-id n top-y bot-y)
     :frames (layout-frames (:frames ast) xs n top-y bot-y)
     :notes (layout-notes (:notes ast) x-by-id n top-y bot-y)}))
