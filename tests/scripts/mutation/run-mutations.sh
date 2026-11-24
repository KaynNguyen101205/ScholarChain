#!/usr/bin/env bash
# tests/scripts/mutation/run-mutations.sh: mutation check for the WO-P13-T1R3 cases.
# Owner: test-engineer. Not part of `run.sh --group safe`; run by hand:
#   bash tests/scripts/mutation/run-mutations.sh
# For each mutation it makes a scratch copy OUTSIDE this repository (mktemp under /tmp): a
# `git clone --no-hardlinks` of this checkout plus the uncommitted scripts/** and tests/scripts/**
# overlay, applies the mutation with mutate.py, and runs the tree, blob, newfile, scrub, cwd and
# format groups there (WO-P13-T1R4 added cwd and format). At most MAXJOBS copies (default 4) run at
# once. M0-none is the unmutated control and must pass. This checkout is only read. The scratch
# base is printed and kept for inspection.
# Overrides (space- and comma-separated): MUTATIONS="M0-none M9d-constitution-unpinned ..." and
# MUT_GROUPS=check, for the mutations whose cases live in the slow full-mode check group
# (M9d-constitution-unpinned, M9e-shellcheck-cwd; CHK-12), which the default run leaves out.
# WO-P13-T1B: the package-binding mutations (MB*) are not in the default list; run them with
#   MUTATIONS="M0-none MB1-sbt-exit-unchecked ... MB13-member-name-unchecked" MUT_GROUPS=binding
# MUT_TMP=<dir> puts the scratch base under <dir> instead of /tmp (it must lie outside this repository).
set -uo pipefail
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)
SRC=$(cd "$HERE/../../.." && pwd -P)
BASE=$(mktemp -d "${MUT_TMP:-/tmp}/sc-p13-mutation.XXXXXXXX") || exit 2
BASE=$(cd "$BASE" && pwd -P)
case "$BASE/" in "$SRC"/*) echo "run-mutations: scratch base inside the repository" >&2; exit 2 ;; esac
G=(env -i PATH=/usr/bin:/bin HOME="$BASE" GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null git)
MUTS=(M0-none M1-inversion M1b-no-allowlist M2-tree-state M3-signals M4-scrub M4b-scrub-and-verify M4c-verify-only
  M5-preimage M6-follow-links M7-mode M8-link-type
  M9-sbt-cwd-check M9b-sbt-cwd-package M9c-in-root-no-pwd-check M10-format-check M10b-format-not-passed
  M11-rule2-never M12-rule2-always M13-no-tag-check)
if [ -n "${MUTATIONS:-}" ]; then read -r -a MUTS <<<"$MUTATIONS"; fi
MUT_GROUPS=${MUT_GROUPS:-tree,blob,newfile,scrub,cwd,format}
[[ $MUT_GROUPS =~ ^[a-z]+(,[a-z]+)*$ ]] || { echo "run-mutations: MUT_GROUPS must be a comma-separated group list" >&2; exit 2; }
MAXJOBS=${MAXJOBS:-4}
[[ $MAXJOBS =~ ^[1-9][0-9]?$ ]] || { echo "run-mutations: MAXJOBS must be 1..99" >&2; exit 2; }
running=0
echo "mutation base: $BASE"
for m in "${MUTS[@]}"; do
  d=$BASE/$m
  "${G[@]}" clone -q --no-hardlinks -- "$SRC" "$d" || exit 1
  : >"$d/.git/sc-p13-mutation-copy"
  cp -a -- "$SRC/scripts/." "$d/scripts/" || exit 1
  mkdir -p "$d/tests/scripts"
  cp -a -- "$SRC/tests/scripts/." "$d/tests/scripts/" || exit 1
  if [ "$m" != M0-none ]; then python3 -I -B "$HERE/mutate.py" "$d" "$m" || exit 1; fi
  diff -r -q "$SRC/scripts" "$d/scripts" >"$BASE/$m.diff" 2>&1
  (
    env SCHOLARCHAIN_EVIDENCE_ROOT="$BASE/ev-$m" bash "$d/tests/scripts/run.sh" --group safe --only "$MUT_GROUPS" >"$BASE/$m.out" 2>&1
    echo "exit=$?" >>"$BASE/$m.out"
  ) &
  running=$((running + 1))
  if [ "$running" -ge "$MAXJOBS" ]; then
    wait -n
    running=$((running - 1))
  fi
done
wait
for m in "${MUTS[@]}"; do
  printf '=== %s (changed: %s)\n' "$m" "$(tr '\n' ' ' <"$BASE/$m.diff")"
  grep -E '^(TOTAL|COUNTS|exit=|work dir)' "$BASE/$m.out"
  printf '  failed: %s\n' "$(grep -E '^FAIL ' "$BASE/$m.out" | awk '{print $2}' | tr '\n' ' ')"
done
