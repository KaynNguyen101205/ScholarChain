#!/usr/bin/env bash
# LIVE SubagentStop probe in a disposable environment. NOT an sbt check.
# One-shot. A person decides the verdict from the evidence.
set -uo pipefail
umask 077

LABEL='LIVE SubagentStop probe in a disposable environment. NOT an sbt check. NOT proof of the complete project wiring.'
BASE=/tmp/claude-1000/-home-namkhanh-ScholarChain/e1576ffc-73c2-49fd-8276-4b514b1134e7/scratchpad
SRC=$BASE/probe-src
P=$BASE/subagentstop-probe
R=$P/repo
E=$P/evidence
PROMPT='Use the Agent tool once with subagent_type probe-sub. After it returns, reply with its result and stop.'

fail() {
  printf 'RUN NOT STARTED: %s\n' "$1" >&2
  exit 1
}

printf '%s\n' "$LABEL"
[ -f "$P/SETUP-PASSED" ] || fail "setup did not pass"
[ ! -e "$E/stream.jsonl" ] || fail "this one-shot probe has already run"
[ ! -e "$R/.claude/.last-test-run" ] || fail "a test marker exists"

for name in ANTHROPIC_API_KEY ANTHROPIC_AUTH_TOKEN CLAUDE_CODE_USE_BEDROCK CLAUDE_CODE_USE_VERTEX; do
  [ -z "${!name+x}" ] || fail "$name is set; the approved mode is the claude.ai login"
done

claude auth status --json | python3 -I -c '
import json, sys
d = json.load(sys.stdin)
ok = (d.get("loggedIn") is True and d.get("authMethod") == "claude.ai"
      and d.get("apiProvider") == "firstParty" and d.get("apiKeySource") is None
      and d.get("subscriptionType") == "pro")
print("auth mode matches approval: yes" if ok else "auth mode matches approval: NO")
sys.exit(0 if ok else 1)
' || fail "auth mode differs from the approved mode"

cd "$R" || fail "cannot enter disposable repo"

env -u CLAUDECODE -u CLAUDE_CODE_CHILD_SESSION -u CLAUDE_CODE_ENTRYPOINT \
  -u CLAUDE_CODE_EXECPATH -u CLAUDE_CODE_MESSAGING_SOCKET -u CLAUDE_CODE_MESSAGING_TOKEN \
  -u CLAUDE_CODE_SESSION_ATTENDED -u CLAUDE_CODE_SESSION_ID -u CLAUDE_EFFORT -u CLAUDE_PID \
  -u CLAUDE_PROJECT_DIR \
  CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1 DISABLE_AUTOUPDATER=1 \
  ENABLE_CLAUDEAI_MCP_SERVERS=false \
  timeout --signal=TERM --kill-after=15 240 claude -p "$PROMPT" \
  --model claude-haiku-5-5 --permission-mode default --setting-sources project \
  --strict-mcp-config --tools Agent,Read --allowedTools Agent \
  --agents "$P/probe-agents.json" --max-turns 6 --max-budget-usd 0.50 \
  --output-format stream-json --verbose --include-hook-events \
  --debug-file "$E/debug.log" \
  >"$E/stream.jsonl" 2>"$E/stderr.log"
rc=$?
printf 'claude exit: %s\n' "$rc"
[ "$rc" -ne 124 ] && [ "$rc" -ne 137 ] || echo 'TIMEOUT: evidence is at most INCONCLUSIVE'

bash "$SRC/snapshot-scholarchain.sh" "$E/scholarchain-after.txt"
if cmp -s "$E/scholarchain-before.txt" "$E/scholarchain-after.txt"; then
  echo 'ScholarChain fingerprint unchanged: yes'
else
  echo 'ScholarChain fingerprint unchanged: NO'
fi
if [ -e "$R/.claude/.last-test-run" ]; then echo 'probe marker: PRESENT'; else echo 'probe marker: absent'; fi

python3 -I "$SRC/sanitize-evidence.py" "$E"
printf 'Evidence directory, kept: %s\n' "$E"
