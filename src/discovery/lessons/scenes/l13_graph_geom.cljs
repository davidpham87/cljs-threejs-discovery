(ns discovery.lessons.scenes.l13-graph-geom
  "Instanced Bézier edge BufferGeometry, cluster centroid uniform helpers,
   and curved 1-hop ego overlay builders for Lesson 14."
  (:require ["three" :as THREE]
            [applied-science.js-interop :as j]
            [discovery.bezier :as bezier]
            [discovery.lessons.data.l13-graph-embeddings :as data]))

(def max-curve-segs 24)
(def n-clusters 8)

(def curve-mode->num
  {:straight 0.0 :quadratic 1.0 :cubic 2.0 :bundled 3.0})

(defn- make-line-stencil
  []
  (let [arr (js/Float32Array. (* 6 max-curve-segs))]
    (dotimes [i max-curve-segs]
      (let [b (* 6 i)]
        (aset arr b (double i))
        (aset arr (+ b 3) (double (inc i)))))
    arr))

(defn fill-edge-endpoints!
  "Copies src and dst 3D positions into per-instance Float32Arrays."
  [^js s-arr ^js d-arr ^js coords ^js src ^js dst]
  (dotimes [i (alength src)]
    (data/copy-xyz-idx! coords s-arr (aget src i) i)
    (data/copy-xyz-idx! coords d-arr (aget dst i) i)))

(defn- fill-edge-meta!
  [^js emeta bundle]
  (let [cl (:clusters bundle) es (:edge-src bundle)
        ed (:edge-dst bundle) ec (:edge-cos bundle)]
    (dotimes [i (:n-edges bundle)]
      (let [b (* 3 i)]
        (aset emeta b (aget cl (aget es i)))
        (aset emeta (+ b 1) (aget cl (aget ed i)))
        (aset emeta (+ b 2) (aget ec i))))))

(defn build-pts-geom
  "Builds GPU point cloud BufferGeometry with aFrom morph & cluster/deg attrs."
  [bundle]
  (let [n (:n-nodes bundle)
        pos (js/Float32Array. (:manifold-xyz bundle))
        from (js/Float32Array. (:manifold-xyz bundle))
        cd (js/Float32Array. (* 2 n))
        pg (THREE/BufferGeometry.)]
    (dotimes [i n]
      (let [b (* 2 i)]
        (aset cd b (aget (:clusters bundle) i))
        (aset cd (+ b 1) (/ (aget (:degrees bundle) i) 255.0))))
    (doto pg (.setAttribute "position" (THREE/BufferAttribute. pos 3))
      (.setAttribute "aFrom" (THREE/BufferAttribute. from 3))
      (.setAttribute "aClusterDeg" (THREE/BufferAttribute. cd 2))
      (.computeBoundingSphere))
    {:pts-geom pg :pts-pos pos :pts-from from}))

(defn build-instanced-edge-geom
  "Builds InstancedBufferGeometry stencil drawing curved edges in 1 draw call."
  [bundle]
  (let [ne (:n-edges bundle) mxyz (:manifold-xyz bundle)
        sp (js/Float32Array. (* 3 ne)) dp (js/Float32Array. (* 3 ne))
        sf (js/Float32Array. (* 3 ne)) df (js/Float32Array. (* 3 ne))
        meta (js/Float32Array. (* 3 ne))
        eg (THREE/InstancedBufferGeometry.)]
    (fill-edge-endpoints! sp dp mxyz (:edge-src bundle) (:edge-dst bundle))
    (.set sf sp) (.set df dp) (fill-edge-meta! meta bundle)
    (doto eg (.setAttribute "position"
                            (THREE/BufferAttribute. (make-line-stencil) 3))
      (.setAttribute "aSrc" (THREE/InstancedBufferAttribute. sp 3))
      (.setAttribute "aDst" (THREE/InstancedBufferAttribute. dp 3))
      (.setAttribute "aSrcFrom" (THREE/InstancedBufferAttribute. sf 3))
      (.setAttribute "aDstFrom" (THREE/InstancedBufferAttribute. df 3))
      (.setAttribute "aEdgeMeta" (THREE/InstancedBufferAttribute. meta 3))
      (.setDrawRange 0 28))
    (j/assoc! eg :instanceCount ne)
    {:edge-geom eg :src-pos sp :dst-pos dp :src-from sf :dst-from df}))

(defn bundle-centroids
  "Precomputes 8-cluster Float32Array centroids for all 3 3D projections."
  [bundle]
  (let [cl (:clusters bundle) n (:n-nodes bundle)]
    {:manifold (bezier/compute-centroids-flat (:manifold-xyz bundle) cl n 8)
     :pca (bezier/compute-centroids-flat (:pca-xyz bundle) cl n 8)
     :sphere (bezier/compute-centroids-flat (:sphere-xyz bundle) cl n 8)}))

(defn make-centroid-vec3s
  "Allocates an 8-element JS array of THREE.Vector3 for uniform upload."
  []
  (into-array (vec (repeatedly n-clusters #(THREE/Vector3.)))))

(defn blend-centroids!
  "Blends cur[0..23] and to[0..23] into cur in place before morph update."
  [^js cur ^js to alpha]
  (let [inv (- 1.0 (double alpha))]
    (dotimes [i (* 3 n-clusters)]
      (aset cur i (+ (* inv (aget cur i)) (* (double alpha) (aget to i)))))))

(defn write-centroid-vec3s!
  "Copies packed Float32Array centroid coordinates into THREE.Vector3 array."
  [^js vec3s ^js f32]
  (dotimes [c n-clusters]
    (let [b (* 3 c)]
      (.set ^js (aget vec3s c)
            (aget f32 b) (aget f32 (+ b 1)) (aget f32 (+ b 2))))))

(defn- node-vec3
  [^js coords idx]
  (let [b (* 3 idx)]
    [(aget coords b) (aget coords (+ b 1)) (aget coords (+ b 2))]))

(defn- centroid-vec3
  [^js f32 cid]
  (let [b (* 3 (mod (int cid) n-clusters))]
    [(aget f32 b) (aget f32 (+ b 1)) (aget f32 (+ b 2))]))

(defn- push-ego-curve!
  [^js out coords clus cen mode cs segs center-id cx cy cz nbr-id]
  (let [p1 (node-vec3 coords nbr-id)
        c0 (centroid-vec3 cen (aget clus center-id))
        c1 (centroid-vec3 cen (aget clus nbr-id))
        pts (bezier/sample-edge-curve
             mode [cx cy cz] p1
             {:curvature cs :segments segs :c-src c0 :c-dst c1})]
    (dotimes [s (dec (count pts))]
      (let [[ax ay az] (nth pts s) [bx by bz] (nth pts (inc s))]
        (.push out ax ay az bx by bz)))))

(defn build-ego-curve-geom
  "Builds golden 1-hop ego overlay lines matching the active Bézier curve."
  [bundle spec centroids-map node-id]
  (let [lay (:graph/layout spec)
        coords (case lay :pca (:pca-xyz bundle)
                     :sphere (:sphere-xyz bundle) (:manifold-xyz bundle))
        [cx cy cz] (node-vec3 coords node-id)
        nbrs (aget (:adj bundle) node-id)
        k (min 12 (alength nbrs))
        cen (get centroids-map lay (:manifold centroids-map))
        ^js out (array)]
    (dotimes [i k]
      (push-ego-curve! out coords (:clusters bundle) cen
                       (:graph/edge-curve spec) (:graph/curve-strength spec)
                       (:graph/curve-segments spec) node-id cx cy cz
                       (aget (aget nbrs i) 0)))
    (let [arr (js/Float32Array. out)]
      {:pos [cx cy cz] :k k
       :geom (doto (THREE/BufferGeometry.)
               (.setAttribute "position" (THREE/BufferAttribute. arr 3)))})))
