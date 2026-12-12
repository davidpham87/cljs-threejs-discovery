(ns discovery.lessons.scenes.l05-interaction
  "Lesson 5 R3F scene: Interactive NxN grid of tactile acoustic blocks with
   pointer raycasting (.stopPropagation), lifted grid selection state, and
   frame-rate-independent exponential damping in useFrame."
  (:require ["react" :as react]
            ["@react-three/fiber" :as r3f-lib]
            [discovery.lessons.data.l05-interaction :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- step-rot
  [rot-y spin-speed lam dt]
  (if (pos? spin-speed)
    (mod (+ rot-y (* dt spin-speed)) m/two-pi)
    (let [r (mod rot-y m/two-pi)
          goal (if (> r m/pi) m/two-pi 0.0)]
      (mod (m/damp r goal lam dt) m/two-pi))))

(defn- step-tile-frame!
  [^js mesh motion-ref target damping velocity-glow? delta]
  (let [dt (m/clamp delta 0.0 0.05)
        lam (double damping)
        ^js st (.-current motion-ref)
        ty (:target/y target)
        next-y (m/damp (.-y st) ty lam dt)
        next-s (m/damp (.-scale st) (:target/scale target) lam dt)
        next-rot (step-rot (.-rotY st) (:target/spin-speed target) lam dt)]
    (set! (.-y st) next-y)
    (set! (.-scale st) next-s)
    (set! (.-rotY st) next-rot)
    (r3f/set-position! mesh 0.0 next-y 0.0)
    (r3f/set-rotation! mesh 0.0 next-rot 0.0)
    (r3f/set-scale! mesh next-s)
    (when velocity-glow?
      (let [v (m/clamp (* 2.8 (js/Math.abs (- ty next-y))) 0.0 1.0)]
        (r3f/set-emissive-rgb! mesh (* 1.6 v) (* 0.35 v) (* 1.25 v))))))

(defn- use-tile-mount-sync!
  [mesh-ref motion-ref]
  (react/useEffect
   (fn []
     (when-let [^js mesh (.-current mesh-ref)]
       (let [^js st (.-current motion-ref)]
         (r3f/set-position! mesh 0.0 (.-y st) 0.0)
         (r3f/set-rotation! mesh 0.0 (.-rotY st) 0.0)
         (r3f/set-scale! mesh (.-scale st))))
     js/undefined)
   #js []))

(defn- use-tile-glow-sync!
  [mesh-ref motion-ref velocity-glow? accent-color target]
  (react/useEffect
   (fn []
     (when-let [^js mesh (.-current mesh-ref)]
       (if velocity-glow?
         (let [^js st (.-current motion-ref)
               dy (- (:target/y target) (.-y st))
               v (m/clamp (* 2.8 (js/Math.abs dy)) 0.0 1.0)]
           (r3f/set-emissive-rgb! mesh (* 1.6 v) (* 0.35 v) (* 1.25 v)))
         (when-let [^js mat (.-material mesh)]
           (when-let [^js em (.-emissive mat)]
             (.set em accent-color)))))
     js/undefined)
   #js [velocity-glow? accent-color]))

(defn- tile-inlay-pad
  [active? nbr? hovered? accent-color]
  (let [em-int (cond active? 0.85 nbr? 0.55 hovered? 0.45 :else 0.1)]
    [:mesh {:position [0.0 0.168 0.0]}
     [:boxGeometry {:args [0.56 0.02 0.56]}]
     [:meshStandardMaterial {:color accent-color :emissive accent-color
                             :emissive-intensity em-int
                             :roughness 0.2 :metalness 0.5}]]))

(defn- tile-mesh-hiccup
  [mesh-ref tile active? nbr? hovered? velocity-glow? target
   on-toggle set-hovered!]
  (let [{:tile/keys [id size color accent-color]} tile
        em-int (if velocity-glow? 1.0 (:target/emissive-intensity target))]
    [:mesh {:ref mesh-ref :cast-shadow true :receive-shadow true
            :on-click (fn [^js e] (.stopPropagation e) (on-toggle id))
            :on-pointer-over (fn [^js e]
                               (.stopPropagation e) (set-hovered! true))
            :on-pointer-out (fn [^js e]
                              (.stopPropagation e) (set-hovered! false))}
     [:boxGeometry {:args size}]
     [:meshStandardMaterial {:color (if active? accent-color color)
                             :emissive accent-color
                             :emissive-intensity em-int
                             :roughness (if active? 0.22 0.35)
                             :metalness (if active? 0.55 0.32)}]
     (tile-inlay-pad active? nbr? hovered? accent-color)]))

(defn- neighbor-active-tile?
  [neighbor-ripple? active? row col active-tiles]
  (boolean
   (and neighbor-ripple?
        (not active?)
        (some (fn [at]
                (= 1 (data/manhattan-distance
                      row col (:tile/row at) (:tile/col at))))
              active-tiles))))

(defn- use-tile-hooks!
  [mesh-ref motion-ref velocity-glow? accent-color target damping paused?]
  (use-tile-mount-sync! mesh-ref motion-ref)
  (use-tile-glow-sync! mesh-ref motion-ref velocity-glow? accent-color target)
  (r3f-lib/useFrame
   (fn [_ d] (when-let [m (and (not paused?) (.-current mesh-ref))]
               (step-tile-frame! m motion-ref target damping
                                 velocity-glow? d))) 0))

(defn- acoustic-tile
  [{:keys [tile damping lift-height spin-active? paused? active?
           active-tiles neighbor-ripple? velocity-glow? on-toggle]}]
  (let [[hovered? set-hovered!] (react/useState false)
        mesh-ref (react/useRef nil)
        motion-ref (react/useRef #js {:y (:tile/rest-y tile)
                                      :scale 1.0 :rotY 0.0})
        nbr? (neighbor-active-tile? neighbor-ripple? active? (:tile/row tile)
                                    (:tile/col tile) active-tiles)
        t-opts {:tiles/lift-height lift-height :tiles/spin-active? spin-active?}
        target (data/tile-target
                {:hovered? hovered? :active? active? :neighbor-active? nbr?}
                t-opts)]
    (use-tile-hooks! mesh-ref motion-ref velocity-glow?
                     (:tile/accent-color tile) target damping paused?)
    [:group {:position (:tile/position tile)}
     (tile-mesh-hiccup mesh-ref tile active? nbr? hovered?
                       velocity-glow? target on-toggle set-hovered!)]))

(defn- initial-active-ids
  [neighbor-ripple? velocity-glow? grid-size]
  (cond
    neighbor-ripple?
    (let [mid (quot grid-size 2)]
      #{(keyword (str "tile-" mid "-" mid))})
    velocity-glow?
    (let [last-idx (dec grid-size)]
      #{:tile-0-0 (keyword (str "tile-" last-idx "-" last-idx))})
    :else #{}))

(defn- tile-item-view
  [tile active-ids active-tiles opts]
  ^{:key (:tile/id tile)}
  [:f> acoustic-tile
   (assoc opts
          :tile tile
          :active? (contains? active-ids (:tile/id tile))
          :active-tiles active-tiles)])

(defn- tile-grid
  [{:keys [items grid-size damping lift-height spin-active?
           neighbor-ripple? velocity-glow? paused?]}]
  (let [[active-ids set-active-ids!] (react/useState #{})
        toggle! (fn [id]
                  (set-active-ids!
                   #(if (contains? % id) (disj % id) (conj % id))))
        active-tiles (filterv #(contains? active-ids (:tile/id %)) items)
        opts {:damping damping :lift-height lift-height
              :spin-active? spin-active? :paused? paused?
              :neighbor-ripple? neighbor-ripple?
              :velocity-glow? velocity-glow? :on-toggle toggle!}]
    (react/useEffect
     (fn []
       (set-active-ids!
        (initial-active-ids neighbor-ripple? velocity-glow? grid-size))
       js/undefined)
     #js [neighbor-ripple? velocity-glow? grid-size])
    (into [:group]
          (mapv #(tile-item-view % active-ids active-tiles opts) items))))

(defn- stage-lights
  []
  [:group
   [:ambientLight {:intensity 0.55}]
   [:directionalLight {:position [5 9 6] :intensity 1.85 :cast-shadow true
                       "shadow-mapSize-width" 1024
                       "shadow-mapSize-height" 1024
                       "shadow-bias" -0.0005}]
   [:pointLight {:position [-4 4.5 -3.5] :intensity 1.3
                 :decay 0 :color "#38bdf8"}]])

(defn scene
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)
        {:tiles/keys [grid-size damping lift-height spin-active?
                      neighbor-ripple? velocity-glow? plinth items]} spec]
    [:group
     (stage-lights)
     [:mesh {:position (:plinth/position plinth) :receive-shadow true}
      [:boxGeometry {:args (:plinth/size plinth)}]
      [:meshStandardMaterial {:color (:plinth/color plinth)
                              :roughness 0.78 :metalness 0.2}]]
     [:gridHelper {:args [10 10 "#334155" "#1e293b"] :position [0 -0.225 0]}]
     [:f> tile-grid
      {:items items :grid-size grid-size :damping damping
       :lift-height lift-height :spin-active? spin-active?
       :neighbor-ripple? neighbor-ripple?
       :velocity-glow? velocity-glow? :paused? paused?}]]))
