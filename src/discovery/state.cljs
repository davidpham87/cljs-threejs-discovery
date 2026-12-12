(ns discovery.state
  "Pure ClojureScript state transitions over an open namespaced studio state map.
   Zero Three.js, React, Reagent, or DOM imports.")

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
      :app/active-tab (or active-tab :guide)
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

(defn set-param
  "Updates parameter k to v on the currently active lesson's parameter map."
  [state k v]
  (assoc-in state [:app/params (:app/lesson-id state) k] v))

(defn reset-lesson-params
  "Resets the currently active lesson's parameter map to defaults."
  [state defaults]
  (assoc-in state [:app/params (:app/lesson-id state)] (or defaults {})))

(defn toggle-paused
  "Toggles :app/paused? on the studio state."
  [state]
  (update state :app/paused? not))

(defn set-active-tab
  "Sets the active inspector/guide tab on the studio state."
  [state tab]
  (assoc state :app/active-tab tab))

(defn parse-lesson-hash
  "Parses a URL hash string (e.g. \"#02-transforms-hierarchy\") into a keyword
   present in valid-ids, or returns nil when invalid or absent."
  [hash-str valid-ids]
  (when (and (string? hash-str) (seq valid-ids))
    (let [raw (if (= \# (first hash-str))
                (subs hash-str 1)
                hash-str)]
      (when (seq raw)
        (let [k (keyword raw)]
          (when (contains? (set valid-ids) k)
            k))))))
