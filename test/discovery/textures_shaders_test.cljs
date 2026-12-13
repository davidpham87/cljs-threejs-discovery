(ns discovery.textures-shaders-test
  "Unit and property tests for Lesson 10 spherical textures, PBR invariants,
   TopoJSON decoding, GLSL shader contracts, and catalog/extension wiring."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [discovery.catalog :as catalog]
            [discovery.lessons.data.l10-shaders :as shaders]
            [discovery.lessons.data.l10-textures-shaders :as l10]
            [discovery.lessons.solutions :as solutions]
            [discovery.state :as state]
            [discovery.topojson :as topo]))

(defn- approx=
  ([a b] (approx= a b 1e-6))
  ([a b eps]
   (<= (js/Math.abs (- (double a) (double b))) eps)))

(defn- vec-approx=
  [a b eps]
  (and (= (count a) (count b))
       (every? true?
               (map (fn [x y]
                      (if (sequential? x)
                        (vec-approx= x y eps)
                        (approx= x y eps)))
                    a b))))

(defn- texel-approx=
  [t0 t1]
  (and (= (:biome t0) (:biome t1))
       (vec-approx= (:albedo t0) (:albedo t1) 1.0)
       (approx= (:bump t0) (:bump t1) 1e-9)
       (approx= (:roughness t0) (:roughness t1) 1e-9)))

(defn- load-node-topojson
  [path]
  (when (exists? js/require)
    (let [fs (js/require "fs")
          raw (.readFileSync fs path "utf8")]
      (js->clj (js/JSON.parse raw) :keywordize-keys true))))

(deftest globe-uv-seam-free-property-test
  (testing "elevation and clouds match identically across date-line u=0 vs u=1"
    (doseq [k (range 1 25)]
      (let [v (/ k 25.0)]
        (is (approx= (l10/elevation-at-uv 0.0 v)
                     (l10/elevation-at-uv 1.0 v)
                     1e-9))
        (is (approx= (l10/cloud-density-at-uv 0.0 v)
                     (l10/cloud-density-at-uv 1.0 v)
                     1e-9))
        (doseq [land? [false true]]
          (is (texel-approx= (l10/sample-earth-texel 0.0 v land? false)
                             (l10/sample-earth-texel 1.0 v land? false))))))))

(deftest globe-texel-ranges-and-pbr-contrast-test
  (testing "sampled texels stay bounded and oceans stay glossier than land"
    (let [samples (for [iu (range 17)
                        iv (range 1 9)
                        :let [u (/ iu 16.0) v (/ iv 9.0)]]
                    (l10/sample-globe-texel u v false))]
      (doseq [{:keys [albedo bump roughness biome]} samples]
        (is (= 3 (count albedo)))
        (is (every? #(<= 0 % 255) albedo))
        (is (<= 0.0 bump 1.0))
        (is (<= 0.0 roughness 1.0))
        (when (= biome :ocean) (is (< roughness 0.30)))
        (when (= biome :land) (is (> roughness 0.70))))))

  (testing "earth texel sampler contrasts ocean vs land across latitudes"
    (doseq [iv (range 1 10)
            :let [v (/ iv 10.0)
                  ocean (l10/sample-earth-texel 0.35 v false false)
                  land (l10/sample-earth-texel 0.35 v true false)]]
      (is (< (:roughness ocean) 0.30))
      (is (= :ocean (:biome ocean)))
      (when (<= 0.12 v 0.88)
        (is (> (:roughness land) 0.70))
        (is (= :land (:biome land))))))

  (testing "polar latitudes classify as glacial ice"
    (is (= :ice (:biome (l10/sample-globe-texel 0.25 0.02 false))))
    (is (= :ice (:biome (l10/sample-earth-texel 0.25 0.96 true false)))))

  (testing "grid overlay alters albedo on 30-deg meridians"
    (let [plain (l10/sample-globe-texel 0.0 0.5 false)
          grid (l10/sample-globe-texel 0.0 0.5 true)]
      (is (true? (l10/grid-line? 0.0 0.5)))
      (is (not= (:albedo plain) (:albedo grid))))))

(deftest glsl-shader-contract-test
  (testing "GLSL sources declare valid entrypoints without built-in clashes"
    (doseq [src [shaders/globe-vertex-glsl
                 shaders/atmosphere-vertex-glsl]]
      (is (str/includes? src "gl_Position"))
      (is (not (str/includes? src "#version")))
      (is (not (str/includes? src "attribute vec3 position"))))
    (doseq [src [shaders/globe-fragment-glsl
                 shaders/atmosphere-fragment-glsl]]
      (is (str/includes? src "gl_FragColor"))
      (is (not (str/includes? src "#version"))))))

(deftest topojson-decoding-and-stitching-test
  (testing "quantized delta decoding, bit-not reversal, and ring stitching"
    (is (vec-approx= [[10.0 20.0] [12.0 19.0] [13.0 19.0]]
                     (topo/decode-arc [[100 200] [20 -10] [10 0]]
                                      [0.1 0.1] [0.0 0.0])
                     1e-9))
    (let [arcs (topo/decode-arcs topo/sample-topology)
          rev1 (topo/resolve-arc-ref arcs (bit-not 1))
          ring (topo/stitch-ring arcs [3 (bit-not 1)])]
      (is (= 5 (count arcs)))
      (is (= [[0.0 40.0] [0.0 10.0]] rev1))
      (is (= (first ring) (peek ring)))
      (is (= 5 (count ring)))))

  (testing "topology->land-rings extracts land and falls back to countries"
    (let [land-rings (topo/topology->land-rings topo/sample-topology)
          countries-only (update topo/sample-topology :objects dissoc :land)
          c-rings (topo/topology->land-rings countries-only)]
      (is (= 3 (count land-rings)))
      (is (= 4 (count c-rings)))
      (is (every? #(= (first %) (peek %)) land-rings)))))

(deftest topojson-sphere-projection-and-antimeridian-test
  (testing "lon-lat->sphere-xyz matches Three.js SphereGeometry UV frame"
    (let [r 1.6]
      (is (vec-approx= [r 0.0 0.0] (topo/lon-lat->sphere-xyz 0.0 0.0 r) 1e-6))
      (is (vec-approx= [0.0 0.0 r] (topo/lon-lat->sphere-xyz -90.0 0.0 r) 1e-6))
      (is (vec-approx= [0.0 0.0 (- r)]
                       (topo/lon-lat->sphere-xyz 90.0 0.0 r) 1e-6))
      (is (vec-approx= [0.0 r 0.0] (topo/lon-lat->sphere-xyz 0.0 90.0 r) 1e-6))
      (doseq [lat [-75 -30 0 45 80]
              lon [-180 -120 -45 0 60 135 180]]
        (let [[x y z] (topo/lon-lat->sphere-xyz lon lat r)
              mag (js/Math.sqrt (+ (* x x) (* y y) (* z z)))]
          (is (approx= r mag 1e-6))))
      (is (vec-approx= (topo/lon-lat->sphere-xyz -180.0 25.0 r)
                       (topo/lon-lat->sphere-xyz 180.0 25.0 r) 1e-6))))

  (testing "arcs->segment-coords skips >180 deg antimeridian jumps"
    (let [jump-topo {:type "Topology"
                     :transform {:scale [1 1] :translate [0 0]}
                     :arcs [[[-179 0] [358 0] [1 0]]]
                     :objects {}}
          segs (topo/arcs->segment-coords jump-topo 1.6)]
      (is (= 6 (count segs)))
      (is (zero? (mod (count (topo/arcs->segment-coords
                              topo/sample-topology 1.608)) 6))))))

(deftest countries-110m-real-topology-invariants-test
  (when-let [world (load-node-topojson "public/data/countries-110m.json")]
    (testing "Natural Earth 110m decodes cleanly with zero cross-globe chords"
      (let [rings (topo/topology->land-rings world)
            segs (topo/arcs->segment-coords world 1.608)
            n-segs (/ (count segs) 6)]
        (is (= 595 (count (:arcs world))))
        (is (= 125 (count rings)))
        (is (= 7644 n-segs))
        (dotimes [i n-segs]
          (let [k (* 6 i)
                dx (- (nth segs (+ k 3)) (nth segs k))
                dy (- (nth segs (+ k 4)) (nth segs (+ k 1)))
                dz (- (nth segs (+ k 5)) (nth segs (+ k 2)))
                chord (js/Math.sqrt (+ (* dx dx) (* dy dy) (* dz dz)))]
            (is (< chord 1.0))))))

    (testing "ring->equirect-subpaths produces streak-free polygon boundaries"
      (doseq [ring (topo/topology->land-rings world)
              subpath (topo/ring->equirect-subpaths ring)
              [[lon0 lat0] [lon1 lat1]] (partition 2 1 subpath)]
        (when-not (and (approx= lat0 -90.0 1e-6) (approx= lat1 -90.0 1e-6))
          (is (<= (js/Math.abs (- lon1 lon0)) 180.0)))))))

(deftest lesson-10-catalog-modes-and-solutions-test
  (testing "catalog, defaults, map-source validation, and invariant checks"
    (is (contains? catalog/valid-ids :10-textures-shaders-globe))
    (is (= :10-textures-shaders-globe
           (state/parse-lesson-hash "#10_textures_shaders_globe"
                                    catalog/valid-ids)))
    (is (= :topojson (:globe/map-source l10/defaults)))
    (is (true? (:globe/show-topojson? l10/defaults)))
    (is (= :topojson
           (:globe/map-source (l10/scene-spec {:globe/map-source :bad}))))
    (is (= :procedural
           (:globe/map-source
            (l10/scene-spec {:globe/map-source :procedural}))))
    (is (= 2 (count (get solutions/by-lesson :10-textures-shaders-globe))))
    (doseq [mode [:textured-pbr :vertex-waves :fresnel-holo
                  :procedural-noise :toon-cel]]
      (let [spec (l10/scene-spec {:globe/shader-mode mode})
            inv (:globe/invariant-check spec)]
        (is (= mode (:globe/shader-mode spec)))
        (is (true? (:seam-free? inv)))
        (is (true? (:topojson-ready? inv)))
        (is (< (:ocean-roughness inv) (:land-roughness inv))))))

  (testing "clickable solution overrides update solar flare & clamping"
    (let [ex2 (l10/scene-spec {:lesson/solution :l10-ex2-shader-showcase-storm
                               :globe/wave-amp 9.0
                               :globe/fresnel-power 0.1})]
      (is (true? (:globe/solar-flare? ex2)))
      (is (= "#a78bfa" (:globe/atmo-color ex2)))
      (is (approx= 0.26 (:globe/wave-amp ex2)))
      (is (approx= 1.2 (:globe/fresnel-power ex2))))))
