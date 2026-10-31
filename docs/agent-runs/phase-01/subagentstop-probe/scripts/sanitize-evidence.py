#!/usr/bin/env python3
"""Build an allowlisted summary. Nothing outside these fields is copied."""
import json
import pathlib
import sys

LABEL = ("LIVE SubagentStop probe in a disposable environment. "
         "NOT an sbt check. NOT proof of the complete project wiring.")
BLOCK_HEADLINE = "BLOCKED by verify-tests-ran:"
BLOCK_LINES = {
    "BLOCKED by verify-tests-ran: stopping with source changes and no test marker",
    "Why: 1 changed source path(s), first: src/main/scala/Probe.scala",
    "Who may do it: the agent that changed source runs sbt check, which writes the marker through markTestRun",
}
HOOK_FIELDS = ("subtype", "hook_name", "hook_event", "exit_code", "outcome")
INIT_FIELDS = ("cwd", "model", "permissionMode", "apiKeySource", "tools")
RESULT_FIELDS = ("subtype", "is_error", "num_turns", "duration_ms", "total_cost_usd")


def records(path):
    if not path.exists():
        return
    for line in path.read_text(errors="replace").splitlines():
        try:
            item = json.loads(line)
            if isinstance(item, dict):
                yield item
        except json.JSONDecodeError:
            continue


evidence = pathlib.Path(sys.argv[1])
summary = {"label": LABEL, "cost_field_note": "client estimate, not a billing record",
           "init": None, "hook_events": [], "result": None}

for item in records(evidence / "stream.jsonl"):
    kind, subtype = item.get("type"), str(item.get("subtype", ""))
    if kind == "system" and subtype == "init":
        summary["init"] = {k: item.get(k) for k in INIT_FIELDS}
        summary["init"]["mcp_servers"] = [
            {"name": s.get("name"), "status": s.get("status")}
            for s in item.get("mcp_servers", []) if isinstance(s, dict)
        ]
    elif kind == "system" and subtype.startswith("hook_"):
        output = "\n".join(str(item.get(k, "")) for k in ("stderr", "output"))
        lines = [line for line in output.splitlines() if line.strip()]
        summary["hook_events"].append({
            **{k: item.get(k) for k in HOOK_FIELDS},
            "allowlisted_stderr": sorted({l for l in lines if l in BLOCK_LINES}),
            "withheld_line_count": sum(l not in BLOCK_LINES for l in lines),
        })
    elif kind == "result":
        summary["result"] = {k: item.get(k) for k in RESULT_FIELDS}

summary["observer_events"] = list(records(evidence / "events.jsonl"))

session_ids = {e.get("session_id") for e in summary["observer_events"] if e.get("session_id")}
counts = []
for session_id in sorted(session_ids):
    pattern = f"*/{session_id}/subagents/*.jsonl"
    for path in (pathlib.Path.home() / ".claude" / "projects").glob(pattern):
        text = path.read_text(errors="replace")
        counts.append({"file": path.name, "block_headline_count": text.count(BLOCK_HEADLINE)})
summary["subagent_transcript_counts"] = counts

output = evidence / "shareable-summary.json"
output.write_text(json.dumps(summary, indent=2, sort_keys=True) + "\n")
print(f"Sanitized summary written, review before sharing: {output}")
