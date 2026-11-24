#!/usr/bin/env python3
"""jget.py FILE PATH: prints the JSON value at a dotted PATH (list indexes are integers) as compact
JSON, or exits 1 when the path is absent. Test helper for tests/scripts (WO-P13-T1)."""

import json
import sys

sys.dont_write_bytecode = True


def main(argv):
    if len(argv) != 2:
        sys.stderr.write(__doc__)
        return 2
    with open(argv[0], encoding="utf-8") as f:
        cur = json.load(f)
    for key in [k for k in argv[1].split(".") if k]:
        if isinstance(cur, list):
            try:
                cur = cur[int(key)]
            except (ValueError, IndexError):
                return 1
        elif isinstance(cur, dict) and key in cur:
            cur = cur[key]
        else:
            return 1
    sys.stdout.write(json.dumps(cur, separators=(",", ":")) + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
