(ns discovery.lessons.data.l06-data-artefact
  "Pure ClojureScript data generator for Lesson 6:
   Parametric Brutalist Spiral Tower represented as open namespaced EDN part maps.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.math :as m]))

(def defaults
  {:tower/tiers 8
   :tower/twist-deg 15
   :tower/radius 2.0
   :tower/columns 4})

(def ^:private tier-height 0.56)
(def ^:private slab-thickness 0.14)
(def ^:private col-height (- tier-height slab-thickness))

(defn- channel->hex
  [v]
  (let [n (int (m/clamp (js/Math.round (* 255.0 v)) 0 255))
        s (.toString n 16)]
    (if (= 1 (count s)) (str "0" s) s)))

(defn- rgb->hex
  [[r g b]]
  (str "#" (channel->hex r) (channel->hex g) (channel->hex b)))

(defn- slab-color
  [t]
  (rgb->hex (m/hsl->rgb 0.60 0.14 (m/lerp 0.28 0.56 t))))

(defn- column-color
  [t]
  (rgb->hex (m/hsl->rgb (m/lerp 0.06 0.54 t) 0.72 0.56)))

(defn tower-parts
  "Generates the ordered sequence of pure {:part/* ...} maps for a brutalist spiral tower."
  [{:tower/keys [tiers twist-deg radius columns]}]
  (let [n-tiers (int (m/clamp tiers 3 14))
        twist (double (m/clamp twist-deg 0 45))
        base-r (double (m/clamp radius 1.2 3.0))
        n-cols (int (m/clamp columns 3 8))
        denom (max 1.0 (double (dec n-tiers)))
        col-angle-step (/ m/two-pi (double n-cols))
        tiers-parts
        (into []
              (mapcat
               (fn [tier-idx]
                 (let [t (/ (double tier-idx) denom)
                       tier-r (m/lerp base-r (* 0.56 base-r) (* 0.72 t))
                       angle (m/deg->rad (* (double tier-idx) twist))
                       slab-y (+ (* (double tier-idx) tier-height) (* 0.5 slab-thickness))
                       col-y (+ (* (double tier-idx) tier-height) slab-thickness (* 0.5 col-height))
                       col-orbit (* 0.74 tier-r)
                       slab {:part/id (keyword (str "slab-" tier-idx))
                             :part/kind :slab
                             :part/tier tier-idx
                             :part/position [0.0 slab-y 0.0]
                             :part/rotation [0.0 angle 0.0]
                             :part/size [tier-r (* 1.03 tier-r) slab-thickness n-cols]
                             :part/color (slab-color t)
                             :part/roughness 0.82
                             :part/metalness 0.14}
                       cols (mapv (fn [col-idx]
                                    (let [theta (+ angle (* (double col-idx) col-angle-step))
                                          cx (* col-orbit (js/Math.sin theta))
                                          cz (* col-orbit (js/Math.cos theta))]
                                      {:part/id (keyword (str "col-" tier-idx "-" col-idx))
                                       :part/kind :column
                                       :part/tier tier-idx
                                       :part/position [cx col-y cz]
                                       :part/rotation [0.0 theta 0.0]
                                       :part/size [0.16 col-height 0.30]
                                       :part/color (column-color t)
                                       :part/roughness 0.32
                                       :part/metalness 0.72}))
                                  (range n-cols))]
                   (cons slab cols))))
              (range n-tiers))
        top-r (m/lerp base-r (* 0.56 base-r) 0.72)
        crown-y (+ (* (double n-tiers) tier-height) 0.38)
        crown-rot-z (m/deg->rad (* (double n-tiers) twist))
        crown {:part/id :crown-halo
               :part/kind :crown
               :part/tier n-tiers
               :part/position [0.0 crown-y 0.0]
               :part/rotation [(* 0.38 m/pi) 0.0 crown-rot-z]
               :part/size [(* 0.68 top-r) 0.075 18 48]
               :part/color "#fbbf24"
               :part/roughness 0.22
               :part/metalness 0.86}]
    (conj tiers-parts crown)))

(defn scene-spec
  "Returns a pure EDN description of the Lesson 6 Parametric Spiral Brutalist Tower."
  [params]
  (let [cfg (merge defaults params)
        n-tiers (int (m/clamp (:tower/tiers cfg) 3 14))
        twist (double (m/clamp (:tower/twist-deg cfg) 0 45))
        base-r (double (m/clamp (:tower/radius cfg) 1.2 3.0))
        n-cols (int (m/clamp (:tower/columns cfg) 3 8))
        norm-cfg {:tower/tiers n-tiers
                  :tower/twist-deg twist
                  :tower/radius base-r
                  :tower/columns n-cols}]
    (assoc norm-cfg
           :tower/height (+ (* (double n-tiers) tier-height) 0.52)
           :tower/parts (tower-parts norm-cfg))))
