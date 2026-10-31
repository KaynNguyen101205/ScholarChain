import json
import sys
from pathlib import Path

data = json.load(sys.stdin)
record = {
    "event": data.get("hook_event_name"),
    "tool": data.get("tool_name"),
    "agent_id_present": "agent_id" in data,
    "agent_id_nonempty": bool(data.get("agent_id")),
    "agent_type_present": "agent_type" in data,
    "agent_type": data.get("agent_type"),
}
with Path(__file__).with_name("observer.jsonl").open("a") as output:
    output.write(json.dumps(record) + "\n")
