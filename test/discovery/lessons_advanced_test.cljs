(ns discovery.lessons-advanced-test
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.lessons.data.l05-interaction :as l05]
            [discovery.lessons.data.l06-data-artefact :as l06]
            [discovery.lessons.data.l07-procedural-instancing :as l07]
            [discovery.lessons.data.l08-cyber-pavilion :as l08]))

(defn- approx=
  [a b eps]
  (<= (js/Math.abs (- (double a) (double b))) eps))

(deftest l05-interaction-test
  (testing "defaults and scene-spec shape"
    (is (= {:tiles/grid-size 3
            :tiles/damping 6.0
            :tiles/lift-height 0.85
            :tiles/spin-active? true}
           l05/defaults))
    (doseq [n [2 3 4 5]]
      (let [spec (l05/scene-spec {:tiles/grid-size n})
            items (:tiles/items spec)]
        (is (= n (:tiles/grid-size spec)))
        (is (= (* n n) (count items)))
        ;; Grid is centered around origin in X and Z
        (let [sum-x (reduce + (map #(first (:tile/position %)) items))
              sum-z (reduce + (map #(nth (:tile/position %) 2) items))]
          (is (approx= 0.0 sum-x 1e-9))
          (is (approx= 0.0 sum-z 1e-9)))
        (is (every? #(and (keyword? (:tile/id %))
                          (= 3 (count (:tile/position %)))
                          (= 3 (count (:tile/size %)))
                          (str/starts-with? (:tile/color %) "#")
                          (str/starts-with? (:tile/accent-color %) "#"))
                    items)))))

  (testing "parameter clamping"
    (is (= 2 (:tiles/grid-size (l05/scene-spec {:tiles/grid-size 0}))))
    (is (= 5 (:tiles/grid-size (l05/scene-spec {:tiles/grid-size 12})))))

  (testing "tile-target and exponential damping step"
    (let [idle (l05/tile-target {:hovered? false :active? false} l05/defaults)
          hovered (l05/tile-target {:hovered? true :active? false} l05/defaults)
          active (l05/tile-target {:hovered? false :active? true} l05/defaults)
          no-spin-cfg (assoc l05/defaults :tiles/spin-active? false)
          active-no-spin (l05/tile-target {:hovered? false :active? true}
                                          no-spin-cfg)]
      (is (< (:target/y idle) (:target/y hovered) (:target/y active)))
      (is (< (:target/scale idle)
             (:target/scale hovered)
             (:target/scale active)))
      (is (zero? (:target/spin-speed idle)))
      (is (pos? (:target/spin-speed active)))
      (is (zero? (:target/spin-speed active-no-spin)))
      (let [s0 {:motion/y (:target/y idle) :motion/scale 1.0 :motion/rot-y 0.0}
            s1 (l05/step-tile-motion s0 active 6.0 0.016)]
        (is (< (:motion/y s0) (:motion/y s1) (:target/y active)))
        (is (< (:motion/scale s0) (:motion/scale s1) (:target/scale active)))
        (is (pos? (:motion/rot-y s1)))))))

(deftest l05-solutions-test
  (testing "l05-ex1-neighbor-ripple manhattan distance and neighbor lift"
    (is (= 0 (l05/manhattan-distance 1 1 1 1)))
    (is (= 1 (l05/manhattan-distance 1 1 0 1)))
    (is (= 1 (l05/manhattan-distance 1 1 1 2)))
    (is (= 2 (l05/manhattan-distance 1 1 2 2)))
    (doseq [r1 [0 1 2] c1 [0 1 2] r2 [0 1 2] c2 [0 1 2]]
      (is (= (l05/manhattan-distance r1 c1 r2 c2)
             (l05/manhattan-distance r2 c2 r1 c1))))
    (let [nbr (l05/tile-target
               {:hovered? false :active? false :neighbor-active? true}
               l05/defaults)
          both (l05/tile-target
                {:hovered? false :active? true :neighbor-active? true}
                l05/defaults)
          spec (l05/scene-spec {:lesson/solution :l05-ex1-neighbor-ripple})]
      (is (approx= (+ 0.16 (* 0.5 0.85)) (:target/y nbr) 1e-9))
      (is (approx= 1.06 (:target/scale nbr) 1e-9))
      (is (approx= 0.35 (:target/emissive-intensity nbr) 1e-9))
      (is (zero? (:target/spin-speed nbr)))
      (is (approx= (+ 0.16 0.85) (:target/y both) 1e-9))
      (is (true? (:tiles/neighbor-ripple? spec)))
      (is (false? (:tiles/velocity-glow? spec)))))

  (testing "l05-ex2-velocity-glow RGB mapping and scene-spec flag"
    (let [c0 (l05/velocity-emissive-rgb 0.0)
          c1 (l05/velocity-emissive-rgb 0.25)
          c2 (l05/velocity-emissive-rgb -0.25)
          cmax (l05/velocity-emissive-rgb 0.9)
          spec (l05/scene-spec {:lesson/solution :l05-ex2-velocity-glow})]
      (is (= [0.0 0.0 0.0] c0))
      (is (= c1 c2))
      (is (approx= (* 1.6 0.7) (nth c1 0) 1e-9))
      (is (approx= (* 0.35 0.7) (nth c1 1) 1e-9))
      (is (approx= (* 1.25 0.7) (nth c1 2) 1e-9))
      (is (approx= 1.6 (nth cmax 0) 1e-9))
      (is (approx= 0.35 (nth cmax 1) 1e-9))
      (is (approx= 1.25 (nth cmax 2) 1e-9))
      (is (true? (:tiles/velocity-glow? spec)))
      (is (false? (:tiles/neighbor-ripple? spec))))))

(deftest l06-data-artefact-test
  (testing "defaults and part counts across parameter combinations"
    (is (= {:tower/tiers 8
            :tower/twist-deg 15
            :tower/radius 2.0
            :tower/columns 4}
           l06/defaults))
    (doseq [[tiers cols] [[3 3] [8 4] [14 8]]]
      (let [spec (l06/scene-spec {:tower/tiers tiers
                                  :tower/columns cols
                                  :tower/twist-deg 18
                                  :tower/radius 2.2})
            parts (:tower/parts spec)
            slabs (filter #(= :slab (:part/kind %)) parts)
            columns (filter #(= :column (:part/kind %)) parts)
            crowns (filter #(= :crown (:part/kind %)) parts)]
        (is (= tiers (:tower/tiers spec)))
        (is (= tiers (count slabs)))
        (is (= (* tiers cols) (count columns)))
        (is (= 1 (count crowns)))
        (is (= (+ tiers (* tiers cols) 1) (count parts)))
        ;; Every part has required open namespaced keys and valid values
        (is (every? (fn [p]
                      (and (keyword? (:part/id p))
                           (contains? #{:slab :column :crown} (:part/kind p))
                           (= 3 (count (:part/position p)))
                           (= 3 (count (:part/rotation p)))
                           (vector? (:part/size p))
                           (<= 3 (count (:part/size p)))
                           (str/starts-with? (:part/color p) "#")
                           (<= 0.0 (:part/roughness p) 1.0)
                           (<= 0.0 (:part/metalness p) 1.0)))
                    parts))
        ;; Slab Y positions increase strictly monotonically
        (let [slab-ys (map #(second (:part/position %)) slabs)]
          (is (apply < slab-ys))
          (is (< (last slab-ys) (second (:part/position (first crowns))))))
        ;; Twist rotation increases across slabs
        (let [slab-rys (map #(second (:part/rotation %)) slabs)]
          (is (apply < slab-rys)))))))

(deftest l06-solutions-test
  (testing "l06-ex1-architectural-fins emits radial fins on even tiers"
    (doseq [[tiers cols] [[3 3] [8 4] [10 6]]]
      (let [spec (l06/scene-spec {:tower/tiers tiers
                                  :tower/columns cols
                                  :lesson/solution :l06-ex1-architectural-fins})
            parts (:tower/parts spec)
            fins (filter #(= :fin (:part/kind %)) parts)
            even-tiers (count (filter even? (range tiers)))]
        (is (true? (:tower/fins? spec)))
        (is (= (* even-tiers cols) (count fins)))
        (is (every? #(and (even? (:part/tier %))
                          (= [0.10 0.18 0.95] (:part/size %))
                          (= "#f59e0b" (:part/color %)))
                    fins))
        (is (l06/slabs-strictly-ascending? parts)))))

  (testing "l06-ex2-slab-invariant verification and report"
    (let [spec (l06/scene-spec {:tower/tiers 8
                                :lesson/solution :l06-ex2-slab-invariant})
          parts (:tower/parts spec)
          report (:tower/invariant-check spec)
          bad-parts [{:part/kind :slab :part/position [0 1.0 0]}
                     {:part/kind :slab :part/position [0 0.9 0]}]
          plain (l06/scene-spec {:tower/tiers 8})]
      (is (true? (l06/slabs-strictly-ascending? parts)))
      (is (false? (l06/slabs-strictly-ascending? bad-parts)))
      (is (true? (:invariant/slabs-strictly-ascending? report)))
      (is (= 8 (:invariant/slab-count report)))
      (is (pos? (:invariant/min-y-step report)))
      (is (= 8 (count (:invariant/y-levels report))))
      (is (nil? (:tower/invariant-check plain))))))

(deftest l07-procedural-instancing-test
  (testing "defaults and non-negative LatheGeometry profile radii"
    (is (= {:vessel/profile :amphora
            :vessel/segments 32
            :swarm/count 180
            :swarm/orbit-radius 3.2}
           l07/defaults))
    (doseq [prof [:amphora :chalice :spindle :goblet]]
      (let [pts (l07/vessel-profile-points prof)]
        (is (>= (count pts) 8))
        (is (every? (fn [[r y]]
                      (and (number? r) (number? y) (>= r 0.0)))
                    pts))
        (is (zero? (first (first pts))))
        (is (zero? (first (last pts)))))))

  (testing "scene-spec clamping and deterministic shard math"
    (let [spec (l07/scene-spec {:vessel/profile :unknown
                                :vessel/segments 64
                                :swarm/count 500
                                :swarm/orbit-radius 1.0})]
      (is (= :amphora (:vessel/profile spec)))
      (is (= 48 (:vessel/segments spec)))
      (is (= 320 (:swarm/count spec)))
      (is (approx= 2.2 (:swarm/orbit-radius spec) 1e-9)))

    (doseq [idx [0 15 89 179]]
      (let [[r g b] (l07/shard-color idx 180)
            t0 (l07/shard-transform idx 180 3.2 0.0)
            t1 (l07/shard-transform idx 180 3.2 2.5)
            [x0 y0 z0] (:shard/position t0)
            rad0 (js/Math.hypot x0 z0)]
        (is (<= 0.0 r 1.0))
        (is (<= 0.0 g 1.0))
        (is (<= 0.0 b 1.0))
        (is (<= 2.5 rad0 3.9))
        (is (number? y0))
        (is (not= (:shard/position t0) (:shard/position t1)))))))

(deftest l07-solutions-test
  (testing "l07-ex1-goblet-profile geometry constraints and spec"
    (let [pts (l07/vessel-profile-points :goblet)
          radii (map first pts)
          spec (l07/scene-spec {:vessel/profile :goblet
                                :vessel/segments 40
                                :lesson/solution :l07-ex1-goblet-profile})]
      (is (>= (count pts) 12))
      (is (every? #(>= % 0.0) radii))
      (is (<= (apply min (subvec (vec radii) 1 (dec (count radii)))) 0.12))
      (is (>= (apply max radii) 1.0))
      (is (= :goblet (:vessel/profile spec)))
      (is (= 40 (:vessel/segments spec)))))

  (testing "l07-ex2-animated-colors time progression and bounds"
    (let [c0 (l07/animated-shard-color 0 220 0.0)
          c1 (l07/animated-shard-color 0 220 2.5)
          c2 (l07/animated-shard-color 45 220 2.5)
          spec (l07/scene-spec {:swarm/count 220
                                :lesson/solution :l07-ex2-animated-colors})
          plain (l07/scene-spec {:swarm/count 220})]
      (doseq [rgb [c0 c1 c2] ch rgb]
        (is (<= 0.0 ch 1.0)))
      (is (not= c0 c1))
      (is (not= c1 c2))
      (is (true? (:swarm/animate-colors? spec)))
      (is (false? (:swarm/animate-colors? plain))))))

(deftest l08-cyber-pavilion-test
  (testing "defaults, palettes, and scene-spec"
    (is (= {:pavilion/ring-count 12
            :pavilion/speed 1.0
            :pavilion/palette :synthwave
            :pavilion/core-facets 1}
           l08/defaults))
    (doseq [pal-k [:synthwave :emerald :solar :bioluminescent]]
      (let [pal (l08/resolve-palette pal-k)]
        (is (= 3 (count (:palette/ring-a pal))))
        (is (= 3 (count (:palette/ring-b pal))))
        (is (every? #(<= 0.0 % 1.0) (:palette/ring-a pal)))
        (is (every? #(<= 0.0 % 1.0) (:palette/ring-b pal)))
        (is (str/starts-with? (:palette/spot-a pal) "#"))
        (is (str/starts-with? (:palette/spot-b pal) "#"))
        (is (str/starts-with? (:palette/grid-line pal) "#")))))

  (testing "generalized ring-frame bounds across arbitrary ring counts"
    (doseq [cnt [1 6 10 12 14 18 25]
            pal [:synthwave :emerald :solar :bioluminescent]
            elapsed [0.0 1.35 12.7 100.0]]
      (let [half-span (* 0.5 cnt 3.2)]
        (dotimes [idx cnt]
          (let [{:ring/keys [z scale emissive]}
                (l08/ring-frame idx cnt elapsed pal)
                [er eg eb] emissive]
            (is (<= (- half-span) z))
            (is (< z half-span))
            (is (<= 0.35 scale 1.15))
            (is (= 3 (count emissive)))
            (is (<= 0.0 er 1.0))
            (is (<= 0.0 eg 1.0))
            (is (<= 0.0 eb 1.0))))))

    ;; Verify scene-spec emits exact ring-count frames
    (doseq [cnt [6 12 18]]
      (let [spec (l08/scene-spec {:pavilion/ring-count cnt
                                  :pavilion/palette :emerald})]
        (is (= cnt (:pavilion/ring-count spec)))
        (is (= cnt (count (:pavilion/rings spec))))))))

(deftest l08-solutions-test
  (testing "l08-ex1-bioluminescent palette spec"
    (let [spec (l08/scene-spec {:pavilion/palette :bioluminescent
                                :lesson/solution :l08-ex1-bioluminescent})
          pal (:pavilion/palette-spec spec)]
      (is (= :bioluminescent (:pavilion/palette spec)))
      (is (= [0.04 0.96 0.88] (:palette/ring-a pal)))
      (is (= [0.45 0.25 1.0] (:palette/ring-b pal)))
      (is (= "#06b6d4" (:palette/spot-a pal)))
      (is (= "#8b5cf6" (:palette/spot-b pal)))
      (is (= "#020814" (:palette/floor-bg pal)))))

  (testing "l08-ex2-pulse-aperture 3-arity ring-scale and 5-arity ring-frame"
    (is (approx= (l08/ring-scale 0.0 14) (l08/ring-scale 0.0 14 false) 1e-9))
    (is (> (l08/ring-scale 0.0 14 true) (l08/ring-scale 0.0 14 false)))
    (is (<= 0.35 (l08/ring-scale 0.0 14 true) 1.55))
    (is (approx= (l08/ring-scale 18.0 14 true)
                 (l08/ring-scale 18.0 14 false) 1e-9))
    (let [spec (l08/scene-spec {:pavilion/ring-count 14
                                :pavilion/speed 1.1
                                :lesson/solution :l08-ex2-pulse-aperture})]
      (is (true? (:pavilion/pulse-aperture? spec)))
      (is (= 14 (count (:pavilion/rings spec))))
      (dotimes [idx 14]
        (let [{:ring/keys [scale emissive]}
              (l08/ring-frame idx 14 1.25 :synthwave true)]
          (is (<= 0.35 scale 1.55))
          (is (every? #(<= 0.0 % 1.0) emissive)))))))
