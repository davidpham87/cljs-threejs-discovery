(ns discovery.hiccup
  "Pure ClojureScript kebab-case Hiccup-to-R3F tag normalizer.
   Translates Three.js scene tags like :box-geometry into :boxGeometry
   while leaving Reagent HTML/component tags and prop maps untouched."
  (:require [clojure.string :as str]))

(def ^:private r3f-tag-suffixes
  #{"-geometry" "-material" "-light" "-helper" "-mesh" "-camera"})

(def ^:private r3f-extra-tags
  #{:instanced-mesh :orbit-controls
    :line-segments :buffer-geometry :line-basic-material})

(defn kebab->camel-str
  "Converts a kebab-case string into camelCase
   (e.g. \"box-geometry\" -> \"boxGeometry\")."
  [s]
  (let [[head & tail] (str/split (str s) #"-")]
    (apply str head
           (map (fn [part]
                  (if (seq part)
                    (str (str/upper-case (subs part 0 1)) (subs part 1))
                    ""))
                tail))))

(defn r3f-tag?
  "Returns true when k is a kebab-case R3F/Three.js element keyword."
  [k]
  (when (and (keyword? k) (nil? (namespace k)))
    (let [n (name k)]
      (boolean
       (and (str/includes? n "-")
            (not (str/includes? n "."))
            (not (str/includes? n "#"))
            (or (contains? r3f-extra-tags k)
                (some #(str/ends-with? n %) r3f-tag-suffixes)))))))

(defn normalize-r3f-tag
  "Converts kebab-case R3F keywords to camelCase; other tags pass through."
  [tag]
  (if (r3f-tag? tag)
    (keyword (kebab->camel-str (name tag)))
    tag))

(declare normalize-r3f-tree)

(defn- normalize-r3f-vec
  [form]
  (let [tag (normalize-r3f-tag (first form))
        props? (map? (second form))
        children-idx (if props? 2 1)
        children (map normalize-r3f-tree (subvec form children-idx))
        head (if props? [tag (second form)] [tag])]
    (with-meta (into head children) (meta form))))

(defn normalize-r3f-tree
  "Recursively normalizes kebab-case R3F element tags in a Hiccup tree while
   preserving vector metadata, prop maps, HTML tags, and vector coordinates."
  [form]
  (cond
    (and (vector? form) (seq form)) (normalize-r3f-vec form)
    (seq? form) (doall (map normalize-r3f-tree form))
    :else form))

(def compile-scene
  "Alias for normalize-r3f-tree."
  normalize-r3f-tree)
