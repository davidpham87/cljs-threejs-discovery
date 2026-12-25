(ns discovery.topojson
  "Pure cross-platform (.cljc) TopoJSON v1 decoder and spherical projections.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [discovery.layouts.geo-mercator :as merc]
            [discovery.math :as m]
            [discovery.platform :as p]))

(def sample-topology
  "Compact valid TopoJSON topology for instant boot and Node unit testing."
  {:type "Topology"
   :transform {:scale [1.0 1.0] :translate [0.0 0.0]}
   :arcs [[[-100 10] [30 20] [-10 20] [-20 -40]]
          [[0 10] [0 30]]
          [[0 40] [-25 0] [0 -30] [25 0]]
          [[0 10] [35 0] [0 30] [-35 0]]
          [[177 -16] [-355 0] [0 -2] [355 0] [0 2]]]
   :objects
   {:land {:type "GeometryCollection"
           :geometries [{:type "MultiPolygon" :arcs [[[0]] [[2 3]] [[4]]]}]}
    :countries
    {:type "GeometryCollection"
     :geometries [{:type "Polygon" :id "001" :arcs [[0]]}
                  {:type "Polygon" :id "002" :arcs [[1 2]]}
                  {:type "Polygon" :id "003" :arcs [[3 (bit-not 1)]]}
                  {:type "Polygon" :id "004" :arcs [[4]]}]}}})

(defn- step-decode-arc
  [pt ax ay sx sy tx ty]
  (when (and (sequential? pt) (>= (count pt) 2)
             (p/finite? (nth pt 0)) (p/finite? (nth pt 1)))
    (let [nx (+ ax (double (nth pt 0)))
          ny (+ ay (double (nth pt 1)))
          lon (+ (* nx sx) tx)
          lat (+ (* ny sy) ty)]
      (when (and (p/finite? nx) (p/finite? ny)
                 (p/finite? lon) (p/finite? lat))
        [nx ny lon lat]))))

(defn- safe-pair
  [v fallback]
  (if (and (sequential? v) (>= (count v) 2)) v fallback))

(defn decode-arc
  "Decodes a delta-encoded TopoJSON arc into [[lon lat] ...] degrees."
  [raw-arc scale translate]
  (if-not (sequential? raw-arc)
    []
    (let [[sx sy] (safe-pair scale [1.0 1.0])
          [tx ty] (safe-pair translate [0.0 0.0])
          sx (if (p/finite? sx) (double sx) 1.0)
          sy (if (p/finite? sy) (double sy) 1.0)
          tx (if (p/finite? tx) (double tx) 0.0)
          ty (if (p/finite? ty) (double ty) 0.0)]
      (loop [pts (seq raw-arc) ax 0.0 ay 0.0 out (transient [])]
        (if-not pts
          (persistent! out)
          (if-let [[nx ny lon lat] (step-decode-arc (first pts)
                                                    ax ay sx sy tx ty)]
            (recur (next pts) nx ny (conj! out [lon lat]))
            (recur (next pts) ax ay out)))))))

(defn decode-arcs
  "Decodes all quantized delta-encoded arcs in a TopoJSON topology."
  [topology]
  (let [arcs (when (map? topology) (:arcs topology))
        {:keys [scale translate]} (when (map? topology) (:transform topology))
        sc (safe-pair scale [1.0 1.0])
        tr (safe-pair translate [0.0 0.0])]
    (if-not (sequential? arcs)
      []
      (mapv #(decode-arc % sc tr) arcs))))

(defn- safe-arc-idx?
  [idx]
  (and (integer? idx)
       #?(:clj (and (not (instance? clojure.lang.BigInt idx))
                    (not (instance? java.math.BigInteger idx)))
          :cljs (p/finite? idx))
       (<= -2147483648 idx 2147483647)))

(defn- reverse-arc
  [arc]
  (cond
    (not (sequential? arc)) []
    (reversible? arc) (into [] (rseq arc))
    :else (vec (reverse arc))))

(defn resolve-arc-ref
  "Resolves an arc index; negative indices use ~idx (-1 - idx) to reverse."
  [decoded-arcs idx]
  (if-not (and (sequential? decoded-arcs) (safe-arc-idx? idx))
    []
    (let [n (count decoded-arcs)
          i (long idx)]
      (if (neg? i)
        (let [rev-idx (- -1 i)]
          (if (and (>= rev-idx 0) (< rev-idx n))
            (reverse-arc (nth decoded-arcs rev-idx nil))
            []))
        (if (< i n)
          (let [arc (nth decoded-arcs i nil)]
            (if (sequential? arc) (vec arc) []))
          [])))))

(defn stitch-ring
  "Stitches consecutive arc refs into a ring, dropping seam duplicates."
  [decoded-arcs arc-indices]
  (if-not (sequential? arc-indices)
    []
    (reduce (fn [acc idx]
              (let [pts (resolve-arc-ref decoded-arcs idx)]
                (cond (empty? pts) acc
                      (empty? acc) (into acc pts)
                      :else (into acc (subvec pts 1)))))
            [] arc-indices)))

(defn- multipolygon-rings
  [decoded-arcs polys]
  (if (sequential? polys)
    (into []
          (comp (filter sequential?) cat (filter sequential?)
                (map #(stitch-ring decoded-arcs %)))
          polys)
    []))

(defn geometry->rings
  "Extracts stitched coordinate rings from a TopoJSON geometry value."
  [decoded-arcs geom]
  (case (when (map? geom) (:type geom))
    "Polygon"
    (let [arcs (:arcs geom)]
      (if (sequential? arcs)
        (vec (keep #(when (sequential? %) (stitch-ring decoded-arcs %)) arcs))
        []))
    "MultiPolygon" (multipolygon-rings decoded-arcs (:arcs geom))
    "GeometryCollection"
    (let [geoms (:geometries geom)]
      (if (sequential? geoms)
        (into [] (mapcat #(geometry->rings decoded-arcs %)) geoms)
        []))
    []))

(defn topology->land-rings
  "Extracts polygon rings from objects.land (falling back to countries)."
  [topology]
  (let [decoded (decode-arcs topology)
        objs (:objects topology)
        target (or (:land objs) (:countries objs))]
    (if target (geometry->rings decoded target) [])))

(defn- unwrap-lon
  [prev lon]
  (if-not (and (p/finite? prev) (p/finite? lon))
    (if (p/finite? prev) (double prev) 0.0)
    (let [p0 (double prev)
          d (+ (- (double lon) p0) 180.0)]
      (if-not (p/finite? d)
        p0
        (+ p0 (- (mod d 360.0) 180.0))))))

(defn- valid-coord-pt?
  [pt]
  (and (sequential? pt)
       (>= (count pt) 2)
       (p/finite? (nth pt 0))
       (p/finite? (nth pt 1))))

(defn unwrap-ring
  "Unwraps consecutive ring longitudes so adjacent steps span <= 180 deg."
  [ring]
  (let [valid (when (sequential? ring) (filter valid-coord-pt? ring))]
    (if-not (seq valid)
      []
      (let [p0 (first valid)
            lon0 (double (nth p0 0))
            lat0 (double (nth p0 1))]
        (loop [pts (next valid) prev lon0 out (transient [[lon0 lat0]])]
          (if-let [pt (first pts)]
            (let [u (unwrap-lon prev (nth pt 0))]
              (recur (next pts) u (conj! out [u (double (nth pt 1))])))
            (persistent! out)))))))

(defn- shift-ring
  [pts dlon]
  (mapv (fn [[lon lat]] [(+ (double lon) dlon) lat]) pts))

(defn- close-circumpolar
  [pts]
  (let [pole-lat (if (neg? (double (second (first pts)))) -90.0 90.0)]
    (conj pts [(first (peek pts)) pole-lat] [(ffirst pts) pole-lat])))

(defn ring->equirect-subpaths
  "Splits and wraps a decoded ring into streak-free equirectangular polygons."
  [ring]
  (if-not (sequential? ring)
    []
    (let [pts (unwrap-ring ring)]
      (if (empty? pts)
        []
        (let [span (- (double (first (peek pts))) (double (ffirst pts)))]
          (if (and (p/finite? span) (> (p/abs span) 180.0))
            [(close-circumpolar pts)]
            (let [lons (map first pts)]
              (cond-> [pts]
                (< (apply min lons) -180.0) (conj (shift-ring pts 360.0))
                (> (apply max lons) 180.0)
                (conj (shift-ring pts -360.0))))))))))

(defn lon-lat->sphere-xyz
  "Maps [lon-deg lat-deg] at radius r to Three.js SphereGeometry XYZ."
  [lon-deg lat-deg r]
  (let [phi (m/deg->rad (+ (double lon-deg) 180.0))
        lat (m/deg->rad (double lat-deg))
        clat (p/cos lat)
        rad (double r)]
    [(- (* rad (p/cos phi) clat))
     (* rad (p/sin lat))
     (* rad (p/sin phi) clat)]))

(defn- segment-pair-xyz
  [lon0 lat0 lon1 lat1 radius]
  (when (and (p/finite? lon0) (p/finite? lat0)
             (p/finite? lon1) (p/finite? lat1)
             (let [d (p/abs (- (double lon1) (double lon0)))]
               (and (p/finite? d) (<= d 180.0))))
    (let [p0 (lon-lat->sphere-xyz lon0 lat0 radius)
          p1 (lon-lat->sphere-xyz lon1 lat1 radius)]
      (when (and (every? p/finite? p0) (every? p/finite? p1))
        [p0 p1]))))

(defn- append-arc-segments!
  [out arc radius]
  (loop [pts (seq arc) prev nil acc out]
    (if-let [[lon1 lat1 :as p1] (first pts)]
      (let [next-acc
            (if-let [[lon0 lat0] prev]
              (if-let [[[x0 y0 z0] [x1 y1 z1]]
                       (segment-pair-xyz lon0 lat0 lon1 lat1 radius)]
                (-> acc (conj! x0) (conj! y0) (conj! z0)
                    (conj! x1) (conj! y1) (conj! z1))
                acc)
              acc)]
        (recur (next pts) p1 next-acc))
      acc)))

(defn arcs->segment-coords
  "Emits flat [x0 y0 z0 x1 y1 z1 ...] segment coords for all decoded arcs,
   skipping antimeridian jumps (> 180 deg) so chords never cross the globe."
  [topology radius]
  (if-not (p/finite? radius)
    []
    (let [r (double radius)]
      (persistent!
       (reduce (fn [acc arc] (append-arc-segments! acc arc r))
               (transient [])
               (decode-arcs topology))))))

(defn- select-feature-geoms
  [topology object-key]
  (let [objs (when (map? topology) (:objects topology))
        obj (when (map? objs)
              (or (get objs object-key)
                  (get objs :countries)
                  (get objs :land)))]
    (cond
      (not (map? obj)) []
      (= "GeometryCollection" (:type obj))
      (if (sequential? (:geometries obj)) (:geometries obj) [])
      :else [obj])))

(defn topology->features
  "Extracts polygon features [{:id :rings :props}] from a TopoJSON topology."
  ([topology] (topology->features topology :countries))
  ([topology object-key]
   (let [decoded (decode-arcs topology)
         geoms (select-feature-geoms topology object-key)]
     (vec (keep-indexed
           (fn [idx g]
             (when (map? g)
               {:id (str (or (:id g) (get-in g [:properties :id]) idx))
                :name (or (get-in g [:properties :name]) (:id g) (str "R" idx))
                :props (if (map? (:properties g)) (:properties g) {})
                :rings (geometry->rings decoded g)}))
           geoms)))))

(defn topology->mercator-rings
  "Extracts land/country rings and aspect-fits them into [pad..1-pad]."
  ([topology] (topology->mercator-rings topology {}))
  ([topology opts]
   (merc/fit-bounds (topology->land-rings topology) opts)))

(defn triangulate-ring
  "Ear-clips a 2D polygon ring into triangle triples via geo-mercator."
  [ring]
  (merc/triangulate-ring ring))
