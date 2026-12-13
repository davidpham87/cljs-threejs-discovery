(ns discovery.r3f
  "Thin host boundary for React Three Fiber and Three.js object/instance mutations."
  (:require ["react" :as react]
            ["@react-three/fiber" :as r3f-lib]
            ["@react-three/drei/core/OrbitControls" :refer [OrbitControls]]
            ["@react-three/drei/web/Html" :refer [Html]]
            [applied-science.js-interop :as j]
            [reagent.core :as r]))

(defonce canvas
  (r/adapt-react-class (j/get r3f-lib :Canvas)))

(defonce orbit-controls
  (r/adapt-react-class OrbitControls))

(defonce html
  (r/adapt-react-class Html))

(defn use-dispose!
  "Disposes a Three.js resource when it changes or when the component unmounts."
  [resource]
  (react/useEffect
   (fn []
     (fn []
       (when resource
         (.dispose ^js resource))))
   #js [resource]))

(defn set-position!
  "Sets obj.position to [x y z] without allocating."
  [obj x y z]
  (when-let [^js pos (j/get obj :position)]
    (.set pos x y z)))

(defn set-rotation!
  "Sets obj.rotation Euler angles to [x y z] without allocating."
  [obj x y z]
  (when-let [^js rot (j/get obj :rotation)]
    (.set rot x y z)))

(defn set-scale!
  "Sets obj.scale uniformly to s or non-uniformly to [x y z] without allocating."
  ([obj s]
   (set-scale! obj s s s))
  ([obj x y z]
   (when-let [^js sc (j/get obj :scale)]
     (.set sc x y z))))

(defn set-emissive-rgb!
  "Updates mesh.material.emissive via .setRGB without allocating a new THREE.Color."
  [mesh r g b]
  (when-let [^js mat (j/get mesh :material)]
    (when-let [^js emissive (j/get mat :emissive)]
      (.setRGB emissive r g b))))

(defn apply-instance!
  "Updates dummy-obj transform and writes its matrix into inst-mesh at idx."
  [inst-mesh idx dummy-obj x y z rx ry rz sx sy sz]
  (when (and inst-mesh dummy-obj)
    (set-position! dummy-obj x y z)
    (set-rotation! dummy-obj rx ry rz)
    (set-scale! dummy-obj sx sy sz)
    (.updateMatrix ^js dummy-obj)
    (.setMatrixAt ^js inst-mesh idx (j/get dummy-obj :matrix))))

(defn mark-instances-dirty!
  "Flags inst-mesh.instanceMatrix for GPU upload."
  [inst-mesh]
  (when-let [^js m (j/get inst-mesh :instanceMatrix)]
    (j/assoc! m :needsUpdate true)))

(defn set-instance-color!
  "Updates inst-mesh color at idx using scratch-color without allocating."
  [inst-mesh idx scratch-color r g b]
  (when (and inst-mesh scratch-color)
    (.setRGB ^js scratch-color r g b)
    (.setColorAt ^js inst-mesh idx scratch-color)))

(defn set-instance-hex-color!
  "Updates inst-mesh color at idx from a CSS hex string using scratch-color."
  [inst-mesh idx scratch-color hex]
  (when (and inst-mesh scratch-color hex)
    (.set ^js scratch-color hex)
    (.setColorAt ^js inst-mesh idx scratch-color)))

(defn mark-instance-colors-dirty!
  "Flags inst-mesh.instanceColor for GPU upload."
  [inst-mesh]
  (when-let [^js c (j/get inst-mesh :instanceColor)]
    (j/assoc! c :needsUpdate true)))
