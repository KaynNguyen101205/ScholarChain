#!/usr/bin/env bash
# Orchestrator runner for P8-L1 fixture Runs A-D and query checks (record 002 section 4.5).
# One sbt process per step, sequential. Usage: run-abcd.sh <worktree> <state-dir-rel> <out-dir-rel>
set -u
WT=$1; STATE=$2; OUT=$3
cd "$WT" || exit 99
[ -e "$STATE" ] && { echo "state dir exists, refusing: $STATE"; exit 98; }
mkdir -p "$OUT"
SBT=(sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64)
MAIN=scholarchain.rag.embedding.LocalEmbeddingMain

inventory() { # $1 = label
  {
    echo "# state inventory after $1 ($(date -u +%FT%TZ))"
    echo "files: $(find "$STATE" -type f | wc -l)"
    echo "generation.json: $(find "$STATE" -name generation.json | wc -l)"
    (cd "$STATE" && find . -type f -not -name .lock | LC_ALL=C sort | xargs sha256sum)
  } > "$OUT/state-after-$1.sha256.txt"
}

step() { # $1 = label, rest = runMain args
  local label=$1; shift
  echo "$(date -u +%FT%TZ) $label start; uptime: $(uptime)" >> "$OUT/timeline.txt"
  printf '%q ' "${SBT[@]}" "rag/runMain $MAIN $*" > "$OUT/$label.cmd.txt"; echo >> "$OUT/$label.cmd.txt"
  "${SBT[@]}" "rag/runMain $MAIN $*" > "$OUT/$label.out.txt" 2>&1
  echo $? > "$OUT/$label.exit"
  echo "$(date -u +%FT%TZ) $label end exit=$(cat "$OUT/$label.exit")" >> "$OUT/timeline.txt"
}

step run-A ingest --state-dir "$STATE" --run-id run-0000000000000000000000000000000a --config A --fixture p8-l1-fixture-v1
inventory run-A
step run-B ingest --state-dir "$STATE" --run-id run-0000000000000000000000000000000b --config A --fixture p8-l1-fixture-v1
inventory run-B
step run-C ingest --state-dir "$STATE" --run-id run-0000000000000000000000000000000c --config C --fixture p8-l1-fixture-v1
inventory run-C
step query-after-C-config-A query --state-dir "$STATE" --index researcher-profile-v1 --config A --fixture-unit 1 --top-k 3
step query-after-C-config-C query --state-dir "$STATE" --index researcher-profile-v1 --config C --fixture-unit 1 --top-k 3
step run-D ingest --state-dir "$STATE" --run-id run-0000000000000000000000000000000d --config D --fixture p8-l1-fixture-v1
inventory run-D
step query-after-D-config-C query --state-dir "$STATE" --index researcher-profile-v1 --config C --fixture-unit 1 --top-k 3
step query-after-D-config-D query --state-dir "$STATE" --index researcher-profile-v1 --config D --fixture-unit 1 --top-k 3
echo done >> "$OUT/timeline.txt"
