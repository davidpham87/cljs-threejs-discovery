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
          "and ~58ms while cyan Edge Quant stays sharp with outlier dots ahead.")
     :solution/code
     (str ";; discovery.distributions/silverman-bandwidth + kde-curve\n"
          "(let [bw (* 0.75 (silverman-bandwidth xs summary domain))]\n"
          "  (kde-curve xs bw domain 64))")
     :solution/params {:stat/plot-type :density
                       :stat/dataset :api-latency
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
          "golden mean octahedra, 1.5*IQR whiskers, and crimson outlier spheres "
          "for Checkout Session Value ($).")
     :solution/watch-for
     (str "Notice how VIP Tier pulls its golden Mean diamond right of the "
          "Median (positive skew) while outliers detach cleanly beyond whiskers.")
     :solution/code
     (str ";; discovery.distributions/tukey-summary\n"
          "(let [iqr (- q3 q1)\n"
          "      lf (- q1 (* 1.5 iqr)) uf (+ q3 (* 1.5 iqr))]\n"
          "  {:whisker-low wlo :q1 q1 :median med :q3 q3 :outliers outs})")
     :solution/params {:stat/plot-type :boxplot
                       :stat/dataset :ab-conversion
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
                       :stat/group-count 5
                       :stat/bandwidth-scale 0.85
                       :stat/layout-mode :ridgeline
                       :stat/show-rug? true
                       :stat/show-markers? true}}]})
