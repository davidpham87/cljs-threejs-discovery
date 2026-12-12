(ns discovery.lessons.scenes.l06-data-artefact
  "Lesson 6 R3F scene: Pure data-to-Hiccup interpreter (render-part) mapping
   immutable EDN tower part maps into Three.js meshes without imperative loops."
  (:require ["react" :as react]
            ["@react-three/fiber" :as r3f-lib]
            [discovery.lessons.data.l06-data-artefact :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn part->geometry
  "Translates a pure :part/* map into its R3F geometry Hiccup node."
  [{:part/keys [kind size]}]
  (case kind
    :slab   [:cylinderGeometry {:args size}]
    :column [:boxGeometry {:args size}]
    :fin    [:boxGeometry {:args size}]
    :crown  [:torusGeometry {:args size}]))

(defn- part-emissive
  [kind color invariant-active?]
  (cond
    (= kind :crown) [color 0.3]
    (and invariant-active? (= kind :slab)) ["#10b981" 0.38]
    :else ["#000000" 0.0]))

(defn render-part
  "Pure interpreter mapping one {:part/* ...} value into a keyed R3F mesh."
  ([part] (render-part part false))
  ([{:part/keys [id kind position rotation color roughness metalness] :as part}
    invariant-active?]
   (let [[emissive em-int] (part-emissive kind color invariant-active?)]
     ^{:key id}
     [:mesh {:position position :rotation rotation
             :cast-shadow true :receive-shadow true}
      (part->geometry part)
      [:meshStandardMaterial {:color color :roughness roughness
                              :metalness metalness :emissive emissive
                              :emissive-intensity em-int}]])))

(defn- tower-turntable
  [{:keys [paused? parts invariant-active?]}]
  (let [group-ref (react/useRef nil)
        elapsed-ref (react/useRef 0.0)]
    (r3f-lib/useFrame
     (fn [_state delta]
       (when (and (not paused?) (.-current group-ref))
         (let [dt (m/clamp delta 0.0 0.05)
               t (+ (.-current elapsed-ref) dt)]
           (set! (.-current elapsed-ref) t)
           (r3f/set-rotation! (.-current group-ref) 0.0 (* 0.18 t) 0.0))))
     0)
    (into [:group {:ref group-ref}]
          (mapv #(render-part % invariant-active?) parts))))

(defn- stage-lights
  []
  [:group
   [:ambientLight {:intensity 0.5}]
   [:directionalLight {:position [8 13 6]
                       :intensity 1.9
                       :cast-shadow true
                       "shadow-mapSize-width" 1024
                       "shadow-mapSize-height" 1024
                       "shadow-bias" -0.0005
                       "shadow-camera-left" -6
                       "shadow-camera-right" 6
                       "shadow-camera-top" 11
                       "shadow-camera-bottom" -4}]
   [:pointLight {:position [-5 6 -4]
                 :intensity 1.2
                 :decay 0
                 :color "#38bdf8"}]])

(defn- stage-floor
  []
  [:group
   [:mesh {:rotation [(- m/half-pi) 0 0]
           :position [0 -0.005 0]
           :receive-shadow true}
    [:circleGeometry {:args [6.5 48]}]
    [:meshStandardMaterial {:color "#1e293b"
                            :roughness 0.85
                            :metalness 0.12}]]
   [:gridHelper {:args [14 14 "#334155" "#1e293b"]
                 :position [0 0 0]}]])

(defn scene
  [{:keys [params paused?]}]
  (let [{:tower/keys [parts invariant-check]} (data/scene-spec params)
        inv-active? (boolean (:invariant/slabs-strictly-ascending?
                              invariant-check))]
    [:group
     (stage-lights)
     (stage-floor)
     [:f> tower-turntable {:paused? paused?
                           :parts parts
                           :invariant-active? inv-active?}]]))
