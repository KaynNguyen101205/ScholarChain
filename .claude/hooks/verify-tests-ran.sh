#!/usr/bin/env bash
# verify-tests-ran.sh: Stop and SubagentStop gate. A best-effort freshness check,
# not proof that the exact current content passed sbt check.
# Exit 0 allows the stop. Exit 2 blocks it and shows stderr to the agent.
set -uo pipefail

block() {
  printf 'BLOCKED by verify-tests-ran: %s\nWhy: %s\nWho may do it: %s\n' "$1" "$2" "$3" >&2
  exit 2
}

on_exit() {
  local rc=$?
  if [ "$rc" -ne 0 ] && [ "$rc" -ne 2 ]; then
    printf 'BLOCKED by verify-tests-ran: stopping\nWhy: the hook failed unexpectedly (exit %s)\nWho may do it: a human must repair the hook through factory-engineer\n' "$rc" >&2
    exit 2
  fi
}
trap on_exit EXIT

command -v python3 >/dev/null 2>&1 ||
  block "stopping" "python3 is required to parse hook input and is not on PATH" "a human must restore python3"
command -v git >/dev/null 2>&1 ||
  block "stopping" "git is required to find changed source and is not on PATH" "a human must restore git"

INPUT=$(cat)
ACTIVE=$(python3 -I -c 'import json,sys; print(json.load(sys.stdin).get("stop_hook_active") is True)' <<<"$INPUT" 2>/dev/null) ||
  block "stopping" "hook input is not valid JSON" "retry; a human must inspect the payload if this repeats"
[ "$ACTIVE" = True ] && exit 0

cd "${CLAUDE_PROJECT_DIR:-$(dirname "$0")/../..}" ||
  block "stopping" "the project directory cannot be entered" "a human must check CLAUDE_PROJECT_DIR"
git status --porcelain >/dev/null 2>&1 ||
  block "stopping" "git cannot read this working tree" "a human must repair the repository"

MARKER=.claude/.last-test-run

relevant() {
  case "$1" in
    .claude/* | docs/* | CLAUDE.md | target/* | */target/*) return 1 ;;
    project/* | *.scala | *.sbt) return 0 ;;
  esac
  return 1
}

# --no-renames reports a rename as a deletion plus an addition, so both paths are compared.
CHANGED=()
while IFS= read -r -d '' p; do
  if relevant "$p"; then CHANGED+=("$p"); fi
done < <(
  git diff --name-only --no-renames -z
  git diff --cached --name-only --no-renames -z
  git ls-files --others --exclude-standard -z
)

[ "${#CHANGED[@]}" -eq 0 ] && exit 0

[ -f "$MARKER" ] ||
  block "stopping with source changes and no test marker" "${#CHANGED[@]} changed source path(s), first: ${CHANGED[0]}" "the agent that changed source runs sbt check, which writes the marker through markTestRun"

# A deleted file has no mtime and a moved file keeps its old one, so the nearest
# existing parent directory is compared as well.
STALE=()
for p in "${CHANGED[@]}"; do
  d=$(dirname "$p")
  while [ ! -d "$d" ]; do d=$(dirname "$d"); done
  if { [ -e "$p" ] && [ "$p" -nt "$MARKER" ]; } || [ "$d" -nt "$MARKER" ]; then
    STALE+=("$p")
  fi
done

[ "${#STALE[@]}" -eq 0 ] && exit 0

block "stopping with a stale test marker" "${#STALE[@]} changed path(s) are newer than $MARKER: ${STALE[*]:0:10}" "the agent that changed source runs sbt check, which refreshes the marker through markTestRun"
