(ns discovery.lessons.scenes.l03-motion
  "R3F scene renderer for Lesson 3: Time & Motion.
   Accumulates simulation time in useRef and updates pivot rotations directly via
   r3f/set-rotation! with zero per-frame allocations and zero setState inside useFrame."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            [discovery.lessons.data.l03-motion :as data]
            [discovery.r3f :as r3f]))

(defn- pendulum-wave
  [{:keys [spec paused?]}]
  (let [^js pivot-refs (react/useRef #js [])
        ^js elapsed-ref (react/useRef 0.0)
        {:wave/keys [count speed amplitude phase-step rod-length pivot-y bar-width pendulums]} spec
        half-bar (* 0.5 (- bar-width 0.35))
        pillar-height (+ pivot-y 1.25)
        pillar-center-y (* 0.5 (- pivot-y 1.25))
        ref-callbacks (react/useMemo
                       (fn []
                         (mapv (fn [idx]
                                 (fn [el]
                                   (aset (.-current pivot-refs) idx el)))
                               (range count)))
                       #js [count])]
    (r3f-lib/useFrame
     (fn [_state delta]
       (let [t (if paused?
                 (.-current elapsed-ref)
                 (let [next-t (+ (.-current elapsed-ref) (min delta 0.05))]
                   (set! (.-current elapsed-ref) next-t)
                   next-t))]
         (dotimes [idx count]
           (when-let [pivot (aget (.-current pivot-refs) idx)]
             (r3f/set-rotation!
              pivot
              (data/pendulum-angle idx t speed amplitude phase-step)
              0.0
              0.0))))))
    [:group
     [:ambientLight {:intensity 0.65 :color "#e2e8f0"}]
     [:directionalLight {:position [5.0 7.0 5.5]
                         :intensity 1.5
                         :color "#fff7ed"}]
     [:directionalLight {:position [-4.5 3.0 -4.0]
                         :intensity 0.55
                         :color "#93c5fd"}]
     ;; Overhead anchor bar & support stanchions
     [:mesh {:position [0.0 pivot-y 0.0]}
      [:boxGeometry {:args [bar-width 0.12 0.18]}]
      [:meshStandardMaterial {:color "#475569" :metalness 0.65 :roughness 0.35}]]
     [:mesh {:position [(- half-bar) pillar-center-y 0.0]}
      [:cylinderGeometry {:args [0.055 0.07 pillar-height 12]}]
      [:meshStandardMaterial {:color "#334155" :metalness 0.6 :roughness 0.4}]]
     [:mesh {:position [half-bar pillar-center-y 0.0]}
      [:cylinderGeometry {:args [0.055 0.07 pillar-height 12]}]
      [:meshStandardMaterial {:color "#334155" :metalness 0.6 :roughness 0.4}]]
     ;; Reference floor grid
     [:gridHelper {:args [12 12 "#334155" "#1e293b"]
                   :position [0.0 -1.25 0.0]}]
     ;; Pendulum array (pivot rotation driven imperatively by useFrame)
     (into [:group]
           (mapv (fn [idx]
                   (let [{:pose/keys [x y hex]} (nth pendulums idx)
                         cb (nth ref-callbacks idx)]
                     ^{:key idx}
                     [:group {:position [x y 0.0]
                              :ref cb}
                      [:mesh
                       [:sphereGeometry {:args [0.055 12 12]}]
                       [:meshStandardMaterial {:color "#94a3b8"
                                               :metalness 0.7
                                               :roughness 0.3}]]
                      [:mesh {:position [0.0 (* -0.5 rod-length) 0.0]}
                       [:cylinderGeometry {:args [0.02 0.02 rod-length 8]}]
                       [:meshStandardMaterial {:color "#cbd5e1"
                                               :metalness 0.75
                                               :roughness 0.25}]]
                      [:mesh {:position [0.0 (- rod-length) 0.0]}
                       [:sphereGeometry {:args [0.18 24 24]}]
                       [:meshStandardMaterial {:color hex
                                               :roughness 0.24
                                               :metalness 0.42
                                               :emissive hex
                                               :emissive-intensity 0.2}]]]))
                 (range count)))]))

(defn scene
  "Renders the Lesson 3 harmonic pendulum wave."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)]
    [:group
     [:f> pendulum-wave {:spec spec :paused? (boolean paused?)}]]))
