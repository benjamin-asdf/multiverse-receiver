# Is a quantum random number generator a multiverse receiver?

A pre-registered check of one assumption: a public, archived quantum random number generator
plus a computer that tries to interpret its bits is a receiver for senders from another branch
of the multiverse (or from the future). The receiver is CURBy, the Bell-test randomness beacon
of NIST and CU Boulder. Result: negative.

- `index.html`: the blog post
- `protocol.md`: tests and decision rule, committed before any data was downloaded
  (commit `1dc3942`; git timestamps are self-reported)
- `data/curby-rounds.tsv`: all CURBy `curbyq` rounds (round, timestamp, 512-bit hex)
- `data/results.edn`, `data/positive-control-results.edn`: analysis output

## Reproduce

```sh
bb scripts/fetch_curby.bb /tmp/curby-cache data/curby-rounds.tsv   # ~15 min, resumable
clojure -M:analyze                                                  # pre-registered tests
bb scripts/positive_control.bb /tmp/control.tsv 28297 0.01          # fake archive with a simulated sender
clojure -J-Xmx2g -M -m multiverse-receiver.analyze /tmp/control.tsv \
  data/google-10000-english-no-swears.txt data/positive-control-results.edn
bb scripts/render_post.bb data/results.edn data/positive-control-results.edn index.html "<based-on>"
```

History: migrated from a private notes repo with the original commit timestamps.
