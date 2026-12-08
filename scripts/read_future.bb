#!/usr/bin/env bb
;; Post 3 reader: on a pre-registered date D, read every pulse from D 00:00 to 00:59 UTC on two live
;; beacons and check whether the first 64 bits of the pre-registered field equal the key.
;;   CURBy-RNG (random.colorado.edu): field payload.salt (64 bytes)
;;   NIST Randomness Beacon 2.0, chain 2: field outputValue (512 bits)
;; Both beacons archive every pulse, so this can run any time after D 01:00 UTC.
;; Writes <out-dir>/<D>.edn (final) or, if a beacon could not be read, <out-dir>/<D>.partial.edn
;; and exit code 1. Minutes without a pulse are listed as missing, never replaced.
;; Usage: bb scripts/read_future.bb <YYYY-MM-DD> <out-dir>
(require '[babashka.http-client :as http]
         '[cheshire.core :as json]
         '[clojure.java.io :as io]
         '[clojure.pprint :as pp])

(def key-hex "faa1cb4e9fa24962")
(def curby-api "https://random.colorado.edu/api/chains/")
(def curby-rng "bafyriqci6f3st2mg7gq733ho4zvvth32zpy2mtiylixwmhoz6d627eo3jfpmbxepe54u2zdvymonq5sp3armtm4rodxsynsirr5g3xsbd3q4s")
(def nist-api "https://beacon.nist.gov/beacon/2.0/pulse/time/")

(defn get-json
  "GET and parse JSON; retries transient errors, returns ::not-found on HTTP 404 (no retry)."
  [url]
  (loop [i 0]
    (let [r (try (-> (http/get url {:timeout 60000
                                    :headers {"Accept" "application/json" "User-Agent" "curl/8"}})
                     :body (json/parse-string true))
                 (catch Exception e
                   (cond (= 404 (:status (ex-data e))) ::not-found
                         (< i 4) ::retry
                         :else (throw e))))]
      (if (= r ::retry) (do (Thread/sleep (* 3000 (inc i))) (recur (inc i))) r))))

(defn hex [^bytes bs] (apply str (map #(format "%02x" (bit-and % 0xff)) bs)))
(defn b64-hex [s] (hex (.decode (java.util.Base64/getDecoder) ^String s)))
(defn inst-ms [s] (.toEpochMilli (java.time.Instant/parse s)))

(defn agreement "Number of the first 64 bits of hex h that equal the key." [h]
  (let [a (biginteger (BigInteger. ^String key-hex 16))
        b (BigInteger. ^String (subs h 0 16) 16)]
    (- 64 (.bitCount (.xor a b)))))

;; ---------------------------------------------------------------- CURBy-RNG

;; Single pulses are fetched through the range endpoint (n-n): on 2026-12-08 the single-pulse endpoint
;; returned zstd bytes labelled application/json for recent indices, while ranges stayed plain JSON.
(defn curby-pulse [n]
  (let [body (get-json (str curby-api curby-rng "/pulses/" n "-" n))]
    (get-in (first (if (map? body) (:twines body) body)) [:data :content])))
(defn curby-ts [c] (inst-ms (get-in c [:payload :timestamp])))

(defn curby-latest [] (get-in (get-json (str curby-api curby-rng "/pulses/latest")) [:data :content :index]))

(defn curby-first-index-at-or-after "Bisect pulse indices 1..latest by timestamp." [t-ms latest]
  (loop [lo 1 hi latest]
    (if (>= lo hi) lo
        (let [mid (quot (+ lo hi) 2)]
          (if (< (curby-ts (curby-pulse mid)) t-ms) (recur (inc mid) hi) (recur lo mid))))))

(defn minute-of [start-ms ts] (quot (- (inst-ms ts) start-ms) 60000))

(defn curby-window
  "Pulses with timestamp in [start, end). Errors are returned as {:error msg}, never swallowed."
  [start-ms end-ms]
  (try
    (let [latest (curby-latest)
          lo (curby-first-index-at-or-after start-ms latest)
          hi (min (+ lo 69) latest)
          body (get-json (str curby-api curby-rng "/pulses/" hi "-" lo))
          twines (if (map? body) (:twines body) body)
          data (->> twines
                    (map #(get-in % [:data :content]))
                    (filter #(let [t (curby-ts %)] (and (<= start-ms t) (< t end-ms))))
                    (sort-by :index)
                    (mapv (fn [c] (let [h (b64-hex (get-in c [:payload :salt :/ :bytes]))]
                                    {:index (:index c) :ts (get-in c [:payload :timestamp])
                                     :first-64 (subs h 0 16) :agree (agreement h)}))))
          seen (set (map #(minute-of start-ms (:ts %)) data))
          last-ts (curby-ts (curby-pulse latest))]
      ;; a chain whose newest pulse is older than the window end has stopped, lags, or was replaced:
      ;; that is an error for a human to look at, not a final "minutes missing"
      (if (< last-ts end-ms)
        {:error (str "CURBy-RNG chain's latest pulse " latest " is before the window end")}
        {:data data :missing-minutes (vec (remove seen (range 60)))}))
    (catch Exception e {:error (str e)})))

;; ---------------------------------------------------------------- NIST

(defn nist-window
  "The 60 chain-2 pulses of the window. A minute whose pulse is absent (404, a different timestamp,
  or another chain) is reported as missing; any other error aborts with {:error msg}."
  [start-ms]
  (try
    (let [rows (for [m (range 60)
                     :let [t (+ start-ms (* m 60000))
                           r (get-json (str nist-api t))
                           p (when (map? r) (:pulse r))]]
                 (if (and p (= t (inst-ms (:timeStamp p))) (= "2" (str (:chainIndex p))))
                   (let [h (.toLowerCase ^String (:outputValue p))]
                     {:index (parse-long (str (:pulseIndex p))) :ts (:timeStamp p)
                      :first-64 (subs h 0 16) :agree (agreement h)})
                   {:missing m}))]
      {:data (vec (remove :missing rows)) :missing-minutes (vec (keep :missing rows))})
    (catch Exception e {:error (str e)})))

;; ---------------------------------------------------------------- main

(defn beacon-summary [field {:keys [data missing-minutes error]}]
  (cond-> {:field field :pulses (count data)
           :max-agree (when (seq data) (apply max (map :agree data)))
           :missing-minutes missing-minutes :data data}
    error (assoc :error error)))

;; A run with an :error writes <date>.partial.edn and exits 1, so the runner retries it later.
;; Only a run without errors writes <date>.edn, the final result.
(let [[date out-dir] *command-line-args*
      start (inst-ms (str date "T00:00:00Z"))
      end (+ start (* 60 60000))
      curby (beacon-summary "payload.salt" (curby-window start end))
      nist (beacon-summary "outputValue (chain 2)" (nist-window start))
      hits (count (filter #(= 64 (:agree %)) (concat (:data curby) (:data nist))))
      error? (boolean (or (:error curby) (:error nist)))
      result {:date date :key key-hex
              :read-at (str (java.time.Instant/now))
              :window-utc [(str date "T00:00Z") (str date "T01:00Z")]
              :curby-rng curby :nist nist
              :hits hits :receiver? (pos? hits)}
      f (io/file out-dir (str date (if error? ".partial.edn" ".edn")))
      fmt-b (fn [b] (str (:pulses b) " pulses"
                         (when (:max-agree b) (str " (max " (:max-agree b) "/64)"))
                         (when (:error b) (str " ERROR " (:error b)))))]
  (io/make-parents f)
  (spit f (with-out-str (pp/pprint result)))
  (println (str date ": CURBy-RNG " (fmt-b curby) ", NIST " (fmt-b nist) ", hits " hits " -> "
                (cond error? "incomplete, will retry" (pos? hits) "RECEIVER FIRED" :else "nothing")))
  (when error? (System/exit 1)))
