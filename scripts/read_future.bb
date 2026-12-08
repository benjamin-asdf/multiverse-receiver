#!/usr/bin/env bb
;; Post 3 reader: on a pre-registered date D, read every pulse from D 00:00 to 00:59 UTC on two live
;; beacons and check whether the first 64 bits of the pre-registered field equal the key.
;;   CURBy-RNG (random.colorado.edu): field payload.salt (64 bytes)
;;   NIST Randomness Beacon 2.0, chain 2: field outputValue (512 bits)
;; Both beacons archive every pulse, so this can run any time after D 01:00 UTC.
;; Writes <out-dir>/<D>.edn and prints a one-line summary.
;; Usage: bb scripts/read_future.bb <YYYY-MM-DD> <out-dir>
(require '[babashka.http-client :as http]
         '[cheshire.core :as json]
         '[clojure.java.io :as io]
         '[clojure.pprint :as pp])

(def key-hex "faa1cb4e9fa24962")
(def curby-api "https://random.colorado.edu/api/chains/")
(def curby-rng "bafyriqci6f3st2mg7gq733ho4zvvth32zpy2mtiylixwmhoz6d627eo3jfpmbxepe54u2zdvymonq5sp3armtm4rodxsynsirr5g3xsbd3q4s")
(def nist-api "https://beacon.nist.gov/beacon/2.0/pulse/time/")

(defn get-json [url]
  (loop [i 0]
    (let [r (try (-> (http/get url {:timeout 60000
                                    :headers {"Accept" "application/json" "User-Agent" "curl/8"}})
                     :body (json/parse-string true))
                 (catch Exception e (if (< i 4) ::retry (throw e))))]
      (if (= r ::retry) (do (Thread/sleep (* 3000 (inc i))) (recur (inc i))) r))))

(defn hex [^bytes bs] (apply str (map #(format "%02x" (bit-and % 0xff)) bs)))
(defn b64-hex [s] (hex (.decode (java.util.Base64/getDecoder) ^String s)))
(defn inst-ms [s] (.toEpochMilli (java.time.Instant/parse s)))

(defn agreement "Number of the first 64 bits of hex h that equal the key." [h]
  (let [a (biginteger (BigInteger. ^String key-hex 16))
        b (BigInteger. ^String (subs h 0 16) 16)]
    (- 64 (.bitCount (.xor a b)))))

;; ---------------------------------------------------------------- CURBy-RNG

(defn curby-pulse [n] (get-in (get-json (str curby-api curby-rng "/pulses/" n)) [:data :content]))
(defn curby-ts [c] (inst-ms (get-in c [:payload :timestamp])))

(defn curby-first-index-at-or-after "Bisect pulse indices by timestamp." [t-ms]
  (let [latest (get-in (get-json (str curby-api curby-rng "/pulses/latest")) [:data :content :index])]
    (loop [lo 1 hi latest]
      (if (>= lo hi) lo
          (let [mid (quot (+ lo hi) 2)]
            (if (< (curby-ts (curby-pulse mid)) t-ms) (recur (inc mid) hi) (recur lo mid)))))))

(defn curby-window [start-ms end-ms]
  (let [lo (curby-first-index-at-or-after start-ms)
        body (get-json (str curby-api curby-rng "/pulses/" (+ lo 69) "-" lo))
        twines (if (map? body) (:twines body) body)]
    (->> twines
         (map #(get-in % [:data :content]))
         (filter #(let [t (curby-ts %)] (and (<= start-ms t) (< t end-ms))))
         (sort-by :index)
         (mapv (fn [c] (let [h (b64-hex (get-in c [:payload :salt :/ :bytes]))]
                         {:index (:index c) :ts (get-in c [:payload :timestamp])
                          :first-64 (subs h 0 16) :agree (agreement h)}))))))

;; ---------------------------------------------------------------- NIST

(defn nist-window [start-ms]
  (vec (for [m (range 60)
             :let [t (+ start-ms (* m 60000))
                   p (try (:pulse (get-json (str nist-api t))) (catch Exception _ nil))]
             :when (and p (= t (inst-ms (:timeStamp p))))]
         (let [h (.toLowerCase ^String (:outputValue p))]
           {:index (parse-long (str (:pulseIndex p))) :ts (:timeStamp p)
            :first-64 (subs h 0 16) :agree (agreement h)}))))

;; ---------------------------------------------------------------- main

(let [[date out-dir] *command-line-args*
      start (inst-ms (str date "T00:00:00Z"))
      end (+ start (* 60 60000))
      curby (curby-window start end)
      nist (nist-window start)
      all (concat curby nist)
      hits (count (filter #(= 64 (:agree %)) all))
      result {:date date :key key-hex
              :read-at (str (java.time.Instant/now))
              :window-utc [(str date "T00:00Z") (str date "T01:00Z")]
              :curby-rng {:field "payload.salt" :pulses (count curby) :max-agree (apply max 0 (map :agree curby)) :data curby}
              :nist {:field "outputValue" :pulses (count nist) :max-agree (apply max 0 (map :agree nist)) :data nist}
              :hits hits
              :receiver? (pos? hits)}]
  (io/make-parents (io/file out-dir "x"))
  (spit (io/file out-dir (str date ".edn")) (with-out-str (pp/pprint result)))
  (println (format "%s: CURBy-RNG %d pulses (max %d/64), NIST %d pulses (max %d/64), hits %d -> %s"
                   date (count curby) (get-in result [:curby-rng :max-agree])
                   (count nist) (get-in result [:nist :max-agree]) hits
                   (if (pos? hits) "RECEIVER FIRED" "nothing"))))
