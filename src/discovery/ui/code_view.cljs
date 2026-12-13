(ns discovery.ui.code-view
  "Reagent component rendering syntax-colored ClojureScript, EDN, and GLSL code
   blocks from pure discovery.syntax tokens."
  (:require [discovery.syntax :as syntax]))

(defn- token->hiccup
  [idx {:tok/keys [kind text]}]
  (if (= kind :plain)
    text
    ^{:key idx}
    [:span {:class (str "tok-" (name kind))} text]))

(defn highlighted-code
  "Returns a realized [:code ...] Hiccup element with colored token spans."
  [text]
  (into [:code]
        (map-indexed token->hiccup (syntax/tokenize (or text "")))))

(defn code-pre
  "Renders an accessible preformatted region with syntax-colored tokens."
  [{:keys [class aria-label text]}]
  [:pre {:class class
         :tab-index 0
         :role "region"
         :aria-label aria-label}
   (highlighted-code text)])
