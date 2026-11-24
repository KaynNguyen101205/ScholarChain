#!/usr/bin/env bash
# scripts/archive-evidence.sh: package a run's evidence directory into a tar.gz plus a SHA-256
# manifest. Local files only: no AWS call, no upload, no deletion. Author: infra-engineer.
# AUTHORED ONLY, NEVER EXECUTED.
#
# Usage: scripts/archive-evidence.sh --evidence-dir DIR --out-dir DIR [--execute]
# Dry run (default) lists the files that would be archived. --execute writes
# <out-dir>/<name>.tar.gz and <name>.sha256 (manifest of every member), refusing to overwrite.
# Symlinks are skipped. Files whose names look like secrets (.env*, *.pem, *.key, credentials*,
# *secret*, tfstate) are refused outright: the run fails rather than silently dropping them, so a
# human decides. Upload to S3 is deliberately not provided here.
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init archive-evidence

SRC= OUT= EXEC=false
while [ $# -gt 0 ]; do
  case "$1" in
    --evidence-dir) SRC=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --out-dir) OUT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --execute) EXEC=true; shift ;;
    --help|-h) sed -n '2,12p' "$0"; exit 0 ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$SRC" ] && [ -n "$OUT" ] || sc_die $SC_EX_USAGE "--evidence-dir and --out-dir are required"
[ -d "$SRC" ] || sc_die $SC_EX_USAGE "evidence dir not found: $SRC"
SRC=$(cd "$SRC" && pwd -P)
sc_need tar; sc_need sha256sum

sc_step scan START
bad=$(find "$SRC" -type f \( -iname '.env*' -o -iname '*.pem' -o -iname '*.key' -o -iname 'credentials*' \
  -o -iname '*secret*' -o -iname '*.tfstate' -o -iname '*.tfstate.*' \) -print | head -20)
[ -z "$bad" ] || { printf '%s\n' "$bad" >&2; sc_die $SC_EX_REFUSED "secret-like file names present; remove or exclude them by hand"; }
LIST=$(cd "$SRC" && find . -type f -print | LC_ALL=C sort)
COUNT=$(printf '%s\n' "$LIST" | grep -c . || true)
[ "$COUNT" -gt 0 ] || sc_die 1 "no regular files in $SRC"
sc_step scan OK "files=$COUNT"
if [ "$EXEC" != true ]; then
  printf '%s\n' "$LIST" | head -50
  sc_step archive SKIP "dry run (default); would archive $COUNT files"
  exit 0
fi

NAME="$(basename "$SRC")-$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p -- "$OUT"; OUT=$(cd "$OUT" && pwd -P)
[ ! -e "$OUT/$NAME.tar.gz" ] || sc_die 1 "refusing to overwrite $OUT/$NAME.tar.gz"
sc_step archive START
printf '%s\n' "$LIST" > "$OUT/.$NAME.list"
(cd "$SRC" && tar --create --gzip --no-recursion --files-from="$OUT/.$NAME.list" --file "$OUT/$NAME.tar.gz")
(cd "$SRC" && xargs -d '\n' sha256sum -- < "$OUT/.$NAME.list") > "$OUT/$NAME.sha256"
printf '%s  %s.tar.gz\n' "$(sc_sha256 "$OUT/$NAME.tar.gz")" "$NAME" >> "$OUT/$NAME.sha256"
rm -f -- "$OUT/.$NAME.list"
sc_step archive OK "archive=$OUT/$NAME.tar.gz manifest=$OUT/$NAME.sha256"
