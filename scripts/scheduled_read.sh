#!/usr/bin/env bash
# Run every pre-registered future read whose window has passed and that has no final result yet,
# then bring post 3, the GitHub repo and the website up to date. Idempotent: the systemd timer runs
# it daily, so a failed read, render, push or site copy is retried the next day.
set -uo pipefail
cd "$(dirname "$0")/.."
# ssh agent socket from keychain (path and pid only), so push and rsync work under systemd
kc="$HOME/.keychain/$(hostname)-sh"; [ -f "$kc" ] && . "$kc" >/dev/null
mkdir -p data/future-reads
status=()
now=$(date -u +%s)
for d in 2027-01-01 2027-07-01 2028-01-01; do
  [ -f "data/future-reads/$d.edn" ] && continue
  [ "$now" -ge "$(date -u -d "$d 01:15" +%s)" ] || continue
  if bb scripts/read_future.bb "$d" data/future-reads >>data/future-reads/log.txt 2>&1; then
    rm -f "data/future-reads/$d.partial.edn"; status+=("$d read")
  else
    status+=("$d read failed, retry tomorrow")
  fi
done
if [ -n "$(git status --porcelain data/future-reads)" ]; then
  git add data/future-reads && git commit -qm "Future read results ($(date -u +%F))"
fi
# render when any final result is newer than the page
if [ -n "$(find data/future-reads -name '????-??-??.edn' -newer post-3/index.html)" ]; then
  if bb scripts/render_post3.bb data/future-reads post-3/index.html "multiverse-receiver @ $(git rev-parse --short HEAD), $(date -Iseconds)"; then
    git add post-3/index.html && git commit -qm "Render post 3 with new read results" && touch .site-stale
    status+=("post 3 rendered")
  else
    status+=("render failed")
  fi
fi
if git status -sb | head -1 | grep -q ahead; then
  git push -q && status+=("pushed") || status+=("push failed, retry tomorrow")
fi
if [ -f .site-stale ]; then
  rsync -a post-3/index.html linode:/var/www/ftlm/multiverse-receiver/post-3/index.html \
    && { rm -f .site-stale; cp post-3/index.html ~/repos/faster-than-light-memes/public/multiverse-receiver/post-3/index.html 2>/dev/null; status+=("site updated"); } \
    || status+=("site copy failed, retry tomorrow")
fi
[ ${#status[@]} -eq 0 ] && { echo "nothing due"; exit 0; }
msg=$(printf '%s; ' "${status[@]}"); msg=${msg%; }
echo "$msg"
notify-send "Multiverse receiver" "$msg" 2>/dev/null || true
