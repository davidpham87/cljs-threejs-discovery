(ns discovery.graph
  "Pure ClojureScript 3D graph transformations, sphere projection, cosine
   filtering, ego-subgraph extraction, force layout, EG2G binary codec, and
   graph invariant checking. Zero Three.js, React, or DOM imports.")

(def eg2g-magic 0x47324745)

(defn- vec-mean-3d
  [coords]
  (let [n (max 1 (count coords))]
    (loop [i 0 sx 0.0 sy 0.0 sz 0.0]
      (if (>= i (count coords))
        [(/ sx n) (/ sy n) (/ sz n)]
        (let [[x y z] (nth coords i)]
          (recur (inc i) (+ sx x) (+ sy y) (+ sz z)))))))

(defn normalize-coords-3d
  "Centers 3D coordinates at origin and uniformly scales max abs to limit."
  [coords limit]
  (if (empty? coords)
    []
    (let [[mx my mz] (vec-mean-3d coords)
          centered (mapv (fn [[x y z]] [(- x mx) (- y my) (- z mz)]) coords)
          max-a (reduce (fn [acc [x y z]]
                          (max acc (js/Math.abs x) (js/Math.abs y)
                               (js/Math.abs z)))
                        0.0 centered)
          sc (if (> max-a 1e-8) (/ (double limit) max-a) 1.0)]
      (mapv (fn [[x y z]] [(* sc x) (* sc y) (* sc z)]) centered))))

(defn project-to-sphere
  "Projects 3D vectors radially onto a centered sphere of given radius."
  [coords radius]
  (let [r (double radius)]
    (mapv (fn [[x y z]]
            (let [mag (js/Math.sqrt (+ (* x x) (* y y) (* z z)))]
              (if (> mag 1e-8)
                (let [s (/ r mag)] [(* s x) (* s y) (* s z)])
                [0.0 r 0.0])))
          coords)))

(defn filter-edges
  "Filters [u v cosine] edges by minimum cosine threshold and optional cluster."
  [edges min-cosine & [clusters active-cid]]
  (let [thr (double min-cosine)
        cid? (and (some? active-cid) (>= (long active-cid) 0))]
    (filterv (fn [[u v w]]
               (and (>= (double w) thr)
                    (or (not cid?)
                        (and (= (nth clusters u) active-cid)
                             (= (nth clusters v) active-cid)))))
             edges)))

(defn adjacency-index
  "Builds adjacency list mapping each node-id to sorted [nbr cos] pairs."
  [n-nodes edges]
  (let [raw (reduce (fn [acc [u v w]]
                      (-> acc
                          (update u (fnil conj []) [v w])
                          (update v (fnil conj []) [u w])))
                    {} edges)]
    (into {}
          (for [i (range n-nodes)]
            [i (vec (sort-by (fn [[nbr w]] [(- (double w)) nbr])
                             (get raw i [])))]))))

(defn ego-subgraph
  "Extracts sorted top-k 1-hop neighbors and undirected ego pairs for node-id."
  ([adj node-id] (ego-subgraph adj node-id 16))
  ([adj node-id k]
   (let [nbrs (vec (take k (get adj node-id [])))
         pairs (mapv (fn [[v w]] [node-id v w]) nbrs)]
     {:ego/center node-id
      :ego/neighbors (mapv (fn [[v w]] {:id v :cosine w}) nbrs)
      :ego/edge-pairs pairs})))

(defn- add-repulsion-forces!
  [coords disp n rep-k]
  (dotimes [i n]
    (let [[xi yi zi] (nth coords i)]
      (loop [j (inc i)]
        (when (< j n)
          (let [[xj yj zj] (nth coords j)
                dx (- xi xj) dy (- yi yj) dz (- zi zj)
                d2 (max 0.04 (+ (* dx dx) (* dy dy) (* dz dz)))
                f (/ rep-k d2)
                fx (* f dx) fy (* f dy) fz (* f dz)]
            (aset disp (* 3 i) (+ (aget disp (* 3 i)) fx))
            (aset disp (+ (* 3 i) 1) (+ (aget disp (+ (* 3 i) 1)) fy))
            (aset disp (+ (* 3 i) 2) (+ (aget disp (+ (* 3 i) 2)) fz))
            (aset disp (* 3 j) (- (aget disp (* 3 j)) fx))
            (aset disp (+ (* 3 j) 1) (- (aget disp (+ (* 3 j) 1)) fy))
            (aset disp (+ (* 3 j) 2) (- (aget disp (+ (* 3 j) 2)) fz)))
          (recur (inc j)))))))

(defn- add-attraction-forces!
  [coords disp edges attr-k]
  (doseq [[u v w] edges]
    (let [[xu yu zu] (nth coords u)
          [xv yv zv] (nth coords v)
          dx (- xv xu) dy (- yv yu) dz (- zv zu)
          f (* attr-k (double (or w 1.0)))
          fx (* f dx) fy (* f dy) fz (* f dz)]
      (aset disp (* 3 u) (+ (aget disp (* 3 u)) fx))
      (aset disp (+ (* 3 u) 1) (+ (aget disp (+ (* 3 u) 1)) fy))
      (aset disp (+ (* 3 u) 2) (+ (aget disp (+ (* 3 u) 2)) fz))
      (aset disp (* 3 v) (- (aget disp (* 3 v)) fx))
      (aset disp (+ (* 3 v) 1) (- (aget disp (+ (* 3 v) 1)) fy))
      (aset disp (+ (* 3 v) 2) (- (aget disp (+ (* 3 v) 2)) fz)))))

(defn force-layout-step
  "Applies one deterministic spring-attraction + repulsion force iteration."
  [coords edges {:keys [attract repulse gravity step]
                 :or {attract 0.28 repulse 0.14 gravity 0.04 step 0.12}}]
  (let [n (count coords)
        disp (js/Float32Array. (* 3 n))]
    (add-repulsion-forces! coords disp n repulse)
    (add-attraction-forces! coords disp edges attract)
    (vec
     (for [i (range n)]
       (let [[x y z] (nth coords i)
             dx (- (aget disp (* 3 i)) (* gravity x))
             dy (- (aget disp (+ (* 3 i) 1)) (* gravity y))
             dz (- (aget disp (+ (* 3 i) 2)) (* gravity z))
             mag (js/Math.sqrt (+ (* dx dx) (* dy dy) (* dz dz)))
             sc (if (> mag 1e-6) (/ (min step mag) mag) 0.0)]
         [(+ x (* sc dx)) (+ y (* sc dy)) (+ z (* sc dz))])))))

(defn run-force-layout
  "Runs deterministic 3D force layout for steps iterations and normalizes."
  [coords edges steps & [opts]]
  (let [limit (or (:limit opts) 3.4)]
    (loop [k 0 cur (vec coords)]
      (if (>= k steps)
        (normalize-coords-3d cur limit)
        (recur (inc k) (force-layout-step cur edges opts))))))

(defn decode-eg2g-header
  "Parses 24-byte EG2G v1 little-endian header or returns nil when invalid."
  [^js buf]
  (when (and buf (>= (.-byteLength buf) 24))
    (let [^js dv (js/DataView. buf)
          magic (.getUint32 dv 0 true)
          ver (.getUint32 dv 4 true)]
      (when (and (= magic eg2g-magic) (= ver 1))
        {:magic magic :version ver
         :n-nodes (.getUint32 dv 8 true)
         :n-edges (.getUint32 dv 12 true)
         :n-clusters (.getUint32 dv 16 true)
         :coord-scale (/ (.getUint32 dv 20 true) 1000.0)}))))

(defn- decode-i16-xyz!
  [^js dv off count scale]
  (let [out (js/Float32Array. (* 3 count))
        sph (js/Float32Array. (* 3 count))
        inv (/ (double scale) 32767.0)]
    (dotimes [i (* 3 count)]
      (aset out i (* (.getInt16 dv (+ off (* 2 i)) true) inv)))
    (dotimes [i count]
      (let [b (* 3 i)
            x (aget out b) y (aget out (+ b 1)) z (aget out (+ b 2))
            mag (js/Math.sqrt (+ (* x x) (* y y) (* z z)))
            sc (if (> mag 1e-8) (/ 3.45 mag) 0.0)]
        (aset sph b (* sc x))
        (aset sph (+ b 1) (if (> mag 1e-8) (* sc y) 3.45))
        (aset sph (+ b 2) (* sc z))))
    [out sph]))

(defn- decode-u8-arr
  [^js dv off count]
  (let [out (js/Uint8Array. count)]
    (dotimes [i count]
      (aset out i (.getUint8 dv (+ off i))))
    out))

(defn- decode-edges-arrs
  [^js dv off n-edges]
  (let [src (js/Uint16Array. n-edges)
        dst (js/Uint16Array. n-edges)
        cos (js/Float32Array. n-edges)]
    (dotimes [i n-edges]
      (let [eo (+ off (* i 6))]
        (aset src i (.getUint16 dv eo true))
        (aset dst i (.getUint16 dv (+ eo 2) true))
        (aset cos i (/ (.getUint16 dv (+ eo 4) true) 65535.0))))
    {:src src :dst dst :cos cos}))

(defn decode-eg2g-buffer
  "Decodes EG2G v1 binary ArrayBuffer into typed arrays ready for WebGL."
  [^js buf]
  (when-let [{:keys [n-nodes n-edges n-clusters coord-scale]}
             (decode-eg2g-header buf)]
    (let [pad (mod (- 4 (mod (* 2 n-nodes) 4)) 4)
          e-off (+ 24 (* n-nodes 14) pad)]
      (when (>= (.-byteLength buf) (+ e-off (* n-edges 6)))
        (let [^js dv (js/DataView. buf)
              [m-xyz s-xyz] (decode-i16-xyz! dv 24 n-nodes coord-scale)
              [p-xyz _] (decode-i16-xyz! dv (+ 24 (* 6 n-nodes))
                                         n-nodes coord-scale)
              c-off (+ 24 (* 12 n-nodes))
              e-map (decode-edges-arrs dv e-off n-edges)]
          {:n-nodes n-nodes :n-edges n-edges :n-clusters n-clusters
           :manifold-xyz m-xyz :pca-xyz p-xyz :sphere-xyz s-xyz
           :clusters (decode-u8-arr dv c-off n-nodes)
           :degrees (decode-u8-arr dv (+ c-off n-nodes) n-nodes)
           :edge-src (:src e-map) :edge-dst (:dst e-map)
           :edge-cos (:cos e-map)})))))

(defn- write-xyz-i16!
  [^js dv off xyz sc-fac]
  (dotimes [i (count xyz)]
    (let [[x y z] (nth xyz i)
          b (+ off (* 6 i))]
      (.setInt16 dv b (Math/round (max -32767 (min 32767 (* x sc-fac)))) true)
      (.setInt16 dv (+ b 2)
                 (Math/round (max -32767 (min 32767 (* y sc-fac)))) true)
      (.setInt16 dv (+ b 4)
                 (Math/round (max -32767 (min 32767 (* z sc-fac)))) true))))

(defn encode-eg2g-buffer
  "Encodes pure CLJS graph coords, clusters, degrees, and edges into EG2G v1."
  [{:keys [manifold-xyz pca-xyz clusters degrees edges n-clusters coord-scale]
    :or {n-clusters 8 coord-scale 4.0}}]
  (let [n (count manifold-xyz) m (count edges)
        pad (mod (- 4 (mod (* 2 n) 4)) 4)
        e-off (+ 24 (* 14 n) pad)
        buf (js/ArrayBuffer. (+ e-off (* 6 m)))
        ^js dv (js/DataView. buf)
        sc-fac (/ 32767.0 (double coord-scale))]
    (.setUint32 dv 0 eg2g-magic true)
    (.setUint32 dv 4 1 true)
    (.setUint32 dv 8 n true)
    (.setUint32 dv 12 m true)
    (.setUint32 dv 16 n-clusters true)
    (.setUint32 dv 20 (Math/round (* 1000.0 coord-scale)) true)
    (write-xyz-i16! dv 24 manifold-xyz sc-fac)
    (write-xyz-i16! dv (+ 24 (* 6 n)) pca-xyz sc-fac)
    (dotimes [i n]
      (.setUint8 dv (+ 24 (* 12 n) i) (nth clusters i))
      (.setUint8 dv (+ 24 (* 13 n) i) (nth degrees i)))
    (dotimes [i m]
      (let [[u v w] (nth edges i) eo (+ e-off (* 6 i))]
        (.setUint16 dv eo u true)
        (.setUint16 dv (+ eo 2) v true)
        (.setUint16 dv (+ eo 4) (Math/round (* 65535.0 w)) true)))
    buf))

(defn check-graph-invariants
  "Verifies coordinate finiteness, sphere norm parity, edge endpoints & bounds."
  [{:keys [n-nodes coords sphere-coords edges visible-edges layout]}]
  (let [sph-ok? (every? (fn [[x y z]]
                          (< (js/Math.abs
                              (- (js/Math.sqrt (+ (* x x) (* y y) (* z z))) 3.45))
                             1e-3))
                        sphere-coords)]
    {:node-count n-nodes
     :edge-count (count edges)
     :visible-edges (count visible-edges)
     :layout layout
     :coords-finite? (every? #(every? js/Number.isFinite %) coords)
     :sphere-normalized? sph-ok?
     :edges-valid? (every? (fn [[u v _]]
                             (and (< -1 u n-nodes) (< -1 v n-nodes) (not= u v)))
                           edges)
     :cosines-bounded? (every? (fn [[_ _ w]] (<= 0.0 w 1.0)) edges)}))
