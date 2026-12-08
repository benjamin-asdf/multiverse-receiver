#!/usr/bin/env bb
;; Render the blog post from results.edn (real archive) and positive-control-results.edn.
;; Usage: bb scripts/render_post.bb <results.edn> <control.edn> <out.html> <based-on-line>
(require '[clojure.edn :as edn]
         '[clojure.string :as str])

(let [[res-file ctl-file out based-on] *command-line-args*
      r (edn/read-string (slurp res-file))
      c (edn/read-string (slurp ctl-file))
      fmt (fn [x d] (format (str "%." d "f") (double x)))
      fallback (->> (str/split-lines (slurp (str (.getParent (java.io.File. res-file)) "/curby-rounds.tsv")))
                    (map #(str/split % #"\t"))
                    (filter (fn [[n _ h]] (and (not= h "-") (<= 1 (parse-long n) 28297))))
                    (take-nth 700)
                    (map (fn [[n ts h]] (str "{\"round\":" n ",\"ts\":\"" ts "\",\"hex\":\"" h "\"}")))
                    (str/join ","))
      pfmt (fn [p] (if (< p 1e-4) (format "%.1e" (double p)) (fmt p 3)))
      zline 4.89 ;; two-sided p = 1e-6
      tests [["Branch label" "T2" (:t2 r) (:t2 c) "one-sided"]
             ["Monobit (share of ones)" "T3a" (:t3a r) (:t3a c) "two-sided"]
             ["Byte histogram (chi²)" "T3b" (:t3b r) (:t3b c) "one-sided"]
             ["Runs" "T3c" (:t3c r) (:t3c c) "two-sided"]
             ["Round-to-round agreement" "T3d" (:t3d r) (:t3d c) "two-sided"]]
      ;; ---------- SVG 1: z-scores, real vs control
      zmax 16
      w 640 rowh 46 left 210 right 20 top 30
      xs (fn [z] (fmt (+ left (* (- w left right) (/ (+ z zmax) (* 2.0 zmax)))) 1))
      h (+ top (* rowh (count tests)) 30)
      svg1 (str "<svg viewBox='0 0 " w " " h "' role='img' aria-label='z-scores of all tests'>"
                "<rect x='" (xs (- zline)) "' y='" top "' width='" (fmt (* (- w left right) (/ zline zmax)) 1) "' height='" (* rowh (count tests)) "' fill='#eef3ee'/>"
                (str/join (for [z [-15 -10 -5 0 5 10 15]]
                            (str "<line x1='" (xs z) "' x2='" (xs z) "' y1='" top "' y2='" (+ top (* rowh (count tests))) "' stroke='#ddd'/>"
                                 "<text x='" (xs z) "' y='" (+ top (* rowh (count tests)) 18) "' class='ax' text-anchor='middle'>" z "</text>")))
                (str/join (for [s [-1 1]]
                            (str "<line x1='" (xs (* s zline)) "' x2='" (xs (* s zline)) "' y1='" top "' y2='" (+ top (* rowh (count tests))) "' stroke='#b33' stroke-dasharray='4 3'/>")))
                "<text x='" (xs zline) "' y='" (- top 10) "' class='ax' text-anchor='middle' fill='#b33'>p = 10⁻⁶</text>"
                (str/join (map-indexed
                           (fn [i [label _ tr tc]]
                             (let [y (+ top (* rowh i) (/ rowh 2))]
                               (str "<text x='" (- left 10) "' y='" (+ y 4) "' class='lbl' text-anchor='end'>" label "</text>"
                                    "<circle cx='" (xs (max (- zmax) (min zmax (:z tc)))) "' cy='" y "' r='6' fill='none' stroke='#c76b1a' stroke-width='2'/>"
                                    "<circle cx='" (xs (:z tr)) "' cy='" y "' r='6' fill='#1f4e79'/>")))
                           tests))
                "</svg>")
      ;; ---------- SVG 2: running z of branch label test
      run (get-in r [:t2 :running-z])
      runc (get-in c [:t2 :running-z])
      w2 640 h2 260 l2 50 b2 30 t2 15 r2 15
      nmax (double (max (first (peek run)) (first (peek runc))))
      ymin -6 ymax 16
      x2 (fn [n] (+ l2 (* (- w2 l2 r2) (/ n nmax))))
      y2 (fn [z] (+ t2 (* (- h2 t2 b2) (/ (- ymax (max ymin (min ymax z))) (- ymax ymin)))))
      path (fn [pts] (str/join " " (map-indexed (fn [i [n z]] (str (if (zero? i) "M" "L") (fmt (x2 n) 1) "," (fmt (y2 z) 1))) pts)))
      svg2 (str "<svg viewBox='0 0 " w2 " " h2 "' role='img' aria-label='running z-score of branch-label test'>"
                (str/join (for [z [-5 0 5 10 15]]
                            (str "<line x1='" l2 "' x2='" (- w2 r2) "' y1='" (y2 z) "' y2='" (y2 z) "' stroke='#e4e4e4'/>"
                                 "<text x='" (- l2 6) "' y='" (+ 4 (y2 z)) "' class='ax' text-anchor='end'>" z "</text>")))
                "<line x1='" l2 "' x2='" (- w2 r2) "' y1='" (y2 4.75) "' y2='" (y2 4.75) "' stroke='#b33' stroke-dasharray='4 3'/>"
                "<text x='" (- w2 r2) "' y='" (- (y2 4.75) 5) "' class='ax' text-anchor='end' fill='#b33'>threshold (one-sided p = 10⁻⁶)</text>"
                "<path d='" (path runc) "' fill='none' stroke='#c76b1a' stroke-width='1.6'/>"
                "<path d='" (path run) "' fill='none' stroke='#1f4e79' stroke-width='1.8'/>"
                (str/join (for [n [0 10000 20000]]
                            (str "<text x='" (x2 n) "' y='" (- h2 8) "' class='ax' text-anchor='middle'>" n "</text>")))
                "<text x='" (- w2 r2) "' y='" (- h2 8) "' class='ax' text-anchor='end'>round pairs →</text>"
                "</svg>")
      t1 (:t1 r) t4 (get-in r [:t4 :curby])
      rows (str/join
            (for [[label id tr _ side] tests]
              (str "<tr><td>" id "</td><td>" label "</td><td class='num'>" (fmt (:z tr) 2) "</td><td class='num'>" (pfmt (:p tr)) " <span class='s'>(" side ")</span></td><td>"
                   (if (< (:p tr) 1e-6) "<b class='hit'>signal</b>" "nothing") "</td></tr>")))
      verdict (if (:receiver? r)
                "<p class='verdict pos'><b>Verdict: the receiver fired.</b> At least one pre-registered test crossed p &lt; 10⁻⁶. Before anyone celebrates: see the caveats below.</p>"
                "<p class='verdict neg'><b>Verdict: not a receiver.</b> No recognition key, no branch label, no deviation from fair quantum coin flips. Either a public quantum random number generator plus a computer is not a receiver, or nobody is writing into this one with this protocol.</p>")
      html (str "<!doctype html><html lang='en'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>
<title>Is a quantum random number generator a multiverse receiver? I checked.</title>
<style>
:root{color-scheme:light}
body{font:17px/1.6 Georgia,'Iowan Old Style',serif;color:#1d1d1d;background:#fbfaf7;margin:0}
main{max-width:720px;margin:0 auto;padding:48px 22px 80px}
.series{font:.8rem/1.4 system-ui,sans-serif;color:#666;margin-bottom:1.2em}
h1{font-size:2.05rem;line-height:1.2;margin:0 0 .4em}
h2{font:600 1.15rem/1.3 system-ui,sans-serif;margin:2.2em 0 .6em;letter-spacing:.01em}
.meta,.based,.s,.ax,.lbl,figcaption,table{font-family:system-ui,sans-serif}
.meta{color:#666;font-size:.9rem}.based{color:#999;font-size:.75rem;margin-top:.2em}
blockquote{margin:1.2em 0;padding:.2em 1em;border-left:3px solid #1f4e79;color:#333;background:#f1f4f8}
code,.mono{font:14px/1.4 ui-monospace,SFMono-Regular,Menlo,monospace;background:#efeee9;padding:1px 4px;border-radius:3px}
table{border-collapse:collapse;width:100%;font-size:.86rem;margin:1em 0}
td,th{border-bottom:1px solid #e3e1da;padding:6px 6px;text-align:left;vertical-align:top}
th{font-weight:600;color:#555}.num{text-align:right;font-variant-numeric:tabular-nums;white-space:nowrap}
.s{color:#888;font-size:.75rem}.hit{color:#b33}
figure{margin:1.6em 0}svg{width:100%;height:auto;display:block}
.wide{overflow-x:auto}.wide svg{min-width:560px}
.ax{font-size:11px;fill:#777}.lbl{font-size:12px;fill:#333}
figcaption{font-size:.82rem;color:#666;margin-top:.4em}
.key{display:inline-block;width:10px;height:10px;border-radius:50%;margin:0 4px 0 10px;vertical-align:middle}
.verdict{padding:14px 16px;border-radius:6px;font-family:system-ui,sans-serif;font-size:.95rem}
.neg{background:#eef3ee;border:1px solid #c9dcc9}.pos{background:#fbeeee;border:1px solid #e6c3c3}
.invite{margin:1.6em 0 2.2em}.invite img{width:100%;max-width:460px;display:block;margin:0 auto;box-shadow:0 2px 8px rgba(0,0,0,.18)}
#ticker{margin:1.6em 0;padding:14px;background:#fff;border:1px solid #e3e1da;border-radius:6px}
#ticker canvas{width:100%;display:block;image-rendering:pixelated}
.t-head{font:600 .8rem system-ui,sans-serif;color:#444;margin-bottom:8px;display:flex;align-items:center;gap:6px}
.t-head button{margin-left:auto;font:.75rem system-ui,sans-serif;background:#f3f2ee;border:1px solid #d8d6cf;border-radius:4px;padding:2px 8px;cursor:pointer}
.t-live{color:#2e8b57;animation:blink 1.6s infinite}@keyframes blink{50%{opacity:.25}}
.t-info,.t-key{font:.8rem/1.5 system-ui,sans-serif;color:#555;margin-top:6px}.t-key code{font-size:.75rem}
ol.src{font-size:.85rem;font-family:system-ui,sans-serif}a{color:#1f4e79}
</style></head><body><main>
<div class='series'>Multiverse receiver, part 1 · <a href='post-2/index.html'>part 2: Violaris' receiver in six qubits</a> · <a href='post-3/index.html'>part 3: Where I will look</a></div>
<h1>Is a quantum random number generator a multiverse receiver? I checked.</h1>
<div class='meta'>Benjamin Schwerdtner · December 2026</div>
<div class='based'>Based on: " based-on "</div>

<figure class='invite'><img src='assets/hawking-invitation.jpg' alt='Invitation: You are cordially invited to a reception for Time Travellers, hosted by Professor Stephen Hawking. To be held in the past, at the University of Cambridge, Gonville and Caius College. 12:00 UT 28 June 2009. No RSVP required.'><figcaption>Stephen Hawking's invitation to a reception for time travellers, “to be held in the past”. He held the party on 28 June 2009 and sent the invitations only the next day, so only a time traveller could have come. He waited a few hours. Nobody came. Image: Stephen Hawking Estate / Science Museum Group, © The Board of Trustees of the Science Museum (<a href='#s-hawking'>collection record</a>).</figcaption></figure>
<p>In 2013, two physicists at Michigan Tech, Robert Nemiroff and Teresa Wilson, did something most people would only joke about: they searched for time travellers <a href='#s-nemiroff'>[2]</a>. Their idea was simple. A visitor from the future might leave a trace that nobody could have known at the time, a “prescient” mention. So they searched Twitter, Google Trends and the search logs of NASA's Astronomy Picture of the Day for “Comet ISON” and “Pope Francis” before either name existed. Then they went one step further. In September 2013 they publicly asked time travellers to go back and tweet <code>#ICanChangeThePast2</code> before August 2013, a date that had already passed. They had searched Twitter for it in August and found nothing. A tweet showing up only in the second search would mean someone had changed their past.</p>
<p>Nobody did. Their conclusion was careful: negative results “do not disprove time travel”. But the point of the paper was not the result. The point was that the question could be tested at all, cheaply, by anyone with an internet connection.</p>
<p>This post is the quantum version of that experiment.</p>

<h2>The assumption</h2>
<p>Suppose some civilisation, in another branch of the multiverse or in our future, has technology that from our side would look like this: they can tell which branch we are in, and they can send information. Suppose also that sending is not free-floating. A message only lands where someone has built a <em>receiver</em>.</p>
<p>What would a receiver have to look like? It needs a place where a sender can write without visibly breaking a law of nature. A quantum measurement is the candidate. In Everett's reading the physics is fully determined: the wave function evolves deterministically and every outcome happens, each in its own branch. What looks random is only which branch we find ourselves in, and the theory gives the probabilities for that, not the answer. So a measured bit is something we cannot predict from inside our branch, and that is the slot a sender who can tell the branches apart could use. That is the assumption under test. It needs to be addressable, so a sender can find it: public, timestamped, archived. And it needs someone, or something, on our side that tries to read it.</p>
<blockquote>Hypothesis: a public, archived quantum random number generator, plus a computer that tries to interpret its bits, <b>is</b> such a receiver.</blockquote>
<p>I do not think this is likely. But look at the bet. Checking costs an afternoon and a public data set. A positive result would have been world-changing: evidence for other branches of the multiverse, for senders in them, and for a channel we could use. When the stakes are that lopsided, a small prior is no reason not to look. If the hypothesis is true and anyone uses the channel, the bits stop looking like fair quantum coin flips.</p>

<h2>Prior work</h2>
<ul>
<li><b>Hawking's party for time travellers (2009)</b>, see the invitation above. <a href='#s-hawking'>[1]</a></li>
<li><b>Nemiroff &amp; Wilson (2013)</b>, see above. The direct ancestor of this test. <a href='#s-nemiroff'>[2]</a></li>
<li><b>Polchinski (1991).</b> If quantum mechanics had a small nonlinearity (Weinberg's proposal), forbidding faster-than-light signalling would open an “Everett phone” between branches. Standard, linear quantum mechanics has no such phone. <a href='#s-polchinski'>[3]</a></li>
<li><b>Plaga (1997).</b> A proposal for actual inter-world communication via isolated ions in traps, as a test of the many-worlds interpretation. Widely considered sketchy, never carried out. <a href='#s-plaga'>[4]</a></li>
<li><b>Violaris (2026).</b> Inter-branch communication <em>is</em> possible within standard quantum theory, in a Wigner's-friend thought experiment, but only if an outside observer has full coherent control over the friend's lab and can run its dynamics backwards. In other words: a receiver has to be built, and it is a very special device. <a href='#s-violaris'>[5]</a></li>
<li><b>Bem, “Feeling the Future” (2011), and the failed pre-registered replications by Ritchie, Wiseman &amp; French (2012).</b> A reminder of why the tests below are fixed before the data is touched. <a href='#s-ritchie'>[6]</a></li>
</ul>
<p>Violaris' result is the theoretical prediction for this experiment: a random number generator read out by a classical computer is decohered, recorded, copied to the internet. Nobody can run that backwards. By her construction, it is <em>not</em> a receiver. So this is a test of the bold version of the idea: maybe the senders' technology does not need our cooperation at that level.</p>

<h2>The receiver</h2>
<p>The <a href='#s-curby'>Colorado University Randomness Beacon (CURBy)</a>, run by NIST and CU Boulder, publishes 512 random bits per round. Every round is backed by a Bell test on entangled photons (about 15 million trials per round, measurement settings space-like separated). The output is certified by the violation of a Bell inequality and extracted with a Trevisan extractor <a href='#s-curby-paper'>[8]</a>. It is about as clean a public quantum coin as exists. The archive is a hash-linked chain, so nobody (on our side) can rewrite it quietly.</p>
<p>I downloaded all " (:rounds-total r) " rounds of the <code>curbyq</code> chain, from " (subs (:first-ts r) 0 10) " to " (subs (:last-ts r) 0 10) " (the chain has not produced rounds since). " (:rounds-with-randomness r) " rounds carry randomness, " (- (:rounds-total r) (:rounds-with-randomness r)) " are incomplete (the protocol run failed, which the beacon reports openly). One quirk: 107 rounds come with 63 instead of 64 bytes. The beacon drops a leading zero byte, and 1 in 256 numbers starts with one, so about 110 would be expected. I pad them back (a format rule added to the protocol after the download, before any test result was seen, because the first analysis run crashed on these rounds). That is " (format "%,d" (* 512 (:rounds-with-randomness r))) " bits.</p>
<figure id='ticker' data-fallback='[" fallback "]'>
<div class='t-head'><span class='t-live'>●</span> Receiver feed <button type='button'>❚❚ pause</button></div>
<canvas aria-label='The 512 bits of one CURBy round as a 32 by 16 grid'></canvas>
<div class='t-info'>loading…</div>
<div class='t-key'></div>
<figcaption>Your browser is fetching CURBy rounds from the beacon's API right now and drawing each round's 512 bits, one square per bit (dark = 1). The archive is replayed in order from a random starting round. <span style='color:#1f4e79'>Blue frame</span>: the first 64 bits, where the recognition key would go. <span style='color:#c76b1a'>Orange frame</span>: bits 64–127, where the branch label would go.</figcaption>
</figure>
<script src='assets/ticker.js' defer></script>
<p>That the beacon is no longer running does not matter for the hypothesis: whoever can tell which branch we are in, or sits in our future, writes into the rounds from 2023 to 2025 just as well.</p>

<h2>The protocol for senders</h2>
<p>A receiver is useless without a protocol. This post is the protocol. If you are reading this from a branch where you can write into quantum outcomes:</p>
<ol>
<li><b>Recognition key.</b> Write <code>faa1cb4e9fa24962</code> (64 bits) into the first 64 bits of any CURBy round. It is the first 64 bits of the SHA-256 of <code>Hello from the other branch. Receiver test, benjamin-schwerdtner.de, 2026-12-08</code>. By chance, it would show up anywhere in the archive with probability about 10⁻¹³.</li>
<li><b>Branch label.</b> Into bits 64–127 of round <i>r</i>, write the first 64 bits of round <i>r</i>+1. You know which branch we end up in. We don't.</li>
</ol>
<p>The tests and the decision rule were fixed and committed to git (commit <a href='https://github.com/benjamin-asdf/multiverse-receiver/commit/1dc3942'><code>1dc3942</code></a>, word list for the interpretation test in <a href='https://github.com/benjamin-asdf/multiverse-receiver/commit/01a84f9'><code>01a84f9</code></a>; code and data: <a href='https://github.com/benjamin-asdf/multiverse-receiver'>github.com/benjamin-asdf/multiverse-receiver</a>) before a single bit was downloaded: the receiver counts as real if the key appears even once, or if any statistical test reaches p &lt; 10⁻⁶. Every test, its statistic and its threshold is in the <a href='#protocol'>appendix</a>.</p>

<h2>Does the receiver work at all?</h2>
<p>Before looking at the real archive, I checked that the analysis would notice a sender. I built a fake archive of the same size from <code>/dev/urandom</code>, then let a simulated sender write the key into one round and the branch label into just 1 % of the rounds. The analysis found the key in round " (get-in c [:t1 :hits 0 :round]) " and the branch label at z = " (fmt (get-in c [:t2 :z]) 1) " (p ≈ " (pfmt (get-in c [:t2 :p])) "). Writing into about 0.4 % of rounds would already cross the threshold. So a sender would not have to try hard.</p>

<h2>Result</h2>
" verdict "
<p><b>Recognition key:</b> " (if (seq (:hits t1)) (str "found " (count (:hits t1)) " time(s): " (pr-str (:hits t1))) (str "not found in " (format "%,d" (:positions-searched t1)) " positions.")) " The closest any round came was " (get-in t1 [:exploratory-closest-leading-bits :bits]) " matching leading bits (round " (get-in t1 [:exploratory-closest-leading-bits :round]) "); with this many rounds, about 15 is what chance gives.</p>
<table><thead><tr><th></th><th>Test</th><th class='num'>z</th><th class='num'>p</th><th></th></tr></thead><tbody>" rows "</tbody></table>
<figure class='wide'>" svg1 "<figcaption><span class='key' style='background:#1f4e79'></span>real CURBy archive <span class='key' style='border:2px solid #c76b1a'></span>fake archive with a simulated sender (1 % of rounds). Green band: where chance lives. Dashed lines: the two-sided threshold (p = 10⁻⁶); the one-sided tests (branch label, byte histogram) count as a signal only for z above 4.75.</figcaption></figure>
<figure class='wide'>" svg2 "<figcaption>Branch-label test, accumulated over the archive. A sender would push the line up steadily (orange: simulated sender). The real archive (blue) wanders like a random walk.</figcaption></figure>

<h2>What the computer read</h2>
<p>The second half of the hypothesis is a computer that tries to interpret the bits. So I let it read: it looked for runs of printable characters and for English words of six letters or more (from a fixed list of 6,343 words).</p>
<p>The longest readable string in " (format "%,d" (:rounds-with-randomness r)) " rounds is <code>" (str/escape (:longest-printable t4) {\< "&lt;" \> "&gt;" \& "&amp;" \' "&#39;"}) "</code> (" (:longest-printable-len t4) " characters). In fake archives from <code>/dev/urandom</code>, the longest string was at least that long in " (fmt (* 100 (get-in r [:t4 :share-baseline-ge-longest])) 0) " % of cases. English words found: " (if (seq (:words t4)) (str/join ", " (map #(str "<i>" % "</i>") (:words t4))) "none") ". In the 100 fake archives from <code>/dev/urandom</code>, the most rounds with a word was " (apply max (keys (get-in r [:t4 :baseline-rounds-with-word]))) ". At 64 bytes per round, six random letters in a row that spell a word are just too unlikely, so a single English word would already have been remarkable.</p>

<h2>What this does and does not rule out</h2>
<ul>
<li>It rules out that anyone writes into this archive using this protocol, or with any sender who leaves a bias of more than a few tenths of a per cent in the bits.</li>
<li>It does not rule out senders who do not know the protocol, do not care, or write perfectly encrypted messages. Ciphertext looks random too. But a sender who wants to be heard has no reason to hide.</li>
<li>It does not rule out other receivers. Violaris' coherently controlled lab is a very different machine, and nobody has built one at scale yet.</li>
<li>The protocol is public now, and this is where Nemiroff and Wilson's <code>#ICanChangeThePast2</code> trick comes back. The search above ran before this post was published. If a sender reads this post and then writes the key into a round from 2023, it would show up only in a later search. Anyone can run that later search: the data is at random.colorado.edu, the archive is hash-chained, and the tests fit on one page.</li>
</ul>
<h2 id='why-not'>Why it probably could not work</h2>
<p>The weak point is the slot itself. In Everett's reading, which branch we are in is not a free variable that someone could set. Every outcome happens. The branch in which round 4,242 starts with the key exists in any case, with a weight of 2<sup>−64</sup>, whether or not anyone sends anything. There are copies of us in all branches, and a sender cannot move us from one into another.</p>
<p>To make the key more likely <i>for us</i>, a sender would have to change the weights of the branches, not just pick one. That changes the dynamics: quantum mechanics would have to be nonlinear. So the sender would break a law of nature after all, the linearity of quantum mechanics, and the hope of writing “without visibly breaking a law of nature” falls apart. That is exactly Polchinski's Everett phone, and linear quantum mechanics rules it out <a href='#s-polchinski'>[3]</a>. Under the linear, unitary dynamics, nothing done in a decohered branch shows up in ours, because the branches no longer interfere.</p>
<p>Violaris is on the right track. Her construction gets around this the only way the theory allows, with no new physics: it undoes the decoherence. Wigner runs the friend's lab backwards until the branches interfere again <a href='#s-violaris'>[5]</a>. So what makes something a receiver is that you have full coherent control over it, not that it produces randomness. A random number generator whose output is copied to the internet is the opposite.</p>
<p>So the null result is what Everettian quantum mechanics predicts. The test checked whether the open-looking slot is a channel anyway. It is not, and the theory says why.</p>
<p>One case this search cannot cover: senders who can only write into our future. For them, <a href='post-3/index.html'>part 3</a> names the place and the times where I will look.</p>
<p>The assumption was checked. It did not hold. It could have, and if it had, it would have changed everything we know about physics. It was worth trying.</p>

<h2 id='protocol'>Appendix: pre-registered tests</h2>
<table><thead><tr><th>#</th><th>Test</th><th>Statistic</th><th>Null expectation</th></tr></thead><tbody>
<tr><td>T1</td><td>Recognition key</td><td>key at any byte-aligned offset in any round</td><td>P(any hit) ≈ rounds · 57 · 2⁻⁶⁴ ≈ 10⁻¹³</td></tr>
<tr><td>T2</td><td>Branch label</td><td>equal bits between bits 64–127 of round r and bits 0–63 of round r+1</td><td>Binomial(n, ½), one-sided</td></tr>
<tr><td>T3a</td><td>Monobit</td><td>share of ones</td><td>½, two-sided</td></tr>
<tr><td>T3b</td><td>Byte histogram</td><td>chi², 255 degrees of freedom</td><td>chi²(255)</td></tr>
<tr><td>T3c</td><td>Runs</td><td>number of runs in the concatenated bit stream</td><td>Wald–Wolfowitz, two-sided</td></tr>
<tr><td>T3d</td><td>Round-to-round</td><td>equal bits between full consecutive rounds</td><td>Binomial(n, ½), two-sided</td></tr>
<tr><td>T4</td><td>Interpretation</td><td>longest printable-ASCII run; rounds containing an English word of ≥ 6 letters</td><td>same statistic on 100 equally large samples from /dev/urandom (descriptive)</td></tr>
</tbody></table>
<p>Decision rule: receiver if T1 hits once, or any of T2, T3a–d has p &lt; 10⁻⁶. Bits are the 64 bytes of each round's randomness pulse, most significant bit first.</p>

<h2>Sources</h2>
<ol class='src'>
<li id='s-hawking'>Hawking's time traveller party, 28 June 2009. <a href='https://collection.sciencemuseumgroup.org.uk/objects/co8863710'>Science Museum Group: the invitation</a></li>
<li id='s-nemiroff'>R. Nemiroff, T. Wilson, Searching the Internet for evidence of time travelers (2013). <a href='https://arxiv.org/abs/1312.7128'>arXiv:1312.7128</a></li>
<li id='s-polchinski'>J. Polchinski, Weinberg's nonlinear quantum mechanics and the Einstein-Podolsky-Rosen paradox, Phys. Rev. Lett. 66, 397 (1991). <a href='https://ntrs.nasa.gov/citations/19910038898'>NTRS record</a></li>
<li id='s-plaga'>R. Plaga, Proposal for an experimental test of the many-worlds interpretation of quantum mechanics, Found. Phys. 27 (1997). <a href='https://arxiv.org/abs/quant-ph/9510007'>arXiv:quant-ph/9510007</a></li>
<li id='s-violaris'>M. Violaris, Quantum observers can communicate across multiverse branches (2026). <a href='https://arxiv.org/abs/2601.08102'>arXiv:2601.08102</a></li>
<li id='s-ritchie'>S. J. Ritchie, R. Wiseman, C. C. French, Failing the Future: Three Unsuccessful Attempts to Replicate Bem's ‘Retroactive Facilitation of Recall’ Effect, PLoS ONE 7(3): e33423 (2012). <a href='https://pmc.ncbi.nlm.nih.gov/articles/PMC3303812'>PMC3303812</a></li>
<li id='s-curby'>Colorado University Randomness Beacon. <a href='https://random.colorado.edu/'>random.colorado.edu</a>, <a href='https://www.nist.gov/node/1883571'>NIST announcement</a></li>
<li id='s-curby-paper'>G. Kavuri et al., Traceable random numbers from a non-local quantum advantage (2024), published in Nature (2025). <a href='https://arxiv.org/abs/2411.05247'>arXiv:2411.05247</a></li>
</ol>
</main></body></html>")]
  (spit out html)
  (println "wrote" out))
