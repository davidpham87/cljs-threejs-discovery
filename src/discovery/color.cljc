(ns discovery.color
  "Pure cross-platform (.cljc) color conversions, perceptual ramps, and
   categorical palettes. Zero DOM, CSS, or Three.js dependencies."
  (:require [discovery.platform :as p]))

(def ^:private fallback-rgb [0.58 0.64 0.72])

(def category10
  "Standard 10-color qualitative palette (hex strings)."
  ["#1f77b4" "#ff7f0e" "#2ca02c" "#d62728" "#9467bd"
   "#8c564b" "#e377c2" "#7f7f7f" "#bcbd22" "#17becf"])

(def ^:private viridis-stops
  [[0.267 0.005 0.329] [0.283 0.141 0.458] [0.254 0.265 0.530]
   [0.207 0.372 0.553] [0.164 0.471 0.558] [0.128 0.567 0.551]
   [0.135 0.659 0.518] [0.267 0.749 0.441] [0.478 0.821 0.318]
   [0.741 0.873 0.150] [0.993 0.906 0.144]])

(def ^:private plasma-stops
  [[0.050 0.030 0.528] [0.255 0.014 0.615] [0.417 0.001 0.658]
   [0.562 0.052 0.641] [0.693 0.165 0.565] [0.798 0.280 0.470]
   [0.881 0.393 0.383] [0.949 0.518 0.296] [0.988 0.652 0.211]
   [0.988 0.809 0.145] [0.940 0.975 0.131]])

(def ^:private turbo-stops
  [[0.190 0.072 0.232] [0.275 0.268 0.666] [0.244 0.461 0.922]
   [0.118 0.651 0.935] [0.105 0.821 0.752] [0.326 0.932 0.493]
   [0.644 0.987 0.235] [0.896 0.871 0.156] [0.995 0.612 0.167]
   [0.889 0.293 0.048] [0.480 0.016 0.011]])

(def ^:private rd-bu-stops
  [[0.404 0.000 0.122] [0.698 0.094 0.169] [0.839 0.376 0.302]
   [0.957 0.647 0.510] [0.992 0.859 0.780] [0.969 0.969 0.969]
   [0.820 0.898 0.941] [0.573 0.773 0.871] [0.263 0.576 0.765]
   [0.129 0.400 0.675] [0.020 0.188 0.380]])

(defn clamp01
  "Clamps numeric value x into inclusive [0.0, 1.0]; non-finite -> 0.0."
  [x]
  (if-not (p/finite? x)
    0.0
    (let [v (double x)]
      (cond
        (< v 0.0) 0.0
        (> v 1.0) 1.0
        :else v))))

(def ^:private hex-pattern #"^#?([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")

(defn- expand-hex-digits
  [raw]
  (when (string? raw)
    (when-let [[_ digits] (re-matches hex-pattern raw)]
      (if (= 3 (count digits))
        (apply str (interleave digits digits))
        digits))))

(defn hex->rgb
  "Converts '#rrggbb' or '#rgb' hex string to unit [r g b] floats."
  [hex]
  (if-let [s (expand-hex-digits hex)]
    (let [r (p/parse-int-radix (subs s 0 2) 16)
          g (p/parse-int-radix (subs s 2 4) 16)
          b (p/parse-int-radix (subs s 4 6) 16)]
      (if (and r g b)
        [(/ (double r) 255.0) (/ (double g) 255.0) (/ (double b) 255.0)]
        fallback-rgb))
    fallback-rgb))

(defn hex->rgba-unit
  "Converts hex color and alpha [0..1] to normalized [r g b a]."
  [hex alpha]
  (let [[r g b] (hex->rgb hex)
        a (clamp01 (or alpha 1.0))]
    [r g b a]))

(defn- byte->hex2
  [unit-val]
  (let [n (int (p/round (* 255.0 (clamp01 unit-val))))
        digits "0123456789abcdef"]
    (str (nth digits (quot n 16))
         (nth digits (mod n 16)))))

(defn rgb->hex
  "Converts unit [r g b] floats in [0..1] to lowercase '#rrggbb'."
  [[r g b]]
  (str "#" (byte->hex2 r) (byte->hex2 g) (byte->hex2 b)))

(defn- hue->channel
  [p q t]
  (let [t' (mod t 1.0)]
    (cond
      (< t' (/ 1.0 6.0)) (+ p (* (- q p) 6.0 t'))
      (< t' 0.5) q
      (< t' (/ 2.0 3.0)) (+ p (* (- q p) (- (/ 2.0 3.0) t') 6.0))
      :else p)))

(defn hsl->rgb
  "Converts HSL floats (h, s, l in [0..1]) to unit [r g b] floats."
  [h s l]
  (let [h' (if (p/finite? h) (mod (double h) 1.0) 0.0)
        s' (clamp01 s)
        l' (clamp01 l)]
    (if (zero? s')
      [l' l' l']
      (let [q (if (< l' 0.5)
                (* l' (+ 1.0 s'))
                (- (+ l' s') (* l' s')))
            p (- (* 2.0 l') q)]
        [(hue->channel p q (+ h' (/ 1.0 3.0)))
         (hue->channel p q h')
         (hue->channel p q (- h' (/ 1.0 3.0)))]))))

(defn lerp-rgb
  "Linearly interpolates two unit [r g b] triples at fraction t."
  [[r0 g0 b0] [r1 g1 b1] t]
  (let [u (clamp01 t)]
    [(+ (double r0) (* u (- (double r1) (double r0))))
     (+ (double g0) (* u (- (double g1) (double g0))))
     (+ (double b0) (* u (- (double b1) (double b0))))]))

(defn lerp-hex
  "Linearly interpolates two hex color strings at fraction t."
  [hex0 hex1 t]
  (rgb->hex (lerp-rgb (hex->rgb hex0) (hex->rgb hex1) t)))

(defn- sample-stops
  [stops t]
  (let [u (clamp01 t)
        n (dec (count stops))
        pos (* u n)
        lo (int (p/floor pos))
        hi (min n (inc lo))]
    (lerp-rgb (nth stops lo) (nth stops hi) (- pos lo))))

(defn viridis
  "Samples perceptually uniform Viridis ramp at t in [0..1] -> [r g b]."
  [t]
  (sample-stops viridis-stops t))

(defn plasma
  "Samples perceptually uniform Plasma ramp at t in [0..1] -> [r g b]."
  [t]
  (sample-stops plasma-stops t))

(defn turbo
  "Samples smooth full-spectrum Turbo ramp at t in [0..1] -> [r g b]."
  [t]
  (sample-stops turbo-stops t))

(defn rd-bu
  "Samples diverging Red-Blue ramp at t in [0..1] -> [r g b]."
  [t]
  (sample-stops rd-bu-stops t))

(defn category-color
  "Returns a hex color from category10 by numeric index (wraps mod 10)."
  [idx]
  (let [n (count category10)
        v (if (p/finite? idx) (mod (double idx) (double n)) 0.0)
        i (min (dec n) (max 0 (int (p/floor v))))]
    (nth category10 i)))

(defmulti sample-ramp
  "Open multimethod sampling named color ramps into unit [r g b] floats."
  (fn [ramp-id _t] ramp-id))

(defmethod sample-ramp :viridis [_ t] (viridis t))
(defmethod sample-ramp :turbo [_ t] (turbo t))
(defmethod sample-ramp :plasma [_ t] (plasma t))
(defmethod sample-ramp :rd-bu [_ t] (rd-bu t))
(defmethod sample-ramp :rdbu [_ t] (rd-bu t))
(defmethod sample-ramp :category10 [_ t]
  (let [n (count category10)
        idx (min (dec n) (int (p/floor (* (clamp01 t) n))))]
    (hex->rgb (nth category10 idx))))
(defmethod sample-ramp :default [_ t] (viridis t))
