(ns discovery.lessons-early-test
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.lessons.data.l01-stage :as l01]
            [discovery.lessons.data.l02-hierarchy :as l02]
            [discovery.lessons.data.l03-motion :as l03]
            [discovery.lessons.data.l04-lighting :as l04]
            [discovery.math :as m]))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps]
   (<= (js/Math.abs (- (double a) (double b))) eps)))

(deftest l01-stage-spec-test
  (testing "defaults have expected keys and types"
    (is (= :octahedron (:stage/shape l01/defaults)))
    (is (number? (:stage/size l01/defaults)))
    (is (false? (:stage/wireframe? l01/defaults)))
    (is (true? (:stage/show-axes? l01/defaults)))
    (is (string? (:stage/color l01/defaults)))
    (is (= 45 (:stage/fov l01/defaults)))
    (is (= :studio (:stage/light-mode l01/defaults))))

  (testing "scene-spec maps each supported shape to modern R3F geometry tags"
    (is (= :boxGeometry (get-in (l01/scene-spec {:stage/shape :box})
                                [:stage/subject :subject/geometry])))
    (is (= :octahedronGeometry (get-in (l01/scene-spec {:stage/shape :octahedron})
                                       [:stage/subject :subject/geometry])))
    (is (= :torusKnotGeometry (get-in (l01/scene-spec {:stage/shape :torus-knot})
                                      [:stage/subject :subject/geometry])))
    (is (= :octahedronGeometry (get-in (l01/scene-spec {:stage/shape :unknown})
                                       [:stage/subject :subject/geometry]))))

  (testing "axes toggle, size scaling, and lights"
    (let [spec-on (l01/scene-spec {:stage/size 1.8
                                   :stage/show-axes? true
                                   :stage/wireframe? true})
          spec-off (l01/scene-spec {:stage/show-axes? false})]
      (is (= [1.8 1.8 1.8] (get-in spec-on [:stage/subject :subject/scale])))
      (is (true? (:stage/wireframe? spec-on)))
      (is (some? (:stage/axes spec-on)))
      (is (nil? (:stage/axes spec-off)))
      (is (>= (count (:stage/lights spec-on)) 2))
      ;; Subject remains above the y = -1.0 grid across valid range
      (doseq [sz [0.5 1.2 2.2]]
        (let [cy (get-in (l01/scene-spec {:stage/size sz})
                         [:stage/subject :subject/position 1])]
          (is (> (- cy (* 0.5 sz)) -1.0))))))

  (testing "camera FOV defaults and clamps to [25.0, 85.0]"
    (is (= 45.0 (:stage/fov (l01/scene-spec {}))))
    (is (= 45.0 (:stage/fov (l01/scene-spec {:stage/fov nil}))))
    (is (= 25.0 (:stage/fov (l01/scene-spec {:stage/fov 10}))))
    (is (= 25.0 (:stage/fov (l01/scene-spec {:stage/fov 25}))))
    (is (= 65.0 (:stage/fov (l01/scene-spec {:stage/fov 65}))))
    (is (= 85.0 (:stage/fov (l01/scene-spec {:stage/fov 85}))))
    (is (= 85.0 (:stage/fov (l01/scene-spec {:stage/fov 120}))))
    (doseq [fov [-50 0 24.9 25 45 70 85 85.1 200]]
      (is (<= 25.0 (:stage/fov (l01/scene-spec {:stage/fov fov})) 85.0))))

  (testing "light-mode dispatches studio, ambient-only, lights-off, fallback"
    (is (= #{:studio :ambient-only :lights-off} l01/valid-light-modes))
    (let [studio (l01/scene-spec {:stage/light-mode :studio})
          ambient (l01/scene-spec {:stage/light-mode :ambient-only})
          off (l01/scene-spec {:stage/light-mode :lights-off})
          fallback (l01/scene-spec {:stage/light-mode :unknown})]
      (is (= :studio (:stage/light-mode studio)))
      (is (= 3 (count (:stage/lights studio))))
      (is (= [:ambient :directional :directional]
             (mapv :light/kind (:stage/lights studio))))
      (is (= :ambient-only (:stage/light-mode ambient)))
      (is (= 1 (count (:stage/lights ambient))))
      (is (= :ambient (get-in ambient [:stage/lights 0 :light/kind])))
      (is (= 1.35 (get-in ambient [:stage/lights 0 :light/intensity])))
      (is (= "#f1f5f9" (get-in ambient [:stage/lights 0 :light/color])))
      (is (= :lights-off (:stage/light-mode off)))
      (is (= [] (:stage/lights off)))
      (is (= :studio (:stage/light-mode fallback)))
      (is (= 3 (count (:stage/lights fallback)))))))

(deftest l02-hierarchy-spec-and-kinematics-test
  (testing "defaults have expected keys and values"
    (is (= 0.8 (:orrery/orbit-speed l02/defaults)))
    (is (= 3.2 (:orrery/planet-distance l02/defaults)))
    (is (= 23 (:orrery/axial-tilt-deg l02/defaults)))
    (is (true? (:orrery/show-orbits? l02/defaults))))

  (testing "scene-spec computes tilt radians, Sun light, and clamping"
    (let [spec (l02/scene-spec {:orrery/planet-distance 4.4
                                :orrery/axial-tilt-deg 30
                                :orrery/show-orbits? false})]
      (is (approx= (m/deg->rad 30) (:orrery/axial-tilt-rad spec)))
      (is (= 4.4 (get-in spec [:orrery/planet :planet/distance])))
      (is (= 2.4 (get-in spec [:orrery/sun :sun/light-intensity])))
      (is (false? (:orrery/show-orbits? spec)))
      (is (pos? (get-in spec [:orrery/moon :moon/distance])))))

  (testing "orrery-angles pure kinematics"
    (let [a0 (l02/orrery-angles 0.0 {:orrery/orbit-speed 1.0})
          a1 (l02/orrery-angles 2.0 {:orrery/orbit-speed 1.5})
          astop (l02/orrery-angles 5.0 {:orrery/orbit-speed 0.0})]
      (is (approx= 0.0 (:orrery/planet-orbit-angle a0)))
      (is (approx= 0.0 (:orrery/planet-spin-angle a0)))
      (is (approx= 0.0 (:orrery/moon-orbit-angle a0)))
      (is (approx= 0.0 (:orrery/planet-orbit-angle astop)))
      (is (< (:orrery/planet-orbit-angle a1)
             (:orrery/planet-spin-angle a1)
             (:orrery/moon-orbit-angle a1))))))

(deftest l03-motion-pendulum-pose-test
  (testing "defaults have expected keys"
    (is (= 12 (:wave/count l03/defaults)))
    (is (= 1.2 (:wave/speed l03/defaults)))
    (is (= 1.3 (:wave/amplitude l03/defaults)))
    (is (= 0.45 (:wave/phase-step l03/defaults))))

  (testing "pendulum-pose accepts unqualified and namespaced opts and preserves rod length"
    (let [cnt 10
          elapsed 1.75
          p-unqual (l03/pendulum-pose 3 cnt elapsed {:speed 1.4 :amplitude 1.5 :phase-step 0.4})
          p-ns (l03/pendulum-pose 3 cnt elapsed {:wave/speed 1.4 :wave/amplitude 1.5 :wave/phase-step 0.4})]
      (is (= p-unqual p-ns))
      (is (number? (:pose/x p-unqual)))
      (is (number? (:pose/angle p-unqual)))
      (is (<= (js/Math.abs (:pose/angle p-unqual)) 1.5))
      (is (= 3 (count (:pose/bob-pos p-unqual))))
      (is (= 3 (count (:pose/color p-unqual))))
      (is (every? #(<= 0.0 % 1.0) (:pose/color p-unqual)))
      ;; Distance from pivot [x pivot-y 0] to bob-pos equals fixed rod-length (2.2)
      (let [[bx by bz] (:pose/bob-pos p-unqual)
            dx (- bx (:pose/x p-unqual))
            dy (- by (:pose/y p-unqual))
            dist (js/Math.sqrt (+ (* dx dx) (* dy dy) (* bz bz)))]
        (is (approx= 2.2 dist 1e-5)))))

  (testing "pendulum array x-symmetry, phase difference, and scene-spec count"
    (let [spec (l03/scene-spec {:wave/count 8 :wave/phase-step 0.5})
          poses (mapv #(l03/pendulum-pose % 8 1.0 {:speed 1.2 :amplitude 1.2 :phase-step 0.5})
                      (range 8))
          x-sum (reduce + (map :pose/x poses))]
      (is (approx= 0.0 x-sum 1e-6))
      (is (not (approx= (:pose/angle (first poses))
                        (:pose/angle (second poses))
                        1e-4)))
      (is (= 8 (count (:wave/pendulums spec))))
      (is (every? #(re-matches #"^#[0-9a-f]{6}$" (:pose/hex %))
                  (:wave/pendulums spec))))))

(deftest l04-lighting-spherical-and-pbr-test
  (testing "defaults have expected keys"
    (is (= 0.25 (:pbr/roughness l04/defaults)))
    (is (= 0.75 (:pbr/metalness l04/defaults)))
    (is (= 45 (:pbr/light-angle-deg l04/defaults)))
    (is (= 2.5 (:pbr/key-intensity l04/defaults)))
    (is (true? (:pbr/shadows? l04/defaults))))

  (testing "light-position follows spherical->cartesian invariants"
    (let [p0 (l04/light-position 0)
          p90 (l04/light-position 90)
          p180 (l04/light-position 180)
          p270 (l04/light-position 270)
          p360 (l04/light-position 360)
          norm-sq (fn [[x y z]] (+ (* x x) (* y y) (* z z)))]
      (doseq [p [p0 p90 p180 p270 p360]]
        (is (= 3 (count p)))
        (is (approx= (* 5.6 5.6) (norm-sq p) 1e-5))
        (is (approx= (second p0) (second p) 1e-5))
        (is (> (second p) 0.0)))
      ;; 0 deg -> +Z, 90 deg -> +X, 180 deg -> -Z, 270 deg -> -X
      (is (approx= 0.0 (first p0) 1e-5))
      (is (pos? (nth p0 2)))
      (is (pos? (first p90)))
      (is (approx= 0.0 (nth p90 2) 1e-5))
      (is (approx= 0.0 (first p180) 1e-5))
      (is (neg? (nth p180 2)))
      (is (neg? (first p270)))
      (is (approx= 0.0 (nth p270 2) 1e-5))
      (is (approx= (first p0) (first p360) 1e-5))
      (is (approx= (nth p0 2) (nth p360 2) 1e-5))))

  (testing "scene-spec wires PBR params, spotlight shadows, and reference spheres"
    (let [spec (l04/scene-spec {:pbr/roughness 0.6
                                :pbr/metalness 0.15
                                :pbr/light-angle-deg 120
                                :pbr/key-intensity 3.2
                                :pbr/shadows? false})]
      (is (= 0.6 (get-in spec [:pbr/hero-sphere :sphere/roughness])))
      (is (= 0.15 (get-in spec [:pbr/hero-sphere :sphere/metalness])))
      (is (= 0.6 (get-in spec [:pbr/hovering-torus :torus/roughness])))
      (is (= 0.15 (get-in spec [:pbr/hovering-torus :torus/metalness])))
      (is (= 3.2 (get-in spec [:pbr/key-light :light/intensity])))
      (is (false? (get-in spec [:pbr/key-light :light/cast-shadow])))
      (is (> (get-in spec [:pbr/metallic-sphere :sphere/metalness]) 0.8))
      (is (approx= 0.0 (get-in spec [:pbr/matte-sphere :sphere/metalness])))
      (is (= (l04/light-position 120)
             (get-in spec [:pbr/key-light :light/position]))))))
