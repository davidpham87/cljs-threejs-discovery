(ns discovery.state
  "Pure ClojureScript state transitions over an open namespaced studio state map.
   Zero Three.js, React, Reagent, or DOM imports."
  (:require [clojure.string :as str]))

(defn initial-state
  "Builds the initial studio state map from lesson default parameter maps."
  ([defaults-by-lesson]
   (initial-state defaults-by-lesson {}))
  ([defaults-by-lesson {:keys [lesson-id paused? active-tab]}]
   (let [params (or defaults-by-lesson {})
         default-id (or lesson-id
                        (when (contains? params :01-minimal-stage)
                          :01-minimal-stage)
                        (first (keys params))
                        :01-minimal-stage)]
     {:app/lesson-id default-id
      :app/params params
      :app/solutions {}
      :app/saved-params {}
      :app/active-tab (or active-tab :guide)
      :app/stage-mode :normal
      :app/fs-controls-open? true
      :app/paused? (boolean paused?)})))

(defn select-lesson
  "Switches the active lesson identifier."
  [state lesson-id]
  (assoc state :app/lesson-id lesson-id))

(defn lesson-params
  "Returns the parameter map for the active lesson or a specified lesson-id."
  ([state]
   (lesson-params state (:app/lesson-id state)))
  ([state lesson-id]
   (get-in state [:app/params lesson-id] {})))

(defn active-solution-id
  "Returns the active solution ID for the active or specified lesson-id."
  ([state]
   (active-solution-id state (:app/lesson-id state)))
  ([state lesson-id]
   (get-in state [:app/solutions lesson-id])))

(defn effective-lesson-params
  "Returns lesson params with active :lesson/solution injected when active."
  ([state]
   (effective-lesson-params state (:app/lesson-id state)))
  ([state lesson-id]
   (let [base (lesson-params state lesson-id)
         sol-id (active-solution-id state lesson-id)]
     (cond-> base
       sol-id (assoc :lesson/solution sol-id)))))

(defn set-param
  "Updates parameter k to v on the currently active lesson's parameter map."
  [state k v]
  (assoc-in state [:app/params (:app/lesson-id state) k] v))

(defn- deactivate-solution
  [state lid defaults]
  (let [saved (get-in state [:app/saved-params lid])]
    (-> state
        (update :app/solutions dissoc lid)
        (assoc-in [:app/params lid] (or saved defaults {}))
        (update :app/saved-params dissoc lid))))

(defn- activate-solution
  [state lid solution defaults]
  (let [saved (get-in state [:app/saved-params lid])
        snapshot (if (nil? saved) (lesson-params state lid) saved)
        merged (merge (or defaults {}) (:solution/params solution))]
    (-> state
        (assoc-in [:app/saved-params lid] snapshot)
        (assoc-in [:app/solutions lid] (:solution/id solution))
        (assoc-in [:app/params lid] merged))))

(defn toggle-solution
  "Toggles an exercise solution on or off for the active lesson,
   snapshotting and restoring pre-solution parameters."
  [state solution defaults]
  (let [lid (:app/lesson-id state)
        sid (:solution/id solution)]
    (cond
      (nil? sid) state
      (= (active-solution-id state lid) sid)
      (deactivate-solution state lid defaults)
      :else
      (activate-solution state lid solution defaults))))

(defn reset-lesson-params
  "Resets the active lesson's params to defaults and clears active solution."
  [state defaults]
  (let [lid (:app/lesson-id state)]
    (-> state
        (assoc-in [:app/params lid] (or defaults {}))
        (update :app/solutions dissoc lid)
        (update :app/saved-params dissoc lid))))

(defn toggle-paused
  "Toggles :app/paused? on the studio state."
  [state]
  (update state :app/paused? not))

(defn set-active-tab
  "Sets the active inspector/guide tab on the studio state."
  [state tab]
  (assoc state :app/active-tab tab))

(def valid-stage-modes
  "Supported stage viewport modes."
  #{:normal :theater :fullscreen})

(defn set-stage-mode
  "Updates :app/stage-mode to mode when valid, else :normal."
  [state mode]
  (assoc state :app/stage-mode
         (if (contains? valid-stage-modes mode) mode :normal)))

(defn exit-stage-fullscreen
  "Exits theater or browser fullscreen back to :normal stage mode."
  [state]
  (assoc state :app/stage-mode :normal))

(defn toggle-fs-controls
  "Toggles visibility of the collapsible floating control drawer."
  [state]
  (update state :app/fs-controls-open? not))

(defn stage-expanded?
  "True when the stage is in :theater or :fullscreen mode."
  [state]
  (not= :normal (:app/stage-mode state :normal)))

(defn- slug->kebab-str
  [raw]
  (let [cleaned (-> (str raw)
                    str/trim
                    (str/replace #"^#+" "")
                    (str/replace #"([0-9a-z])([A-Z])" "$1-$2")
                    (str/replace #"[_\s]+" "-")
                    (str/replace #"-+" "-")
                    (str/replace #"(^-+|-+$)" "")
                    str/lower-case)]
    cleaned))

(defn parse-lesson-hash
  "Parses a URL hash string into a canonical kebab-case lesson ID keyword
   present in valid-ids (supporting optional legacy-aliases), or returns nil."
  ([hash-str valid-ids]
   (parse-lesson-hash hash-str valid-ids nil))
  ([hash-str valid-ids legacy-aliases]
   (when (and (string? hash-str) (seq valid-ids))
     (let [kebab (slug->kebab-str hash-str)]
       (when (seq kebab)
         (let [vset (set valid-ids)
               k (keyword kebab)]
           (cond
             (contains? vset k) k
             (contains? vset (get legacy-aliases k)) (get legacy-aliases k))))))))
