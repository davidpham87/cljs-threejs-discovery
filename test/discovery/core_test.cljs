(ns discovery.core-test
  "Unit tests for pure math (discovery.math) and studio state (discovery.state)."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.math :as m]
            [discovery.state :as state]))

(defn- approx=
  [a b & [eps]]
  (< (js/Math.abs (- a b)) (or eps 1e-6)))

(defn- vec-approx=
  [v1 v2 & [eps]]
  (and (= (count v1) (count v2))
       (every? true? (map #(approx= %1 %2 eps) v1 v2))))

(deftest math-constants-and-clamping-test
  (testing "angle constants match Math/PI multiples"
    (is (approx= m/pi js/Math.PI))
    (is (approx= m/two-pi (* 2.0 js/Math.PI)))
    (is (approx= m/half-pi (* 0.5 js/Math.PI)))
    (is (approx= m/quarter-pi (* 0.25 js/Math.PI))))

  (testing "clamp constrains values inclusively to [lo, hi]"
    (is (= 0.0 (m/clamp -2.5 0.0 10.0)))
    (is (= 10.0 (m/clamp 15.0 0.0 10.0)))
    (is (= 4.5 (m/clamp 4.5 0.0 10.0)))
    (is (= 0.0 (m/clamp 0.0 0.0 10.0)))
    (is (= 10.0 (m/clamp 10.0 0.0 10.0)))))

(deftest math-interpolation-and-damping-test
  (testing "lerp interpolates linearly and extrapolates outside [0, 1]"
    (is (approx= 10.0 (m/lerp 10.0 20.0 0.0)))
    (is (approx= 20.0 (m/lerp 10.0 20.0 1.0)))
    (is (approx= 15.0 (m/lerp 10.0 20.0 0.5)))
    (is (approx= 5.0 (m/lerp 10.0 20.0 -0.5)))
    (is (approx= 25.0 (m/lerp 10.0 20.0 1.5))))

  (testing "damp is frame-rate independent exponential smoothing"
    (is (approx= 2.0 (m/damp 2.0 10.0 5.0 0.0)))
    (let [step1 (m/damp 0.0 10.0 4.0 (/ 1.0 60.0))
          step2 (m/damp step1 10.0 4.0 (/ 1.0 60.0))
          combined (m/damp 0.0 10.0 4.0 (/ 2.0 60.0))]
      (is (< 0.0 step1 10.0))
      (is (< step1 step2 10.0))
      (is (approx= step2 combined 1e-9)))
    (is (approx= 10.0 (m/damp 0.0 10.0 10.0 5.0) 1e-9)))

  (testing "smoothstep produces smooth S-curve with edge clamping"
    (is (= 0.0 (m/smoothstep 2.0 4.0 1.0)))
    (is (= 0.0 (m/smoothstep 2.0 4.0 2.0)))
    (is (approx= 0.5 (m/smoothstep 2.0 4.0 3.0)))
    (is (= 1.0 (m/smoothstep 2.0 4.0 4.0)))
    (is (= 1.0 (m/smoothstep 2.0 4.0 6.0)))
    (is (< (m/smoothstep 0.0 1.0 0.25) 0.25))
    (is (> (m/smoothstep 0.0 1.0 0.75) 0.75))
    (is (= 0.0 (m/smoothstep 3.0 3.0 2.9)))
    (is (= 1.0 (m/smoothstep 3.0 3.0 3.0)))))

(deftest math-angles-spherical-and-color-test
  (testing "deg->rad converts degrees to radians"
    (is (approx= 0.0 (m/deg->rad 0)))
    (is (approx= m/quarter-pi (m/deg->rad 45)))
    (is (approx= m/half-pi (m/deg->rad 90)))
    (is (approx= m/pi (m/deg->rad 180)))
    (is (approx= (- m/quarter-pi) (m/deg->rad -45))))

  (testing "spherical->cartesian follows Three.js Y-up convention and preserves radius"
    (is (vec-approx= [0.0 5.0 0.0] (m/spherical->cartesian 5.0 0.0 0.0)))
    (is (vec-approx= [0.0 -5.0 0.0] (m/spherical->cartesian 5.0 1.2 m/pi)))
    (is (vec-approx= [0.0 0.0 5.0] (m/spherical->cartesian 5.0 0.0 m/half-pi)))
    (is (vec-approx= [5.0 0.0 0.0] (m/spherical->cartesian 5.0 m/half-pi m/half-pi)))
    (let [r 3.7
          [x y z] (m/spherical->cartesian r 1.1 0.8)
          mag (js/Math.sqrt (+ (* x x) (* y y) (* z z)))]
      (is (approx= r mag))))

  (testing "hsl->rgb produces valid normalized [0, 1] RGB triples"
    (is (vec-approx= [0.0 0.0 0.0] (m/hsl->rgb 0.3 0.0 0.0)))
    (is (vec-approx= [0.5 0.5 0.5] (m/hsl->rgb 0.7 0.0 0.5)))
    (is (vec-approx= [1.0 1.0 1.0] (m/hsl->rgb 0.1 0.0 1.0)))
    (is (vec-approx= [1.0 0.0 0.0] (m/hsl->rgb 0.0 1.0 0.5)))
    (is (vec-approx= [0.0 1.0 0.0] (m/hsl->rgb (/ 1.0 3.0) 1.0 0.5)))
    (is (vec-approx= [0.0 0.0 1.0] (m/hsl->rgb (/ 2.0 3.0) 1.0 0.5)))
    (is (vec-approx= (m/hsl->rgb 0.25 0.8 0.6)
                     (m/hsl->rgb 1.25 0.8 0.6)))
    (let [[r g b] (m/hsl->rgb 0.62 0.85 0.55)]
      (is (every? #(<= 0.0 % 1.0) [r g b])))))

(deftest state-initialization-and-navigation-test
  (let [defaults {:01-minimal-stage {:stage/size 1.2}
                  :02-transforms-hierarchy {:orrery/orbit-speed 0.8}}]
    (testing "initial-state defaults and option overrides"
      (let [s (state/initial-state defaults)]
        (is (= :01-minimal-stage (:app/lesson-id s)))
        (is (= defaults (:app/params s)))
        (is (= :guide (:app/active-tab s)))
        (is (false? (:app/paused? s))))
      (let [s (state/initial-state defaults {:lesson-id :02-transforms-hierarchy
                                             :paused? true
                                             :active-tab :controls})]
        (is (= :02-transforms-hierarchy (:app/lesson-id s)))
        (is (= :controls (:app/active-tab s)))
        (is (true? (:app/paused? s))))
      (let [s (state/initial-state {:custom/lesson {:x 1}})]
        (is (= :custom/lesson (:app/lesson-id s))))
      (let [s (state/initial-state nil)]
        (is (= :01-minimal-stage (:app/lesson-id s)))
        (is (= {} (:app/params s)))))

    (testing "select-lesson switches active lesson while preserving params"
      (let [s0 (state/initial-state defaults)
            s1 (state/select-lesson s0 :02-transforms-hierarchy)]
        (is (= :02-transforms-hierarchy (:app/lesson-id s1)))
        (is (= defaults (:app/params s1)))
        (is (= :guide (:app/active-tab s1)))))))

(deftest state-params-tabs-pause-and-hash-test
  (let [defaults {:01-minimal-stage {:stage/size 1.2 :stage/wireframe? false}
                  :02-transforms-hierarchy {:orrery/orbit-speed 0.8}}
        valid-ids #{:01-minimal-stage :02-transforms-hierarchy}]
    (testing "lesson-params, set-param, and reset-lesson-params scope to active lesson"
      (let [s0 (state/initial-state defaults)
            s1 (state/set-param s0 :stage/size 2.0)
            s2 (state/set-param s1 :stage/wireframe? true)]
        (is (= {:stage/size 2.0 :stage/wireframe? true} (state/lesson-params s2)))
        (is (= {:orrery/orbit-speed 0.8}
               (state/lesson-params s2 :02-transforms-hierarchy)))
        (is (= {} (state/lesson-params s2 :non-existent)))
        (let [s3 (state/reset-lesson-params s2 (:01-minimal-stage defaults))]
          (is (= (:01-minimal-stage defaults) (state/lesson-params s3)))
          (is (= {:orrery/orbit-speed 0.8}
                 (state/lesson-params s3 :02-transforms-hierarchy))))))

    (testing "toggle-paused and set-active-tab update studio controls"
      (let [s0 (state/initial-state defaults)
            s1 (state/toggle-paused s0)
            s2 (state/toggle-paused s1)
            s3 (state/set-active-tab s2 :inspector)]
        (is (true? (:app/paused? s1)))
        (is (false? (:app/paused? s2)))
        (is (= :inspector (:app/active-tab s3)))))

    (testing "parse-lesson-hash validates hashes against valid-ids"
      (is (= :02-transforms-hierarchy
             (state/parse-lesson-hash "#02-transforms-hierarchy" valid-ids)))
      (is (= :01-minimal-stage
             (state/parse-lesson-hash "01-minimal-stage" valid-ids)))
      (is (nil? (state/parse-lesson-hash "#99-missing" valid-ids)))
      (is (nil? (state/parse-lesson-hash "#" valid-ids)))
      (is (nil? (state/parse-lesson-hash "" valid-ids)))
      (is (nil? (state/parse-lesson-hash nil valid-ids)))
      (is (nil? (state/parse-lesson-hash "#01-minimal-stage" #{}))))))

(deftest state-solutions-toggle-and-revert-test
  (let [d1 {:stage/shape :octahedron :stage/color "#ff7a59" :stage/fov 45}
        defaults {:01-minimal-stage d1
                  :02-transforms-hierarchy {:orrery/orbit-speed 0.8}}
        sol-a {:solution/id :l01-ex1-dodecahedron
               :solution/params {:stage/shape :dodecahedron
                                 :stage/color "#a78bfa"}}
        sol-b {:solution/id :l01-ex2-rim-light
               :solution/params {:stage/light-mode :rim-only :stage/fov 65}}]
    (testing "activate, switch cleanly, and toggle off restoring saved params"
      (let [s0 (-> (state/initial-state defaults)
                   (state/set-param :stage/color "#34d399"))]
        (is (nil? (state/active-solution-id s0)))
        (is (nil? (:lesson/solution (state/effective-lesson-params s0))))
        (let [s1 (state/toggle-solution s0 sol-a d1)]
          (is (= :l01-ex1-dodecahedron (state/active-solution-id s1)))
          (is (= :dodecahedron
                 (:stage/shape (state/effective-lesson-params s1))))
          (is (= :l01-ex1-dodecahedron
                 (:lesson/solution (state/effective-lesson-params s1))))
          (let [s2 (state/toggle-solution s1 sol-b d1)]
            (is (= :l01-ex2-rim-light (state/active-solution-id s2)))
            (is (= "#ff7a59"
                   (:stage/color (state/effective-lesson-params s2))))
            (is (= :rim-only
                   (:stage/light-mode (state/effective-lesson-params s2))))
            (let [s3 (state/toggle-solution s2 sol-b d1)]
              (is (nil? (state/active-solution-id s3)))
              (is (= "#34d399" (:stage/color (state/lesson-params s3))))
              (is (nil? (:lesson/solution
                         (state/effective-lesson-params s3)))))))))

    (testing "reset-lesson-params clears active solution and saved params"
      (let [s1 (-> (state/initial-state defaults)
                   (state/set-param :stage/fov 70)
                   (state/toggle-solution sol-a d1))
            s-reset (state/reset-lesson-params s1 d1)]
        (is (nil? (state/active-solution-id s-reset)))
        (is (nil? (get-in s-reset [:app/saved-params :01-minimal-stage])))
        (is (= d1 (state/effective-lesson-params s-reset)))))))

(deftest stage-fullscreen-and-controls-state-test
  (let [defaults {:01-minimal-stage {:stage/fov 45}
                  :02-transforms-hierarchy {:orrery/orbit-speed 0.8}}
        s0 (state/initial-state defaults)]
    (testing "defaults and valid/invalid stage mode transitions"
      (is (= :normal (:app/stage-mode s0)))
      (is (true? (:app/fs-controls-open? s0)))
      (is (false? (state/stage-expanded? s0)))
      (let [s-th (state/set-stage-mode s0 :theater)
            s-fs (state/set-stage-mode s-th :fullscreen)
            s-bad (state/set-stage-mode s-fs :bogus)]
        (is (= :theater (:app/stage-mode s-th)))
        (is (true? (state/stage-expanded? s-th)))
        (is (= :fullscreen (:app/stage-mode s-fs)))
        (is (true? (state/stage-expanded? s-fs)))
        (is (= :normal (:app/stage-mode s-bad)))))
    (testing "toggle-fs-controls, exit, and preservation across navigation"
      (let [s1 (-> s0
                   (state/set-stage-mode :theater)
                   (state/toggle-fs-controls)
                   (state/select-lesson :02-transforms-hierarchy)
                   (state/set-param :orrery/orbit-speed 1.5))]
        (is (false? (:app/fs-controls-open? s1)))
        (is (= :theater (:app/stage-mode s1)))
        (is (= :02-transforms-hierarchy (:app/lesson-id s1)))
        (is (= :normal (:app/stage-mode (state/exit-stage-fullscreen s1))))))))
