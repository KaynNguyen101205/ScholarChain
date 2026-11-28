#!/usr/bin/env python3
"""Writes a source manifest (sha256, path, where it lives) for an evidence index.
  python3 -I experiments/make_source_manifest.py --clone TREE_OF_FILE_1 --merged TREE_WITH_ALL_PATCHES --out NEWFILE PATH [PATH ...]
A path is looked up in the first tree, then in the merged tree (reported as 'patch file 2 or 3'); a missing path is written as MISSING and the exit status is 1.
Absolute paths outside both trees are hashed and reported as 'outside the repository'. Refuses to overwrite."""
import argparse, hashlib, sys
from pathlib import Path


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument("--clone", required=True); ap.add_argument("--merged", required=True); ap.add_argument("--out", required=True)
    ap.add_argument("paths", nargs="+")
    a = ap.parse_args(argv)
    if Path(a.out).exists():
        print("refusing to overwrite", a.out, file=sys.stderr); return 2
    lines, missing = [], 0
    for p in a.paths:
        if p.startswith("/"):
            f, where = Path(p), "outside the repository"
        elif (Path(a.clone) / p).is_file():
            f, where = Path(a.clone) / p, "this tree"
        elif (Path(a.merged) / p).is_file():
            f, where = Path(a.merged) / p, "patch file 2 or 3 (present after the patches are applied in order)"
        else:
            lines.append("MISSING  %s" % p); missing += 1; continue
        if not f.is_file():
            lines.append("MISSING  %s" % p); missing += 1; continue
        lines.append("%s  %s  [%s]" % (hashlib.sha256(f.read_bytes()).hexdigest(), p, where))
    Path(a.out).write_text("\n".join(lines) + "\n")
    print(len(lines), "entries,", missing, "missing")
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
