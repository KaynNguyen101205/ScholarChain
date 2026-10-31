#!/usr/bin/env bash
set -uo pipefail

REPO=$(git rev-parse --show-toplevel) || exit 1
GUARD="$REPO/.claude/hooks/guard-dangerous.sh"
STOP="$REPO/.claude/hooks/verify-tests-ran.sh"
FAIL=0

check() {
  local label=$1 want=$2
  shift 2
  "$@"
  local got=$?
  printf 'SIMULATED %s: got=%s want=%s\n' "$label" "$got" "$want"
  [ "$got" -eq "$want" ] || FAIL=$((FAIL + 1))
}

S1=$(mktemp -d /tmp/scholarchain-symlink.XXXXXX) || exit 1
mkdir -p "$S1/modules/spark"
ln -s "$S1/.env" "$S1/modules/spark/link.txt"

symlink_probe() {
  printf '{"tool_name":"%s","agent_type":"spark-engineer","tool_input":{"file_path":"%s/modules/spark/link.txt"},"cwd":"%s"}' \
    "$1" "$S1" "$S1" |
    CLAUDE_PROJECT_DIR="$S1" "$GUARD"
}

check "S1 Write via dangling secret symlink" 2 symlink_probe Write
check "S1 Read via dangling secret symlink" 2 symlink_probe Read

S2=$(mktemp -d /tmp/scholarchain-stop.XXXXXX) || exit 1
cd "$S2" || exit 1
git init -q || exit 1
mkdir .claude

commit_sample() {
  git -c user.email=simulation@example.invalid \
      -c user.name=Simulation commit -qm sample --allow-empty
}

marker() {
  sleep 1
  touch .claude/.last-test-run
  sleep 1
}

stop_probe() {
  printf '%s' "${1:-{}}" |
    CLAUDE_PROJECT_DIR="$S2" "$STOP"
}

commit_sample || exit 1
check "S2 no source change" 0 stop_probe '{}'

printf 'object A\n' > A.scala
check "S2 untracked source, no marker" 2 stop_probe '{}'
check "S2 loop guard" 0 stop_probe '{"stop_hook_active":true}'

marker
check "S2 fresh marker" 0 stop_probe '{}'

touch A.scala
check "S2 stale marker" 2 stop_probe '{}'

git add A.scala
commit_sample || exit 1
marker
printf '// change\n' >> A.scala
check "S2 unstaged change" 2 stop_probe '{}'
git add A.scala
check "S2 staged change" 2 stop_probe '{}'

commit_sample || exit 1
marker
rm A.scala
check "S2 deleted source" 2 stop_probe '{}'

git restore -- A.scala
marker
git mv A.scala B.scala
check "S2 renamed source" 2 stop_probe '{}'

check "S2 malformed input" 2 stop_probe 'not-json'

printf 'Temporary test directories retained:\n%s\n%s\n' "$S1" "$S2"
printf 'SIMULATED total failures=%s\n' "$FAIL"
[ "$FAIL" -eq 0 ]
