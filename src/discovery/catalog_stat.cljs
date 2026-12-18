(ns discovery.catalog-stat
  "Catalog descriptor for Lesson 12: Statistical Distributions in 3D."
  (:require [discovery.lessons.data.stat-distributions :as d12]
            [discovery.lessons.guides :as guides]
            [discovery.lessons.scenes.stat-distributions :as s12]
            [discovery.lessons.solutions :as solutions]))

(def lesson
  "Open namespaced lesson map for :12-stat-distributions."
  {:lesson/id :12-stat-distributions
   :lesson/number "12"
   :lesson/title "Statistical Distributions: Density, Histogram & Box Plots"
   :lesson/level "Extension"
   :lesson/concept
   (str "Compare multiple probability distributions in 3D using Gaussian KDE "
        "density ridges, density-normalized instanced histograms, Tukey "
        "1.5*IQR box plots, and layered raincloud views.")
   :lesson/camera {:position [5.75 5.20 9.15] :fov 45}
   :lesson/target [-0.15 0.15 0.05]
   :lesson/background "#060b16"
   :lesson/aria-description
   (str "Interactive 3D statistical distribution gallery comparing up to five "
        "groups via extruded Gaussian KDE ridges, instanced histograms, Tukey "
        "box plots with outliers, or composite rainclouds across shared axes.")
   :lesson/defaults d12/defaults
   :lesson/controls
   [{:control/key :stat/plot-type :control/label "Plot Type"
     :control/type :choice
     :control/options [{:value :density :label "Density (KDE)"}
                       {:value :histogram :label "Histogram"}
                       {:value :boxplot :label "Box Plot"}
                       {:value :raincloud :label "Raincloud"}]}
     {:control/key :stat/dataset :control/label "Dataset"
      :control/type :choice
      :control/options [{:value :api-latency :label "ML Latency (ms)"}
                        {:value :climate-temps :label "Alpine Temps (°C)"}
                        {:value :ab-conversion :label "Checkout ($)"}]}
     {:control/key :stat/facet-mode :control/label "Facet Small Multiples"
      :control/type :choice
      :control/options [{:value :none :label "Single Panel"}
                        {:value :cols :label "2 Columns (1×2)"}
                        {:value :grid :label "2×2 Facet Grid"}]}
     {:control/key :stat/draw-mode :control/label "Random Draw Animation"
      :control/type :choice
      :control/options [{:value :off :label "Off"}
                        {:value :histogram-fill :label "Fill Histograms"}
                        {:value :leaf-towers :label "Leaf Towers"}]}
     {:control/key :stat/animate-transition? :control/label "Animate Transition"
      :control/type :toggle}
     {:control/key :stat/epoch :control/label "Transition Epoch (t)"
      :control/type :range :control/min 0.0 :control/max 1.0
      :control/step 0.05 :control/unit " t"}
     {:control/key :stat/transition-speed :control/label "Transition Speed"
      :control/type :range :control/min 0.2 :control/max 2.5
      :control/step 0.1 :control/unit "×"}
    {:control/key :stat/group-count :control/label "Distributions Shown"
     :control/type :range :control/min 2 :control/max 5
     :control/step 1 :control/unit " grp"}
    {:control/key :stat/layout-mode :control/label "Lane Depth Mode"
     :control/type :choice
     :control/options [{:value :ridgeline :label "3D Ridgeline"}
                       {:value :overlaid :label "Tight Lanes"}]}
    {:control/key :stat/bandwidth-scale :control/label "KDE Bandwidth Scale"
     :control/type :range :control/min 0.40 :control/max 2.00
     :control/step 0.05 :control/unit "×"}
    {:control/key :stat/bin-count :control/label "Histogram Bins"
     :control/type :range :control/min 8 :control/max 32
     :control/step 4 :control/unit " bins"}
    {:control/key :stat/show-rug? :control/label "Show Raw Rug Dots"
     :control/type :toggle}
    {:control/key :stat/show-markers? :control/label "Median & Mean Markers"
     :control/type :toggle}]
   :lesson/data-fn d12/scene-spec
   :lesson/scene s12/scene
   :lesson/guide (get guides/guides :12-stat-distributions)
   :lesson/solutions (get solutions/by-lesson :12-stat-distributions)})
