(ns discovery.lessons.scenes.l02-hierarchy
  "R3F scene renderer for Lesson 2: Transforms & Scene Graph Hierarchy."
  (:require ["@react-three/fiber" :as r3f-lib]
            ["react" :as react]
            [discovery.lessons.data.l02-hierarchy :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(defn- orbit-ring
  [radius tube opacity color segments]
  [:mesh {:rotation [m/half-pi 0.0 0.0]}
   ^{:key radius}
   [:torusGeometry {:args [radius tube 8 segments]}]
   [:meshBasicMaterial {:color color
                        :transparent true
                        :opacity opacity}]])

(defn- ring-mesh
  [radius tube color scale-z]
  [:mesh {:rotation [m/half-pi 0.0 0.0]
          :scale [1.0 1.0 scale-z]}
   [:torusGeometry {:args [radius tube 12 64]}]
   [:meshStandardMaterial {:color color
                           :roughness 0.5
                           :metalness 0.25}]])

(defn- moon-orbit-system
  [moon show-orbits? moon-orbit-ref]
  (let [{:moon/keys [radius distance color orbit-inclination-rad]} moon
        inc-rad (double (or orbit-inclination-rad 0.0))
        inclined? (pos? inc-rad)]
    [:group {:rotation [inc-rad 0.0 0.0]}
     (when show-orbits?
       (orbit-ring distance 0.009
                   (if inclined? 0.85 0.55)
                   (if inclined? "#38bdf8" "#64748b")
                   48))
     [:group {:ref moon-orbit-ref}
      [:mesh {:position [distance 0.0 0.0]}
       [:sphereGeometry {:args [radius 20 20]}]
       [:meshStandardMaterial {:color color
                               :roughness 0.7
                               :metalness 0.05}]]]]))

(defn- inner-planet-system
  [planet moon tilt-rad show-orbits? po-ref ps-ref mo-ref]
  (let [{:planet/keys [distance radius color
                       ring-radius ring-tube ring-color]} planet]
    [:group {:ref po-ref}
     [:group {:position [distance 0.0 0.0]}
      [:group {:rotation [0.0 0.0 tilt-rad]}
       [:mesh {:ref ps-ref}
        [:sphereGeometry {:args [radius 28 28]}]
        [:meshStandardMaterial {:color color
                                :roughness 0.45
                                :metalness 0.15}]]
       (ring-mesh ring-radius ring-tube ring-color 0.25)
       (moon-orbit-system moon show-orbits? mo-ref)]]]))

(defn- outer-ice-giant
  [outer-planet show-orbits? outer-orbit-ref]
  (let [{:planet/keys [distance radius color
                       ring-radius ring-tube ring-color tilt-rad]}
        outer-planet]
    [:group
     (when show-orbits?
       (orbit-ring distance 0.012 0.55 "#22d3ee" 112))
     [:group {:ref outer-orbit-ref}
      [:group {:position [distance 0.0 0.0]}
       [:group {:rotation [0.0 0.0 tilt-rad]}
        [:mesh
         [:sphereGeometry {:args [radius 24 24]}]
         [:meshStandardMaterial {:color color
                                 :roughness 0.4
                                 :metalness 0.12}]]
        (ring-mesh ring-radius ring-tube ring-color 0.22)]]]]))

(defn- sun-and-lights
  [{:sun/keys [radius color emissive emissive-intensity
               light-intensity light-color]} sun-ref]
  [:group
   [:ambientLight {:intensity 0.35 :color "#94a3b8"}]
   [:pointLight {:position [0.0 0.0 0.0]
                 :intensity light-intensity
                 :color light-color
                 :decay 0}]
   [:mesh {:ref sun-ref}
    [:sphereGeometry {:args [radius 32 32]}]
    [:meshStandardMaterial {:color color
                            :emissive emissive
                            :emissive-intensity emissive-intensity
                            :roughness 0.35
                            :metalness 0.05}]]])

(defn- step-orrery!
  [phase-ref sun-ref po-ref ps-ref mo-ref oo-ref speed outer? delta]
  (let [dt (min delta 0.05)
        phase (+ (.-current phase-ref) (* dt speed))]
    (set! (.-current phase-ref) phase)
    (when-let [s (.-current sun-ref)]
      (r3f/set-rotation! s 0.0 (* 0.2 phase) 0.0))
    (when-let [po (.-current po-ref)]
      (r3f/set-rotation! po 0.0 (data/planet-orbit-angle phase 1.0) 0.0))
    (when-let [ps (.-current ps-ref)]
      (r3f/set-rotation! ps 0.0 (data/planet-spin-angle phase 1.0) 0.0))
    (when-let [mo (.-current mo-ref)]
      (r3f/set-rotation! mo 0.0 (data/moon-orbit-angle phase 1.0) 0.0))
    (when (and outer? (.-current oo-ref))
      (r3f/set-rotation!
       (.-current oo-ref)
       0.0
       (data/outer-planet-orbit-angle phase 1.0)
       0.0))))

(defn- use-orrery-loop!
  [sun-ref po-ref ps-ref mo-ref oo-ref orbit-speed outer? paused?]
  (let [^js phase-ref (react/useRef 0.0)]
    (r3f-lib/useFrame
     (fn [_state delta]
       (when-not paused?
         (step-orrery! phase-ref sun-ref po-ref ps-ref mo-ref oo-ref
                       orbit-speed outer? delta))))))

(defn- orrery-rig
  [{:keys [spec paused?]}]
  (let [sun-ref (react/useRef nil)
        po-ref (react/useRef nil)
        ps-ref (react/useRef nil)
        mo-ref (react/useRef nil)
        oo-ref (react/useRef nil)
        {:orrery/keys [orbit-speed planet-distance axial-tilt-rad
                       show-orbits? sun planet moon outer-planet]} spec]
    (use-orrery-loop! sun-ref po-ref ps-ref mo-ref oo-ref
                      orbit-speed (some? outer-planet) paused?)
    [:group
     (sun-and-lights sun sun-ref)
     (when show-orbits? (orbit-ring planet-distance 0.014 0.6 "#475569" 96))
     (inner-planet-system planet moon axial-tilt-rad show-orbits?
                          po-ref ps-ref mo-ref)
     (when outer-planet
       (outer-ice-giant outer-planet show-orbits? oo-ref))]))

(defn scene
  "Renders the Lesson 2 nested Solar Orrery."
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)]
    [:group
     [:f> orrery-rig {:spec spec :paused? (boolean paused?)}]]))
