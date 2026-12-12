(ns discovery.lessons.scenes.l05-interaction
  "Lesson 5 R3F scene: Interactive NxN grid of tactile acoustic blocks with
   pointer raycasting (.stopPropagation), local discrete React state, and
   frame-rate-independent exponential damping in useFrame."
  (:require ["react" :as react]
            ["@react-three/fiber" :as r3f-lib]
            [discovery.lessons.data.l05-interaction :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- acoustic-tile
  [{:keys [tile damping lift-height spin-active? paused?]}]
  (let [[hovered? set-hovered!] (react/useState false)
        [active? set-active!] (react/useState false)
        mesh-ref (react/useRef nil)
        rest-y (:tile/rest-y tile)
        motion-ref (react/useRef #js {:y rest-y :scale 1.0 :rotY 0.0})
        {:tile/keys [position size color accent-color]} tile
        target (data/tile-target {:hovered? hovered? :active? active?}
                                 {:tiles/lift-height lift-height
                                  :tiles/spin-active? spin-active?})]
    ;; Initialize mesh transforms once on mount without passing animated :position/:scale props
    ;; that would snap back on hover/click re-renders.
    (react/useEffect
     (fn []
       (when-let [mesh (.-current mesh-ref)]
         (let [st (.-current motion-ref)]
           (r3f/set-position! mesh 0.0 (.-y st) 0.0)
           (r3f/set-rotation! mesh 0.0 (.-rotY st) 0.0)
           (r3f/set-scale! mesh (.-scale st))))
       js/undefined)
     #js [])

    (r3f-lib/useFrame
     (fn [_state delta]
       (when (and (not paused?) (.-current mesh-ref))
         (let [dt (m/clamp delta 0.0 0.05)
               lam (double damping)
               st (.-current motion-ref)
               next-y (m/damp (.-y st) (:target/y target) lam dt)
               next-s (m/damp (.-scale st) (:target/scale target) lam dt)
               spin-speed (:target/spin-speed target)
               next-rot (if (pos? spin-speed)
                          (mod (+ (.-rotY st) (* dt spin-speed)) m/two-pi)
                          (let [r (mod (.-rotY st) m/two-pi)
                                goal (if (> r m/pi) m/two-pi 0.0)]
                            (mod (m/damp r goal lam dt) m/two-pi)))
               mesh (.-current mesh-ref)]
           (set! (.-y st) next-y)
           (set! (.-scale st) next-s)
           (set! (.-rotY st) next-rot)
           (r3f/set-position! mesh 0.0 next-y 0.0)
           (r3f/set-rotation! mesh 0.0 next-rot 0.0)
           (r3f/set-scale! mesh next-s))))
     0)

    [:group {:position position}
     [:mesh {:ref mesh-ref
             :cast-shadow true
             :receive-shadow true
             :on-click (fn [^js e]
                         (.stopPropagation e)
                         (set-active! (fn [prev] (not prev))))
             :on-pointer-over (fn [^js e]
                                (.stopPropagation e)
                                (set-hovered! true))
             :on-pointer-out (fn [^js e]
                               (.stopPropagation e)
                               (set-hovered! false))}
      [:boxGeometry {:args size}]
      [:meshStandardMaterial {:color (if active? accent-color color)
                              :emissive accent-color
                              :emissive-intensity (:target/emissive-intensity target)
                              :roughness (if active? 0.22 0.35)
                              :metalness (if active? 0.55 0.32)}]
      ;; Subtle top acoustic inlay pad so active/hovered blocks read clearly from all angles
      [:mesh {:position [0.0 0.168 0.0]}
       [:boxGeometry {:args [0.56 0.02 0.56]}]
       [:meshStandardMaterial {:color accent-color
                               :emissive accent-color
                               :emissive-intensity (cond active? 0.85 hovered? 0.45 :else 0.1)
                               :roughness 0.2
                               :metalness 0.5}]]]]))

(defn scene
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)
        {:tiles/keys [damping lift-height spin-active? plinth items]} spec]
    [:group
     [:ambientLight {:intensity 0.55}]
     [:directionalLight {:position [5 9 6]
                         :intensity 1.85
                         :cast-shadow true
                         "shadow-mapSize-width" 1024
                         "shadow-mapSize-height" 1024
                         "shadow-bias" -0.0005}]
     [:pointLight {:position [-4 4.5 -3.5]
                   :intensity 1.3
                   :decay 0
                   :color "#38bdf8"}]
     [:mesh {:position (:plinth/position plinth)
             :receive-shadow true}
      [:boxGeometry {:args (:plinth/size plinth)}]
      [:meshStandardMaterial {:color (:plinth/color plinth)
                              :roughness 0.78
                              :metalness 0.2}]]
     [:gridHelper {:args [10 10 "#334155" "#1e293b"]
                   :position [0 -0.225 0]}]
     (into [:group]
           (mapv (fn [tile]
                   ^{:key (:tile/id tile)}
                   [:f> acoustic-tile
                    {:tile tile
                     :damping damping
                     :lift-height lift-height
                     :spin-active? spin-active?
                     :paused? paused?}])
                 items))]))
