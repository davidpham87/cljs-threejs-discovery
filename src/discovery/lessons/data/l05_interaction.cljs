(ns discovery.lessons.data.l05-interaction
  "Pure ClojureScript data model and damped-motion math for Lesson 5:
   Interactive NxN acoustic tile grid with exponential damping.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:tiles/grid-size 3
   :tiles/damping 6.0
   :tiles/lift-height 0.85
   :tiles/spin-active? true})

(def ^:private base-y 0.16)
(def ^:private tile-spacing 1.08)

(defn- channel->hex
  [v]
  (let [n (int (m/clamp (js/Math.round (* 255.0 v)) 0 255))
        s (.toString n 16)]
    (if (= 1 (count s)) (str "0" s) s)))

(defn rgb->hex
  "Formats normalized [r g b] floats in [0.0, 1.0] as a #rrggbb hex string."
  [[r g b]]
  (str "#" (channel->hex r) (channel->hex g) (channel->hex b)))

(defn tile-color
  "Computes palette color for tile (row, col) in an NxN grid."
  [row col n]
  (let [denom (max 1.0 (double (dec n)))
        u (/ (double col) denom)
        v (/ (double row) denom)
        hue (+ 0.53 (* 0.13 u) (* 0.09 v))]
    (rgb->hex (m/hsl->rgb hue 0.62 0.42))))

(defn tile-accent-color
  "Computes highlight color for tile (row, col) when hovered or active."
  [row col n]
  (let [denom (max 1.0 (double (dec n)))
        u (/ (double col) denom)
        v (/ (double row) denom)
        hue (+ 0.50 (* 0.16 u) (* 0.12 v))]
    (rgb->hex (m/hsl->rgb hue 0.88 0.64))))

(defn manhattan-distance
  "Computes Manhattan grid distance |r1 - r2| + |c1 - c2| between tiles."
  [r1 c1 r2 c2]
  (+ (js/Math.abs (- r1 r2)) (js/Math.abs (- c1 c2))))

(defn velocity-emissive-rgb
  "Maps vertical travel delta-y to a hot magenta-white [r g b] vector."
  [delta-y]
  (let [v (m/clamp (* 2.8 (js/Math.abs (double delta-y))) 0.0 1.0)]
    [(* 1.6 v) (* 0.35 v) (* 1.25 v)]))

(defn- target-y
  [active? nbr? hovered? lift]
  (cond
    active? (+ base-y lift)
    nbr? (+ base-y (* 0.5 lift))
    hovered? (+ base-y (* 0.24 lift))
    :else base-y))

(defn tile-target
  "Computes target transform map from discrete flags and lesson parameters."
  [{:keys [hovered? active? neighbor-active?]} params]
  (let [{:tiles/keys [lift-height spin-active?]} (merge defaults params)
        lift (double (m/clamp lift-height 0.2 1.6))
        nbr? (boolean (and (not active?) neighbor-active?))]
    {:target/y (target-y active? nbr? hovered? lift)
     :target/scale (cond active? 1.12 nbr? 1.06 hovered? 1.05 :else 1.0)
     :target/spin-speed (if (and active? spin-active?) 1.5 0.0)
     :target/emissive-intensity
     (cond active? 0.55 nbr? 0.35 hovered? 0.25 :else 0.05)}))

(defn- step-rot-y
  [rot-y spin-speed lam step-dt]
  (if (pos? (double (or spin-speed 0.0)))
    (mod (+ rot-y (* step-dt (double spin-speed))) m/two-pi)
    (let [r (mod rot-y m/two-pi)
          goal (if (> r m/pi) m/two-pi 0.0)]
      (mod (m/damp r goal lam step-dt) m/two-pi))))

(defn step-tile-motion
  "Pure exponential damping step from motion state toward target over dt."
  [{:motion/keys [y scale rot-y]}
   {:target/keys [y-target scale-target spin-speed] :as target}
   damping
   dt]
  (let [ty (or (:target/y target) y-target base-y)
        ts (or (:target/scale target) scale-target 1.0)
        lam (double (m/clamp damping 0.5 20.0))
        step-dt (m/clamp (double dt) 0.0 0.05)]
    {:motion/y (m/damp y ty lam step-dt)
     :motion/scale (m/damp scale ts lam step-dt)
     :motion/rot-y (step-rot-y rot-y spin-speed lam step-dt)}))

(defn grid-tiles
  "Builds the centered NxN vector of pure tile descriptors."
  [grid-size]
  (let [n (int (m/clamp grid-size 2 5))
        half (* 0.5 (double (dec n)))]
    (into []
          (for [r (range n)
                c (range n)
                :let [x (* (- (double c) half) tile-spacing)
                      z (* (- (double r) half) tile-spacing)]]
            {:tile/id (keyword (str "tile-" r "-" c))
             :tile/row r
             :tile/col c
             :tile/position [x 0.0 z]
             :tile/rest-y base-y
             :tile/size [0.84 0.32 0.84]
             :tile/color (tile-color r c n)
             :tile/accent-color (tile-accent-color r c n)}))))

(defn scene-spec
  "Returns pure EDN spec for the Lesson 5 interactive acoustic tile grid."
  [params]
  (let [cfg (merge defaults params)
        {:tiles/keys [grid-size damping lift-height spin-active?]} cfg
        n (int (m/clamp grid-size 2 5))
        lam (double (m/clamp damping 1.0 14.0))
        lift (double (m/clamp lift-height 0.2 1.6))
        plinth-span (+ (* (double n) tile-spacing) 0.55)
        sol (:lesson/solution params)]
    {:tiles/grid-size n
     :tiles/damping lam
     :tiles/lift-height lift
     :tiles/spin-active? (boolean spin-active?)
     :tiles/neighbor-ripple? (= sol :l05-ex1-neighbor-ripple)
     :tiles/velocity-glow? (= sol :l05-ex2-velocity-glow)
     :tiles/plinth {:plinth/size [plinth-span 0.22 plinth-span]
                    :plinth/position [0.0 -0.11 0.0]
                    :plinth/color "#1e293b"}
     :tiles/items (grid-tiles n)}))
