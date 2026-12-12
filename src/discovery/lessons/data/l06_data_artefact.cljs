(ns discovery.lessons.data.l06-data-artefact
  "Pure ClojureScript data generator for Lesson 6:
   Parametric Brutalist Spiral Tower represented as open EDN part maps.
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

(defn- make-slab
  [tier-idx tier-r angle slab-y n-cols t]
  {:part/id (keyword (str "slab-" tier-idx))
   :part/kind :slab
   :part/tier tier-idx
   :part/position [0.0 slab-y 0.0]
   :part/rotation [0.0 angle 0.0]
   :part/size [tier-r (* 1.03 tier-r) slab-thickness n-cols]
   :part/color (slab-color t)
   :part/roughness 0.82
   :part/metalness 0.14})

(defn- make-column
  [tier-idx col-idx col-orbit angle step col-y t]
  (let [theta (+ angle (* (double col-idx) step))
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

(defn- make-fin
  [tier-idx col-idx tier-r angle step fin-y]
  (let [theta (+ angle (* (+ (double col-idx) 0.5) step))
        fin-orbit (* 1.18 tier-r)
        fx (* fin-orbit (js/Math.sin theta))
        fz (* fin-orbit (js/Math.cos theta))]
    {:part/id (keyword (str "fin-" tier-idx "-" col-idx))
     :part/kind :fin
     :part/tier tier-idx
     :part/position [fx fin-y fz]
     :part/rotation [0.0 theta 0.0]
     :part/size [0.10 0.18 0.95]
     :part/color "#f59e0b"
     :part/roughness 0.28
     :part/metalness 0.78}))

(defn- make-tier-parts
  [tier-idx denom base-r twist n-cols step fins?]
  (let [t (/ (double tier-idx) denom)
        tier-r (m/lerp base-r (* 0.56 base-r) (* 0.72 t))
        angle (m/deg->rad (* (double tier-idx) twist))
        y0 (* (double tier-idx) tier-height)
        slab-y (+ y0 (* 0.5 slab-thickness))
        col-y (+ y0 slab-thickness (* 0.5 col-height))
        slab (make-slab tier-idx tier-r angle slab-y n-cols t)
        cols (mapv #(make-column tier-idx % (* 0.74 tier-r) angle step col-y t)
                   (range n-cols))
        fins (when (and fins? (even? tier-idx))
               (mapv #(make-fin tier-idx % tier-r angle step slab-y)
                     (range n-cols)))]
    (cond-> (into [slab] cols)
      fins (into fins))))

(defn- make-crown
  [n-tiers base-r twist]
  (let [top-r (m/lerp base-r (* 0.56 base-r) 0.72)
        crown-y (+ (* (double n-tiers) tier-height) 0.38)
        crown-rot-z (m/deg->rad (* (double n-tiers) twist))]
    {:part/id :crown-halo
     :part/kind :crown
     :part/tier n-tiers
     :part/position [0.0 crown-y 0.0]
     :part/rotation [(* 0.38 m/pi) 0.0 crown-rot-z]
     :part/size [(* 0.68 top-r) 0.075 18 48]
     :part/color "#fbbf24"
     :part/roughness 0.22
     :part/metalness 0.86}))

(defn tower-parts
  "Generates ordered pure {:part/* ...} maps for a brutalist spiral tower."
  [{:tower/keys [tiers twist-deg radius columns fins?]}]
  (let [n-tiers (int (m/clamp tiers 3 14))
        twist (double (m/clamp twist-deg 0 45))
        base-r (double (m/clamp radius 1.2 3.0))
        n-cols (int (m/clamp columns 3 8))
        denom (max 1.0 (double (dec n-tiers)))
        step (/ m/two-pi (double n-cols))
        tiers-parts (into []
                          (mapcat #(make-tier-parts % denom base-r twist
                                                    n-cols step fins?))
                          (range n-tiers))]
    (conj tiers-parts (make-crown n-tiers base-r twist))))

(defn slabs-strictly-ascending?
  "Returns true when all :slab :part/position Y-values strictly increase."
  [parts]
  (let [ys (mapv (comp second :part/position)
                 (filter #(= :slab (:part/kind %)) parts))]
    (if (< (count ys) 2)
      true
      (every? true? (map < ys (rest ys))))))

(defn slab-invariant-report
  "Returns an EDN summary verifying strictly ascending slab Y-levels."
  [parts]
  (let [ys (mapv (comp second :part/position)
                 (filter #(= :slab (:part/kind %)) parts))
        steps (map - (rest ys) ys)
        min-step (if (seq steps) (double (apply min steps)) 0.0)]
    {:invariant/slabs-strictly-ascending? (slabs-strictly-ascending? parts)
     :invariant/slab-count (count ys)
     :invariant/min-y-step min-step
     :invariant/y-levels ys}))

(defn scene-spec
  "Returns pure EDN spec for the Lesson 6 Parametric Spiral Brutalist Tower."
  [params]
  (let [cfg (merge defaults params)
        n-tiers (int (m/clamp (:tower/tiers cfg) 3 14))
        sol (:lesson/solution params)
        norm-cfg {:tower/tiers n-tiers
                  :tower/twist-deg
                  (double (m/clamp (:tower/twist-deg cfg) 0 45))
                  :tower/radius (double (m/clamp (:tower/radius cfg) 1.2 3.0))
                  :tower/columns (int (m/clamp (:tower/columns cfg) 3 8))
                  :tower/fins? (= sol :l06-ex1-architectural-fins)}
        parts (tower-parts norm-cfg)
        height (+ (* (double n-tiers) tier-height) 0.52)
        base-spec (assoc norm-cfg :tower/height height :tower/parts parts)]
    (cond-> base-spec
      (= sol :l06-ex2-slab-invariant)
      (assoc :tower/invariant-check (slab-invariant-report parts)))))
