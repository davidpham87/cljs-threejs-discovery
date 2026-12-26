(ns discovery.sketchbook.catalog
  "Unified pure .cljc Sketchbook catalog joining all 20 IR blocks with
   3 structured test.check presets each, live property checks, and
   copyable usage snippets."
  (:require [discovery.blocks.catalog :as bcat]
            [discovery.ir :as ir]
            [discovery.sketchbook.datasets-diagrams :as ds-diag]
            [discovery.sketchbook.datasets-flows :as ds-flows]
            [discovery.sketchbook.datasets-hierarchies :as ds-hier]
            [discovery.sketchbook.datasets-stats :as ds-stats]
            [discovery.sketchbook.gen-helpers :as gh]))

(def presets-by-block
  "Merged map of :block/id -> vector of 3 preset maps for all 20 blocks."
  (merge ds-stats/presets-by-block
         ds-flows/presets-by-block
         ds-hier/presets-by-block
         ds-diag/presets-by-block))

(defn presets-for
  "Returns the preset vector for block-id."
  [block-id]
  (get presets-by-block block-id []))

(defn find-preset
  "Returns the preset map matching block-id and preset-id (or first preset)."
  [block-id preset-id]
  (let [ps (presets-for block-id)]
    (or (some #(when (= preset-id (:preset/id %)) %) ps)
        (first ps))))

(defn generate-dataset
  "Generates a deterministic structured dataset via test.check at seed."
  ([block-id preset-id seed] (generate-dataset block-id preset-id seed 20))
  ([block-id preset-id seed size]
   (if-let [preset (find-preset block-id preset-id)]
     (gh/generate-at-seed ((:preset/gen preset)) seed size)
     (:block/default-data (get bcat/by-id block-id)))))

(defn build-sketch-ir
  "Builds and returns the canonical Plot IR for block/preset/seed/opts."
  [block-id preset-id seed size opts]
  (let [data (generate-dataset block-id preset-id seed size)]
    (bcat/build-block block-id data (or opts {}))))

(defn run-block-check
  "Runs real clojure.test.check verifying generated datasets compile to
   valid canonical Plot IR for every trial."
  ([block-id preset-id seed] (run-block-check block-id preset-id seed 12))
  ([block-id preset-id seed trials]
   (if-let [preset (find-preset block-id preset-id)]
     (gh/check-dataset-prop
      ((:preset/gen preset))
      (fn [data]
        (let [plot-ir (bcat/build-block block-id data {})
              rep (ir/validate-ir plot-ir)]
          (and (:valid? rep) (pos? (:mark-count rep)))))
      trials
      seed)
     {:pass? false :num-tests 0 :seed (long seed)
      :fail "Missing preset"})))

(defn usage-snippet
  "Returns a concise copy-pasteable CLJC/CLJS snippet showing how to use
   block-id across both SVG and 2D/3D WebGL targets."
  [block-id preset-id seed engine]
  (let [bname (name block-id)
        pname (name (or preset-id :default))
        eng (or engine :r3f-2d)]
    (str "(require '[discovery.blocks.catalog :as bcat]\n"
         "         '[discovery.sketchbook.catalog :as sketch]\n"
         "         '[discovery.render.svg :as svg]\n"
         "         '[discovery.render.r3f-ir :as r3f-ir])\n\n"
         ";; 1. Generate structured data via test.check\n"
         "(def data (sketch/generate-dataset :" bname " :" pname " " seed "))\n\n"
         ";; 2. Compile canonical .cljc Plot IR\n"
         "(def plot-ir (bcat/build-block :" bname " data {}))\n\n"
         ";; 3. Render the SAME IR to SVG or 2D/3D WebGL\n"
         (if (= eng :svg)
           "(svg/render-ir plot-ir {:width 800 :height 500 :y-flip? true})"
           (str "(r3f-ir/render-ir-scene plot-ir {:engine :" (name eng) "})")))))
