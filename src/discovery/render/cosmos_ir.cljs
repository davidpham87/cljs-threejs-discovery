(ns discovery.render.cosmos-ir
  "Pure adapter mapping canonical graph Plot IR + layout metadata into
   @cosmograph/cosmos@2.6.1 config specs and Float32Array buffers.
   ir->cosmos-spec is pure data testable in Node without DOM or WebGL."
  (:require [discovery.color :as color]
            [discovery.cosmograph-spec :as cosmos]
            [discovery.ir :as ir]
            [discovery.layouts.graph-core :as gc]
            [discovery.layouts.graph-layout :as gl]
            [discovery.platform :as p]))

(defn- safe-unit
  [v fallback]
  (if (p/finite? v)
    (max 0.0 (min 1.0 (double v)))
    (double fallback)))

(defn- safe-space-size
  [raw]
  (if (and (p/finite? raw) (pos? (double raw)))
    (max 1.0 (min 1e6 (double raw)))
    cosmos/default-space-size))

(defn- safe-f32-range
  [v fallback lo hi]
  (if (p/finite? v)
    (max (double lo) (min (double hi) (double v)))
    (double fallback)))

(defn- edge-mark?
  [m]
  (and (= :line (:mark/kind m))
       (map? (:mark/meta m))
       (some? (get-in m [:mark/meta :edge/source]))
       (some? (get-in m [:mark/meta :edge/target]))))

(defn- extract-graph-marks
  [plot-ir]
  (if-not (map? plot-ir)
    {:nodes [] :edges []}
    (reduce (fn [acc m]
              (cond
                (= :point (:mark/kind m)) (update acc :nodes conj m)
                (edge-mark? m) (update acc :edges conj m)
                :else acc))
            {:nodes [] :edges []}
            (ir/flatten-marks (:ir/marks plot-ir)))))

(defn- node-mark-id
  [m]
  (gc/canon-id (or (get-in m [:mark/meta :node/id]) (:mark/id m))))

(defn- resolve-node-pos
  [m space-sz]
  (let [s (double space-sz)]
    [(* (safe-unit (:mark/x m) 0.5) s)
     (* (safe-unit (:mark/y m) 0.5) s)
     (* (safe-unit (:mark/z m) 0.0) s)]))

(defn- normalize-node-entry
  [m pin-map space-sz]
  (let [nid (node-mark-id m)
        ov (get pin-map nid)
        valid-ov? (gl/valid-pin-coord? ov)
        [px py] (when valid-ov? (gl/clamp-pin ov 0.06))
        m* (if valid-ov? (assoc m :mark/x px :mark/y py) m)
        hex (or (:mark/fill m*) (:mark/color m*) "#38bdf8")
        op (safe-unit (:mark/opacity m*) 0.95)
        r (safe-f32-range (:mark/r m*) 0.018 0.004 0.25)]
    {:id nid
     :pos (resolve-node-pos m* space-sz)
     :rgba (color/hex->rgba-unit hex op)
     :size (* 320.0 r)
     :pinned? (boolean (or valid-ov?
                           (get-in m [:mark/meta :node/pinned?])))}))

(defn- build-node-entries
  [marks space-sz pinned]
  (let [pin-map (into {} (keep (fn [[k v]]
                                 (when-let [id (gc/canon-id k)]
                                   (when (gl/valid-pin-coord? v) [id v]))))
                      (when (map? pinned) pinned))]
    (first
     (reduce (fn [[out seen] m]
               (let [nd (normalize-node-entry m pin-map space-sz)
                     nid (:id nd)]
                 (if (and nid (contains? seen nid))
                   [out seen]
                   [(conj out nd) (if nid (conj seen nid) seen)])))
             [[] #{}]
             marks))))

(defn- build-link-entries
  [edge-marks id->idx]
  (vec (keep (fn [m]
               (let [u-id (gc/canon-id (get-in m [:mark/meta :edge/source]))
                     v-id (gc/canon-id (get-in m [:mark/meta :edge/target]))
                     u (get id->idx u-id)
                     v (get id->idx v-id)
                     raw-w (get-in m [:mark/meta :edge/weight])
                     w (cond
                         (nil? raw-w) 1.0
                         (p/finite? raw-w) (double raw-w)
                         :else 0.0)]
                 (when (and (integer? u) (integer? v) (pos? w))
                   {:source-idx u :target-idx v :weight w})))
             edge-marks)))

(defn- index-by-node-id
  [nodes]
  (reduce (fn [acc [i nd]]
            (let [id (:id nd)]
              (if (or (nil? id) (contains? acc id)) acc (assoc acc id i))))
          {} (map-indexed vector nodes)))

(defn- build-cosmos-spec-map
  [plot-ir sz sim-running? curved-links? space-mode pinned]
  (let [{node-ms :nodes edge-ms :edges} (extract-graph-marks plot-ir)
        nodes (build-node-entries node-ms sz pinned)
        links (build-link-entries edge-ms (index-by-node-id nodes))
        fixed (vec (keep-indexed (fn [i nd] (when (:pinned? nd) i)) nodes))
        mode (if (= space-mode :3d) :3d :2d)
        dims (if (= mode :3d) 3 2)
        cfg (-> (cosmos/compile-graph-config
                 {:cosmos/sim-running? sim-running?
                  :cosmos/curved-links? curved-links?
                  :cosmos/space-mode mode})
                (assoc :spaceSize sz))]
    {:engine "@cosmograph/cosmos@2.6.1" :backend-hint :cosmos-gl
     :space-size sz :dimensions dims
     :n-nodes (count nodes) :n-links (count links)
     :nodes nodes :links links :fixed-indices fixed :config cfg}))

(defn ir->cosmos-spec
  "Converts a graph Plot IR map into a pure @cosmograph/cosmos@2.6.1 spec map.
   Testable in Node without DOM or WebGL; handles empty and malformed IR."
  ([plot-ir] (ir->cosmos-spec plot-ir {}))
  ([plot-ir {:keys [space-size pinned sim-running? curved-links? space-mode]
             :or {space-size cosmos/default-space-size
                  sim-running? false curved-links? false space-mode :2d}}]
   (build-cosmos-spec-map plot-ir (safe-space-size space-size)
                          sim-running? curved-links? space-mode pinned)))

(defn- write-node-buffers!
  [nodes pos-arr col-arr sz-arr dims]
  (dotimes [i (count nodes)]
    (let [{:keys [pos rgba size]} (nth nodes i)
          x (safe-f32-range (nth pos 0 nil) 0.0 -1e6 1e6)
          y (safe-f32-range (nth pos 1 nil) 0.0 -1e6 1e6)
          z (safe-f32-range (nth pos 2 nil) 0.0 -1e6 1e6)
          pb (* dims i)
          cb (* 4 i)]
      (aset pos-arr pb x)
      (aset pos-arr (+ pb 1) y)
      (when (= dims 3) (aset pos-arr (+ pb 2) z))
      (aset col-arr cb (safe-unit (nth rgba 0 nil) 0.58))
      (aset col-arr (+ cb 1) (safe-unit (nth rgba 1 nil) 0.64))
      (aset col-arr (+ cb 2) (safe-unit (nth rgba 2 nil) 0.72))
      (aset col-arr (+ cb 3) (safe-unit (nth rgba 3 nil) 0.95))
      (aset sz-arr i (safe-f32-range size 5.76 1.28 80.0)))))

(defn- valid-links-for
  [links n]
  (if (and (sequential? links) (pos? n))
    (filterv (fn [{:keys [source-idx target-idx]}]
               (and (integer? source-idx) (integer? target-idx)
                    (<= 0 source-idx) (< source-idx n)
                    (<= 0 target-idx) (< target-idx n)))
             links)
    []))

(defn- write-link-buffers!
  [links link-f32 link-u32]
  (dotimes [i (count links)]
    (let [{:keys [source-idx target-idx]} (nth links i)
          b (* 2 i)]
      (aset link-f32 b source-idx)
      (aset link-f32 (+ b 1) target-idx)
      (aset link-u32 b source-idx)
      (aset link-u32 (+ b 1) target-idx))))

(defn- valid-fixed-for
  [fixed-indices n]
  (filterv #(and (integer? %) (<= 0 %) (< % n))
           (if (sequential? fixed-indices) fixed-indices [])))

(defn- resolve-dims
  [spec]
  (let [raw (or (:dimensions spec) (get-in spec [:config :spaceDimensions]))]
    (if (= raw 3) 3 2)))

(defn spec->cosmos-buffers
  "Packs a pure cosmos spec into Float32Array/Uint32Array buffers matching
   @cosmograph/cosmos@2.6.1 dimensionality and fixedIndices contracts."
  [spec]
  (let [nodes (if (sequential? (:nodes spec)) (vec (:nodes spec)) [])
        n (count nodes)
        links (valid-links-for (:links spec) n)
        m (count links)
        dims (resolve-dims spec)
        pos (js/Float32Array. (* dims n)) col (js/Float32Array. (* 4 n))
        sz (js/Float32Array. n)
        lk-f (js/Float32Array. (* 2 m)) lk-u (js/Uint32Array. (* 2 m))]
    (write-node-buffers! nodes pos col sz dims)
    (write-link-buffers! links lk-f lk-u)
    {:config (:config spec) :dimensions dims
     :pointPositionsOptions {:dimensions dims :dontRescale true}
     :n-nodes n :n-links m
     :pointPositions pos :pointColors col :pointSizes sz
     :links lk-f :linkIndices lk-u
     :fixedIndices (clj->js (valid-fixed-for (:fixed-indices spec) n))}))

(defn ir->cosmos-buffers
  "Convenience wrapper composing ir->cosmos-spec and spec->cosmos-buffers."
  ([plot-ir] (spec->cosmos-buffers (ir->cosmos-spec plot-ir {})))
  ([plot-ir opts] (spec->cosmos-buffers (ir->cosmos-spec plot-ir opts))))
