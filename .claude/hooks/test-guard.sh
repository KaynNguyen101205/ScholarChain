#!/usr/bin/env bash
# test-guard.sh: SIMULATED regression run of guard-dangerous.sh. Not a wired hook.
# It sends each stored case in fixtures/guard-cases.tsv to the guard on stdin and
# compares the exit code, plus the block reason when a case names one. A case that
# does not name the identity rule also fails if that rule fired, so an identity block
# can never pass as proof of another rule.
# Cases are data: nothing in the fixture is ever executed.
# A case with no process cwd runs from the project root, /, and /tmp, so any
# dependence on the hook process cwd shows up as a mismatch. This script writes no files.
set -uo pipefail

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
export CLAUDE_PROJECT_DIR=$ROOT
GUARD=$ROOT/.claude/hooks/guard-dangerous.sh
IDENTITY_RULE='caller identity'
PAYLOAD='
import json, sys
tool, agent, value, cwd, root = sys.argv[1:6]
if tool == "raw":
    sys.stdout.write(value.replace("@ROOT@", root))
    sys.exit()
def at(v):
    return root + "/" + v[1:] if v.startswith("@") else v
key = {"Bash": "command", "NotebookEdit": "notebook_path", "Grep": "path", "Glob": "path"}.get(tool, "file_path")
d = {"tool_name": tool, "tool_input": {key: at(value)}}
if agent == "=id-only":
    d["agent_id"] = "simulated-agent-id"
elif agent.startswith("=type-only:"):
    d["agent_type"] = agent.split(":", 1)[1]
elif agent != "-":
    d["agent_type"] = agent
    d["agent_id"] = "simulated-agent-id"
if cwd != "-":
    d["cwd"] = {"=empty": "", "=null": None, "=number": 5, "=list": ["/"]}.get(cwd, at(cwd))
sys.stdout.write(json.dumps(d))
'

run_case() { # run_case <tool> <agent> <value> <payload cwd> <process cwd> <project dir>; prints guard stderr
  (
    case "$6" in
      =unset) unset CLAUDE_PROJECT_DIR ;;
      =empty) export CLAUDE_PROJECT_DIR= ;;
      =relative) export CLAUDE_PROJECT_DIR=relative/project ;;
      =root) export CLAUDE_PROJECT_DIR=/ ;;
      =missing) export CLAUDE_PROJECT_DIR=$ROOT/.claude/no-such-project-dir ;;
    esac
    cd "$5" || exit 99
    python3 -I -c "$PAYLOAD" "$1" "$2" "$3" "$4" "$ROOT" | "$GUARD" 2>&1 >/dev/null
    exit "${PIPESTATUS[1]}"
  )
}

pass=0 fail=0 cases=0
while IFS=$'\t' read -r expect tool agents value pcwd proc proj reason; do
  case "$expect" in block | allow) ;; *) continue ;; esac
  cases=$((cases + 1))
  pcwd=${pcwd:--} proc=${proc:--} proj=${proj:--} reason=${reason:--}
  case "$proc" in
    -) dirs=("$ROOT" / /tmp) ;;
    @) dirs=("$ROOT") ;;
    *) dirs=("$proc") ;;
  esac
  IFS=, read -ra who <<<"$agents"
  for agent in "${who[@]}"; do
    for dir in "${dirs[@]}"; do
      out=$(run_case "$tool" "$agent" "$value" "$pcwd" "$dir" "$proj")
      rc=$?
      ok=
      if { [ "$expect" = block ] && [ "$rc" -eq 2 ]; } || { [ "$expect" = allow ] && [ "$rc" -eq 0 ]; }; then
        ok=1
      fi
      if [ "$reason" != - ] && [[ $out != *"$reason"* ]]; then ok=; fi
      if [[ $reason != *"$IDENTITY_RULE"* && $out == *"$IDENTITY_RULE"* ]]; then ok=; fi
      if [ -n "$ok" ]; then
        pass=$((pass + 1))
      else
        fail=$((fail + 1))
        printf 'MISMATCH expected=%s rc=%s tool=%s agent=%s value=%s cwd=%s proc=%s proj=%s reason=%s stderr=%s\n' \
          "$expect" "$rc" "$tool" "$agent" "$value" "$pcwd" "$dir" "$proj" "$reason" "$out"
      fi
    done
  done
done <"$ROOT/.claude/hooks/fixtures/guard-cases.tsv"

printf 'SIMULATED guard cases: %s fixture rows, runs pass=%s fail=%s\n' "$cases" "$pass" "$fail"
[ "$fail" -eq 0 ]
