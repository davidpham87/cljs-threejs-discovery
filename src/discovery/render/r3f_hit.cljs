(ns discovery.render.r3f-hit
  "Drag hit-handles and ray-plane intersection helpers for interactive
   R3F network node pinning. Pure math helpers are testable in Node."
  (:require ["react" :as react]
            ["three" :as THREE]
            [applied-science.js-interop :as j]
            [discovery.layouts.graph-layout :as gl]
            [discovery.platform :as p]
            [discovery.r3f :as r3f]))

(defn ray->plane-xy
  "Intersects a ray {:origin :direction} with z = z-plane.
   Returns [px py] or nil for parallel, non-finite, or behind-camera rays."
  [ray z-plane]
  (let [o (and ray (j/get ray :origin))
        d (and ray (j/get ray :direction))
        ox (when o (j/get o :x)) oy (when o (j/get o :y))
        oz (when o (j/get o :z)) dx (when d (j/get d :x))
        dy (when d (j/get d :y)) dz (when d (j/get d :z))]
    (when (and (every? p/finite? [ox oy oz dx dy dz z-plane])
               (> (p/abs dz) 1e-6))
      (let [t (/ (- (double z-plane) (double oz)) (double dz))]
        (when (and (p/finite? t) (>= t 0.0))
          (let [px (+ (double ox) (* t (double dx)))
                py (+ (double oy) (* t (double dy)))]
            (when (and (p/finite? px) (p/finite? py))
              [px py])))))))

(defn event->xy
  "Extracts [x y] on z-plane from an R3F pointer event's ray or point."
  [^js e z-plane]
  (if-let [ray (and e (.-ray e))]
    (ray->plane-xy ray z-plane)
    (when-let [pt (and e (.-point e))]
      (let [px (j/get pt :x)
            py (j/get pt :y)]
        (when (and (p/finite? px) (p/finite? py))
          [(double px) (double py)])))))

(defn world->unit-2d
  "Maps world [px py] into clamped unit [0..1]^2 coordinates for vp/engine."
  [[px py] vp engine]
  (let [[vw vh _] vp]
    (when (and (p/finite? vw) (p/finite? vh)
               (pos? (double vw)) (pos? (double vh))
               (p/finite? px) (p/finite? py))
      (let [ux (if (= engine :r3f-2d) (/ px vw) (+ 0.5 (/ px vw)))
            uy (if (= engine :r3f-2d) (/ py vh) (+ 0.5 (/ py vh)))]
        (when (and (p/finite? ux) (p/finite? uy))
          (gl/clamp-pin [ux uy] 0.06))))))

(defn set-hit-capture!
  "Safely calls setPointerCapture or releasePointerCapture, ignoring
   synthetic DOMExceptions when a pointer is not active."
  [^js e capture?]
  (when-let [^js t (and e (.-target e))]
    (let [pid (.-pointerId e)]
      (when (some? pid)
        (try
          (if (and capture? (fn? (.-setPointerCapture t)))
            (.setPointerCapture t pid)
            (when (and (not capture?) (fn? (.-releasePointerCapture t)))
              (.releasePointerCapture t pid)))
          (catch :default _ nil))))))

(defn- make-pin-callback
  [node-id node-z vp engine on-pin-node]
  (fn [^js e]
    (when-let [xy (event->xy e node-z)]
      (when-let [u (world->unit-2d xy vp engine)]
        (on-pin-node node-id u)))))

(defn- hit-pointer-props
  [node-id node-z drag-ref vp engine on-pin-node]
  (let [pin! (make-pin-callback node-id node-z vp engine on-pin-node)
        end! (fn [^js e]
               (when (= (.-current drag-ref) node-id)
                 (set-hit-capture! e false)
                 (set! (.-current drag-ref) nil)))]
    {:on-pointer-down (fn [^js e]
                        (.stopPropagation e)
                        (set! (.-current drag-ref) node-id)
                        (set-hit-capture! e true)
                        (pin! e))
     :on-pointer-move (fn [^js e]
                        (when (= (.-current drag-ref) node-id)
                          (.stopPropagation e)
                          (pin! e)))
     :on-pointer-up end!
     :on-pointer-cancel end!}))

(defn- node-hit-handles-layer
  [{:keys [points vp engine on-pin-node]}]
  (let [geom (react/useMemo #(THREE/CircleGeometry. 1.0 12) #js [])
        mat (react/useMemo
             #(THREE/MeshBasicMaterial.
               #js {:transparent true :opacity 0.0 :depthWrite false})
             #js [])
        drag-ref (react/useRef nil)]
    (r3f/use-dispose! geom)
    (r3f/use-dispose! mat)
    (into [:<>]
          (for [{:keys [id node-id pos r]} points :when node-id
                :let [s (max 0.03 (* 1.6 r)) [px py pz] pos]]
            ^{:key (str "hit-" id)}
            [:mesh (merge {:position [px py (+ pz 0.01)]
                           :scale [s s 1.0]
                           :geometry geom :material mat}
                          (hit-pointer-props node-id pz drag-ref vp engine
                                             on-pin-node))]))))

(defn node-hit-handles
  "Renders invisible pointer hit targets for draggable network nodes."
  [points vp engine on-pin-node]
  (when on-pin-node
    [:f> node-hit-handles-layer
     {:points points :vp vp :engine engine :on-pin-node on-pin-node}]))
