(ns discovery.lessons.scenes.l01-stage
  "R3F scene renderer for Lesson 1: The Minimal Stage."
  (:require [discovery.lessons.data.l01-stage :as data]))

(defn- render-point-light
  [idx {:light/keys [position intensity decay color marker?]}]
  ^{:key (str "light-" idx)}
  [:group
   [:pointLight {:position position
                 :intensity intensity
                 :decay (if (some? decay) decay 0)
                 :color color}]
   (when marker?
     [:mesh {:position position}
      [:sphereGeometry {:args [0.16 16 16]}]
      [:meshBasicMaterial {:color color}]])])

(defn- render-light
  [idx {:light/keys [kind intensity color position] :as light}]
  (case kind
    :ambient
    ^{:key (str "light-" idx)}
    [:ambientLight {:intensity intensity :color color}]

    :directional
    ^{:key (str "light-" idx)}
    [:directionalLight {:position position
                        :intensity intensity
                        :color color}]

    :point
    (render-point-light idx light)

    nil))

(defn- render-subject
  [shape wireframe? color subject]
  (let [{:subject/keys [geometry geometry-args
                        position rotation scale]} subject]
    ^{:key "subject"}
    [:mesh {:position position
            :rotation rotation
            :scale scale
            :cast-shadow true
            :receive-shadow true}
     ^{:key (name shape)}
     [geometry {:args geometry-args}]
     [:meshStandardMaterial {:color color
                             :roughness 0.35
                             :metalness 0.25
                             :wireframe wireframe?}]]))

(defn- render-helper-grid
  [grid]
  ^{:key "grid"}
  [:gridHelper {:args (:grid/args grid)
                :position (:grid/position grid)}])

(defn- render-helper-axes
  [axes]
  ^{:key "axes"}
  [:axesHelper {:args [(:axes/size axes)]
                :position (:axes/position axes)}])

(defn scene
  "Renders Lesson 1's central polyhedron over a grid and optional axes."
  [{:keys [params]}]
  (let [spec (data/scene-spec params)
        {:stage/keys [shape wireframe? color subject grid axes lights]} spec
        children (cond-> (into [] (keep-indexed render-light) lights)
                   true (conj (render-subject shape wireframe? color subject))
                   true (conj (render-helper-grid grid))
                   axes (conj (render-helper-axes axes)))]
    (into [:group] children)))
