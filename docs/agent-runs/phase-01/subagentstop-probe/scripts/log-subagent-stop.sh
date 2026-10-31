#!/usr/bin/env bash
# Observer for the LIVE SubagentStop probe in a disposable environment.
# Records allowlisted fields only. Never opens a transcript, never blocks.
set -uo pipefail
umask 077
exec 2>/dev/null
trap 'exit 0' EXIT

log="$(dirname "$0")/../evidence/events.jsonl"

FILTER='
import datetime, json, os, sys
KEEP = ("hook_event_name", "stop_hook_active", "agent_id", "agent_type", "session_id", "cwd")
def safe(v):
    return v[:200] if isinstance(v, str) else v if isinstance(v, bool) else None
rec = {"observed_at_utc": datetime.datetime.now(datetime.timezone.utc).isoformat(), "claude_project_dir": safe(os.environ.get("CLAUDE_PROJECT_DIR"))}
try:
    d = json.load(sys.stdin)
    rec.update({k: safe(d.get(k)) for k in KEEP})
except Exception:
    rec["observer_error"] = "payload was not a JSON object"
print(json.dumps(rec, sort_keys=True))
'

python3 -I -c "$FILTER" >>"$log"
