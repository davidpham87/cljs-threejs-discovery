(ns discovery.blocks.catalog
  "Open pure .cljc registry and multimethod dispatch for IR chart blocks.
   Registers Wave 1 (6), Wave 2 (4), Wave 3 (4), Wave 4 (3),
   and Wave 5 (3): 20 total."
  (:require [discovery.blocks.chord :as chord]
            [discovery.blocks.circlepacking :as circlepacking]
            [discovery.blocks.d3graph :as d3graph]
            [discovery.blocks.elasticgraph :as elasticgraph]
            [discovery.blocks.erd :as erd]
            [discovery.blocks.flowgraph :as flowgraph]
            [discovery.blocks.heatmap :as heatmap]
            [discovery.blocks.imageslider :as imageslider]
            [discovery.blocks.maps :as maps]
            [discovery.blocks.matrix :as matrix]
            [discovery.blocks.movingbubbles :as movingbubbles]
            [discovery.blocks.particles :as particles]
            [discovery.blocks.radialgraph :as radialgraph]
            [discovery.blocks.sankey :as sankey]
            [discovery.blocks.scatter :as scatter]
            [discovery.blocks.sequence :as sequence]
            [discovery.blocks.timeseries :as timeseries]
            [discovery.blocks.tree :as tree]
            [discovery.blocks.treemap :as treemap]
            [discovery.blocks.violin :as violin]))

(def blocks
  "Ordered vector of registered block descriptor maps."
  [{:block/id :violin
    :block/title "Violin"
    :block/wave 1
    :block/category :distribution
    :block/description "Mirrored KDE silhouette with Tukey IQR box & whiskers."
    :block/default-engine :r3f-3d
    :block/default-data violin/default-data}
   {:block/id :scatter
    :block/title "Scatter"
    :block/wave 1
    :block/category :correlation
    :block/description "Normalized scatter points with 2D KDE contours."
    :block/default-engine :r3f-2d
    :block/default-data scatter/default-data}
   {:block/id :heatmap
    :block/title "Heatmap"
    :block/wave 1
    :block/category :matrix
    :block/description
    "Color-ramped :band grid heatmap with optional extrusion."
    :block/default-engine :r3f-3d
    :block/default-data heatmap/default-data}
   {:block/id :matrix
    :block/title "Matrix"
    :block/wave 1
    :block/category :matrix
    :block/description "Diverging correlation/adjacency matrix with labels."
    :block/default-engine :r3f-2d
    :block/default-data matrix/default-data}
   {:block/id :particles
    :block/title "Particles"
    :block/wave 1
    :block/category :morph
    :block/description "Pure 5x7 glyph/pattern sampler with GPU spring morph."
    :block/default-engine :r3f-3d
    :block/default-data particles/default-data}
   {:block/id :imageslider
    :block/title "Image Slider"
    :block/wave 1
    :block/category :comparison
    :block/description "Split before/after image comparison (SVG & GL wipe)."
    :block/default-engine :svg
    :block/default-data imageslider/default-data}
   {:block/id :timeseries
    :block/title "Timeseries"
    :block/wave 2
    :block/category :temporal
    :block/description "Multi-series :time scale lines with bisect focus."
    :block/default-engine :r3f-2d
    :block/default-data timeseries/default-data}
   {:block/id :chord
    :block/title "Chord"
    :block/wave 2
    :block/category :flow
    :block/description "Circular chord diagram with sub-arc ribbon slots."
    :block/default-engine :r3f-3d
    :block/default-data chord/default-data}
   {:block/id :sankey
    :block/title "Sankey"
    :block/wave 2
    :block/category :flow
    :block/description "Iterative relaxation flow diagram with cubic bands."
    :block/default-engine :r3f-3d
    :block/default-data sankey/default-data}
   {:block/id :maps
    :block/title "Maps"
    :block/wave 2
    :block/category :geo
    :block/description "Mercator choropleth with ear-clipped 3D extrusion."
    :block/default-engine :r3f-3d
    :block/default-data maps/default-data}
   {:block/id :tree
    :block/title "Tree"
    :block/wave 3
    :block/category :hierarchy
    :block/description "Reingold-Tilford tidy tree (H/V/radial + collapse)."
    :block/default-engine :r3f-2d
    :block/default-data tree/default-data}
   {:block/id :treemap
    :block/title "Treemap"
    :block/wave 3
    :block/category :hierarchy
    :block/description "Squarify treemap with containment & 3D extrusion."
    :block/default-engine :r3f-3d
    :block/default-data treemap/default-data}
   {:block/id :circlepacking
    :block/title "Circle Packing"
    :block/wave 3
    :block/category :hierarchy
    :block/description
    "Deterministic tangent-pair packing with SDF circle shader."
    :block/default-engine :r3f-2d
    :block/default-data circlepacking/default-data}
   {:block/id :movingbubbles
    :block/title "Moving Bubbles"
    :block/wave 3
    :block/category :temporal
    :block/description "Timeline state foci transitions with scrubber."
    :block/default-engine :r3f-2d
    :block/default-data movingbubbles/default-data}
   {:block/id :d3graph
    :block/title "D3 Graph"
    :block/wave 4
    :block/category :network
    :block/description
    "Force network with drag-pinning and @cosmograph/cosmos backend hint."
    :block/default-engine :r3f-2d
    :block/default-data d3graph/default-data}
   {:block/id :elasticgraph
    :block/title "Elastic Graph"
    :block/wave 4
    :block/category :network
    :block/description
    "Grouped network with collapsible supernodes and convex hulls."
    :block/default-engine :r3f-2d
    :block/default-data elasticgraph/default-data}
   {:block/id :radialgraph
    :block/title "Radial Graph"
    :block/wave 4
    :block/category :network
    :block/description
    "Concentric BFS hop rings re-rootable by focus and centrality metric."
    :block/default-engine :r3f-2d
    :block/default-data radialgraph/default-data}
   {:block/id :sequence
    :block/title "Sequence"
    :block/wave 5
    :block/category :diagram
    :block/description
    "Mermaid sequenceDiagram with lifelines, activations, frames, and notes."
    :block/default-engine :r3f-2d
    :block/default-data sequence/default-data}
   {:block/id :erd
    :block/title "ERD"
    :block/wave 5
    :block/category :diagram
    :block/description
    "Mermaid erDiagram table cards with PK/FK/UK & crow's-foot cardinality."
    :block/default-engine :r3f-2d
    :block/default-data erd/default-data}
   {:block/id :flowgraph
    :block/title "Flowgraph"
    :block/wave 5
    :block/category :diagram
    :block/description
    "Sugiyama DAG flowchart with shapes, swimlanes, and optional ELK seam."
    :block/default-engine :r3f-2d
    :block/default-data flowgraph/default-data}])

(def by-id
  "Lookup map from :block/id keyword to block descriptor map."
  (into {} (map (juxt :block/id identity)) blocks))

(def block-ids
  "Ordered vector of all registered block ID keywords."
  (mapv :block/id blocks))

(defmulti build-block
  "Open multimethod building a canonical Plot IR map for block-id."
  (fn [block-id _data _opts] block-id))

(defmethod build-block :violin [_ data opts] (violin/build-ir data opts))
(defmethod build-block :scatter [_ data opts] (scatter/build-ir data opts))
(defmethod build-block :heatmap [_ data opts] (heatmap/build-ir data opts))
(defmethod build-block :matrix [_ data opts] (matrix/build-ir data opts))
(defmethod build-block :particles [_ data opts] (particles/build-ir data opts))
(defmethod build-block :imageslider [_ data opts]
  (imageslider/build-ir data opts))
(defmethod build-block :timeseries [_ data opts]
  (timeseries/build-ir data opts))
(defmethod build-block :chord [_ data opts] (chord/build-ir data opts))
(defmethod build-block :sankey [_ data opts] (sankey/build-ir data opts))
(defmethod build-block :maps [_ data opts] (maps/build-ir data opts))
(defmethod build-block :tree [_ data opts] (tree/build-ir data opts))
(defmethod build-block :treemap [_ data opts] (treemap/build-ir data opts))
(defmethod build-block :circlepacking [_ data opts]
  (circlepacking/build-ir data opts))
(defmethod build-block :movingbubbles [_ data opts]
  (movingbubbles/build-ir data opts))
(defmethod build-block :d3graph [_ data opts] (d3graph/build-ir data opts))
(defmethod build-block :elasticgraph [_ data opts]
  (elasticgraph/build-ir data opts))
(defmethod build-block :radialgraph [_ data opts]
  (radialgraph/build-ir data opts))
(defmethod build-block :sequence [_ data opts] (sequence/build-ir data opts))
(defmethod build-block :erd [_ data opts] (erd/build-ir data opts))
(defmethod build-block :flowgraph [_ data opts]
  (flowgraph/build-ir data opts))

(defmethod build-block :default
  [block-id _ _]
  (throw (ex-info (str "Unknown IR block: " block-id)
                  {:block/id block-id :known block-ids})))

(defn build-default
  "Builds canonical Plot IR for block-id using its built-in sample data."
  ([block-id] (build-default block-id {}))
  ([block-id opts]
   (if-let [spec (get by-id block-id)]
     (build-block block-id (:block/default-data spec) (or opts {}))
     (build-block block-id nil (or opts {})))))
