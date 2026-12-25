(ns discovery.stage-contract
  "Pure cross-platform (.cljc) stage backend contract and 2D orthographic
   camera fit-bounds math. Zero React, R3F, Three.js, or DOM imports."
  (:require [discovery.platform :as p]))

(def backend-specs
  "Data-driven registry of supported stage rendering backends."
  {:svg {:backend/id :svg
         :backend/label "2D SVG"
         :backend/dimension :2d
         :backend/kind :dom-svg}
   :r3f-2d {:backend/id :r3f-2d
            :backend/label "2D Ortho WebGL"
            :backend/dimension :2d
            :backend/kind :r3f-ortho}
   :r3f-3d {:backend/id :r3f-3d
            :backend/label "3D Persp WebGL"
            :backend/dimension :3d
            :backend/kind :r3f-persp}
   :cosmos-gl {:backend/id :cosmos-gl
               :backend/label "Cosmos GPU Graph"
               :backend/dimension :3d
               :backend/kind :cosmos}})

(def backend-ids
  "Set of all valid stage backend identifiers."
  (set (keys backend-specs)))

(defn resolve-backend
  "Resolves a lesson or options map to a canonical backend keyword.
   Defaults to :r3f-3d when absent or unrecognized."
  [lesson-or-opts]
  (let [candidates [(:lesson/stage-engine lesson-or-opts)
                    (:stage/engine lesson-or-opts)
                    (:engine lesson-or-opts)]]
    (or (some #(when (contains? backend-specs %) %) candidates)
        :r3f-3d)))

(defn backend-spec
  "Returns the descriptor map for a resolved lesson/options backend."
  [lesson-or-opts]
  (get backend-specs (resolve-backend lesson-or-opts)))

(defn- finite-or
  [v fallback]
  (if (p/finite? v) (double v) (double fallback)))

(defn- ortho-frustum
  [cx cy vw vh zoom]
  (let [hw (* 0.5 vw)
        hh (* 0.5 vh)]
    {:center [cx cy] :zoom zoom
     :left (- hw) :right hw :top hh :bottom (- hh)
     :width vw :height vh}))

(defn- safe-span
  [a b]
  (let [d (p/abs (- b a))]
    (if (< d 1e-6) 1.0 d)))

(defn fit-ortho-bounds
  "Computes orthographic frustum and zoom fitting bounds into viewport with
   pixel padding."
  [{:keys [min-x max-x min-y max-y]} {:keys [width height]} padding]
  (let [x0 (finite-or min-x 0.0) x1 (finite-or max-x 1.0)
        y0 (finite-or min-y 0.0) y1 (finite-or max-y 1.0)
        vw (max 1.0 (finite-or width 800.0))
        vh (max 1.0 (finite-or height 600.0))
        pad (max 0.0 (finite-or padding 0.0))
        raw-zoom (min (/ (max 1.0 (- vw (* 2.0 pad))) (safe-span x0 x1))
                      (/ (max 1.0 (- vh (* 2.0 pad))) (safe-span y0 y1)))
        zoom (min 1e4 (max 1e-6 raw-zoom))]
    (ortho-frustum (* 0.5 (+ x0 x1)) (* 0.5 (+ y0 y1)) vw vh zoom)))
