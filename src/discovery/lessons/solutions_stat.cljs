(ns discovery.lessons.solutions-stat
  "Clickable exercise solutions for Lesson 12 (Statistical Distributions).
   Zero Three.js, React, Reagent, r3f, or DOM imports.")

(def by-lesson
  "Map from :12-stat-distributions to clickable exercise solution maps."
  {:12-stat-distributions
   [{:solution/id :stat-ex1-bimodal-kde
     :solution/lesson-id :12-stat-distributions
     :solution/exercise-index 0
     :solution/title "Reveal Bimodal & Skewed KDE Ridges with Sharp Bandwidth"
     :solution/summary
     (str "Sets :stat/bandwidth-scale to 0.75 across all 5 ML Inference "
          "Latency groups so Gaussian KDE resolves the double peak in Bimodal "
          "Cache and the heavy right tail in Batch Queue.")
     :solution/watch-for
     (str "The amber Bimodal Cache ridge splits into two clean crests at ~22ms "
          "and ~58ms while cyan Edge Quant stays sharp with outliers.")
     :solution/code
     (str ";; discovery.distributions/silverman-bandwidth + kde-curve\n"
          "(let [bw (* 0.75 (silverman-bandwidth xs summary domain))]\n"
          "  (kde-curve xs bw domain 64))")
     :solution/params {:stat/plot-type :density
                       :stat/dataset :api-latency
                       :stat/facet-mode :none
                       :stat/animate-transition? false
                       :stat/epoch 0.0
                       :stat/group-count 5
                       :stat/bandwidth-scale 0.75
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? true
                       :stat/show-markers? true}}

    {:solution/id :stat-ex2-grouped-histograms
     :solution/lesson-id :12-stat-distributions
     :solution/exercise-index 1
     :solution/title "Compare 24-Bin Density Histograms on Alpine Temperatures"
     :solution/summary
     (str "Switches to density-normalized 24-bin 3D bars across 5 Alpine "
          "elevation zones so every group's total bar area sums strictly to "
          "1.0 along shared Y axes.")
     :solution/watch-for
     (str "120 instanced histogram columns damp cleanly into staggered Z "
          "lanes, showing mirrored left skew in Urban Heat vs. Valley peaks.")
     :solution/code
     (str ";; discovery.distributions/histogram-bins\n"
          "{:bin/count c :bin/density (/ (double c) (* n bin-width))}\n"
          ";; Every group satisfies sum(bin/density * bin/width) == 1.0")
     :solution/params {:stat/plot-type :histogram
                       :stat/dataset :climate-temps
                       :stat/facet-mode :none
                       :stat/animate-transition? false
                       :stat/epoch 0.0
                       :stat/group-count 5
                       :stat/bin-count 24
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? false
                       :stat/show-markers? true}}

    {:solution/id :stat-ex3-tukey-boxplots
     :solution/lesson-id :12-stat-distributions
     :solution/exercise-index 2
     :solution/title "Inspect 3D Tukey Box Plots, Whiskers & Outliers"
     :solution/summary
     (str "Renders exact Hyndman-Fan Q1–Q3 boxes, white median dividers, "
          "golden mean octahedra, 1.5*IQR whiskers, and outlier spheres "
          "for Checkout Session Value ($).")
     :solution/watch-for
     (str "Notice how VIP Tier pulls its golden Mean diamond right of the "
          "Median (positive skew) while outliers detach past whiskers.")
     :solution/code
     (str ";; discovery.distributions/tukey-summary\n"
          "(let [iqr (- q3 q1)\n"
          "      lf (- q1 (* 1.5 iqr)) uf (+ q3 (* 1.5 iqr))]\n"
          "  {:whisker-low wlo :q1 q1 :median med :q3 q3 :outliers outs})")
     :solution/params {:stat/plot-type :boxplot
                       :stat/dataset :ab-conversion
                       :stat/facet-mode :none
                       :stat/animate-transition? false
                       :stat/epoch 0.0
                       :stat/group-count 5
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? true
                       :stat/show-markers? true}}

    {:solution/id :stat-ex4-raincloud-composite
     :solution/lesson-id :12-stat-distributions
     :solution/exercise-index 3
     :solution/title "Combine Density + Box Plot + Rug into a 3D Raincloud"
     :solution/summary
     (str "Layers each group's smoothed KDE cloud slightly behind its front "
          "Tukey boxplot and floor rug scatter along a shared X domain—fixing "
          "boxplot blindness to multimodality.")
     :solution/watch-for
     (str "In Bimodal Cache, the IQR box spans both humps as a single wide "
          "rectangle while the KDE cloud behind reveals the missing saddle.")
     :solution/code
     (str ";; discovery.lessons.scenes.stat-distributions (Raincloud pair):\n"
          "[:group {:position [0 0 (- z 0.14)]} [kde-ridge-mesh grp]]\n"
          "[:group {:position [0 0 (+ z 0.18)]} [tukey-boxplot grp]]")
     :solution/params {:stat/plot-type :raincloud
                       :stat/dataset :api-latency
                       :stat/facet-mode :none
                       :stat/animate-transition? false
                       :stat/epoch 0.0
                       :stat/group-count 5
                       :stat/bandwidth-scale 0.85
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? true
                       :stat/show-markers? true}}

    {:solution/id :stat-ex5-faceted-grid
     :solution/lesson-id :12-stat-distributions
     :solution/exercise-index 4
     :solution/title "Facet 5 Distributions Across a 2×2 Small-Multiple Grid"
     :solution/summary
     (str "Splits ML Inference Latency into 4 disjoint pedestal trays (Q1 Cold "
          "Start through Q4 Saturated) compiled under one shared density "
          "ceiling so peak heights compare honestly.")
     :solution/watch-for
     (str "20 KDE ridges glide smoothly onto 4 labeled pedestal trays with "
          "clean gutters; Q4 Saturated spreads widest while Q1 stays sharp.")
     :solution/code
     (str ";; discovery.distributions-facet/compile-faceted-spec\n"
          "{:stat/facet-mode :grid :stat/plot-type :density\n"
          " :stat/dataset :api-latency}\n"
          ";; 4 panels share one global-max-density for honest heights.")
     :solution/params {:stat/plot-type :density
                       :stat/dataset :api-latency
                       :stat/facet-mode :grid
                       :stat/animate-transition? false
                       :stat/epoch 0.0
                       :stat/group-count 5
                       :stat/bandwidth-scale 0.85
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? true
                       :stat/show-markers? true}}

    {:solution/id :stat-ex6-animated-transitions
     :solution/lesson-id :12-stat-distributions
     :solution/exercise-index 5
     :solution/title "Animate Continuous Keyframe Transitions Across Split Cols"
     :solution/summary
     (str "Interpolates 3 compiled distribution keyframes (t = 0 -> 0.5 -> 1) "
          "at 60fps inside Float32Array vertex and instance buffers on "
          "2 Alpine elevation facets with zero per-frame allocations.")
     :solution/watch-for
     (str "Watch Winter Freeze and Summer Heat rainclouds, boxes, and "
          "sorted floor rug ticks morph cleanly across the epoch bar.")
     :solution/code
     (str ";; discovery.lessons.scenes.stat-morph (zero-alloc useFrame loop):\n"
          "(morph/update-morph-ridge! geom curr-wx curr-wy z depth)\n"
          "(morph/sync-tukey-instances! refs groups-buf n)")
     :solution/params {:stat/plot-type :raincloud
                       :stat/dataset :climate-temps
                       :stat/facet-mode :cols
                       :stat/animate-transition? true
                       :stat/epoch 0.0
                       :stat/transition-speed 1.2
                       :stat/group-count 4
                       :stat/bandwidth-scale 0.90
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? true
                       :stat/show-markers? true}}

    {:solution/id :stat-ex7-random-draw-towers
     :solution/lesson-id :12-stat-distributions
     :solution/exercise-index 6
     :solution/title "Animate Random Draws & Live Stats Across Plots"
     :solution/summary
     (str "Draws observations in random order across Density, Histogram, "
          "Box Plot, and Raincloud views, updating every statistic live via "
          "a Fenwick BIT rank tree (O(log N)), Pebay moments (O(1)), and "
          "local-support additive KDE with delta-only GPU updates.")
     :solution/watch-for
     (str "Switch Plot Type while animating to watch live KDE ridges rise, "
          "Tukey boxes/whiskers/outliers shift, and hover any group for live "
          "n=k/N quantiles, mean±SD, IQR, and skewness.")
     :solution/code
     (str ";; discovery.distributions-live (O(log N) BIT + O(1) Pebay):\n"
          "(live/push-observation st x rank bin-idx)\n"
          "(live/live-summary st)")
     :solution/params {:stat/plot-type :histogram
                       :stat/dataset :api-latency
                       :stat/facet-mode :none
                       :stat/draw-mode :leaf-towers
                       :stat/animate-transition? false
                       :stat/epoch 0.0
                       :stat/transition-speed 1.0
                       :stat/group-count 5
                       :stat/bin-count 20
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? false
                       :stat/show-markers? true}}]})
