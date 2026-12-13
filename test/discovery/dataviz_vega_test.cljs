(ns discovery.dataviz-vega-test
  "Property and unit tests for discovery.vegalite3d, Gapminder 1952-2024
   interpolation, 3D encodings, trails, solutions, and catalog wiring."
  (:require [cljs.test :refer [deftest is testing]]
            [discovery.catalog :as catalog]
            [discovery.lessons.data.l11-dataviz-gapminder :as d11]
            [discovery.lessons.solutions :as solutions]
            [discovery.state :as state]
            [discovery.vegalite3d :as vl]))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps] (<= (js/Math.abs (- (double a) (double b))) eps)))

(defn- next-rng [s]
  (let [n (mod (+ (* 1664525 s) 1013904223) 4294967296)]
    [n (/ n 4294967296.0)]))

(defn- gen-scale-pairs [seed cnt]
  (loop [s seed i 0 out []]
    (if (>= i cnt)
      out
      (let [[s1 u1] (next-rng s) [s2 u2] (next-rng s1)
            [s3 u3] (next-rng s2) [s4 u4] (next-rng s3)
            d0 (+ 1.0 (* 40.0 u1)) d1 (+ d0 5.0 (* 80.0 u2))
            r0 (- (* 10.0 u3) 5.0) r1 (+ r0 1.0 (* 10.0 u4))]
        (recur s4 (inc i) (conj out [[d0 d1] [r0 r1]]))))))

(defn- assert-scale-monotone [sc d0 d1]
  (let [xs (mapv #(+ d0 (* (/ % 6.0) (- d1 d0))) (range 7))
        ys (mapv sc xs)]
    (is (every? #(js/Number.isFinite (double %)) ys))
    (is (apply < ys))))

(deftest scale-monotonicity-and-log-decade-property-test
  (testing "linear, log, sqrt, cbrt stay strictly monotonic across random pairs"
    (doseq [[dom rng] (gen-scale-pairs 42 25)]
      (let [[d0 d1] dom]
        (assert-scale-monotone (vl/scale-linear dom rng) d0 d1)
        (assert-scale-monotone (vl/scale-log dom rng) d0 d1)
        (assert-scale-monotone (vl/scale-sqrt dom rng) d0 d1)
        (assert-scale-monotone (vl/scale-cbrt dom rng) d0 d1))))
  (testing "scale-log maintains equal decade steps and 1e-6 positive floor"
    (let [f (vl/scale-log [1 10000] [-2.0 2.0])
          d1 (- (f 10) (f 1)) d2 (- (f 100) (f 10)) d3 (- (f 1000) (f 100))]
      (is (approx= d1 d2 1e-9))
      (is (approx= d2 d3 1e-9))
      (is (js/Number.isFinite (f 0.0)))
      (is (approx= (f 0.0) (f -25.0) 1e-12)))))

(deftest scale-cbrt-volume-and-nominal-test
  (testing "scale-cbrt preserves 3D sphere volume ratio r^3 ~ pop"
    (let [sc (vl/scale-cbrt [0 1000] [0.0 10.0])
          r1 (sc 10.0)]
      (doseq [k [2.0 8.0 27.0 64.0]]
        (let [rk (sc (* k 10.0))
              vol-ratio (js/Math.pow (/ rk r1) 3.0)]
          (is (approx= k vol-ratio 1e-6))))))
  (testing "scale-nominal handles maps, vectors, and 2-point numeric ranges"
    (let [dom [:a :b :c]
          m-fn (vl/scale-nominal dom {:a "#111" :b "#222" :c "#333"})
          v-fn (vl/scale-nominal dom [-1.0 1.0])]
      (is (= "#222" (m-fn :b)))
      (is (= "#111" (m-fn :unknown)))
      (is (approx= -1.0 (v-fn :a)))
      (is (approx= 0.0 (v-fn :b)))
      (is (approx= 1.0 (v-fn :c))))))

(deftest vegalite3d-compile-and-invariant-test
  (let [spec {:vl/mark :sphere :vl/bounds {:x [-2 2] :y [-2 2] :z [-1 1]}
              :vl/encoding {:x {:field :x :scale {:type :log :domain [1 1000]
                                                  :range [-2 2]}}
                            :y {:field :y :scale {:type :linear :domain [0 10]
                                                  :range [-2 2]}}
                            :z {:value 0.0}
                            :size {:field :s :scale {:type :cbrt :domain [0 8]
                                                    :range [0.1 0.5]}}}}]
    (testing "valid rows pass all invariants and emit constant Z ticks"
      (let [res (vl/compile-spec spec [{:id :p1 :x 10 :y 5 :s 1}
                                       {:id :p2 :x 100 :y 8 :s 8}])
            inv (:vl/invariant-check res)]
        (is (true? (:all-in-bounds? inv)))
        (is (true? (:finite-coords? inv)))
        (is (true? (:positive-sizes? inv)))
        (is (= 2 (:mark-count inv)))
        (is (every? #(zero? (:mark/z %)) (:vl/marks res)))
        (is (= [0.0] (mapv :tick/coord
                           (get-in res [:vl/axes :z :axis/ticks]))))))
    (testing "out-of-bounds or non-positive sizes fail invariant flags"
      (let [bad-b (vl/compile-spec spec [{:id :b :x 1e5 :y 5 :s 1}])
            bad-s (vl/compile-spec spec [{:id :s :x 10 :y 5 :s -4}])]
        (is (false? (get-in bad-b [:vl/invariant-check :all-in-bounds?])))
        (is (false? (get-in bad-s [:vl/invariant-check :positive-sizes?])))))))

(deftest gapminder-dataset-and-interpolation-test
  (testing "24 countries cover all 5 regions with valid keyframes"
    (is (= 24 (count d11/gapminder-countries)))
    (is (= #{:europe :americas :asia :africa :oceania}
           (set (map :country/region d11/gapminder-countries)))))
  (testing "log-linear GDP and linear life/fert/pop interpolation"
    (let [ch (first (filter #(= :switzerland (:country/id %))
                            d11/gapminder-countries))
          r52 (d11/interpolate-country ch 1952)
          r65 (d11/interpolate-country ch 1965)
          rmid (d11/interpolate-country ch 1958.5)]
      (is (approx= 14734.0 (:gdp-per-cap r52) 1e-6))
      (is (approx= (js/Math.sqrt (* (:gdp-per-cap r52) (:gdp-per-cap r65)))
                   (:gdp-per-cap rmid) 1e-4))
      (is (approx= (* 0.5 (+ (:life-exp r52) (:life-exp r65)))
                   (:life-exp rmid) 1e-6))
      (is (= r52 (d11/interpolate-country ch 1900)))
      (is (= (d11/interpolate-country ch 2024)
             (d11/interpolate-country ch 2060))))))

(defn- assert-valid-l11-spec [params expected-n]
  (let [spec (d11/scene-spec params)
        inv (:viz/invariant-check spec)
        marks (:viz/marks spec)]
    (is (true? (:all-in-bounds? inv)))
    (is (true? (:finite-coords? inv)))
    (is (true? (:positive-sizes? inv)))
    (is (= expected-n (:mark-count inv) (count marks)))))

(deftest gapminder-continuous-sweep-and-marks-test
  (testing "all marks, Z encodings, and years 1952..2024 preserve invariants"
    (doseq [mk [:sphere :bar :pin]
            ze [:fertility :region :flat-2d]
            yr [1952 1970.5 1988 2003.25 2024]]
      (assert-valid-l11-spec {:viz/mark mk :viz/z-encoding ze :viz/year yr
                              :viz/show-trails? false} 24)))
  (testing "region filter emits exact regional country counts"
    (doseq [[rf cnt] [[:all 24] [:europe 5] [:americas 4]
                      [:asia 7] [:africa 6] [:oceania 2]]]
      (assert-valid-l11-spec {:viz/region-filter rf :viz/show-trails? false}
                             cnt))))

(deftest gapminder-flat-2d-region-lanes-and-trails-test
  (testing ":flat-2d enforces z === 0.0 on all marks and all trail points"
    (let [spec (d11/scene-spec {:viz/z-encoding :flat-2d :viz/year 2012
                                :viz/show-trails? true})]
      (is (every? #(zero? (:mark/z %)) (:viz/marks spec)))
      (is (every? #(zero? (nth (:position %) 2))
                  (mapcat :trail/points (:viz/trails spec))))))
  (testing ":region maps each continent to one distinct constant Z lane"
    (let [spec (d11/scene-spec {:viz/z-encoding :region :viz/year 2024})
          by-reg (group-by #(get-in % [:mark/datum :country/region])
                           (:viz/marks spec))]
      (is (= 5 (count (distinct (map :mark/z (:viz/marks spec))))))
      (doseq [[_ ms] by-reg]
        (is (= 1 (count (distinct (map :mark/z ms))))))))
  (testing "compute-trails produces monotonic years from 1952 to up-to-year"
    (let [trails (d11/compute-trails d11/defaults d11/rows-for-year 1998.5)]
      (is (= 24 (count trails)))
      (doseq [tr trails :let [yrs (mapv :year (:trail/points tr))]]
        (is (= 1952.0 (double (first yrs))))
        (is (approx= 1998.5 (last yrs) 1e-9))
        (is (apply < yrs))))))

(deftest lesson-11-catalog-and-solutions-test
  (testing "catalog, URL hash normalization, and 2 clickable solutions"
    (is (contains? catalog/valid-ids :11-dataviz-vega-gapminder))
    (is (= :11-dataviz-vega-gapminder
           (state/parse-lesson-hash "#11_dataviz_vega_gapminder"
                                    catalog/valid-ids)))
    (is (= 2 (count (get solutions/by-lesson :11-dataviz-vega-gapminder)))))
  (testing ":l11-ex1-2024-3d-trails & :l11-ex2-asia-bar-surge specs"
    (let [ex1 (d11/scene-spec {:lesson/solution :l11-ex1-2024-3d-trails})
          ex2 (d11/scene-spec {:lesson/solution :l11-ex2-asia-bar-surge})]
      (is (= 2024.0 (:viz/year ex1)))
      (is (false? (:viz/auto-play? ex1)))
      (is (= :sphere (:viz/mark ex1)))
      (is (= :fertility (:viz/z-encoding ex1)))
      (is (= 24 (:mark-count (:viz/invariant-check ex1))))
      (is (= 2024.0 (:viz/year ex2)))
      (is (false? (:viz/auto-play? ex2)))
      (is (= :bar (:viz/mark ex2)))
      (is (= :region (:viz/z-encoding ex2)))
      (is (= :asia (:viz/region-filter ex2)))
      (is (= 7 (:mark-count (:viz/invariant-check ex2))))
      (is (every? #(approx= 0.0 (:mark/z %)) (:viz/marks ex2))))))
