"""Scan this Phase 14 session's subagent transcripts for Write tool payloads that target
the four deliverables; report metadata only; save exact CR3-hash matches as candidates.

Usage: python3 -I recover_writes.py <subagents_dir> <out_dir>
"""
import hashlib
import json
import os
import sys

TARGETS = {
    "deployment-record-template.md": "f0d002fd267a27eb965680cf014ddac6d00ca06b6ee51ca6e99e367a84f07fae",
    "local-rehearsal.md": "edf88abccafca4ce22be137e6c64cd21addc3cafceae433197647a4a6aa9e691",
    "vector-binding-publication-design.md": "813ea5d1dc4d6c4b74a4047869d7bf64f645449dc3aa586e4acef54e32b2f893",
    "phase-14-local-report.md": "f9a4742a46c653949c269f473b25b4cde37cdc0044e8c945ca1eb76702784842",
}
PREFIX = "/home/namkhanh/ScholarChain-phase14/reports/deployments/phase-14/"


def tool_uses(obj):
    msg = obj.get("message") if isinstance(obj, dict) else None
    content = msg.get("content") if isinstance(msg, dict) else None
    if not isinstance(content, list):
        return
    for block in content:
        if isinstance(block, dict) and block.get("type") == "tool_use":
            yield block


def main(src, out):
    os.makedirs(out, exist_ok=True)
    rows = []
    for name in sorted(os.listdir(src)):
        if not name.endswith(".jsonl"):
            continue
        path = os.path.join(src, name)
        with open(path, encoding="utf-8") as fh:
            for lineno, line in enumerate(fh, 1):
                try:
                    obj = json.loads(line)
                except ValueError:
                    continue
                ts = obj.get("timestamp", "") if isinstance(obj, dict) else ""
                for tu in tool_uses(obj):
                    if tu.get("name") != "Write":
                        continue
                    inp = tu.get("input") or {}
                    fp = inp.get("file_path", "")
                    if not fp.startswith(PREFIX):
                        continue
                    base = fp[len(PREFIX):]
                    if base not in TARGETS:
                        continue
                    data = inp.get("content", "").encode("utf-8")
                    h = hashlib.sha256(data).hexdigest()
                    match = h == TARGETS[base]
                    rows.append((name, lineno, ts, tu.get("id", ""), base, len(data), h, match))
                    if match:
                        dest = os.path.join(out, base)
                        if os.path.exists(dest):
                            with open(dest, "rb") as ex:
                                if ex.read() != data:
                                    print("CONFLICTING MATCH for", base, file=sys.stderr)
                        else:
                            with open(dest, "wb") as w:
                                w.write(data)
    for r in rows:
        print("\t".join(str(x) for x in r))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
