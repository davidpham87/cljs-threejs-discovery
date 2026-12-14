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
        "density ridges, density-normalized instanced histograms, Tukey 1.5*IQR "
        "box plots, and layered raincloud views.")
   :lesson/camera {:position [5.0 4.4 7.6] :fov 44}
   :lesson/target [0.0 0.45 0.0]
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
