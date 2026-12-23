#!/usr/bin/env bash
# Downloads the Involta Volki fonts (Regular, Medium, SemiBold, Bold) from https://github.com/Involta/volki,
# branch main, and checks every file against the SHA256SUMS of the same commit.
#
#   tools/fetch-volki.sh [--offline] [dir]      (dir: default .cache/assets/volki)
#
# First the commit of main is resolved, then SHA256SUMS and the fonts are downloaded by that commit,
# so the files and their checksums always come from one commit. Result in <dir>:
#   SHA256SUMS, ttf/InvoltaVolki-*.ttf, COMMIT (the commit sha).
# --offline: download nothing, only check the files already in <dir>.
# Used by build.sh; works the same in Git Bash on Windows (needs curl and sha256sum).
set -euo pipefail

REPO=Involta/volki
FILES=(InvoltaVolki-Regular.ttf InvoltaVolki-Medium.ttf InvoltaVolki-SemiBold.ttf InvoltaVolki-Bold.ttf)
OFFLINE=false
if [ "${1:-}" = "--offline" ]; then OFFLINE=true; shift; fi
ROOT=$(cd "$(dirname "$0")/.." && pwd)
DIR=${1:-$ROOT/.cache/assets/volki}
CURL=(curl -fsSL --retry 3 --retry-delay 5)

fail() { echo "ERROR: $*" >&2; exit 1; }

if ! $OFFLINE; then
  commit=$("${CURL[@]}" -H "Accept: application/vnd.github.sha" "https://api.github.com/repos/$REPO/commits/main") \
    || fail "cannot resolve the main commit of https://github.com/$REPO"
  [[ $commit =~ ^[0-9a-f]{40}$ ]] || fail "unexpected answer for the main commit of $REPO: $commit"
  base=https://raw.githubusercontent.com/$REPO/$commit
  tmp=$DIR.part
  rm -rf "$tmp"
  mkdir -p "$tmp/ttf"
  "${CURL[@]}" -o "$tmp/SHA256SUMS" "$base/SHA256SUMS" || fail "download failed: $base/SHA256SUMS"
  for f in "${FILES[@]}"; do
    "${CURL[@]}" -o "$tmp/ttf/$f" "$base/fonts/ttf/$f" || fail "download failed: $base/fonts/ttf/$f"
  done
  echo "$commit" > "$tmp/COMMIT"
  rm -rf "$DIR"
  mv "$tmp" "$DIR"
fi

[ -f "$DIR/SHA256SUMS" ] && [ -f "$DIR/COMMIT" ] || fail "no Volki fonts in $DIR (run tools/fetch-volki.sh without --offline)"
for f in "${FILES[@]}"; do
  expected=$(tr -d '\r' < "$DIR/SHA256SUMS" | awk -v p="ttf/$f" '$2 == p {print $1}')
  [ -n "$expected" ] || fail "ttf/$f is not listed in the SHA256SUMS of Volki"
  [ -f "$DIR/ttf/$f" ] || fail "missing $DIR/ttf/$f"
  actual=$(sha256sum "$DIR/ttf/$f" | cut -d' ' -f1)
  [ "$actual" = "$expected" ] || fail "ttf/$f: sha256 $actual, SHA256SUMS of Volki says $expected"
  echo "    ok  $f  $actual"
done
echo "    Volki commit: $(cat "$DIR/COMMIT") (https://github.com/$REPO/tree/$(cat "$DIR/COMMIT"))"
