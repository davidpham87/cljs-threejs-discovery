(ns discovery.lessons.data.l01-stage
  "Pure ClojureScript data specification for Lesson 1: The Minimal Stage.
   Zero Three.js, React, Reagent, r3f, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:stage/shape :octahedron
   :stage/size 1.2
   :stage/wireframe? false
   :stage/show-axes? true
   :stage/color "#ff7a59"
   :stage/fov 45
   :stage/light-mode :studio})

(def valid-light-modes
  #{:studio :ambient-only :lights-off :rim-only})

(def shape-geometries
  {:box {:geometry/type :boxGeometry
         :geometry/args [1.3 1.3 1.3]}
   :octahedron {:geometry/type :octahedronGeometry
                :geometry/args [1.0 0]}
   :dodecahedron {:geometry/type :dodecahedronGeometry
                  :geometry/args [0.95 0]}
   :torus-knot {:geometry/type :torusKnotGeometry
                :geometry/args [0.72 0.24 128 24]}})

(def ^:private lights-by-mode
  {:studio [{:light/kind :ambient
             :light/intensity 0.65
             :light/color "#e2e8f0"}
            {:light/kind :directional
             :light/position [4.5 6.5 4.0]
             :light/intensity 1.6
             :light/color "#fff7ed"}
            {:light/kind :directional
             :light/position [-4.0 2.5 -3.5]
             :light/intensity 0.5
             :light/color "#93c5fd"}]
   :ambient-only [{:light/kind :ambient
                   :light/intensity 1.35
                   :light/color "#f1f5f9"}]
   :rim-only [{:light/kind :directional
               :light/position [-3.2 2.4 -5.2]
               :light/intensity 2.8
               :light/color "#bae6fd"}]
   :lights-off []})

(def ^:private physical-decay-lights
  [{:light/kind :ambient
    :light/intensity 0.14
    :light/color "#e2e8f0"}
   {:light/kind :point
    :light/position [-4.2 3.0 -4.2]
    :light/intensity 2.4
    :light/decay 0
    :light/color "#38bdf8"
    :light/marker? true}
   {:light/kind :point
    :light/position [4.2 3.0 4.2]
    :light/intensity 2.4
    :light/decay 2
    :light/color "#f59e0b"
    :light/marker? true}])

(defn- normalize-params
  [params]
  (let [{:stage/keys [shape size wireframe? show-axes?
                      color fov light-mode]} (merge defaults params)]
    {:stage/shape (if (contains? shape-geometries shape) shape :octahedron)
     :stage/size (m/clamp (double (or size (:stage/size defaults))) 0.2 4.0)
     :stage/wireframe? (boolean wireframe?)
     :stage/show-axes? (boolean show-axes?)
     :stage/color (or color (:stage/color defaults))
     :stage/fov (m/clamp (double (or fov (:stage/fov defaults))) 25.0 85.0)
     :stage/light-mode (if (contains? valid-light-modes light-mode)
                         light-mode
                         :studio)}))

(defn- subject-spec
  [shape size]
  (let [geom (get shape-geometries shape)
        center-y (max 0.4 (- (* 1.05 size) 0.9))]
    {:subject/geometry (:geometry/type geom)
     :subject/geometry-args (:geometry/args geom)
     :subject/position [0.0 center-y 0.0]
     :subject/rotation [0.25 0.55 0.0]
     :subject/scale [size size size]}))

(defn scene-spec
  "Returns a pure, inspectable EDN map for Lesson 1's minimal 3D stage."
  [params]
  (let [{:stage/keys [shape size show-axes? light-mode]
         :as clean} (normalize-params params)
        lights (if (= (:lesson/solution params) :l01-ex3-physical-decay)
                 physical-decay-lights
                 (get lights-by-mode light-mode))]
    (assoc clean
           :stage/subject (subject-spec shape size)
           :stage/grid {:grid/args [10 10 "#475569" "#334155"]
                        :grid/position [0.0 -1.0 0.0]}
           :stage/axes (when show-axes?
                         {:axes/size 2.4
                          :axes/position [0.0 0.0 0.0]})
           :stage/lights lights)))
