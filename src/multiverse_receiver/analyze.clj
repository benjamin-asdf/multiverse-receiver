(ns multiverse-receiver.analyze
  "Runs the pre-registered receiver tests (protocol.md) on the CURBy archive.
  Usage: clojure -J-Xmx2g -M -m multiverse-receiver.analyze <curby-rounds.tsv> <wordlist.txt> <results.edn>"
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.pprint :as pp]))

(set! *warn-on-reflection* true)

;; ---------------------------------------------------------------- data

(defn hex-bytes ^bytes [^String h]
  (let [n (quot (count h) 2)
        out (byte-array n)]
    (dotimes [i n]
      (aset out i (unchecked-byte (Integer/parseInt (subs h (* 2 i) (+ 2 (* 2 i))) 16))))
    out))

(defn rounds
  "Sorted vector of {:round n :ts .. :bytes ..}; rounds without randomness get :bytes nil."
  [file]
  (with-open [r (io/reader file)]
    (->> (line-seq r)
         (map #(str/split % #"\t"))
         (map (fn [[n ts h]]
                {:round (parse-long n)
                 :ts (when (not= ts "-") ts)
                 ;; the beacon drops leading zero bytes (107 of 28033 rounds have 63 bytes,
                 ;; 28033/256 ≈ 110 expected): left-pad to 64 bytes
                 :bytes (when (and h (not= h "-"))
                          (hex-bytes (str (apply str (repeat (- 128 (count h)) "0")) h)))}))
         (reduce (fn [m r] (assoc m (:round r) r)) (sorted-map))
         vals
         vec)))

;; ---------------------------------------------------------------- stats

(defn erfc
  "Complementary error function, fractional error < 1.2e-7 (Numerical Recipes erfcc)."
  ^double [^double x]
  (let [z (Math/abs x)
        t (/ 1.0 (+ 1.0 (* 0.5 z)))
        ans (* t (Math/exp (+ (- (* z z)) -1.26551223
                              (* t (+ 1.00002368
                                      (* t (+ 0.37409196
                                              (* t (+ 0.09678418
                                                      (* t (+ -0.18628806
                                                              (* t (+ 0.27886807
                                                                      (* t (+ -1.13520398
                                                                              (* t (+ 1.48851587
                                                                                      (* t (+ -0.82215223
                                                                                              (* t 0.17087277))))))))))))))))))))]
    (if (>= x 0) ans (- 2.0 ans))))

(defn p-upper "P(Z >= z) for standard normal." ^double [^double z] (* 0.5 (erfc (/ z (Math/sqrt 2.0)))))
(defn p-two-sided ^double [^double z] (* 2.0 (p-upper (Math/abs z))))

(defn binomial-z "z-score of k successes in n trials with p = 1/2." [k n]
  (/ (- k (/ n 2.0)) (Math/sqrt (/ n 4.0))))

(defn chi2-p "Upper tail of chi-square via Wilson-Hilferty." [x k]
  (let [k (double k)
        z (/ (- (Math/cbrt (/ x k)) (- 1.0 (/ 2.0 (* 9.0 k))))
             (Math/sqrt (/ 2.0 (* 9.0 k))))]
    {:z z :p (p-upper z)}))

;; ---------------------------------------------------------------- bit helpers

(defn bit ^long [^bytes bs ^long i]
  (bit-and 1 (bit-shift-right (aget bs (quot i 8)) (- 7 (rem i 8)))))

(defn agreement
  "Number of equal bits between bs-a[a0 .. a0+len) and bs-b[b0 .. b0+len)."
  [^bytes a a0 ^bytes b b0 len]
  (let [a0 (long a0) b0 (long b0) len (long len)]
    (loop [i 0 acc 0]
      (if (= i len) acc
          (recur (inc i) (if (= (bit a (+ a0 i)) (bit b (+ b0 i))) (inc acc) acc))))))

(defn leading-match-bits "How many leading bits of bs (from byte offset off) equal key." ^long [^bytes bs ^long off ^bytes key]
  (loop [i 0]
    (if (and (< i 64) (= (bit bs (+ (* 8 off) i)) (bit key i))) (recur (inc i)) i)))

;; ---------------------------------------------------------------- tests

(def key-hex "faa1cb4e9fa24962")

(defn t1-key [rs]
  (let [key (hex-bytes key-hex)
        hits (for [{:keys [round ^bytes bytes]} rs
                   off (range 0 57)
                   :when (java.util.Arrays/equals bytes (int off) (int (+ off 8)) key 0 8)]
               {:round round :offset off})
        best (apply max-key :bits
                    (for [{:keys [round bytes]} rs]
                      {:round round :bits (leading-match-bits bytes 0 key)}))]
    {:hits (vec hits)
     :positions-searched (* 57 (count rs))
     :null-p-any-hit (* 57 (count rs) (Math/pow 2 -64))
     :exploratory-closest-leading-bits best}))

(defn consecutive-pairs [all]
  (->> (partition 2 1 all)
       (filter (fn [[a b]] (and (:bytes a) (:bytes b) (= (inc (:round a)) (:round b)))))))

(defn t2-branch-label [pairs]
  (let [ks (mapv (fn [[a b]] (agreement (:bytes a) 64 (:bytes b) 0 64)) pairs)
        n (* 64 (count ks))
        k (reduce + ks)
        z (binomial-z k n)
        running (->> (reductions + ks)
                     (map-indexed (fn [i acc] [(inc i) (binomial-z acc (* 64 (inc i)))]))
                     (take-nth 100)
                     vec)]
    {:pairs (count ks) :bits n :matches k :match-rate (/ k (double n))
     :z z :p (p-upper z) :running-z running}))

(defn t3-monobit [rs]
  (let [n (* 512 (count rs))
        ones (reduce + (map (fn [{:keys [^bytes bytes]}]
                              (reduce + (map #(Integer/bitCount (bit-and (int %) 0xff)) bytes)))
                            rs))
        z (binomial-z ones n)]
    {:bits n :ones ones :fraction (/ ones (double n)) :z z :p (p-two-sided z)}))

(defn t3-bytes [rs]
  (let [counts (long-array 256)]
    (doseq [{:keys [^bytes bytes]} rs, b bytes]
      (let [i (bit-and (int b) 0xff)] (aset counts i (inc (aget counts i)))))
    (let [n (reduce + counts)
          e (/ n 256.0)
          x (reduce + (map #(let [d (- % e)] (/ (* d d) e)) counts))]
      (merge {:n n :chi2 x :dof 255} (chi2-p x 255)))))

(defn t3-runs [rs]
  ;; one continuous stream, rounds concatenated in round order
  (let [state (long-array 4)] ;; [n1 n0 runs prev]
    (aset state 3 -1)
    (doseq [{:keys [bytes]} rs, i (range 512)]
      (let [b (bit bytes i)]
        (if (= b 1) (aset state 0 (inc (aget state 0))) (aset state 1 (inc (aget state 1))))
        (when (not= b (aget state 3)) (aset state 2 (inc (aget state 2))))
        (aset state 3 b)))
    (let [n1 (double (aget state 0)) n0 (double (aget state 1)) runs (aget state 2)
          n (+ n1 n0)
          mu (+ 1.0 (/ (* 2 n1 n0) n))
          var (/ (* 2 n1 n0 (- (* 2 n1 n0) n)) (* n n (- n 1)))
          z (/ (- runs mu) (Math/sqrt var))]
      {:runs runs :expected mu :z z :p (p-two-sided z)})))

(defn t3-round-correlation [pairs]
  (let [k (reduce + (map (fn [[a b]] (agreement (:bytes a) 0 (:bytes b) 0 512)) pairs))
        n (* 512 (count pairs))
        z (binomial-z k n)]
    {:bits n :agreements k :rate (/ k (double n)) :z z :p (p-two-sided z)}))

;; ---------------------------------------------------------------- T4 interpretation

(defn printable? [b] (<= 0x20 (bit-and (int b) 0xff) 0x7e))
(defn letter? [b] (let [c (bit-and (int b) 0xff)] (or (<= 65 c 90) (<= 97 c 122))))

(defn longest-printable "[len string] of the longest printable-ASCII run in bs." [^bytes bs]
  (loop [i 0 start 0 best [0 0]]
    (if (= i (alength bs))
      (let [best (if (> (- i start) (first best)) [(- i start) start] best)]
        [(first best) (String. bs (int (second best)) (int (first best)) "US-ASCII")])
      (if (printable? (aget bs i))
        (recur (inc i) start best)
        (recur (inc i) (inc i) (if (> (- i start) (first best)) [(- i start) start] best))))))

(defn letter-runs "Strings of >= 6 consecutive ASCII letters in bs, lowercased." [^bytes bs]
  (->> (partition-by letter? bs)
       (filter #(and (letter? (first %)) (>= (count %) 6)))
       (map #(str/lower-case (String. (byte-array %) "US-ASCII")))))

(defn words-in "All words (>= 6 letters) from word-set occurring as substrings of s." [word-set ^String s]
  (distinct (for [i (range (count s)) j (range (+ i 6) (inc (count s)))
                  :let [w (subs s i j)] :when (word-set w)] w)))

(defn interpretation [word-set byte-arrays]
  (let [lp (map longest-printable byte-arrays)
        best (apply max-key first lp)
        found (keep (fn [bs] (seq (mapcat #(words-in word-set %) (letter-runs bs)))) byte-arrays)]
    {:longest-printable-len (first best)
     :longest-printable (second best)
     :rounds-with-word (count found)
     :words (vec (distinct (apply concat found)))}))

(defn urandom-rounds [n]
  (let [sr (java.security.SecureRandom/getInstance "NativePRNGNonBlocking")]
    (vec (repeatedly n #(let [b (byte-array 64)] (.nextBytes sr b) b)))))

(defn t4 [word-set rs resamples]
  (let [real (interpretation word-set (map :bytes rs))
        base (vec (pmap (fn [_] (select-keys (interpretation word-set (urandom-rounds (count rs)))
                                             [:longest-printable-len :rounds-with-word]))
                        (range resamples)))
        frac-ge (fn [k v] (/ (count (filter #(>= (k %) v) base)) (double resamples)))]
    {:curby real
     :baseline-longest-printable (frequencies (map :longest-printable-len base))
     :baseline-rounds-with-word (frequencies (map :rounds-with-word base))
     :share-baseline-ge-longest (frac-ge :longest-printable-len (:longest-printable-len real))
     :share-baseline-ge-words (frac-ge :rounds-with-word (:rounds-with-word real))}))

;; ---------------------------------------------------------------- main

(defn -main [tsv wordlist out]
  (let [all (filterv #(<= 1 (:round %) 28297) (rounds tsv)) ;; protocol: rounds 1..28297
        rs (filterv :bytes all)
        word-set (with-open [r (io/reader wordlist)]
                   (into #{} (comp (map str/trim) (map str/lower-case) (filter #(>= (count %) 6))) (line-seq r)))
        pairs (consecutive-pairs all)
        threshold 1e-6
        res {:rounds-total (count all)
             :rounds-with-randomness (count rs)
             :rounds-missing (vec (map :round (remove :bytes all)))
             :first-ts (:ts (first rs)) :last-ts (:ts (peek rs))
             :t1 (t1-key rs)
             :t2 (t2-branch-label pairs)
             :t3a (t3-monobit rs)
             :t3b (t3-bytes rs)
             :t3c (t3-runs rs)
             :t3d (t3-round-correlation pairs)
             :t4 (t4 word-set rs 100)}
        receiver? (or (seq (get-in res [:t1 :hits]))
                      (some #(< (get-in res [% :p]) threshold) [:t2 :t3a :t3b :t3c :t3d]))
        res (assoc res :threshold threshold :receiver? (boolean receiver?))]
    (spit out (with-out-str (pp/pprint res)))
    (pp/pprint (-> res (update :t2 dissoc :running-z) (update :rounds-missing count)))
    (shutdown-agents)))
