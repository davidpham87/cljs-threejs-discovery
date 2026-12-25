(ns discovery.platform
  "Pure cross-platform (.cljc) math constants, numeric shims, parsing, and
   fixed-decimal formatting. Zero external dependencies."
  (:refer-clojure :exclude [abs])
  #?(:clj (:import [java.util Locale])))

(def pi #?(:clj Math/PI :cljs js/Math.PI))
(def two-pi (* 2.0 pi))
(def half-pi (* 0.5 pi))
(def quarter-pi (* 0.25 pi))
(def sqrt2 #?(:clj (Math/sqrt 2.0) :cljs js/Math.SQRT2))

(defn abs
  "Absolute value of x as a floating-point number."
  [x]
  #?(:clj (Math/abs (double x))
     :cljs (js/Math.abs (double x))))

(defn sqrt
  "Square root of x."
  [x]
  #?(:clj (Math/sqrt (double x))
     :cljs (js/Math.sqrt (double x))))

(defn cbrt
  "Cube root of x."
  [x]
  #?(:clj (Math/cbrt (double x))
     :cljs (js/Math.cbrt (double x))))

(defn pow
  "Raises base to exponent."
  [base exp-val]
  #?(:clj (Math/pow (double base) (double exp-val))
     :cljs (js/Math.pow (double base) (double exp-val))))

(defn exp
  "Natural exponential e^x."
  [x]
  #?(:clj (Math/exp (double x))
     :cljs (js/Math.exp (double x))))

(defn log
  "Natural logarithm ln(x)."
  [x]
  #?(:clj (Math/log (double x))
     :cljs (js/Math.log (double x))))

(defn log10
  "Base-10 logarithm of x."
  [x]
  #?(:clj (Math/log10 (double x))
     :cljs (js/Math.log10 (double x))))

(defn sin
  "Sine of angle in radians."
  [x]
  #?(:clj (Math/sin (double x))
     :cljs (js/Math.sin (double x))))

(defn cos
  "Cosine of angle in radians."
  [x]
  #?(:clj (Math/cos (double x))
     :cljs (js/Math.cos (double x))))

(defn tan
  "Tangent of angle in radians."
  [x]
  #?(:clj (Math/tan (double x))
     :cljs (js/Math.tan (double x))))

(defn asin
  "Inverse sine returning radians."
  [x]
  #?(:clj (Math/asin (double x))
     :cljs (js/Math.asin (double x))))

(defn acos
  "Inverse cosine returning radians."
  [x]
  #?(:clj (Math/acos (double x))
     :cljs (js/Math.acos (double x))))

(defn atan2
  "Two-argument arctangent atan2(y, x) in radians."
  [y x]
  #?(:clj (Math/atan2 (double y) (double x))
     :cljs (js/Math.atan2 (double y) (double x))))

(defn floor
  "Largest integer value <= x."
  [x]
  #?(:clj (Math/floor (double x))
     :cljs (js/Math.floor (double x))))

(defn ceil
  "Smallest integer value >= x."
  [x]
  #?(:clj (Math/ceil (double x))
     :cljs (js/Math.ceil (double x))))

(defn finite?
  "Returns true when x is a finite number (not NaN or Infinity)."
  [x]
  (and (number? x)
       #?(:clj (Double/isFinite (double x))
          :cljs (js/Number.isFinite (double x)))))

(defn nan?
  "Returns true when x is NaN."
  [x]
  (and (number? x)
       #?(:clj (Double/isNaN (double x))
          :cljs (js/Number.isNaN (double x)))))

(defn round
  "Nearest integer to x; preserves non-finite values and normalizes -0 to 0."
  [x]
  (cond
    (not (number? x)) ##NaN
    (not (finite? x)) (double x)
    :else (let [r #?(:clj (Math/round (double x))
                     :cljs (js/Math.round (double x)))]
            (if (zero? r) 0 r))))

(def ^:private radix-lower "0123456789abcdefghijklmnopqrstuvwxyz")
(def ^:private radix-upper "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ")
(def ^:private float-pattern
  #"[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?")

(defn- valid-int-str?
  [s radix]
  (when (and (string? s) (integer? radix) (<= 2 radix 36))
    (let [r (int radix)
          lo (subs radix-lower 0 r)
          hi (subs radix-upper 0 r)
          pat (re-pattern (str "[+-]?[" lo hi "]+"))]
      (boolean (re-matches pat s)))))

(defn parse-int-radix
  "Parses strict full-string integer s in radix [2..36] into 32-bit int."
  [s radix]
  (when (valid-int-str? s radix)
    #?(:clj (try
              (Integer/parseInt s (int radix))
              (catch NumberFormatException _ nil))
       :cljs (let [v (js/parseInt s (int radix))]
               (when (and (js/Number.isSafeInteger v)
                          (<= -2147483648 v 2147483647))
                 v)))))

(defn parse-float
  "Parses strict full-string finite float s, returning nil on failure."
  [s]
  (when (and (string? s) (re-matches float-pattern s))
    #?(:clj (try
              (let [v (Double/parseDouble s)]
                (when (Double/isFinite v) v))
              (catch NumberFormatException _ nil))
       :cljs (let [v (js/parseFloat s)]
               (when (js/Number.isFinite v) v)))))

(defn format-num
  "Formats numeric value x with fixed decimals clamped to [0..100]."
  ([x] (format-num x 1))
  ([x decimals]
   (cond
     (nan? x) "NaN"
     (not (number? x)) "NaN"
     (not (finite? x)) (if (neg? (double x)) "-Infinity" "Infinity")
     :else (let [d (if (finite? decimals)
                     (int (max 0 (min 100 decimals)))
                     1)
                 raw (double x)
                 v (if (zero? raw) 0.0 raw)]
             #?(:clj (String/format Locale/US (str "%." d "f")
                                    (object-array [v]))
                :cljs (.toFixed v d))))))

(defn max-val
  "Returns the maximum numeric value across arguments (NaN-commutative)."
  ([a b] (cond
           (or (nan? a) (nan? b)) ##NaN
           (> (double a) (double b)) a
           :else b))
  ([a b & more] (reduce max-val (max-val a b) more)))

(defn min-val
  "Returns the minimum numeric value across arguments (NaN-commutative)."
  ([a b] (cond
           (or (nan? a) (nan? b)) ##NaN
           (< (double a) (double b)) a
           :else b))
  ([a b & more] (reduce min-val (min-val a b) more)))
