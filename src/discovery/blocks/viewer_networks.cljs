(ns discovery.blocks.viewer-networks
  "Pure prop-driven interactive network controls for Wave 4 IR blocks
   (d3graph, elasticgraph, radialgraph). Zero atom or cosmos-ir coupling.")

(def metrics
  "Selectable centrality / link-analysis metric keys."
  [:pagerank :degree :closeness :betweenness :hub :authority])

(defn- metric-switcher
  [active-metric on-metric]
  [:div.control-group
   [:span.control-label "Node Metric"]
   [:div.choice-row {:role "group" :aria-label "Node metric"}
    (for [m metrics]
      ^{:key m}
      [:button.choice-btn
       {:type "button"
        :aria-pressed (= m active-metric)
        :on-click #(when on-metric (on-metric m))}
       (name m)])]])

(defn- cosmos-hint-box
  [plot-ir]
  (let [m (:ir/meta plot-ir)
        n (:d3graph/node-count m 0)
        e (:d3graph/edge-count m 0)
        p-cnt (count (:d3graph/pinned-ids m))]
    [:div.control-group
     [:span.control-label "GPU Backend Hint"]
     [:small (str "@cosmograph/cosmos@2.6.1 (" n "n / " e "e, "
                  p-cnt " pinned)")]]))

(defn- first-graph-node-id
  [plot-ir]
  (first (sort (keys (get-in plot-ir [:ir/meta :d3graph/positions])))))

(defn- pin-action-row
  [target-id pin-cnt on-pin on-clear-pins]
  [:div.control-group
   [:span.control-label "Drag-Pin Nodes"]
   [:div.choice-row
    [:button.choice-btn
     {:type "button"
      :disabled (nil? target-id)
      :on-click #(when (and on-pin target-id)
                   (on-pin target-id [0.22 0.78]))}
     (if target-id (str "Pin " target-id) "No Nodes")]
    [:button.choice-btn
     {:type "button"
      :disabled (zero? pin-cnt)
      :on-click #(when on-clear-pins (on-clear-pins))}
     (str "Reset Pins (" pin-cnt ")")]]])

(defn d3graph-controls
  "Controls for :d3graph using plain immutable props and callbacks."
  [{:keys [metric pinned-ids on-metric on-pin on-clear-pins]} plot-ir]
  [:<>
   [metric-switcher (or metric :pagerank) on-metric]
   [pin-action-row (first-graph-node-id plot-ir) (count pinned-ids)
    on-pin on-clear-pins]
   [cosmos-hint-box plot-ir]])

(defn- group-toggle-btn
  [gid collapsed-groups on-toggle-group]
  (let [col? (contains? (or collapsed-groups #{}) gid)]
    ^{:key gid}
    [:button.choice-btn
     {:type "button"
      :aria-pressed col?
      :on-click #(when on-toggle-group (on-toggle-group gid))}
     (if col? (str "Expand " gid) (str "Collapse " gid))]))

(defn elasticgraph-controls
  "Controls for :elasticgraph using plain immutable props and callbacks."
  [{:keys [collapsed-groups show-hulls? on-toggle-group on-toggle-hulls]}
   plot-ir]
  (let [groups (get-in plot-ir [:ir/meta :elastic/groups] [])]
    [:<>
     [:div.control-group
      [:span.control-label "Community Groups"]
      [:div.choice-row {:role "group" :aria-label "Toggle groups"}
       (for [gid groups]
         (group-toggle-btn gid collapsed-groups on-toggle-group))]]
     [:label.control-group.toggle-row
      [:input {:type "checkbox"
               :checked (not= false show-hulls?)
               :on-change #(when on-toggle-hulls
                             (on-toggle-hulls (.. % -target -checked)))}]
      [:span.control-label "Show Convex Hulls"]]]))

(defn radialgraph-controls
  "Controls for :radialgraph using plain immutable props and callbacks."
  [{:keys [metric on-metric on-focus]} plot-ir]
  (let [ids (get-in plot-ir [:ir/meta :radial/node-ids] [])
        cur (get-in plot-ir [:ir/meta :radial/focus])]
    [:<>
     [:label.control-group {:for "ir-radial-focus"}
      [:span.control-label "Focus Root"]
      [:select {:id "ir-radial-focus"
                :value (or cur "")
                :on-change #(when on-focus (on-focus (.. % -target -value)))}
       (for [nid ids]
         ^{:key nid}
         [:option {:value nid} nid])]]
     [metric-switcher (or metric :pagerank) on-metric]]))
