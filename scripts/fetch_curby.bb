#!/usr/bin/env bb
;; Download every pulse of the CURBy `curbyq` chain via the range endpoint (100 pulses per request)
;; and write one TSV row per round: round, timestamp of the randomness pulse, 64-byte hex.
;; Rounds that have a request but no randomness pulse get "-" for timestamp and hex.
;; Resumable: each range is cached as <cache-dir>/<hi>.tsv (round, stage, timestamp, hex).
;; Usage: bb scripts/fetch_curby.bb <cache-dir> <out.tsv>
(require '[babashka.http-client :as http]
         '[cheshire.core :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str])

(def chain "bafyriqhijw5soalbtppuwwjbskfiriqy6swa5qd5trgbzx4nypnu7mp7iyhx7m2iin2nxnglmngvjgirzb7bvlisxq3uygoik7ozbybxnftiw")
(def api "https://random.colorado.edu/api/chains/")

(defn hex [^bytes bs] (apply str (map #(format "%02x" (bit-and % 0xff)) bs)))

(defn get-json [url]
  (loop [i 0]
    (let [r (try (-> (http/get url {:timeout 60000 :headers {"Accept" "application/json"}})
                     :body (json/parse-string true))
                 (catch Exception e (if (< i 4) ::retry (throw e))))]
      (if (= r ::retry) (do (Thread/sleep (* 3000 (inc i))) (recur (inc i))) r))))

(defn latest-index []
  (-> (get-json (str api chain "/pulses/latest")) :data :content :index))

(defn range-rows "TSV lines (round stage ts hex) for pulses hi down to lo." [hi lo]
  (let [body (get-json (str api chain "/pulses/" hi "-" lo))
        twines (if (map? body) (:twines body) body)]
    (when (not= (count twines) (inc (- hi lo)))
      (println "warn: range" hi lo "returned" (count twines)))
    (for [t twines
          :let [p (get-in t [:data :content :payload])]
          :when (:round p)]
      (str/join "\t" [(:round p) (:stage p) (or (:timestamp p) "-")
                      (if-let [b (get-in p [:randomness :/ :bytes])]
                        (hex (.decode (java.util.Base64/getDecoder) ^String b))
                        "-")]))))

(defn cache-range! [dir [hi lo]]
  (let [f (io/file dir (str hi ".tsv"))]
    (when-not (.exists f)
      (let [tmp (io/file dir (str hi ".tmp"))]
        (spit tmp (str (str/join "\n" (range-rows hi lo)) "\n"))
        (.renameTo tmp f)))))

(defn assemble! [dir out]
  (let [rows (for [f (.listFiles (io/file dir)) :when (str/ends-with? (.getName f) ".tsv")
                   line (str/split-lines (slurp f)) :when (seq line)]
               (str/split line #"\t"))
        by-round (group-by #(parse-long (first %)) rows)]
    (with-open [w (io/writer out)]
      (doseq [r (sort (keys by-round))]
        (let [[_ _ ts h] (first (filter #(= "randomness" (second %)) (by-round r)))]
          (.write w (str r "\t" (or ts "-") "\t" (or h "-") "\n")))))
    (count by-round)))

(let [[dir out] *command-line-args*
      _ (.mkdirs (io/file dir))
      top (latest-index)
      ranges (vec (for [hi (range top -1 -100)] [hi (max 0 (- hi 99))]))
      pool (java.util.concurrent.Executors/newFixedThreadPool 4)
      done (atom 0)
      futs (mapv (fn [rg] (.submit pool ^Callable
                                   (fn [] (cache-range! dir rg)
                                     (let [n (swap! done inc)]
                                       (when (zero? (mod n 50)) (println "ranges" n "/" (count ranges)))))))
                 ranges)]
  (println "chain top index" top "ranges" (count ranges))
  (doseq [f futs] (.get ^java.util.concurrent.Future f))
  (.shutdown pool)
  (println "rounds written" (assemble! dir out)))
