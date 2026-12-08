#!/usr/bin/env bb
;; Render post 3 ("Where I will look") to HTML. Results of past read dates are read from
;; data/future-reads/<date>.edn when they exist; otherwise the date shows as pending.
;; Usage: bb scripts/render_post3.bb <future-reads-dir> <out.html> "<based-on>"
(require '[clojure.edn :as edn]
         '[clojure.java.io :as io]
         '[clojure.string :as str])

(def gh "https://github.com/benjamin-asdf/multiverse-receiver")
(def dates ["2027-01-01" "2027-07-01" "2028-01-01"])

(defn beacon-cell [b]
  (str "<td class='num'>" (:pulses b) " of 60"
       (when (:max-agree b) (str " · max " (:max-agree b) "/64"))
       (when (seq (:missing-minutes b)) (str " · " (count (:missing-minutes b)) " missing"))
       "</td>"))

(defn result-row [dir d]
  (let [f (io/file dir (str d ".edn"))]
    (if-not (.exists f)
      (str "<tr><td>" d "</td><td colspan='3'>pending</td></tr>")
      (let [r (edn/read-string (slurp f))]
        (str "<tr><td>" d "</td>" (beacon-cell (:curby-rng r)) (beacon-cell (:nist r))
             "<td>" (if (:receiver? r) "<b class='yes'>key found</b>" "nothing") " (<a href='" gh "/blob/main/data/future-reads/" d ".edn'>data</a>)</td></tr>")))))

(let [[dir out based-on] *command-line-args*
      html (str "<!doctype html><html lang='en'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>
<title>Where I will look: a message slot in our future</title>
<style>
:root{color-scheme:light}
body{font:17px/1.6 Georgia,'Iowan Old Style',serif;color:#1d1d1d;background:#fbfaf7;margin:0}
main{max-width:720px;margin:0 auto;padding:48px 22px 80px}
h1{font-size:2.05rem;line-height:1.2;margin:0 0 .4em}
h2{font:600 1.15rem/1.3 system-ui,sans-serif;margin:2.2em 0 .6em;letter-spacing:.01em}
.meta,.based,table,.series,.slot{font-family:system-ui,sans-serif}
.meta{color:#666;font-size:.9rem}.based{color:#999;font-size:.75rem;margin-top:.2em}
.series{font-size:.8rem;color:#666;margin-bottom:1.2em}
code{font:14px/1.4 ui-monospace,SFMono-Regular,Menlo,monospace;background:#efeee9;padding:1px 4px;border-radius:3px}
table{border-collapse:collapse;width:100%;font-size:.86rem;margin:1em 0}
td,th{border-bottom:1px solid #e3e1da;padding:6px 6px;text-align:left;vertical-align:top}
th{font-weight:600;color:#555}.num{font-variant-numeric:tabular-nums}.yes{color:#2e7d4f}
.slot{background:#fff;border:2px solid #c76b1a;border-radius:6px;padding:6px 20px 12px;font-size:.95rem}
.slot .k{font:600 1.5rem/1.3 ui-monospace,SFMono-Regular,Menlo,monospace;letter-spacing:.06em;color:#1d1d1d}
ol.src{font-size:.85rem;font-family:system-ui,sans-serif}a{color:#1f4e79}
</style></head><body><main>
<div class='series'>Multiverse receiver, part 3 · <a href='../index.html'>part 1: the archive test</a> · <a href='../post-2/index.html'>part 2: Violaris' receiver in six qubits</a></div>
<h1>Where I will look: a message slot in our future</h1>
<div class='meta'>Benjamin Schwerdtner · December 2026</div>
<div class='based'>Based on: " based-on "</div>

<p>In <a href='../index.html'>part 1</a> I searched 14 million quantum random bits from 2023 to 2025 for a pre-registered message from another branch of the multiverse. There was none. One possibility that search could not cover: maybe senders can only write into <em>our future</em>. Then they need to know, before the fact, where and when we will look. This post tells them.</p>

<div class='slot'>
<p><b>To any sender who can write into our future:</b></p>
<p class='k'>faa1cb4e9fa24962</p>
<p>Write these 64 bits (hex) into the first 64 bits of every pulse of these two public random number beacons, from <b>00:00 to 00:59 UTC</b> on</p>
<p><b>1 January 2027 · 1 July 2027 · 1 January 2028</b></p>
<ul>
<li><a href='https://random.colorado.edu/'>CURBy-RNG</a> (University of Colorado Boulder and NIST), field <code>payload.salt</code></li>
<li><a href='https://beacon.nist.gov/'>NIST Randomness Beacon 2.0</a>, chain 2, field <code>outputValue</code></li>
</ul>
<p>I will read them. One pulse is enough.</p>
</div>

<h2>Why the future</h2>
<p>A sender who can write into our past already had their chance. The key is in the <a href='" gh "/commit/1dc3942'>pre-registered protocol</a>, committed before part 1 downloaded a single bit and public since part 1 went online, and the archive search found nothing. A sender who can only write forward needs an address that lies after the moment they learn it. Both beacons above publish one pulse per minute and archive every pulse, so a message written there stays checkable for anyone, for as long as the archives are online.</p>
<p>It is the same key as in part 1, so a reader of either post knows what to write. And there is only one thing to do: put 64 bits in a known place.</p>

<h2>How I will read</h2>
<p>A <a href='" gh "/blob/main/scripts/read_future.bb'>reader script</a> fetches the 60 pulses of each window from each beacon and compares the first 64 bits of the named field with the key. It runs on or after each date, and its output is committed to the <a href='" gh "/tree/main/data/future-reads'>public repository</a> and shown in the table below, whatever it says.</p>
<p>The decision rule is fixed in the <a href='" gh "/commit/975532b'>protocol addendum</a>, committed before this post went online: the receiver fired if any pulse in any window carries all 64 bits of the key. That is 3 dates × 60 pulses × 2 beacons = 360 slots. By chance, a full match in any of them has a probability of about 2·10<sup>−17</sup>. There is no threshold to argue about: one hit is the signal.</p>

<table><thead><tr><th>Date</th><th>CURBy-RNG pulses</th><th>NIST pulses</th><th>Result</th></tr></thead><tbody>
" (str/join "\n" (map #(result-row dir %) dates)) "
</tbody></table>
<p class='meta'>“max” is the best bit agreement with the key among the pulses read; chance level is 32 of 64. “Missing” counts minutes in which a beacon published no pulse.</p>

<h2>What to expect</h2>
<p>Nothing. <a href='../index.html#why-not'>Part 1</a> explains why: under the linear, unitary dynamics of quantum mechanics, which branch we are in is not something anyone can set, and nothing done in a decohered branch shows up in ours. A sender would have to change the branch weights, and that takes nonlinear quantum mechanics. Pointing at the future does not change that argument. What it adds is coverage: if there is a loophole involving time, these three windows are where it would show.</p>
<p>Two details about the fields. CURBy-RNG's salt is the previous pulse's output hash XORed with fresh local randomness, which the beacon commits to one pulse in advance <a href='#s-curby'>[1]</a>. It is not certified by a Bell test like the archive in part 1 (that chain stopped in August 2025), but this hypothesis only needs a public, archived, unpredictable number. NIST's <code>outputValue</code> is a hash over the whole pulse, including its hardware randomness <a href='#s-nist'>[2]</a>, so a sender would have to steer the inputs until the hash comes out right. I picked both so that a sender has a field that is not a final hash and the best-known public beacon.</p>
<p>The receiver from <a href='../post-2/index.html'>part 2</a>, an observer held in superposition by someone who can rewind her, would be the stronger test. If a run of it on real quantum hardware happens, it gets its own announced time.</p>

<h2>Sources</h2>
<ol class='src'>
<li id='s-curby'>G. Kavuri et al., Traceable random numbers from a non-local quantum advantage (2024), published in Nature (2025), <a href='https://arxiv.org/abs/2411.05247'>arXiv:2411.05247</a> (CURBy, including the RNG pulse process).</li>
<li id='s-nist'>J. Kelsey, L. T. A. N. Brandão, R. Peralta, H. Booth, A Reference for Randomness Beacons: Format and Protocol Version 2, <a href='https://csrc.nist.gov/pubs/ir/8213/ipd'>NIST IR 8213 (draft)</a>.</li>
<li>R. J. Nemiroff, T. Wilson, Searching the Internet for evidence of time travelers, <a href='https://arxiv.org/abs/1312.7128'>arXiv:1312.7128</a>.</li>
<li>Code, data and pre-registration: <a href='" gh "'>github.com/benjamin-asdf/multiverse-receiver</a>.</li>
</ol>
</main></body></html>
")]
  (io/make-parents (io/file out))
  (spit out html)
  (println "wrote" out))
