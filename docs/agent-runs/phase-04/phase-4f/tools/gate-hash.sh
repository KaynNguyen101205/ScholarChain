#!/bin/bash
# Phase 4F gate hash protocol (the 4E tool, path set extended by the tracked datasets/ tree; the ignored cache is never listed). Usage: gate-hash.sh <outdir> <gate-name> pre|post
# Run from the repository root. Derived from docs/agent-runs/phase-04/phase-4e/tools/gate-hash.sh. Outdir must be unique per gate.
# pre refuses an existing snapshot. post compares path set and hashes, and exits 3 on any difference.
# Snapshots are never overwritten. Reads source files only; writes only below <outdir>.
set -eu
export GIT_OPTIONAL_LOCKS=0
OUT=$1; GATE=$2; MODE=$3
PIN=docs/agent-runs/phase-04/phase-4b1/raw/integrated/08-changed-files-final-2.sha256
mkdir -p "$OUT"

path_set() {
  {
    git diff --name-only
    git ls-files --others --exclude-standard
    git ls-files -- modules/core modules/hadoop modules/entity-resolution tests/contracts tests/adversarial datasets
    git ls-files -- build.sbt '.scalafmt.conf' 'project/*.properties' 'project/*.sbt' 'project/*.scala'
    printf '%s\n' datasets/samples/dblp-real/dblp-real-sample.xml \
      datasets/samples/fixtures/dblp-seed-works.synthetic.xml \
      datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl \
      datasets/samples/fixtures/openalex-works.synthetic.jsonl
  } | grep -v -E '^docs/agent-runs/phase-04/|(^|/)target/|(^|/)__pycache__/|\.pyc$|^\.variants/' | LC_ALL=C sort -u
}

snapshot() { path_set | while IFS= read -r p; do [ -f "$p" ] && sha256sum -- "$p"; done; }

pin_report() {
  sha256sum -c "$PIN" 2>/dev/null | grep -v ': OK$' || true
}

case "$MODE" in
  pre)
    F="$OUT/$GATE.pre.sha256"
    [ ! -e "$F" ] || { echo "refused: $F already exists"; exit 2; }
    snapshot > "$F"
    pin_report > "$OUT/$GATE.pin-4b1.txt"
    echo "pre $GATE paths=$(wc -l < "$F") pin-differences=$(wc -l < "$OUT/$GATE.pin-4b1.txt")"
    ;;
  post)
    P="$OUT/$GATE.pre.sha256"; F="$OUT/$GATE.post.sha256"; D="$OUT/$GATE.diff.txt"
    [ -e "$P" ] || { echo "refused: $P is missing"; exit 2; }
    [ ! -e "$F" ] || { echo "refused: $F already exists"; exit 2; }
    snapshot > "$F"
    if cmp -s "$P" "$F"; then
      : > "$D"
      echo "post $GATE paths=$(wc -l < "$F") identical=yes sha256-of-snapshot=$(sha256sum "$F" | cut -c1-64)"
    else
      diff "$P" "$F" > "$D" || true
      echo "post $GATE identical=NO, gate invalid, see $D"
      exit 3
    fi
    ;;
  *) echo "usage: gate-hash.sh <outdir> <gate> pre|post"; exit 2 ;;
esac
