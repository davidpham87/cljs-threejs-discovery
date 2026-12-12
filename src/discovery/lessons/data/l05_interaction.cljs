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
  "Computes an anodized-slate-to-cyan palette color for tile (row, col) in an NxN grid."
  [row col n]
  (let [denom (max 1.0 (double (dec n)))
        u (/ (double col) denom)
        v (/ (double row) denom)
        hue (+ 0.53 (* 0.13 u) (* 0.09 v))]
    (rgb->hex (m/hsl->rgb hue 0.62 0.42))))

(defn tile-accent-color
  "Computes the bright highlight color for tile (row, col) when hovered or active."
  [row col n]
  (let [denom (max 1.0 (double (dec n)))
        u (/ (double col) denom)
        v (/ (double row) denom)
        hue (+ 0.50 (* 0.16 u) (* 0.12 v))]
    (rgb->hex (m/hsl->rgb hue 0.88 0.64))))

(defn tile-target
  "Computes target transform values {:target/y :target/scale :target/spin-speed :target/emissive-intensity}
   from discrete interaction flags and lesson parameters."
  [{:keys [hovered? active?]} params]
  (let [{:tiles/keys [lift-height spin-active?]} (merge defaults params)
        lift (double (m/clamp lift-height 0.2 1.6))]
    {:target/y (cond
                 active? (+ base-y lift)
                 hovered? (+ base-y (* 0.24 lift))
                 :else base-y)
     :target/scale (cond
                     active? 1.12
                     hovered? 1.05
                     :else 1.0)
     :target/spin-speed (if (and active? spin-active?) 1.5 0.0)
     :target/emissive-intensity (cond
                                  active? 0.55
                                  hovered? 0.25
                                  :else 0.05)}))

(defn step-tile-motion
  "Pure exponential damping step from current motion state toward target over dt seconds."
  [{:motion/keys [y scale rot-y]}
   {:target/keys [y-target scale-target spin-speed] :as target}
   damping
   dt]
  (let [ty (or (:target/y target) y-target base-y)
        ts (or (:target/scale target) scale-target 1.0)
        lam (double (m/clamp damping 0.5 20.0))
        step-dt (m/clamp (double dt) 0.0 0.05)
        next-y (m/damp y ty lam step-dt)
        next-scale (m/damp scale ts lam step-dt)
        next-rot (if (pos? (double (or spin-speed 0.0)))
                   (mod (+ rot-y (* step-dt (double spin-speed))) m/two-pi)
                   (let [r (mod rot-y m/two-pi)
                         goal (if (> r m/pi) m/two-pi 0.0)]
                     (mod (m/damp r goal lam step-dt) m/two-pi)))]
    {:motion/y next-y
     :motion/scale next-scale
     :motion/rot-y next-rot}))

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
  "Returns a pure EDN description of the Lesson 5 interactive acoustic tile grid."
  [params]
  (let [{:tiles/keys [grid-size damping lift-height spin-active?]} (merge defaults params)
        n (int (m/clamp grid-size 2 5))
        lam (double (m/clamp damping 1.0 14.0))
        lift (double (m/clamp lift-height 0.2 1.6))
        plinth-span (+ (* (double n) tile-spacing) 0.55)]
    {:tiles/grid-size n
     :tiles/damping lam
     :tiles/lift-height lift
     :tiles/spin-active? (boolean spin-active?)
     :tiles/plinth {:plinth/size [plinth-span 0.22 plinth-span]
                    :plinth/position [0.0 -0.11 0.0]
                    :plinth/color "#1e293b"}
     :tiles/items (grid-tiles n)}))
