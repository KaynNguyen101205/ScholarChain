#!/usr/bin/env bash
# tests/scripts/run.sh: adversarial tests of the P13 automation scripts (WO-P13-T1).
# Owner: test-engineer. Code under test: scripts/** (owner infra-engineer).
#
# Usage: bash tests/scripts/run.sh --group safe [--keep]
#        bash tests/scripts/run.sh --group operator
#
# --group safe     runs every safe case: check, package, plan, smoke-test, run-experiment and
#                  archive-evidence through their entry points with stubbed terraform, aws, docker
#                  and sbt; and the pure validators under scripts/lib/ directly with python3 -I -B.
#                  One line per case, `PASS <id> <description>` or `FAIL <id> <description>`, then
#                  `TOTAL pass=<n> fail=<n>`. Exit 0 only when no case failed. Each group must
#                  produce exactly the case count pinned in tests/scripts/expected-cases.txt (S-4).
# --group operator prints the HD-1 notice and exits 3. It runs nothing. The operator entry-point
#                  cases are listed, not run, in tests/scripts/BLOCKED-OPERATOR-CASES.md.
# --keep           keep the work dir even when every case passed (it is always kept on failure).
# --only LIST      debugging and reproduction only: run the comma-separated groups in LIST
#                  (meta, check, package, plan, experiment, archive, smoke, validators, tree,
#                  blob, newfile, scrub, cwd, format, binding). The
#                  summary then says SUBSET; a subset run is never the safe-group result.
#
# Isolation: every case runs in its own mktemp directory outside the repository under `env -i`
# (see tests/scripts/lib/harness.sh). Real sbt, terraform, aws and docker are never run; nothing
# contacts the network beyond 127.0.0.1. Tree-state cases use disposable clones. This checkout is
# only read.
set -uo pipefail

GROUP= KEEP=false ONLY=
while [ $# -gt 0 ]; do
  case "$1" in
    --group) GROUP=${2:-}; shift 2 || { echo "run.sh: --group needs a value" >&2; exit 2; } ;;
    --group=*) GROUP=${1#*=}; shift ;;
    --keep) KEEP=true; shift ;;
    --only) ONLY=${2:-}; shift 2 || { echo "run.sh: --only needs a value" >&2; exit 2; } ;;
    --only=*) ONLY=${1#*=}; shift ;;
    -h | --help) sed -n '2,25p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "run.sh: unknown argument $1" >&2; exit 2 ;;
  esac
done

case "$GROUP" in
  operator)
    printf 'GUARD-BLOCKED by HD-1; see BLOCKED-OPERATOR-CASES.md\n'
    exit 3
    ;;
  safe) ;;
  *) echo "run.sh: --group must be safe or operator" >&2; exit 2 ;;
esac

HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)
if [ -e "$HERE/../../.git/sc-p13-test-clone" ]; then
  echo "run.sh: refusing to run inside a disposable test clone (recursion guard)" >&2
  exit 2
fi

# shellcheck source=tests/scripts/lib/harness.sh
. "$HERE/lib/harness.sh"
for f in "$HERE"/cases/*.sh; do
  # shellcheck source=/dev/null
  . "$f"
done

want() { [ -z "$ONLY" ] || [[ ",$ONLY," == *",$1,"* ]]; }

h_init
on_exit() {
  local p
  for p in $(jobs -p); do kill "$p" 2>/dev/null || true; done
}
trap on_exit EXIT
trap 'echo "run.sh: interrupted" >&2; exit 130' INT TERM

START=$(date +%s)
printf 'tests/scripts/run.sh --group safe (WO-P13-T1)\nrepository: %s\nwork dir:   %s\n' "$H_ROOT" "$H_WORK"

setup_ok=true
h_clone "$H_WORK/clone-check" || setup_ok=false
CHK_CLONE=$CLONE
# WO-P13-T1R3: a third disposable clone for the tree-state cases (tree_cases.sh), which change
# its configuration, index and work tree and restore them case by case.
h_clone "$H_WORK/clone-tree" || setup_ok=false
TREE_CLONE=$CLONE
h_clone "$H_WORK/clone" || setup_ok=false
if [ "$setup_ok" != true ]; then
  printf 'FAIL SETUP-01 disposable clones could not be prepared\n' | tee -a "$H_RESULTS"
else
  H_PIDS=()
  want meta && meta_cases
  want check && check_spawn
  want check && check_fast
  want package && package_cases
  want plan && plan_cases
  want experiment && experiment_cases
  want archive && archive_cases
  want smoke && smoke_cases
  want tree && tree_cases
  want blob && blob_cases
  want newfile && newfile_cases
  want scrub && scrub_cases
  want cwd && cwd_cases
  want format && format_cases
  # WO-P13-T1B: scripts/package-binding.sh (stub sbt, stub JVM, disposable repositories).
  want binding && binding_cases

  if want validators; then
  printf -- '--- direct validator cases (python3 -I -B scripts/lib/*.py)\n'
  mkdir -p "$H_WORK/validators/home" "$H_WORK/validators/tmp"
  timeout -k 10 900 env -i PATH=/usr/bin:/bin HOME="$H_WORK/validators/home" TMPDIR="$H_WORK/validators/tmp" \
    python3 -I -B "$HERE/validators_test.py" "$H_ROOT" "$H_WORK/validators" >"$H_WORK/validators.out" 2>&1
  vrc=$?
  cat "$H_WORK/validators.out"
  grep -E '^(PASS|FAIL) ' "$H_WORK/validators.out" >>"$H_RESULTS"
  if [ "$vrc" -ne 0 ] && ! grep -q '^FAIL ' "$H_WORK/validators.out"; then
    printf 'FAIL VAL-RUNNER validators_test.py exited %s without a FAIL line\n' "$vrc" | tee -a "$H_RESULTS"
  fi
  fi

  if want check; then
    printf -- '--- waiting for the full-mode check.sh runs\n'
    check_collect
  fi
  want meta && meta_final
fi

# WO-P13-T1R2 (reviewer S-4): every selected group must produce exactly the number of result lines
# pinned in tests/scripts/expected-cases.txt, no case ID may repeat, every result ID must belong to a
# pinned group, and validators_test.py must reach its own summary line with the same count. A silently
# skipped case, a missing group or an early exit of validators_test.py therefore fails the run.
count_fail() { printf 'FAIL COUNT-%s %s\n' "$1" "$2" | tee -a "$H_RESULTS"; }
count_check() {
  local manifest=$HERE/expected-cases.txt group prefix n got total=0 prefixes= dups unknown vline vp vf
  if [ ! -f "$manifest" ]; then
    count_fail MANIFEST "tests/scripts/expected-cases.txt is missing"
    return
  fi
  while read -r group prefix n; do
    case "$group" in '' | '#'*) continue ;; esac
    prefixes="${prefixes:+$prefixes|}$prefix"
    want "$group" || continue
    got=$(grep -c -E "^(PASS|FAIL) ${prefix}" "$H_RESULTS")
    total=$((total + n))
    [ "$got" = "$n" ] || count_fail "$group" "group $group produced $got result lines for /${prefix}/, expected $n"
  done <"$manifest"
  dups=$(grep -E '^(PASS|FAIL) ' "$H_RESULTS" | awk '{print $2}' | sort | uniq -d | tr '\n' ' ')
  [ -z "$dups" ] || count_fail DUPLICATE "case IDs reported more than once: $dups"
  unknown=$(grep -E '^(PASS|FAIL) ' "$H_RESULTS" | awk '{print $2}' | grep -v -E "^(${prefixes}|COUNT-|SETUP-|VAL-RUNNER)" | tr '\n' ' ')
  [ -z "$unknown" ] || count_fail UNKNOWN "result IDs outside every pinned group: $unknown"
  if want validators; then
    vline=$(grep -E '^VALIDATORS pass=[0-9]+ fail=[0-9]+$' "$H_WORK/validators.out" 2>/dev/null | tail -n 1)
    if [ -z "$vline" ]; then
      count_fail VALIDATORS "validators_test.py did not reach its summary line (early exit)"
    else
      vp=${vline#VALIDATORS pass=} vf=${vp#* fail=} vp=${vp%% *}
      got=$(grep -c -E '^(PASS|FAIL) V-' "$H_RESULTS")
      [ "$((vp + vf))" = "$got" ] || count_fail VALIDATORS "summary says $((vp + vf)) cases, $got result lines were collected"
    fi
  fi
  printf 'COUNTS expected=%s observed=%s\n' "$total" "$(grep -c -E "^(PASS|FAIL) (${prefixes})" "$H_RESULTS")"
}
[ "$setup_ok" = true ] && count_check

PASS=$(grep -c '^PASS ' "$H_RESULTS")
FAIL=$(grep -c '^FAIL ' "$H_RESULTS")
printf 'elapsed: %ss\n' "$(($(date +%s) - START))"
remove_tree() { # only ever a path this run created with mktemp
  case "$1" in
    "$H_WORK" | "$H_WORK"/*) case "$H_WORK" in */sc-p13-tests.*) chmod -R u+w -- "$1" 2>/dev/null; rm -rf -- "$1" ;; esac ;;
  esac
}
if [ "$FAIL" -gt 0 ]; then
  printf 'failed cases:\n'
  grep '^FAIL ' "$H_RESULTS" | sed 's/^/  /'
  if [ "$KEEP" != true ]; then
    # The clones are large and re-creatable; case directories, outputs and results stay.
    remove_tree "$H_WORK/clone"
    remove_tree "$H_WORK/clone-check"
    remove_tree "$H_WORK/clone-tree"
    printf 'work dir kept for inspection (clones removed; rerun with --keep to keep them): %s\n' "$H_WORK"
  else
    printf 'work dir kept (--keep): %s\n' "$H_WORK"
  fi
  printf 'reproduce one group: bash tests/scripts/run.sh --group safe --keep --only <group>\n'
elif [ "$KEEP" = true ]; then
  printf 'work dir kept (--keep): %s\n' "$H_WORK"
else
  remove_tree "$H_WORK"
fi
[ -z "$ONLY" ] || printf 'SUBSET only=%s (not the safe-group result)\n' "$ONLY"
printf 'TOTAL pass=%s fail=%s\n' "$PASS" "$FAIL"
[ "$FAIL" -eq 0 ]
