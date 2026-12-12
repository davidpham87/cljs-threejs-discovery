(ns discovery.lessons.scenes.l08-cyber-pavilion
  "Lesson 8 R3F scene: 100% procedural Neon Cyber-Pavilion featuring generalized
   emissive torus tunnel, scrolling procedural THREE/CanvasTexture grid floor
   (SRGBColorSpace + use-dispose!), faceted crystal core, and dual colored spotlights."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [discovery.lessons.data.l08-cyber-pavilion :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- create-grid-texture
  "Draws a crisp neon tile grid onto an offscreen canvas and wraps it as a
   disposable THREE/CanvasTexture with RepeatWrapping and SRGBColorSpace."
  [{:palette/keys [floor-bg grid-line grid-glow]}]
  (let [size 512
        canvas (.createElement js/document "canvas")
        _ (set! (.-width canvas) size)
        _ (set! (.-height canvas) size)
        ctx (.getContext canvas "2d")]
    (set! (.-fillStyle ctx) floor-bg)
    (.fillRect ctx 0 0 size size)

    ;; Subtle inner sub-grid
    (set! (.-strokeStyle ctx) grid-line)
    (set! (.-globalAlpha ctx) 0.22)
    (set! (.-lineWidth ctx) 2)
    (let [step (/ size 4)]
      (dotimes [i 4]
        (when (pos? i)
          (let [pos (* i step)]
            (.beginPath ctx)
            (.moveTo ctx pos 0)
            (.lineTo ctx pos size)
            (.stroke ctx)
            (.beginPath ctx)
            (.moveTo ctx 0 pos)
            (.lineTo ctx size pos)
            (.stroke ctx)))))

    ;; Luminous outer tile border glow
    (set! (.-globalAlpha ctx) 0.92)
    (set! (.-strokeStyle ctx) grid-glow)
    (set! (.-lineWidth ctx) 6)
    (set! (.-shadowColor ctx) grid-glow)
    (set! (.-shadowBlur ctx) 16)
    (.strokeRect ctx 3 3 (- size 6) (- size 6))

    ;; Crisp inner neon hairline
    (set! (.-shadowBlur ctx) 0)
    (set! (.-strokeStyle ctx) grid-line)
    (set! (.-lineWidth ctx) 2.5)
    (.strokeRect ctx 3 3 (- size 6) (- size 6))

    (let [tex (THREE/CanvasTexture. canvas)]
      (set! (.-wrapS tex) THREE/RepeatWrapping)
      (set! (.-wrapT tex) THREE/RepeatWrapping)
      (set! (.-colorSpace tex) THREE/SRGBColorSpace)
      (.set (.-repeat tex) 16 16)
      (set! (.-anisotropy tex) 4)
      (set! (.-needsUpdate tex) true)
      tex)))

(defn- apply-rings!
  "Updates all ring mesh positions, scales, and emissive RGB colors in place
   with zero Three.js Color or Clojure collection allocations."
  [ring-refs ring-count sim-t ar ag ab br bg bb]
  (dotimes [i ring-count]
    (when-let [mesh (.-current (nth ring-refs i))]
      (let [z (data/ring-z i ring-count sim-t)
            sc (data/ring-scale z ring-count)
            boost (data/ring-emissive-boost z ring-count)]
        (r3f/set-position! mesh 0.0 0.65 z)
        (r3f/set-scale! mesh sc)
        (if (even? i)
          (r3f/set-emissive-rgb! mesh (* ar boost) (* ag boost) (* ab boost))
          (r3f/set-emissive-rgb! mesh (* br boost) (* bg boost) (* bb boost)))))))

(defn- cyber-pavilion-rig
  [{:keys [ring-count speed palette core-facets paused?]}]
  (let [pal (data/resolve-palette palette)
        [ar ag ab] (:palette/ring-a pal)
        [br bg bb] (:palette/ring-b pal)
        elapsed-ref (react/useRef 0.0)
        core-ref (react/useRef nil)
        halo-ref (react/useRef nil)
        ring-refs (react/useMemo
                   (fn [] (mapv (fn [_] (react/createRef)) (range ring-count)))
                   #js [ring-count])
        grid-tex (react/useMemo
                  (fn [] (create-grid-texture pal))
                  #js [palette])]
    (r3f/use-dispose! grid-tex)

    ;; Apply initial ring transforms & colors immediately so even paused/initial renders are posed cleanly.
    (react/useEffect
     (fn []
       (apply-rings! ring-refs ring-count (.-current elapsed-ref) ar ag ab br bg bb)
       js/undefined)
     #js [ring-count palette ring-refs])

    (r3f-lib/useFrame
     (fn [_state delta]
       (when-not paused?
         (let [dt (m/clamp delta 0.0 0.05)
               sim-t (+ (.-current elapsed-ref) (* dt (double speed)))]
           (set! (.-current elapsed-ref) sim-t)
           (apply-rings! ring-refs ring-count sim-t ar ag ab br bg bb)
           (let [uv-off (.-offset grid-tex)]
             (set! (.-y uv-off) (mod (+ (.-y uv-off) (* dt (double speed) 0.75)) 1.0)))
           (when-let [core (.-current core-ref)]
             (r3f/set-rotation! core (* 0.35 sim-t) (* 0.65 sim-t) 0.0))
           (when-let [halo (.-current halo-ref)]
             (r3f/set-rotation! halo (+ (* 0.45 m/pi) (* 0.4 sim-t)) (* -0.55 sim-t) 0.0)))))
     0)

    [:group
     ;; Dual colored shadow-casting spotlights (explicit :decay 0 for Three.js r170)
     [:spotLight {:position [5.5 6.5 4.8]
                  :angle 0.58
                  :penumbra 0.65
                  :intensity 4.4
                  :decay 0
                  :color (:palette/spot-a pal)
                  :cast-shadow true
                  "shadow-mapSize-width" 1024
                  "shadow-mapSize-height" 1024
                  "shadow-bias" -0.0005}]
     [:spotLight {:position [-5.5 5.8 -3.8]
                  :angle 0.58
                  :penumbra 0.65
                  :intensity 4.0
                  :decay 0
                  :color (:palette/spot-b pal)
                  :cast-shadow true
                  "shadow-mapSize-width" 1024
                  "shadow-mapSize-height" 1024
                  "shadow-bias" -0.0005}]
     [:pointLight {:position [0.0 1.25 0.0]
                   :intensity 1.6
                   :decay 0
                   :color (:palette/core-color pal)}]

     ;; Luminous scrolling procedural CanvasTexture grid floor
     [:mesh {:rotation [(- m/half-pi) 0.0 0.0]
             :position [0.0 -0.82 0.0]
             :receive-shadow true}
      [:planeGeometry {:args [64 64]}]
      ^{:key (name palette)}
      [:meshStandardMaterial {:map grid-tex
                              :emissive-map grid-tex
                              :emissive (:palette/grid-line pal)
                              :emissive-intensity 0.75
                              :roughness 0.38
                              :metalness 0.55}]]

     ;; Sculpted reflective dais under the crystal core
     [:mesh {:position [0.0 -0.74 0.0]
             :receive-shadow true}
      [:cylinderGeometry {:args [1.55 1.75 0.16 48]}]
      [:meshStandardMaterial {:color "#0f172a"
                              :roughness 0.28
                              :metalness 0.82}]]

     ;; Central procedural faceted crystal sculpture + orbiting halo torus
     [:group {:position [0.0 0.92 0.0]}
      [:group {:ref core-ref}
       [:mesh {:cast-shadow true}
        ^{:key core-facets}
        [:icosahedronGeometry {:args [0.95 core-facets]}]
        [:meshStandardMaterial {:color (:palette/core-color pal)
                                :emissive (:palette/core-emissive pal)
                                :emissive-intensity 0.55
                                :roughness 0.16
                                :metalness 0.85
                                :flat-shading true}]]
       [:mesh
        ^{:key core-facets}
        [:icosahedronGeometry {:args [0.975 core-facets]}]
        [:meshBasicMaterial {:color (:palette/halo-color pal)
                              :wireframe true
                              :transparent true
                              :opacity 0.28}]]]
      [:mesh {:ref halo-ref
              :rotation [(* 0.45 m/pi) 0.0 0.0]
              :cast-shadow true}
       [:torusGeometry {:args [1.48 0.045 16 64]}]
       [:meshStandardMaterial {:color (:palette/halo-color pal)
                               :emissive (:palette/halo-color pal)
                               :emissive-intensity 0.85
                               :roughness 0.22
                               :metalness 0.75}]]]

     ;; Generalized emissive torus ring tunnel (works for any ring-count)
     (into [:group]
           (mapv (fn [idx]
                   ^{:key (str "ring-" ring-count "-" idx)}
                   [:mesh {:ref (nth ring-refs idx)}
                    [:torusGeometry {:args [2.85 0.075 16 64]}]
                    [:meshStandardMaterial {:color "#111827"
                                            :roughness 0.26
                                            :metalness 0.70
                                            :emissive-intensity 1.8}]])
                 (range ring-count)))]))

(defn scene
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)
        {:pavilion/keys [ring-count speed palette core-facets]} spec]
    [:group
     [:ambientLight {:intensity 0.32}]
     [:f> cyber-pavilion-rig
      {:ring-count ring-count
       :speed speed
       :palette palette
       :core-facets core-facets
       :paused? paused?}]]))
