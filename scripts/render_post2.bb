#!/usr/bin/env bb
;; Render post 2 (Violaris' receiver in six qubits) from data/post2-results.json.
;; Usage: bb scripts/render_post2.bb <post2-results.json> <out.html> <based-on-line>
(require '[cheshire.core :as json]
         '[clojure.string :as str])

(let [[res-file out based-on] *command-line-args*
      r (json/parse-string (slurp res-file) true)
      pct (fn [x tot] (format "%.1f" (* 100.0 (/ x tot))))
      ideal (:ideal r) noisy (:noisy_fake_torino r)
      ;; ---------- stacked bars: own / other / inconsistent
      conds [["Ideal, with branch swap" (:swap ideal)]
             ["Ideal, no swap (control)" (:no_swap_control ideal)]
             ["IBM noise model, with swap" (:swap noisy)]
             ["IBM noise model, no swap (control)" (:no_swap_control noisy)]]
      w 640 left 230 right 16 rowh 38 top 10
      bw (- w left right)
      h (+ top (* rowh (count conds)) 26)
      colors {:other "#1f4e79" :own "#c76b1a" :inconsistent "#c9c6bc"}
      bars (str "<svg viewBox='0 0 " w " " h "' role='img' aria-label='Which message each friend finds on the paper'>"
                (str/join
                 (map-indexed
                  (fn [i [label t]]
                    (let [y (+ top (* rowh i)) tot (double (:total t))
                          segs (reductions + 0 (map #(/ (% t) tot) [:other :own :inconsistent]))]
                      (str "<text x='" (- left 10) "' y='" (+ y 19) "' class='lbl' text-anchor='end'>" label "</text>"
                           (str/join
                            (map (fn [k x0 x1]
                                   (when (> x1 x0)
                                     (str "<rect x='" (format "%.1f" (double (+ left (* bw x0)))) "' y='" (+ y 6) "' width='" (format "%.1f" (double (* bw (- x1 x0))))
                                          "' height='" (- rowh 14) "' fill='" (colors k) "'/>")))
                                 [:other :own :inconsistent] segs (rest segs)))
                           (when (> (/ (:other t) tot) 0.15)
                             (str "<text x='" (+ left 6) "' y='" (+ y 19) "' class='lbl' style='fill:#fff'>" (pct (:other t) tot) " %</text>"))
                           (when (> (/ (:own t) tot) 0.15)
                             (str "<text x='" (format "%.1f" (double (+ left (* bw (second segs)) 6))) "' y='" (+ y 19) "' class='lbl' style='fill:#fff'>" (pct (:own t) tot) " %</text>")))))
                  conds))
                (str/join (for [x [0 0.5 1]]
                            (str "<text x='" (+ left (* bw x)) "' y='" (- h 6) "' class='ax' text-anchor='middle'>" (int (* 100 x)) " %</text>")))
                "</svg>")
      circuit (-> (slurp "assets/violaris-circuit.svg")
                  (str/replace #"(?s)^.*?(<svg)" "$1")
                  (str/replace-first "<svg" "<svg role='img' aria-label='Six-qubit circuit: H on Q, CNOT Q to F, CNOT F to R, V on F A M, CNOT M to P, V inverse, X on Q R F between barriers, V again, measure all'"))
      html (str "<!doctype html><html lang='en'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>
<title>What would a multiverse receiver have to be? Violaris' answer, in six qubits</title>
<style>
:root{color-scheme:light}
body{font:17px/1.6 Georgia,'Iowan Old Style',serif;color:#1d1d1d;background:#fbfaf7;margin:0}
main{max-width:720px;margin:0 auto;padding:48px 22px 80px}
h1{font-size:2.05rem;line-height:1.2;margin:0 0 .4em}
h2{font:600 1.15rem/1.3 system-ui,sans-serif;margin:2.2em 0 .6em;letter-spacing:.01em}
.meta,.based,.ax,.lbl,figcaption,table,.series{font-family:system-ui,sans-serif}
.meta{color:#666;font-size:.9rem}.based{color:#999;font-size:.75rem;margin-top:.2em}
.series{font-size:.8rem;color:#666;margin-bottom:1.2em}
blockquote{margin:1.2em 0;padding:.2em 1em;border-left:3px solid #1f4e79;color:#333;background:#f1f4f8}
code{font:14px/1.4 ui-monospace,SFMono-Regular,Menlo,monospace;background:#efeee9;padding:1px 4px;border-radius:3px}
table{border-collapse:collapse;width:100%;font-size:.86rem;margin:1em 0}
td,th{border-bottom:1px solid #e3e1da;padding:6px 6px;text-align:left;vertical-align:top}
th{font-weight:600;color:#555}.num{text-align:right;font-variant-numeric:tabular-nums}
.no{color:#b33}.yes{color:#2e7d4f}
figure{margin:1.6em 0}svg{width:100%;height:auto;display:block}
.circuit{background:#fff;border:1px solid #e3e1da;border-radius:6px;padding:8px;overflow-x:auto}.circuit svg{min-width:720px}
.wide{overflow-x:auto}.wide svg{min-width:560px}
.ax{font-size:11px;fill:#777}.lbl{font-size:12px;fill:#333}
figcaption{font-size:.82rem;color:#666;margin-top:.4em}
.key{display:inline-block;width:10px;height:10px;margin:0 4px 0 10px;vertical-align:middle}
ol.steps li{margin:.3em 0}
.stunt{background:#fff;border:1px solid #d8d2c2;border-radius:6px;padding:4px 18px 10px}
ol.src{font-size:.85rem;font-family:system-ui,sans-serif}a{color:#1f4e79}
</style></head><body><main>
<div class='series'>Multiverse receiver, part 2 · <a href='../index.html'>part 1: Is a quantum random number generator a multiverse receiver?</a> · <a href='../post-3/index.html'>part 3: Where I will look</a></div>
<h1>What would a multiverse receiver have to be? Violaris' answer, in six qubits</h1>
<div class='meta'>Benjamin Schwerdtner · December 2026</div>
<div class='based'>Based on: " based-on "</div>

<p>In <a href='../index.html'>part 1</a> I checked whether a public quantum random number generator, plus a computer reading its bits, is a receiver for messages from other branches of the multiverse. It is not: 28,032 Bell-test rounds of the CURBy beacon, a pre-registered recognition key, nothing. That was the expected result, and the reason has a name: Maria Violaris.</p>
<p>In January 2026 Violaris, a physicist at Oxford, showed something most physicists would have bet against: observers in different Everett branches <em>can</em> exchange messages, within standard, linear quantum mechanics <a href='#s-violaris'>[1]</a>. But not with just any equipment. Her protocol says quite precisely what a receiver has to be. This post spells that out, builds her minimal version in six qubits, runs it, and proposes a public stunt.</p>

<h2>What a receiver has to be</h2>
<p>Violaris' setup is a Wigner's-friend scenario. A friend sits in a sealed lab and measures a qubit. In one branch she sees 0 and goes into room 0, in the other she sees 1 and goes into room 1. In each room she writes a message on a piece of paper. Outside the lab is Wigner, who controls the whole lab as one quantum system. Read as requirements, the protocol needs four things:</p>
<ol>
<li><b>The observer stays in superposition.</b> The lab is isolated. Nothing about the outcome leaks into the environment, or the branches could never be brought back together.</li>
<li><b>Someone can run the lab backwards.</b> Wigner must be able to apply the lab's dynamics <i>V</i> and its inverse <i>V</i>†. He needs to know the physics, not the messages: a reversible program can be run backwards without reading its output.</li>
<li><b>Someone knows which degrees of freedom tell the branches apart.</b> After rewinding, the branches differ only in the measured qubit, the room label, the friend's memory of the outcome and the paper. Wigner flips the first three and leaves the paper alone.</li>
<li><b>The message survives on paper that the rewinding leaves alone.</b> Everything else is uncomputed; the paper is not.</li>
</ol>
<p>Then Wigner runs the lab forwards again, and each friend wakes up remembering her own message, with her counterpart's message on the paper in front of her. Violaris also proves that Wigner cannot simply swap the two papers: no single operation does that for every possible pair of messages. What gets exchanged is the observers' branches, not the papers.</p>

<table><thead><tr><th>Requirement</th><th>Part 1: CURBy + a computer</th><th>Violaris' lab</th></tr></thead><tbody>
<tr><td>Observer stays in superposition</td><td class='no'>No. The outcome is recorded, copied, published.</td><td class='yes'>Yes, the lab is sealed.</td></tr>
<tr><td>Someone can run it backwards</td><td class='no'>No. Nobody can un-publish a beacon pulse.</td><td class='yes'>Yes, Wigner applies <i>V</i>†.</td></tr>
<tr><td>Branch-distinguishing degrees of freedom known</td><td class='no'>No. They are spread over the internet.</td><td class='yes'>Yes: Q, R, F.</td></tr>
<tr><td>Message on untouched paper</td><td>n/a</td><td class='yes'>Yes, register P.</td></tr>
<tr><td>Who can send</td><td>anyone, in principle</td><td>only your own copy from the same split</td></tr>
</tbody></table>
<p>The last row matters most. In part 1 the senders were anyone with advanced technology. In Violaris' protocol, the sender is you: the copy of you that took the other branch at the split inside the lab. A receiver is not a radio. It is a lab you can rewind.</p>

<h2>Six qubits</h2>
<p>Violaris notes that the simplest version needs six qubits and a shallow circuit, and could run on today's quantum computers. Here it is, in Qiskit. Each qubit plays one part of the story:</p>
<table><thead><tr><th>Qubit</th><th>Plays</th></tr></thead><tbody>
<tr><td><code>Q</code></td><td>the qubit the friend measures, starting in |+⟩</td></tr>
<tr><td><code>R</code></td><td>which room she walks into</td></tr>
<tr><td><code>F</code></td><td>her memory of the outcome</td></tr>
<tr><td><code>A</code></td><td>the rest of her mind and lab (her experience of the room)</td></tr>
<tr><td><code>M</code></td><td>the message she composes, in her memory</td></tr>
<tr><td><code>P</code></td><td>the paper</td></tr>
</tbody></table>
<p>For the lab dynamics <i>V</i> I use the simplest toy that makes the two friends write different messages: the friend experiences the outcome (<code>A</code> ← <code>F</code>) and composes a message from that experience (<code>M</code> ← not <code>A</code>). Friend 0 writes “1”, friend 1 writes “0”.</p>
<figure class='circuit'>" circuit "<figcaption>The full protocol. Measure (CNOT Q→F), walk into the room (CNOT F→R), live and compose (<i>V</i>), write it down (CNOT M→P), Wigner rewinds (<i>V</i>†), swaps the branches (X on Q, R, F, between the barriers), and runs the friend forwards again (<i>V</i>).</figcaption></figure>
<p>The final state is exactly the one in the paper, (|000010⟩ + |111101⟩)/√2 in the order Q R F A M P: in the branch where the friend is in room 0, her memory says she wrote “1”, and the paper says “0”. In room 1 it is the other way round.</p>

<h2>Result</h2>
<p>I ran it " (:shots r) " times each: on an ideal simulator, and on a simulator with the noise model of IBM's 133-qubit Torino processor (after compiling for that chip: " (get-in noisy [:transpiled :two_qubit_gates]) " two-qubit gates, depth " (get-in noisy [:transpiled :depth]) "). Each run is checked against a control, the same circuit without the branch swap.</p>
<figure class='wide'>" bars "<figcaption><span class='key' style='background:#1f4e79'></span>paper holds the <b>other</b> friend's message <span class='key' style='background:#c76b1a'></span>paper holds her own message <span class='key' style='background:#c9c6bc'></span>inconsistent (noise)</figcaption></figure>
<ul>
<li><b>Ideal:</b> " (pct (get-in ideal [:swap :other]) (get-in ideal [:swap :total])) " % of runs, the friend finds the other branch's message. Without the swap, " (pct (get-in ideal [:no_swap_control :own]) (get-in ideal [:no_swap_control :total])) " % find their own.</li>
<li><b>With IBM's noise model:</b> " (pct (get-in noisy [:swap :other]) (get-in noisy [:swap :total])) " % other, " (pct (get-in noisy [:swap :own]) (get-in noisy [:swap :total])) " % own, " (pct (get-in noisy [:swap :inconsistent]) (get-in noisy [:swap :total])) " % scrambled by noise.</li>
<li><b>Are both branches still there?</b> Measuring all six qubits in the X basis tests whether the result is a coherent superposition of the two branches (parity +1) or just a classical coin flip between them (parity 0). Ideal: " (format "%.2f" (double (:x_parity ideal))) ". With noise: " (format "%.2f" (double (:x_parity noisy))) ". The two worlds survive the swap as one quantum state.</li>
</ul>

<h2>What this is, and what it is not</h2>
<ul>
<li>It is a faithful run of the protocol's structure. It is not an observer. Six qubits do not experience anything, and the “messages” are fixed functions of the outcome, so in this toy Wigner could have predicted them. Violaris discusses this herself: the interesting case is a friend whose message nobody can predict.</li>
<li>It is a simulation. The hardware run is the next step, and it fits in IBM's free tier: ten minutes of quantum computer time per month, and this circuit needs seconds.</li>
<li>It does not open a channel to the senders from part 1. It shows the shape of the only receiver we know of: an observer held in superposition, by someone who can rewind her.</li>
</ul>

<h2>The stunt</h2>
<div class='stunt'>
<p>Part 1 ended with a protocol published for senders. Part 2 turns it around: a receiver that meets Violaris' criteria, announced in advance, read in public.</p>
<ol class='steps'>
<li><b>Announce now:</b> the circuit, a message protocol, and a time X at which the run happens and the paper qubits are read.</li>
<li><b>Scale the message up:</b> in this construction, n-bit messages need 4 + 2n qubits (the memory and the paper grow to n qubits each). One byte per branch needs 20 qubits, well within today's processors.</li>
<li><b>Run at time X</b> on public quantum hardware, publish the raw results, decode live, and write it up.</li>
<li><b>Ideally with the author:</b> I am asking Maria Violaris whether she would like to set this up together, with her protocol, on hardware she trusts.</li>
</ol>
<p>The result will not shock anyone: quantum mechanics will do what it says. But it would be the first time a multiverse receiver, built to the specification of the only theory we have, is announced, switched on and listened to in public. After part 1, it seems the least we can do.</p>
</div>

<h2>Sources</h2>
<ol class='src'>
<li id='s-violaris'>M. Violaris, Quantum observers can communicate across multiverse branches (2026). <a href='https://arxiv.org/abs/2601.08102'>arXiv:2601.08102</a></li>
<li>Part 1 of this series: <a href='../index.html'>Is a quantum random number generator a multiverse receiver? I checked.</a></li>
<li>IBM Quantum plans and pricing. <a href='https://www.ibm.com/quantum/pricing'>ibm.com/quantum/pricing</a></li>
<li>Qiskit. <a href='https://www.ibm.com/quantum/qiskit'>ibm.com/quantum/qiskit</a></li>
</ol>
</main></body></html>")]
  (spit out html)
  (println "wrote" out))
