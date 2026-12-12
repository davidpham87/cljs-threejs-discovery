(ns discovery.lessons.scenes.l02-hierarchy
  "R3F scene renderer for Lesson 2: Transforms & Scene Graph Hierarchy."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            [discovery.lessons.data.l02-hierarchy :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- orrery-rig
  [{:keys [spec paused?]}]
  (let [^js sun-ref (react/useRef nil)
        ^js planet-orbit-ref (react/useRef nil)
        ^js planet-spin-ref (react/useRef nil)
        ^js moon-orbit-ref (react/useRef nil)
        ^js phase-ref (react/useRef 0.0)
        {:orrery/keys [orbit-speed planet-distance axial-tilt-rad show-orbits? sun planet moon]} spec
        {:sun/keys [radius color emissive emissive-intensity light-intensity light-color]} sun
        {:planet/keys [ring-radius ring-tube ring-color]} planet
        {:moon/keys [distance]} moon]
    (r3f-lib/useFrame
     (fn [_state delta]
       (when-not paused?
         (let [dt (min delta 0.05)
               phase (+ (.-current phase-ref) (* dt orbit-speed))]
           (set! (.-current phase-ref) phase)
           (when-let [sun-obj (.-current sun-ref)]
             (r3f/set-rotation! sun-obj 0.0 (* 0.2 phase) 0.0))
           (when-let [po (.-current planet-orbit-ref)]
             (r3f/set-rotation! po 0.0 (data/planet-orbit-angle phase 1.0) 0.0))
           (when-let [ps (.-current planet-spin-ref)]
             (r3f/set-rotation! ps 0.0 (data/planet-spin-angle phase 1.0) 0.0))
           (when-let [mo (.-current moon-orbit-ref)]
             (r3f/set-rotation! mo 0.0 (data/moon-orbit-angle phase 1.0) 0.0))))))
    [:group
     [:ambientLight {:intensity 0.35 :color "#94a3b8"}]
     [:pointLight {:position [0.0 0.0 0.0]
                   :intensity light-intensity
                   :color light-color
                   :decay 0}]
     ;; Central Sun
     [:mesh {:ref sun-ref}
      [:sphereGeometry {:args [radius 32 32]}]
      [:meshStandardMaterial {:color color
                              :emissive emissive
                              :emissive-intensity emissive-intensity
                              :roughness 0.35
                              :metalness 0.05}]]
     ;; Optional planetary orbital guide ring
     (when show-orbits?
       [:mesh {:rotation [m/half-pi 0.0 0.0]}
        ^{:key planet-distance}
        [:torusGeometry {:args [planet-distance 0.014 8 96]}]
        [:meshBasicMaterial {:color "#475569"
                             :transparent true
                             :opacity 0.6}]])
     ;; Planet orbit coordinate frame (rotates around origin Y)
     [:group {:ref planet-orbit-ref}
      [:group {:position [planet-distance 0.0 0.0]}
       ;; Axial tilt frame (inherited by planet, equatorial ring, and moon orbit)
       [:group {:rotation [0.0 0.0 axial-tilt-rad]}
        [:mesh {:ref planet-spin-ref}
         [:sphereGeometry {:args [(:planet/radius planet) 28 28]}]
         [:meshStandardMaterial {:color (:planet/color planet)
                                 :roughness 0.45
                                 :metalness 0.15}]]
        ;; Equatorial Saturn-style ring
        [:mesh {:rotation [m/half-pi 0.0 0.0]
                :scale [1.0 1.0 0.25]}
         [:torusGeometry {:args [ring-radius ring-tube 12 64]}]
         [:meshStandardMaterial {:color ring-color
                                 :roughness 0.5
                                 :metalness 0.25}]]
        ;; Optional moon orbital guide ring
        (when show-orbits?
          [:mesh {:rotation [m/half-pi 0.0 0.0]}
           ^{:key distance}
           [:torusGeometry {:args [distance 0.009 8 48]}]
           [:meshBasicMaterial {:color "#64748b"
                                :transparent true
                                :opacity 0.55}]])
        ;; Moon orbit coordinate frame (rotates around planet's tilted Y axis)
        [:group {:ref moon-orbit-ref}
         [:mesh {:position [distance 0.0 0.0]}
          [:sphereGeometry {:args [(:moon/radius moon) 20 20]}]
          [:meshStandardMaterial {:color (:moon/color moon)
                                  :roughness 0.7
                                  :metalness 0.05}]]]]]]]))

(defn scene
  "Renders the Lesson 2 nested Solar Orrery."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)]
    [:group
     [:f> orrery-rig {:spec spec :paused? (boolean paused?)}]]))
