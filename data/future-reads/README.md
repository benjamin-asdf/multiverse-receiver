# Future reads (post 3)

One file per pre-registered read date (2027-01-01, 2027-07-01, 2028-01-01), written by
`scripts/read_future.bb` and committed by `scripts/scheduled_read.sh`:

- `<date>.edn`: final result (pulses read per beacon, best bit agreement with the key, missing minutes, hits).
- `<date>.partial.edn`: a run where a beacon could not be fetched; it is retried the next day.
- `log.txt`: one summary line per run.

Protocol: see the addendum in `protocol.md`.
