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
          active-no-spin (l05/tile-target {:hovered? false :active? true}
                                          (assoc l05/defaults :tiles/spin-active? false))]
      (is (< (:target/y idle) (:target/y hovered) (:target/y active)))
      (is (< (:target/scale idle) (:target/scale hovered) (:target/scale active)))
      (is (zero? (:target/spin-speed idle)))
      (is (pos? (:target/spin-speed active)))
      (is (zero? (:target/spin-speed active-no-spin)))
      (let [s0 {:motion/y (:target/y idle) :motion/scale 1.0 :motion/rot-y 0.0}
            s1 (l05/step-tile-motion s0 active 6.0 0.016)]
        (is (< (:motion/y s0) (:motion/y s1) (:target/y active)))
        (is (< (:motion/scale s0) (:motion/scale s1) (:target/scale active)))
        (is (pos? (:motion/rot-y s1)))))))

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

(deftest l07-procedural-instancing-test
  (testing "defaults and non-negative LatheGeometry profile radii"
    (is (= {:vessel/profile :amphora
            :vessel/segments 32
            :swarm/count 180
            :swarm/orbit-radius 3.2}
           l07/defaults))
    (doseq [prof [:amphora :chalice :spindle]]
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

(deftest l08-cyber-pavilion-test
  (testing "defaults, palettes, and scene-spec"
    (is (= {:pavilion/ring-count 12
            :pavilion/speed 1.0
            :pavilion/palette :synthwave
            :pavilion/core-facets 1}
           l08/defaults))
    (doseq [pal-k [:synthwave :emerald :solar]]
      (let [pal (l08/resolve-palette pal-k)]
        (is (= 3 (count (:palette/ring-a pal))))
        (is (= 3 (count (:palette/ring-b pal))))
        (is (every? #(<= 0.0 % 1.0) (:palette/ring-a pal)))
        (is (every? #(<= 0.0 % 1.0) (:palette/ring-b pal)))
        (is (str/starts-with? (:palette/spot-a pal) "#"))
        (is (str/starts-with? (:palette/spot-b pal) "#"))
        (is (str/starts-with? (:palette/grid-line pal) "#")))))

  (testing "generalized ring-frame bounds and invariants across arbitrary ring counts"
    (doseq [cnt [1 6 10 12 14 18 25]
            pal [:synthwave :emerald :solar]
            elapsed [0.0 1.35 12.7 100.0]]
      (let [half-span (* 0.5 cnt 3.2)]
        (dotimes [idx cnt]
          (let [{:ring/keys [z scale emissive]} (l08/ring-frame idx cnt elapsed pal)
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
      (let [spec (l08/scene-spec {:pavilion/ring-count cnt :pavilion/palette :emerald})]
        (is (= cnt (:pavilion/ring-count spec)))
        (is (= cnt (count (:pavilion/rings spec))))))))
