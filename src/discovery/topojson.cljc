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

(defn decode-arc
  "Decodes a delta-encoded TopoJSON arc into [[lon lat] ...] degrees."
  [raw-arc [sx sy] [tx ty]]
  (if-not (sequential? raw-arc)
    []
    (let [sx (if (p/finite? sx) (double sx) 1.0)
          sy (if (p/finite? sy) (double sy) 1.0)
          tx (if (p/finite? tx) (double tx) 0.0)
          ty (if (p/finite? ty) (double ty) 0.0)]
      (loop [pts (seq raw-arc) ax 0.0 ay 0.0 out (transient [])]
        (if-not pts
          (persistent! out)
          (let [pt (first pts)]
            (if (and (sequential? pt) (>= (count pt) 2)
                     (p/finite? (nth pt 0)) (p/finite? (nth pt 1)))
              (let [nx (+ ax (double (nth pt 0)))
                    ny (+ ay (double (nth pt 1)))]
                (recur (next pts) nx ny
                       (conj! out [(+ (* nx sx) tx) (+ (* ny sy) ty)])))
              (recur (next pts) ax ay out))))))))

(defn decode-arcs
  "Decodes all quantized delta-encoded arcs in a TopoJSON topology."
  [topology]
  (let [arcs (when (map? topology) (:arcs topology))
        {:keys [scale translate]} (when (map? topology) (:transform topology))]
    (if-not (sequential? arcs)
      []
      (mapv #(decode-arc % (or scale [1.0 1.0]) (or translate [0.0 0.0]))
            arcs))))

(defn resolve-arc-ref
  "Resolves an arc index; negative indices use bit-not to reverse the arc."
  [decoded-arcs idx]
  (if-not (and (sequential? decoded-arcs) (integer? idx))
    []
    (let [n (count decoded-arcs)]
      (if (neg? idx)
        (let [rev-idx (bit-not idx)]
          (if (and (>= rev-idx 0) (< rev-idx n))
            (if-let [arc (nth decoded-arcs rev-idx nil)]
              (into [] (rseq arc))
              [])
            []))
        (if (< idx n)
          (or (nth decoded-arcs idx nil) [])
          [])))))

(defn stitch-ring
  "Stitches consecutive arc refs into a ring, dropping seam duplicates."
  [decoded-arcs arc-indices]
  (reduce (fn [acc idx]
            (let [pts (resolve-arc-ref decoded-arcs idx)]
              (cond (empty? pts) acc
                    (empty? acc) (into acc pts)
                    :else (into acc (subvec pts 1)))))
          [] arc-indices))

(defn geometry->rings
  "Extracts stitched coordinate rings from a TopoJSON geometry value."
  [decoded-arcs geom]
  (case (:type geom)
    "Polygon" (mapv #(stitch-ring decoded-arcs %) (:arcs geom))
    "MultiPolygon"
    (into [] (comp cat (map #(stitch-ring decoded-arcs %))) (:arcs geom))
    "GeometryCollection"
    (into [] (mapcat #(geometry->rings decoded-arcs %)) (:geometries geom))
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

(defn unwrap-ring
  "Unwraps consecutive ring longitudes so adjacent steps span <= 180 deg."
  [ring]
  (if (empty? ring)
    []
    (loop [pts (next ring) prev (double (ffirst ring))
           out (transient [(first ring)])]
      (if-let [[lon lat] (first pts)]
        (let [u (unwrap-lon prev lon)]
          (recur (next pts) u (conj! out [u (double lat)])))
        (persistent! out)))))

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
  (if (empty? ring)
    []
    (let [pts (unwrap-ring ring)
          span (- (double (first (peek pts))) (double (ffirst pts)))]
      (if (> (p/abs span) 180.0)
        [(close-circumpolar pts)]
        (let [lons (map first pts)]
          (cond-> [pts]
            (< (apply min lons) -180.0) (conj (shift-ring pts 360.0))
            (> (apply max lons) 180.0) (conj (shift-ring pts -360.0))))))))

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

(defn- append-arc-segments!
  [out arc radius]
  (loop [pts (seq arc) prev nil acc out]
    (if-let [[lon1 lat1 :as p1] (first pts)]
      (let [next-acc
            (if-let [[lon0 lat0] prev]
              (if (> (p/abs (- (double lon1) (double lon0))) 180.0)
                acc
                (let [[x0 y0 z0] (lon-lat->sphere-xyz lon0 lat0 radius)
                      [x1 y1 z1] (lon-lat->sphere-xyz lon1 lat1 radius)]
                  (-> acc (conj! x0) (conj! y0) (conj! z0)
                      (conj! x1) (conj! y1) (conj! z1))))
              acc)]
        (recur (next pts) p1 next-acc))
      acc)))

(defn arcs->segment-coords
  "Emits flat [x0 y0 z0 x1 y1 z1 ...] segment coords for all decoded arcs,
   skipping antimeridian jumps (> 180 deg) so chords never cross the globe."
  [topology radius]
  (persistent!
   (reduce (fn [acc arc] (append-arc-segments! acc arc radius))
           (transient [])
           (decode-arcs topology))))

(defn topology->features
  "Extracts polygon features [{:id :rings :props}] from a TopoJSON topology."
  ([topology] (topology->features topology :countries))
  ([topology object-key]
   (let [decoded (decode-arcs topology)
         obj (or (get-in topology [:objects object-key])
                 (get-in topology [:objects :countries])
                 (get-in topology [:objects :land]))
         geoms (cond
                 (nil? obj) []
                 (= "GeometryCollection" (:type obj)) (:geometries obj)
                 :else [obj])]
     (mapv (fn [idx g]
             {:id (str (or (:id g) (get-in g [:properties :id]) idx))
              :name (or (get-in g [:properties :name]) (:id g) (str "R" idx))
              :props (or (:properties g) {})
              :rings (geometry->rings decoded g)})
           (range)
           geoms))))

(defn topology->mercator-rings
  "Extracts land/country rings and aspect-fits them into [pad..1-pad]."
  ([topology] (topology->mercator-rings topology {}))
  ([topology opts]
   (merc/fit-bounds (topology->land-rings topology) opts)))

(defn triangulate-ring
  "Ear-clips a 2D polygon ring into triangle triples via geo-mercator."
  [ring]
  (merc/triangulate-ring ring))
