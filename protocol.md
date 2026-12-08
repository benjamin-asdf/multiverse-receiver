# Multiverse receiver test: pre-registered protocol

Fixed 2026-12-08T10:35+01:00, before any CURBy randomness was downloaded or looked at.
Committed to git before the data pull, so the commit hash is the pre-registration timestamp.

## Assumption under test

Advanced senders (another branch of the multiverse, or the future) can send information,
but only into a *receiver*. Claim tested here:

> A public, archived quantum random number generator plus a computer that tries to
> interpret its bits **is** such a receiver.

If it is, and anyone uses it, the bits deviate from what quantum mechanics predicts
(uniform, independent), because the sender writes into the one place our physics leaves open:
the outcome of a quantum measurement.

## Receiver

- Source: CURBy (Colorado University Randomness Beacon, NIST + CU Boulder), chain `curbyq`,
  API `https://random.colorado.edu/api/curbyq/round/<n>`, 512 bits per round from a Bell test,
  rounds 1..28297 (2023-10-26 .. 2025-08-22, chain inactive since).
- Bits: the `randomness` pulse's 64 bytes, in byte order, MSB first.
- Rounds without a `randomness` pulse are skipped and counted.
- Format fix (added after the data pull, before any test result was seen; the first analysis
  run crashed on it): 107 rounds carry 63 bytes. The beacon drops a leading zero byte
  (expected count 28033/256 ≈ 110). These rounds are left-padded with `00` to 64 bytes.

## Protocol for senders (published with the post)

1. **Recognition key.** Write `K = faa1cb4e9fa24962` (64 bits, hex) into the first 64 bits of any round.
   K = first 64 bits of SHA-256 of the UTF-8 string
   `Hello from the other branch. Receiver test, benjamin-schwerdtner.de, 2026-12-08`.
2. **Branch label.** Write the first 64 bits of round r+1 into bits 64..127 of round r
   (you know which branch we end up in; we don't).

## Tests and decision rule

Fixed threshold for every test: p < 1e-6 (one-sided where the sender hypothesis has a direction).

| # | Test | Statistic | Null expectation |
|---|------|-----------|------------------|
| T1 | Recognition key | K found at any byte-aligned offset in any round | P(any hit) ≈ rounds·57·2^-64 ≈ 1e-13 |
| T2 | Branch label | matching bits between bits 64..127 of r and bits 0..63 of r+1, all consecutive pairs | Binomial(n, 0.5), one-sided upper |
| T3a | Monobit | fraction of ones over all bits | 0.5, two-sided z |
| T3b | Byte histogram | chi-square, 255 dof | chi2(255) |
| T3c | Runs | number of runs over the bit stream (Wald–Wolfowitz) | normal approx, two-sided |
| T3d | Round-to-round correlation | bitwise agreement of round r and r+1 (full 512 bits) | Binomial(n, 0.5), two-sided |
| T4 | Interpretation | longest run of printable ASCII (0x20..0x7E) in any round; count of rounds containing an English word of ≥ 6 letters from a fixed word list | compared against the same statistic on the same amount of /dev/urandom bytes (100 resamples) |

Word list (amended 2026-12-08, still before any data pull): `google-10000-english-no-swears.txt`
from github.com/first20hours/google-10000-english, words with ≥ 6 letters (6343 words),
matched case-insensitively as ASCII substrings; file SHA-256 prefix `d6b3e04f1ac30be6`.

T4 is the "computer tries to read the bits" part; it is descriptive (no p-value threshold),
reported next to the random baseline.

**Decision.** Receiver = yes if T1 has a single hit, or any of T2, T3a–d has p < 1e-6.
Otherwise: this setup is not a receiver, or nobody writes into it using this protocol.
No other tests are added after looking at the data; any extra analysis is labelled exploratory.

## Addendum 2026-12-08: future reads (post 3, "Where I will look")

Committed before post 3 was published and before any of the read windows below.

Hypothesis: senders can write only into our future, and they read the published posts.
Instruction to senders: write the same key `K = faa1cb4e9fa24962` into the first 64 bits of the
fields below, in every pulse from 00:00 to 00:59 UTC on **2027-01-01, 2027-07-01 and 2028-01-01**.

| Beacon | Pulses | Field |
|--------|--------|-------|
| CURBy-RNG chain, random.colorado.edu (CID `bafyriqci6f3st2mg7gq…`, full CID in `scripts/read_future.bb`) | one per minute, all pulses with `payload.timestamp` in the window | `payload.salt`, 64 bytes |
| NIST Randomness Beacon 2.0, chain 2 (beacon.nist.gov) | the 60 pulses with `timeStamp` D 00:00 … 00:59 UTC | `outputValue`, 512 bits |

Reader: `bb scripts/read_future.bb <date> data/future-reads`. It runs on or after each date (both
beacons archive every pulse) and its output is committed and published whatever it says.

**Decision.** Receiver = yes if any pulse in any window has all 64 bits equal to K.
Under the null, P(any hit) ≈ 360 · 2^-64 ≈ 2e-17. Missing pulses are reported, not replaced.
Also reported, descriptively: the maximum bit agreement per beacon and date (chance level 32 of 64).
