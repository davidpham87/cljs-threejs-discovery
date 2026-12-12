(ns discovery.lessons.scenes.l07-procedural-instancing
  "Lesson 7 R3F scene: Custom revolved THREE/LatheGeometry with deterministic
   r3f/use-dispose! cleanup, paired with 40-320 orbiting shards rendered in a
   single GPU draw call via [:instancedMesh]."
  (:require ["react" :as react]
            ["three" :as THREE]
            ["@react-three/fiber" :as r3f-lib]
            [discovery.lessons.data.l07-procedural-instancing :as data]
            [discovery.math :as m]
            [discovery.r3f :as r3f]))

(def ^:private seed-stride 7)

(defn- build-seed-buffer
  "Precomputes static per-shard seed scalars into a flat Float32Array once per
   (count, orbit-radius) change so useFrame performs zero Clojure allocations."
  [cnt rad]
  (let [buf (js/Float32Array. (* cnt seed-stride))]
    (dotimes [i cnt]
      (let [{:seed/keys [azimuth0 radius y-base bob-amp speed phase scale]}
            (data/shard-seed i cnt rad)
            base (* i seed-stride)]
        (aset buf base azimuth0)
        (aset buf (+ base 1) radius)
        (aset buf (+ base 2) y-base)
        (aset buf (+ base 3) bob-amp)
        (aset buf (+ base 4) speed)
        (aset buf (+ base 5) phase)
        (aset buf (+ base 6) scale)))
    buf))

(defn- apply-swarm-transforms!
  [^js inst-mesh ^js dummy-obj ^js seed-buf cnt t]
  (dotimes [i cnt]
    (let [base (* i seed-stride)
          az0 (aget seed-buf base)
          radius (aget seed-buf (+ base 1))
          y-base (aget seed-buf (+ base 2))
          bob-amp (aget seed-buf (+ base 3))
          speed (aget seed-buf (+ base 4))
          phase (aget seed-buf (+ base 5))
          sc (aget seed-buf (+ base 6))
          az (+ az0 (* speed t))
          x (* radius (js/Math.cos az))
          z (* radius (js/Math.sin az))
          y (+ y-base (* bob-amp (js/Math.sin (+ phase (* t 1.4)))))
          rx (+ phase (* t 1.2))
          ry (+ az (* t 0.8))
          rz (* 0.5 (js/Math.sin (+ phase t)))]
      (r3f/apply-instance! inst-mesh i dummy-obj x y z rx ry rz sc (* 1.45 sc) sc)))
  (r3f/mark-instances-dirty! inst-mesh))

(defn- procedural-vessel-and-swarm
  [{:keys [profile segments count orbit-radius paused?]}]
  (let [vessel-ref (react/useRef nil)
        inst-ref (react/useRef nil)
        elapsed-ref (react/useRef 0.0)
        dummy-obj (react/useMemo #(THREE/Object3D.) #js [])
        scratch-color (react/useMemo #(THREE/Color.) #js [])
        seed-buf (react/useMemo #(build-seed-buffer count orbit-radius)
                                #js [count orbit-radius])
        lathe-geom (react/useMemo
                    (fn []
                      (let [pts (data/vessel-profile-points profile)
                            vec2s (into-array
                                   (map (fn [[r y]] (THREE/Vector2. r y)) pts))]
                        (doto (THREE/LatheGeometry. vec2s segments)
                          (.computeVertexNormals))))
                    #js [profile segments])]
    (r3f/use-dispose! lathe-geom)

    (react/useEffect
     (fn []
       (when-let [inst (.-current inst-ref)]
         (dotimes [i count]
           (let [[r g b] (data/shard-color i count)]
             (r3f/set-instance-color! inst i scratch-color r g b)))
         (r3f/mark-instance-colors-dirty! inst)
         (apply-swarm-transforms! inst dummy-obj seed-buf count (.-current elapsed-ref)))
       js/undefined)
     #js [count orbit-radius seed-buf])

    (r3f-lib/useFrame
     (fn [_state delta]
       (when-not paused?
         (let [dt (m/clamp delta 0.0 0.05)
               t (+ (.-current elapsed-ref) dt)]
           (set! (.-current elapsed-ref) t)
           (when-let [vessel (.-current vessel-ref)]
             (r3f/set-rotation! vessel 0.0 (* 0.24 t) 0.0))
           (when-let [inst (.-current inst-ref)]
             (apply-swarm-transforms! inst dummy-obj seed-buf count t)))))
     0)

    [:group
     [:mesh {:ref vessel-ref
             :geometry lathe-geom
             :cast-shadow true
             :receive-shadow true}
      [:meshStandardMaterial {:color "#cbd5e1"
                              :roughness 0.22
                              :metalness 0.80
                              :side THREE/DoubleSide}]]
     ^{:key count}
     [:instancedMesh {:ref inst-ref
                      :args [nil nil count]
                      :cast-shadow true
                      :frustum-culled false}
      [:octahedronGeometry {:args [0.12 0]}]
      [:meshStandardMaterial {:roughness 0.25
                              :metalness 0.65}]]]))

(defn scene
  [{:keys [params paused?]}]
  (let [spec (data/scene-spec params)
        {:vessel/keys [profile segments]
         :swarm/keys [count orbit-radius]} spec]
    [:group
     [:ambientLight {:intensity 0.5}]
     [:directionalLight {:position [6 9 5]
                         :intensity 1.85
                         :cast-shadow true
                         "shadow-mapSize-width" 1024
                         "shadow-mapSize-height" 1024
                         "shadow-bias" -0.0005}]
     [:pointLight {:position [-4 3.5 3]
                   :intensity 1.4
                   :decay 0
                   :color "#38bdf8"}]
     [:pointLight {:position [3.5 2.0 -4]
                   :intensity 1.2
                   :decay 0
                   :color "#a78bfa"}]
     [:mesh {:position [0 -0.08 0]
             :receive-shadow true}
      [:cylinderGeometry {:args [1.4 1.55 0.16 48]}]
      [:meshStandardMaterial {:color "#1e293b"
                              :roughness 0.72
                              :metalness 0.25}]]
     [:gridHelper {:args [12 12 "#334155" "#1e293b"]
                   :position [0 -0.16 0]}]
     [:f> procedural-vessel-and-swarm
      {:profile profile
       :segments segments
       :count count
       :orbit-radius orbit-radius
       :paused? paused?}]]))
