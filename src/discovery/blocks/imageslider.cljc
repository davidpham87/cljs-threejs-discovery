(ns discovery.blocks.imageslider
  "Clean-room Apache-2.0 split-comparison image slider block (.cljc).
   Ships embedded procedural PNG data URIs (zero external network fetches)."
  (:require [discovery.ir :as ir]
            [discovery.platform :as p]
            [discovery.render.svg-xml :as xml]))

(def before-png-data-uri
  "Procedural 16x10 cool-grid baseline PNG data URI (Apache-2.0 clean-room)."
  (str "data:image/png;base64,"
       "iVBORw0KGgoAAAANSUhEUgAAABAAAAAKCAIAAAAy3EnLAAABjUlEQVR42g3OsWquMBiA"
       "4f9KOjkJASHgIWAXS8ASsEMsAUv4LeSzS7qki5mapTgUh0I2p2zZMmVz88aOF/DwvrcH"
       "dBboKFGuUKpRbFBo0d4h36NtQOuI3ITsjIxG2iBY0P32gM8CHyXOFU41jg0OLd477Hu8"
       "DXgdsZuwnbHRWBsMC74AOQtylCRXJNUkNiS0ZO+I78k2kHUkbiJ2JkYTbQgs5H77x89H"
       "fjzx/MzTC4+vPLzx/Z37D7598vWLO8vtNzc/XP9y+ONXgZ4FPUqaK5pqGhsaWrp31Pd0"
       "G+g6UjdRO1OjqTYUFnoBdhbsKFmuWKpZbFho2d4x37NtYOvI3MTszIxm2jBY2LUE5yMc"
       "T5CfIb1AfIXwBvs7+A/YPmH9AmfBfoP5Af0L8AdXQZyFOEqRK5FqERsRWrF3wvdiG8Q6"
       "CjcJOwujhTYCFnEBeRbyKGWuZKplbGRo5d5J38ttkOso3STtLI2W2khY5AXUWaijVLlS"
       "qVaxUaFVe6d8r7ZBraNyk7KzMlppo2BR9//lpbv1t8OBrQAAAABJRU5ErkJggg=="))

(def after-png-data-uri
  "Procedural 16x10 warm-diagonal comparison PNG data URI (Apache-2.0)."
  (str "data:image/png;base64,"
       "iVBORw0KGgoAAAANSUhEUgAAABAAAAAKCAIAAAAy3EnLAAABjUlEQVR42gXBoY7DIBgA"
       "4D5CX6DuVN25qrm6qbpzVeeKmqFuJCQVZAmiKASpYqiKP3MFc4IUNQwV5OTUiT3CfV/x"
       "8Uafb3R6oyajNqMuoz6jIaMxoymjOaMlozWjLaM9oyOj4uOFP1/49MLnF24j7iLuIx4i"
       "HiOeIp4jXiJeI94i3iM+Ii5KTz8zPWV6zvQr0+9Me08HT0dPJ09nTxdPV083T3dPD0+L"
       "0vLK8tryc+RfkX9Hfon8Gvlo+WT5bPli+Wr5Zvlu+WF5UYKsQNYgG5AtyG8vL15evbx5"
       "OYGcQS4gV5AbyB3kAbIoja6Mro1ujG6N7oy+WH21+ma1tPpu9WL0avRm9G70YXRRKqgU"
       "1AoaBa2CTkGvYFBwA5AAd4AHwKpgU7ArOBQUpXCVcLVwjXCtcJ1wvXCDcKNw0ri7cQ/j"
       "fox7GrcLdwhXlCxULNQsNCy0LHQs9CwMLIwsTCzMLDxU+FHhqcKvCn8qFCVJFUk1SQ1J"
       "LUkdST1JA0kjSRNJM0kLSStJT5F+RfoT6R+BSiHW1O+3eQAAAABJRU5ErkJggg=="))

(def default-data
  "Built-in procedural before/after image comparison pair (zero network)."
  {:before-href before-png-data-uri
   :after-href after-png-data-uri
   :before-label "Before"
   :after-label "After"})

(defn- safe-img-href
  [raw fallback]
  (let [clean (xml/safe-href raw)]
    (if (seq clean) clean fallback)))

(defn- clamp-split
  [v]
  (cond
    (not (number? v)) 0.5
    (p/nan? v) 0.5
    (not (p/finite? v)) (if (pos? (double v)) 1.0 0.0)
    :else (max 0.0 (min 1.0 (double v)))))

(defn- slider-image-marks
  [d split [px py pw ph]]
  (let [b-href (safe-img-href (:before-href d) before-png-data-uri)
        a-href (safe-img-href (:after-href d) after-png-data-uri)]
    [(ir/make-mark :image "img-after"
                   {:mark/x px :mark/y py :mark/w pw :mark/h ph
                    :mark/z 0.0 :mark/role :after :mark/href a-href})
     (ir/make-mark :image "img-before"
                   {:mark/x px :mark/y py :mark/w pw :mark/h ph
                    :mark/z 0.01 :mark/role :before
                    :mark/clip-x (* split pw)
                    :mark/pair-href a-href :mark/href b-href})]))

(defn- slider-divider-marks
  [split [px py pw ph]]
  (let [div-x (+ px (* split pw))]
    [(ir/make-mark :line "divider"
                   {:mark/x div-x :mark/y py :mark/x2 div-x :mark/y2 (+ py ph)
                    :mark/z 0.03 :mark/stroke "#f8fafc"
                    :mark/stroke-width 2.5})
     (ir/make-mark :point "handle"
                   {:mark/x div-x :mark/y (+ py (* 0.5 ph))
                    :mark/z 0.04 :mark/r 0.022 :mark/point-shape :diamond
                    :mark/fill "#38bdf8" :mark/stroke "#f8fafc"
                    :mark/stroke-width 1.5})]))

(defn- slider-label-marks
  [d opts [px py pw _ph]]
  [(ir/make-mark :label "lbl-before"
                 {:mark/x (+ px 0.08) :mark/y (+ py 0.06) :mark/z 0.05
                  :mark/font-size 12 :mark/anchor "start"
                  :mark/fill "#f8fafc"
                  :mark/text (or (:before-label d) "Before")})
   (ir/make-mark :label "lbl-after"
                 {:mark/x (- (+ px pw) 0.08) :mark/y (+ py 0.06) :mark/z 0.05
                  :mark/font-size 12 :mark/anchor "end"
                  :mark/fill "#f8fafc"
                  :mark/text (or (:after-label d) "After")})
   (ir/make-mark :label "title"
                 {:mark/x 0.5 :mark/y 0.94 :mark/font-size 14
                  :mark/anchor "middle" :mark/fill "#e2e8f0"
                  :mark/text (or (:title opts) "Image Slider Comparison")})])

(defn build-ir
  "Builds canonical Plot IR for a split-comparison image slider."
  ([] (build-ir default-data {}))
  ([data] (build-ir data {}))
  ([data opts]
   (let [d (or data default-data)
         split (clamp-split (:split opts))
         box [0.08 0.14 0.84 0.72]
         marks (vec (concat (slider-image-marks d split box)
                            (slider-divider-marks split box)
                            (slider-label-marks d opts box)))]
     (ir/make-ir (or (:ir-id opts) :imageslider) :imageslider marks
                 {:depth 0.06
                  :meta {:title (or (:title opts) "Image Slider Comparison")
                         :split split}}))))
