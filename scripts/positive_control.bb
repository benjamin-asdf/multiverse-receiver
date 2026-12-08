#!/usr/bin/env bb
;; Writes a synthetic archive in the curby-rounds.tsv format: /dev/urandom rounds into which a
;; simulated sender writes. Usage: bb scripts/positive_control.bb <out.tsv> <rounds> <branch-label-share>
;; - round 4242 carries the recognition key at offset 0
;; - in a share of rounds, bits 64..127 copy the first 64 bits of the next round (branch label)
(require '[clojure.java.io :as io])

(defn hex [^bytes bs] (apply str (map #(format "%02x" (bit-and % 0xff)) bs)))

(let [[out n share] *command-line-args*
      n (parse-long n)
      share (parse-double share)
      sr (java.security.SecureRandom/getInstance "NativePRNGNonBlocking")
      rs (vec (repeatedly n #(let [b (byte-array 64)] (.nextBytes sr b) b)))
      key (byte-array (map unchecked-byte [0xfa 0xa1 0xcb 0x4e 0x9f 0xa2 0x49 0x62]))
      rnd (java.util.Random. 1)]
  (dotimes [i (dec n)]
    (when (< (.nextDouble rnd) share)
      (System/arraycopy (rs (inc i)) 0 (rs i) 8 8)))
  (System/arraycopy key 0 (rs 4241) 0 8)
  (with-open [w (io/writer out)]
    (dotimes [i n]
      (.write w (str (inc i) "\t2000-01-01T00:00:00Z\t" (hex (rs i)) "\n")))))
