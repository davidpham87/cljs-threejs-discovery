(ns discovery.text-metrics
  "Pure cross-platform (.cljc) glyph width, word wrapping, line counting,
   and bounding-box estimator. Zero DOM or Canvas measurement."
  (:require [clojure.string :as str]
            [discovery.platform :as p]))

(def ^:private narrow-chars
  (set "iIl1|!.,:;`'\"()[]{}"))

(def ^:private wide-chars
  (set "MWmw@%#&OQDG"))

(def ^:private max-metric-val 1e150)

(defn- safe-pos-num
  [v fallback]
  (if (and (p/finite? v) (pos? (double v)))
    (double v)
    (double fallback)))

(defn- safe-metric
  [v fallback]
  (if (p/finite? v)
    (max 0.0 (min max-metric-val (double v)))
    (double fallback)))

(defn- safe-mul
  [a b fallback]
  (let [r (* (double a) (double b))]
    (if (p/finite? r)
      (min max-metric-val r)
      (double fallback))))

(defn- safe-div
  [a b fallback]
  (let [r (/ (double a) (double b))]
    (if (p/finite? r)
      (min max-metric-val r)
      (double fallback))))

(defn- code-point-at
  [^String s i]
  #?(:clj (.codePointAt s (int i))
     :cljs (.codePointAt s i)))

(defn- cp-advance-em
  [cp]
  (cond
    (or (= cp 9) (= cp 32)) 0.30
    (and (>= cp 0x0300) (<= cp 0x036f)) 0.0
    (or (and (>= cp 0x1100) (<= cp 0x115f))
        (and (>= cp 0x2e80) (<= cp 0xa4cf))
        (and (>= cp 0xac00) (<= cp 0xd7a3))
        (and (>= cp 0xf900) (<= cp 0xfaff))
        (and (>= cp 0xfe10) (<= cp 0xfe6f))
        (and (>= cp 0xff01) (<= cp 0xff60))
        (>= cp 0x1f300)) 1.00
    (<= cp 127) (let [ch (char cp)]
                  (cond
                    (contains? narrow-chars ch) 0.34
                    (contains? wide-chars ch) 0.80
                    (and (>= cp 65) (<= cp 90)) 0.66
                    (and (>= cp 48) (<= cp 57)) 0.56
                    :else 0.54))
    :else 0.62))

(defn measure-line-em
  "Returns estimated advance width in em units for a single line string."
  [s]
  (if-not (and (string? s) (seq s))
    0.0
    (let [n (count s)]
      (loop [i 0
             acc 0.0]
        (if (>= i n)
          acc
          (let [cp (code-point-at s i)
                step (if (> cp 0xffff) 2 1)]
            (recur (+ i step) (+ acc (cp-advance-em cp)))))))))

(defn measure-width
  "Estimates single-line pixel width for text at font-size (default 12.0).
   Handles nil, empty, ASCII, and non-ASCII/Unicode safely."
  ([text] (measure-width text 12.0))
  ([text font-size]
   (if (nil? text)
     0.0
     (let [fs (safe-pos-num font-size 12.0)
           s (str text)]
       (if (empty? s)
         0.0
         (safe-mul fs (measure-line-em s) max-metric-val))))))

(defn- split-long-word
  [word max-em]
  (let [n (count word)]
    (loop [i 0
           cur ""
           cur-w 0.0
           out []]
      (if (>= i n)
        (cond-> out (seq cur) (conj cur))
        (let [cp (code-point-at word i)
              step (if (> cp 0xffff) 2 1)
              ch-s (subs word i (+ i step))
              cw (cp-advance-em cp)]
          (if (and (seq cur) (> (+ cur-w cw) max-em))
            (recur (+ i step) ch-s cw (conj out cur))
            (recur (+ i step) (str cur ch-s) (+ cur-w cw) out)))))))

(defn- flush-long-word
  [lines w max-em]
  (let [parts (split-long-word w max-em)
        tail (peek parts)]
    {:lines (into lines (pop parts))
     :cur tail
     :cur-w (measure-line-em tail)}))

(defn- pack-word-step
  [{:keys [lines cur cur-w]} w max-em]
  (let [sp-w 0.30
        ww (measure-line-em w)]
    (cond
      (empty? cur)
      (if (> ww max-em)
        (flush-long-word lines w max-em)
        {:lines lines :cur w :cur-w ww})
      (<= (+ cur-w sp-w ww) max-em)
      {:lines lines :cur (str cur " " w) :cur-w (+ cur-w sp-w ww)}
      :else (flush-long-word (conj lines cur) w max-em))))

(defn- pack-words
  [words max-em]
  (reduce #(pack-word-step %1 %2 max-em)
          {:lines [] :cur "" :cur-w 0.0}
          words))

(defn- wrap-paragraph
  [line max-em]
  (let [trimmed (str/trim line)]
    (cond
      (empty? trimmed) [""]
      (<= (measure-line-em trimmed) max-em) [trimmed]
      :else (let [words (str/split trimmed #"\s+")
                  {:keys [lines cur]} (pack-words words max-em)]
              (cond-> lines (seq cur) (conj cur))))))

(defn wrap-text
  "Wraps text into a vector of lines fitting within max-width at font-size.
   Preserves explicit newlines and returns [\"\"] for nil/empty input."
  ([text max-width] (wrap-text text max-width 12.0))
  ([text max-width font-size]
   (if (nil? text)
     [""]
     (let [s (str text)]
       (if (empty? s)
         [""]
         (let [fs (safe-pos-num font-size 12.0)
               mw (safe-pos-num max-width (* fs 12.0))
               max-em (max 1.0 (/ mw fs))
               paras (str/split s #"\r?\n" -1)]
           (vec (mapcat #(wrap-paragraph % max-em) paras))))))))

(defn line-count
  "Returns the number of rendered lines for text (always >= 1)."
  ([text] (count (if (nil? text) [""] (str/split (str text) #"\r?\n" -1))))
  ([text max-width font-size]
   (count (wrap-text text max-width font-size))))

(defn- bbox-lines
  [text max-width fs]
  (if (and (p/finite? max-width) (pos? (double max-width)))
    (wrap-text text max-width fs)
    (if (nil? text) [""] (str/split (str text) #"\r?\n" -1))))

(defn text-bbox
  "Estimates {:width :height :lines :line-count :font-size :line-height}
   with finite positive dimensions for layout sizing."
  ([text] (text-bbox text {}))
  ([text {:keys [font-size line-height-ratio max-width pad-x pad-y]
          :or {font-size 12.0 line-height-ratio 1.32 pad-x 0.0 pad-y 0.0}}]
   (let [fs (safe-metric (safe-pos-num font-size 12.0) 12.0)
         lhr (safe-metric (safe-pos-num line-height-ratio 1.32) 1.32)
         lh (max 1.0 (safe-mul fs lhr max-metric-val))
         px (if (p/finite? pad-x) (safe-metric pad-x 0.0) 0.0)
         py (if (p/finite? pad-y) (safe-metric pad-y 0.0) 0.0)
         lines (bbox-lines text max-width fs)
         max-w (reduce max 0.0 (map #(measure-width % fs) lines))
         lc (max 1 (count lines))
         raw-w (+ max-w (safe-mul 2.0 px max-metric-val))
         raw-h (+ (safe-mul lc lh max-metric-val)
                  (safe-mul 2.0 py max-metric-val))]
     {:width (max 1.0 (safe-metric raw-w max-metric-val))
      :height (max lh (safe-metric raw-h max-metric-val))
      :lines lines :line-count lc :font-size fs :line-height lh})))

(defn unit-text-size
  "Converts estimated text bbox to normalized [w h] inside a canvas [cw ch]."
  ([text] (unit-text-size text {}))
  ([text {:keys [canvas-w canvas-h] :or {canvas-w 960.0 canvas-h 600.0}
          :as opts}]
   (let [cw (safe-pos-num canvas-w 960.0)
         ch (safe-pos-num canvas-h 600.0)
         {:keys [width height]} (text-bbox text opts)]
     [(max 0.002 (safe-div width cw 1.0))
      (max 0.002 (safe-div height ch 1.0))])))
