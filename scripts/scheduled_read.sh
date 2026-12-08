#!/usr/bin/env bash
# Run every pre-registered future read whose window has passed and that has no result yet,
# re-render post 3, commit and push the results, and copy post 3 to the website.
# Idempotent: safe to run any number of times (the systemd timer runs it on each date, catching up).
set -euo pipefail
cd "$(dirname "$0")/.."
now=$(date -u +%s)
new=0
for d in 2027-01-01 2027-07-01 2028-01-01; do
  [ -f "data/future-reads/$d.edn" ] && continue
  [ "$now" -ge "$(date -u -d "$d 01:05" +%s)" ] || continue
  bb scripts/read_future.bb "$d" data/future-reads | tee -a data/future-reads/log.txt
  new=1
done
[ "$new" = 1 ] || { echo "no read due"; exit 0; }
git add data/future-reads
git commit -qm "Future read results ($(date -u +%F))"
bb scripts/render_post3.bb data/future-reads post-3/index.html "multiverse-receiver @ $(git rev-parse --short HEAD), $(date -Iseconds)"
git add post-3/index.html && git commit -qm "Render post 3 with new read results"
git push -q || echo "push failed, results are committed locally"
rsync -a post-3/index.html linode:/var/www/ftlm/multiverse-receiver/post-3/index.html || echo "site copy failed"
cp post-3/index.html ~/repos/faster-than-light-memes/public/multiverse-receiver/post-3/index.html 2>/dev/null || true
notify-send "Multiverse receiver" "$(tail -n 3 data/future-reads/log.txt)" 2>/dev/null || true
