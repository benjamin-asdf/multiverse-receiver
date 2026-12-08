#!/usr/bin/env bash
# Run every pre-registered future read whose window has passed and that has no final result yet,
# then bring post 3, the GitHub repo and the website up to date. Idempotent: the systemd timer runs
# it daily, so a failed read, render, push or site copy is retried the next day.
# It only commits data/future-reads and post-3/index.html, and only pushes when every unpushed
# commit on main is its own.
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
branch=$(git rev-parse --abbrev-ref HEAD)
if [ "$branch" != main ]; then
  status+=("not on main ($branch), nothing committed")
else
  if [ -n "$(git status --porcelain -- data/future-reads)" ]; then
    { git add -- data/future-reads && git commit -q -m "Future read results ($(date -u +%F))" -- data/future-reads; } \
      || status+=("data commit failed, retry tomorrow")
  fi
  # render when a final result is newer than the page, or a rendered page was left uncommitted;
  # never from a renderer with local edits
  if [ -n "$(find data/future-reads -name '????-??-??.edn' -newer post-3/index.html)" ] || [ -n "$(git status --porcelain -- post-3/index.html)" ]; then
    if [ -n "$(git status --porcelain -- scripts/render_post3.bb)" ]; then
      status+=("render skipped: scripts/render_post3.bb has local edits (failed to publish)")
    elif bb scripts/render_post3.bb data/future-reads post-3/index.html "multiverse-receiver @ $(git rev-parse --short HEAD), $(date -Iseconds)"; then
      touch .site-stale
      git commit -q -m "Render post 3 with new read results" -- post-3/index.html && status+=("post 3 rendered") || status+=("post 3 commit failed, retry tomorrow")
    else
      status+=("render failed")
    fi
  fi
  # push only if every unpushed commit is one of the runner's own
  if ! git rev-parse --verify -q origin/main >/dev/null; then
    status+=("no origin/main ref, push skipped (failed to publish)"); unpushed=""
  else
    unpushed=$(git log --format=%s origin/main..main)
  fi
  if [ -n "$unpushed" ]; then
    if echo "$unpushed" | grep -v -E '^(Future read results \(|Render post 3 with new read results$)' | grep -q .; then
      status+=("push skipped: main has other unpushed commits (failed to publish)")
    else
      git push -q origin main && status+=("pushed") || status+=("push failed, retry tomorrow")
    fi
  fi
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
case "$msg" in *failed*|*"not on main"*) exit 1 ;; esac
