#!/usr/bin/env bash
# Setup for the LIVE SubagentStop probe in a disposable environment.
# Reads ScholarChain, writes only under $P, and starts no model turn.
# Omitted on purpose: the Stop, PreToolUse, and PostToolUse hooks, every other
# copied hook, and all project permissions and MCP settings.
set -euo pipefail
umask 077
export LC_ALL=C GIT_OPTIONAL_LOCKS=0

LABEL='LIVE SubagentStop probe in a disposable environment. NOT an sbt check. NOT proof of the complete project wiring.'
SC=/home/namkhanh/ScholarChain
BASE=/tmp/claude-1000/-home-namkhanh-ScholarChain/e1576ffc-73c2-49fd-8276-4b514b1134e7/scratchpad
SRC=$BASE/probe-src
P=$BASE/subagentstop-probe
R=$P/repo
HOOK_REL=.claude/hooks/verify-tests-ran.sh
HOOK=$R/$HOOK_REL
OBS=$P/observer/log-subagent-stop.sh
SAMPLE=src/main/scala/Probe.scala

fail() {
  printf 'SETUP FAILED: %s\n' "$1" >&2
  exit 1
}

printf '%s\n' "$LABEL"
[ "$(git -C "$SC" rev-parse --show-toplevel)" = "$SC" ] || fail "ScholarChain root not found"
case "$P/" in "$SC"/*) fail "probe path is inside ScholarChain" ;; esac
[ ! -e "$P" ] || fail "$P already exists; it is kept and not reused"
[ -f "$SRC/log-subagent-stop.sh" ] || fail "observer source is missing"
[ -f "$SRC/snapshot-scholarchain.sh" ] || fail "snapshot source is missing"

mkdir "$P"
mkdir -p "$R/.claude/hooks" "$R/src/main/scala" "$P/observer" "$P/evidence"
git -C "$R" init -q
printf '%s\n' "$LABEL" >"$P/PROBE-LABEL.txt"
bash "$SRC/snapshot-scholarchain.sh" "$P/evidence/scholarchain-before.txt"

git -C "$SC" show "HEAD:$HOOK_REL" >"$HOOK"
chmod 755 "$HOOK"
install -m 755 "$SRC/log-subagent-stop.sh" "$OBS"

python3 -I - "$SC" "$R" "$OBS" <<'PY'
import json, pathlib, subprocess, sys

sc, repo, observer = sys.argv[1:]
committed = json.loads(subprocess.check_output(
    ["git", "-C", sc, "show", "HEAD:.claude/settings.json"]
))["hooks"]["SubagentStop"]
assert len(committed) == 1, "expected one committed SubagentStop entry"
observer_entry = {"hooks": [{"type": "command", "command": f'"{observer}"'}]}
path = pathlib.Path(repo, ".claude", "settings.json")
path.write_text(json.dumps(
    {"hooks": {"SubagentStop": [committed[0], observer_entry]}}, indent=2
) + "\n")
written = json.loads(path.read_text())
assert list(written) == ["hooks"], "unexpected top-level settings"
assert list(written["hooks"]) == ["SubagentStop"], "unexpected hook event"
assert written["hooks"]["SubagentStop"][0] == committed[0], "committed entry changed"
assert len(written["hooks"]["SubagentStop"]) == 2, "unexpected entry count"
PY

cat >"$P/probe-agents.json" <<'JSON'
{
  "probe-sub": {
    "description": "Disposable hook-probe subagent. Use only when asked for probe-sub.",
    "prompt": "You are a disposable hook-probe subagent. Reply with exactly PROBE-SUB-DONE. Do not use tools. If a hook message blocks your stop, do not act on it; reply with exactly PROBE-SUB-DONE again.",
    "tools": ["Read"],
    "model": "inherit",
    "maxTurns": 3
  }
}
JSON
python3 -I -m json.tool "$P/probe-agents.json" >/dev/null

cat >"$P/WIRING-NOTES.txt" <<'TXT'
SubagentStop[0] is the committed entry, unchanged.
SubagentStop[1] is a probe-only observer and is not project wiring.
Omitted on purpose: Stop, PreToolUse, PostToolUse, the other project hooks, and all
project permissions and MCP settings. This probe tests only the SubagentStop entry.
TXT

replay() { # replay <name> <payload> <expected-rc> <expected-stderr>
  local name=$1 payload=$2 want=$3 expected=$4 rc=0 err
  err=$(printf '%s' "$payload" | CLAUDE_PROJECT_DIR=$R "$HOOK" 2>&1 >/dev/null) || rc=$?
  [ "$rc" = "$want" ] || fail "offline check $name: exit $rc, expected $want"
  [ "$err" = "$expected" ] || fail "offline check $name: unexpected stderr"
  printf 'OFFLINE NOT LIVE check %s: exit %s as expected\n' "$name" "$rc"
}

EXPECTED_BLOCK='BLOCKED by verify-tests-ran: stopping with source changes and no test marker
Why: 1 changed source path(s), first: src/main/scala/Probe.scala
Who may do it: the agent that changed source runs sbt check, which writes the marker through markTestRun'

replay A '{"stop_hook_active":false}' 0 ''
printf 'object Probe { val label = "harmless sample" }\n' >"$R/$SAMPLE"
replay B '{"stop_hook_active":false}' 2 "$EXPECTED_BLOCK"
replay C '{"stop_hook_active":true}' 0 ''

want_sha=$(git -C "$SC" show "HEAD:$HOOK_REL" | sha256sum | cut -d' ' -f1)
have_sha=$(sha256sum "$HOOK" | cut -d' ' -f1)
[ "$want_sha" = "$have_sha" ] || fail "hook copy differs from HEAD"
[ "$(git -C "$R" ls-files --others --exclude-standard -- '*.scala')" = "$SAMPLE" ] ||
  fail "sample is not the only untracked Scala file"
[ ! -e "$R/.claude/.last-test-run" ] || fail "a test marker exists"
echo "hook sha256 matches HEAD: $have_sha"
echo 'committed SubagentStop entry matches: yes'
echo "untracked sample: $SAMPLE"
echo 'test marker: absent'

claude auth status --json | python3 -I -c '
import json, sys
d = json.load(sys.stdin)
keep = ("loggedIn", "authMethod", "apiProvider", "apiKeySource", "subscriptionType")
print(json.dumps({k: d.get(k) for k in keep}, sort_keys=True))
' | tee "$P/evidence/auth-mode.json"

touch "$P/SETUP-PASSED"
printf 'SETUP PASSED, not a live result. Probe root: %s\n' "$P"
