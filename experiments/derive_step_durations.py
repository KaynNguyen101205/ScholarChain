#!/usr/bin/env python3
"""Derives the EMR step durations of finished runs from their saved `steps.json` (the `aws emr list-steps` output kept in each evidence folder).
  python3 -I experiments/derive_step_durations.py EVIDENCE_DIR [EVIDENCE_DIR ...]
Prints a Markdown table. Reads only; every number is end minus start of the step's own recorded timeline."""
import json
import sys
from datetime import datetime
from pathlib import Path


def rows(d):
    s = json.loads((Path(d) / "steps.json").read_text())
    items = s.get("Steps", s) if isinstance(s, dict) else s
    out = []
    for st in items:
        t = st["Status"]["Timeline"]
        a, b = datetime.fromisoformat(t["StartDateTime"]), datetime.fromisoformat(t["EndDateTime"])
        out.append((a, st["Name"], st["Status"]["State"], round((b - a).total_seconds())))
    return [(n, s, sec) for _, n, s, sec in sorted(out)]


def main(argv):
    if not argv:
        print(__doc__)
        return 2
    print("| Evidence folder | Step | State | Seconds |\n|---|---|---|---|")
    for d in argv:
        for n, s, sec in rows(d):
            print("| %s | %s | %s | %d |" % (Path(d).name, n, s, sec))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
