(ns discovery.render.r3f-sdf-text
  "GPU SDF text renderer backed by transitively locked troika-three-text.
   Exposes pure-data label-plan metadata testable in Node without WebGL."
  (:require ["react" :as react]
            ["troika-three-text" :refer [Text]]
            [applied-science.js-interop :as j]
            [discovery.platform :as p]
            [discovery.text-metrics :as tm]))

(defn- anchor->troika-x
  [anchor]
  (case (or anchor "middle")
    "start" "left"
    "left" "left"
    "end" "right"
    "right" "right"
    "center"))

(defn- safe-font-size
  [px ortho?]
  (let [raw (if (p/finite? px) (double px) 12.0)
        clamped (max 6.0 (min 28.0 raw))]
    (if ortho?
      (* clamped 0.0022)
      (* clamped 0.013))))

(defn- label-box-metrics
  [txt px world-fs]
  (let [bbox (tm/text-bbox txt {:font-size px})
        scale (/ world-fs px)]
    {:line-count (:line-count bbox)
     :est-width (* (:width bbox) scale)
     :est-height (* (:height bbox) scale)}))

(defn- valid-pos3?
  [pos]
  (and (sequential? pos) (>= (count pos) 3)
       (p/finite? (nth pos 0))
       (p/finite? (nth pos 1))
       (p/finite? (nth pos 2))))

(defn- build-label-spec
  [{:keys [id text fill font-size anchor opacity]} p-vec ortho?]
  (let [txt (if (nil? text) "" (str text))
        px (max 6.0 (min 28.0 (if (p/finite? font-size)
                                (double font-size) 12.0)))
        op (if (p/finite? opacity) (max 0.0 (min 1.0 (double opacity))) 1.0)
        world-fs (safe-font-size px ortho?)
        ax (anchor->troika-x anchor)]
    (merge {:id id :text txt
            :position [(double (nth p-vec 0)) (double (nth p-vec 1))
                       (double (nth p-vec 2))]
            :font-size world-fs :font-size-px px :opacity op
            :color (or fill "#e2e8f0")
            :anchor-x ax :anchor-y "middle" :text-align ax
            :renderer :troika-sdf}
           (label-box-metrics txt px world-fs))))

(defn label-plan
  "Builds a pure, WebGL-free SDF text plan map from a render-plan label item.
   Returns nil when :pos has non-finite coords. Safe to call in Node tests."
  ([lb] (label-plan lb false))
  ([lb ortho?]
   (let [p-vec (if (nil? (:pos lb)) [0.0 0.0 0.0] (:pos lb))]
     (when (valid-pos3? p-vec)
       (build-label-spec lb p-vec ortho?)))))

(defn- apply-troika-props!
  [^js inst spec]
  (j/assoc! inst
            :text (:text spec)
            :fontSize (:font-size spec)
            :color (:color spec)
            :fillOpacity (:opacity spec)
            :anchorX (:anchor-x spec)
            :anchorY (:anchor-y spec)
            :textAlign (:text-align spec)
            :outlineWidth (* 0.06 (:font-size spec))
            :outlineColor "#020617"
            :depthOffset -1
            :sdfGlyphSize 64)
  (when (fn? (.-sync inst))
    (.sync inst)))

(defn- make-troika-text
  []
  (let [^js t (Text.)]
    (j/assoc! t :frustumCulled true)
    t))

(defn sdf-text-el
  "Renders one SDF GPU text label using troika-three-text Text, disposing
   the GPU resource cleanly on unmount."
  [lb ortho?]
  (let [spec (label-plan lb ortho?)
        inst (react/useMemo make-troika-text #js [])]
    (react/useEffect
     (fn []
       (when spec (apply-troika-props! inst spec))
       js/undefined)
     #js [inst (:text spec) (:font-size spec) (:color spec)
          (:opacity spec) (:anchor-x spec) (:text-align spec)])
    (react/useEffect
     (fn []
       (fn []
         (when (and inst (fn? (.-dispose inst)))
           (.dispose inst))))
     #js [inst])
    (when spec
      [:primitive {:object inst :position (:position spec)}])))

(defn sdf-labels-batch
  "Renders a collection of plan label maps via troika-three-text SDF."
  ([labels] (sdf-labels-batch labels false))
  ([labels ortho?]
   (for [lb labels
         :when (and (seq (str (:text lb))) (some? (label-plan lb ortho?)))]
     ^{:key (:id lb)}
     [:f> sdf-text-el lb ortho?])))
