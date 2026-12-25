(ns discovery.render.svg-xml
  "Pure cross-platform (.cljc) XML escaping, injective DOM ID encoding,
   safe href sanitization, and SVG Hiccup-to-XML string serialization."
  (:require [clojure.string :as str]))

(defn- char-code-at
  [^String s i]
  #?(:clj (int (.charAt s (int i)))
     :cljs (.charCodeAt s i)))

(defn- xml-nonchar?
  [cp]
  (or (<= 0xfdd0 cp 0xfdef)
      (= (bit-and cp 0xfffe) 0xfffe)))

(defn- xml-invalid-unit?
  [c]
  (or (<= 0x0000 c 0x0008)
      (= c 0x000b) (= c 0x000c)
      (<= 0x000e c 0x001f)
      (xml-nonchar? c)))

(defn- surrogate-cp
  [hi lo]
  (+ 0x10000
     (bit-shift-left (- hi 0xd800) 10)
     (- lo 0xdc00)))

(defn- step-xml-char
  [^String s i n]
  (let [c (char-code-at s i)]
    (cond
      (and (<= 0xd800 c 0xdbff)
           (< (inc i) n)
           (<= 0xdc00 (char-code-at s (inc i)) 0xdfff))
      (let [cp (surrogate-cp c (char-code-at s (inc i)))]
        [(when-not (xml-nonchar? cp) (subs s i (+ i 2))) (+ i 2)])
      (or (<= 0xd800 c 0xdfff) (xml-invalid-unit? c))
      [nil (inc i)]
      :else [(subs s i (inc i)) (inc i)])))

(defn- strip-xml-illegal
  [^String s]
  (let [n (count s)]
    (loop [i 0
           out (transient [])]
      (if (>= i n)
        (apply str (persistent! out))
        (let [[chunk ni] (step-xml-char s i n)]
          (recur ni (if chunk (conj! out chunk) out)))))))

(defn escape-xml
  "Escapes XML special characters and strips invalid XML 1.0 chars."
  [s]
  (-> (str s)
      strip-xml-illegal
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")
      (str/replace "\"" "&quot;")
      (str/replace "'" "&apos;")))

(defn- hex-code
  [code]
  (let [digits "0123456789abcdef"]
    (loop [n (int code)
           acc ""]
      (if (zero? n)
        (if (empty? acc) "0" acc)
        (recur (unsigned-bit-shift-right n 4)
               (str (nth digits (bit-and n 15)) acc))))))

(defn- ascii-alnum?
  [code]
  (or (<= 48 code 57)
      (<= 65 code 90)
      (<= 97 code 122)))

(defn- encode-id-char
  [ch]
  (let [code #?(:clj (int ch)
                :cljs (.charCodeAt (str ch) 0))]
    (if (ascii-alnum? code)
      (str ch)
      (str "_" (hex-code code) "_"))))

(defn safe-dom-id
  "Encodes any value into a valid, punctuation-distinct SVG/DOM ID.
   Injective across nil, empty string, and distinct strings."
  [raw]
  (cond
    (nil? raw) "id-nil"
    (empty? (str raw)) "id-empty"
    :else (str "id-v-" (apply str (map encode-id-char (str raw))))))

(defn- nonchar-or-format?
  [cp]
  (or (<= 0xd800 cp 0xdfff)
      (xml-nonchar? cp)
      (<= 0xfff9 cp 0xfffb)
      (= cp 0x110bd) (= cp 0x110cd)
      (<= 0x13430 cp 0x1343f) (<= 0x1bca0 cp 0x1bca3)
      (<= 0x1d173 cp 0x1d17a) (>= cp 0xe0000)
      #?(:clj (= (Character/getType (int cp)) Character/FORMAT)
         :cljs false)))

(defn- forbidden-cp?
  [cp]
  (or (<= 0x0000 cp 0x001f)
      (<= 0x007f cp 0x00a0)
      (= cp 0x00ad) (= cp 0x034f)
      (<= 0x0600 cp 0x0605) (= cp 0x061c) (= cp 0x06dd) (= cp 0x070f)
      (<= 0x0890 cp 0x0891) (= cp 0x08e2)
      (<= 0x115f cp 0x1160) (= cp 0x1680)
      (<= 0x17b4 cp 0x17b5) (<= 0x180e cp 0x180f)
      (<= 0x2000 cp 0x200f) (<= 0x2028 cp 0x202f)
      (<= 0x205f cp 0x206f) (= cp 0x2236) (= cp 0x2800)
      (= cp 0x3000) (= cp 0x3164)
      (= cp 0xfe13) (= cp 0xfe55) (= cp 0xfeff)
      (= cp 0xff0f) (= cp 0xff1a) (= cp 0xff3c) (= cp 0xffa0)
      (nonchar-or-format? cp)))

(defn- code-point-at
  [^String s i]
  #?(:clj (.codePointAt s (int i))
     :cljs (.codePointAt s i)))

(defn- has-forbidden-href-char?
  [^String s]
  (let [len (count s)]
    (loop [i 0]
      (if (>= i len)
        false
        (let [cp (code-point-at s i)]
          (if (forbidden-cp? cp)
            true
            (recur (+ i (if (> cp 0xffff) 2 1)))))))))

(def ^:private data-img-b64-re
  #"^data:image/(?:png|jpeg|webp);base64,[a-z0-9+/=]+$")

(defn- allowed-href?
  [s]
  (let [low (str/lower-case s)]
    (cond
      (str/includes? s "\\") false
      (str/starts-with? s "//") false
      (re-matches #"^#\S+$" s) true
      (re-matches #"^https?://\S+$" low) true
      (re-matches data-img-b64-re low) true
      (and (not (str/includes? s ":")) (not (re-find #"\s" s))) true
      :else false)))

(defn safe-href
  "Sanitizes an SVG image href with a strict allowlist. Rejects non-strings,
   control/invisible/bidi/format chars, backslashes, protocol-relative URLs,
   and non-allowlisted URI schemes."
  [href]
  (if-not (string? href)
    ""
    (if (has-forbidden-href-char? href)
      ""
      (let [s (str/trim href)]
        (if (and (seq s) (allowed-href? s))
          s
          "")))))

(def ^:private valid-attr-name-re
  #"^[A-Za-z_:][A-Za-z0-9_.:-]*$")

(defn- attr-key-name
  [k]
  (cond
    (string? k) k
    (or (keyword? k) (symbol? k))
    (if-let [ns-s (namespace k)]
      (str ns-s ":" (name k))
      (name k))
    :else nil))

(defn format-attr
  "Formats a single [k v] attribute pair into an XML attribute string.
   Rejects attribute names not matching XML Name characters."
  [[k v]]
  (when (some? v)
    (when-let [kname (attr-key-name k)]
      (when (re-matches valid-attr-name-re kname)
        (str " " kname "=\"" (escape-xml v) "\"")))))

(defn format-attrs
  "Formats an attribute map into an XML attribute sequence."
  [attrs]
  (apply str (keep format-attr attrs)))

(defn split-hiccup
  "Splits a Hiccup vector into [tag-name attrs-map filtered-children]."
  [node]
  (if (empty? node)
    [nil {} []]
    (let [tag (name (first node))
          has-attrs? (map? (second node))
          attrs (if has-attrs? (second node) {})
          children (if has-attrs? (drop 2 node) (drop 1 node))]
      [tag attrs (remove nil? children)])))

(defn- push-vector-frame
  [rest-s out node]
  (let [[tag attrs children] (split-hiccup node)]
    (if-not tag
      [rest-s out]
      (let [attr-str (format-attrs attrs)]
        (if (empty? children)
          [rest-s (conj! out (str "<" tag attr-str "/>"))]
          [(-> rest-s
               (conj {::close (str "</" tag ">")})
               (into (reverse children)))
           (conj! out (str "<" tag attr-str ">"))])))))

(defn hiccup->svg-str
  "Iteratively serializes a pure SVG Hiccup tree into an escaped XML string."
  [root]
  (loop [stack [root]
         out (transient [])]
    (if (empty? stack)
      (apply str (persistent! out))
      (let [node (peek stack)
            rest-s (pop stack)]
        (cond
          (nil? node) (recur rest-s out)
          (and (map? node) (contains? node ::close))
          (recur rest-s (conj! out (::close node)))
          (string? node) (recur rest-s (conj! out (escape-xml node)))
          (number? node) (recur rest-s (conj! out (str node)))
          (seq? node) (recur (into rest-s (reverse node)) out)
          (vector? node)
          (let [[ns* out*] (push-vector-frame rest-s out node)]
            (recur ns* out*))
          :else (recur rest-s (conj! out (escape-xml node))))))))
