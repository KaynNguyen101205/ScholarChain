#!/usr/bin/env python3
"""Checks the relative Markdown links of the documents a reader is pointed to, on a tree (use the tree with all patches applied in order).
  python3 -I experiments/check_doc_links.py --repo TREE --out NEWFILE
Scope: README.md, docs/*.md, docs/evidence/**, docs/incidents/**, reports/**, experiments/**, docs/agent-runs/*.md and docs/agent-runs/phase-15..17, phase-00/recovered-*.
The historical phase records (docs/agent-runs/phase-00..14 numbered files) are NOT in scope: they are kept as written and contain path shorthand.
Links to http(s), mailto and in-page anchors are skipped. Exit 1 if a link target is missing. Refuses to overwrite."""
import argparse, re, sys
from pathlib import Path

LINK = re.compile(r"\]\(([^)\s]+)\)")


def in_scope(rel):
    if rel == "README.md" or rel.startswith(("docs/evidence/", "docs/incidents/", "reports/", "experiments/")): return True
    if rel.startswith("docs/agent-runs/"):
        parts = rel.split("/")
        if len(parts) == 3: return True
        if parts[2] in ("phase-15", "phase-16", "phase-17"): return True
        return parts[2] == "phase-00" and len(parts) > 3 and parts[3].startswith("recovered-")
    return rel.startswith("docs/") and rel.count("/") == 1


def main(argv):
    ap = argparse.ArgumentParser(); ap.add_argument("--repo", required=True); ap.add_argument("--out", required=True)
    a = ap.parse_args(argv); repo = Path(a.repo).resolve()
    if Path(a.out).exists():
        print("refusing to overwrite", a.out, file=sys.stderr); return 2
    n_files = n_links = 0; bad = []
    for f in sorted(repo.rglob("*.md")):
        rel = f.relative_to(repo).as_posix()
        if ".git/" in rel or not in_scope(rel): continue
        n_files += 1
        for m in LINK.finditer(f.read_text(errors="replace")):
            t = m.group(1)
            if t.startswith(("http://", "https://", "mailto:", "#")): continue
            t = t.split("#")[0]
            if not t: continue
            n_links += 1
            tgt = (f.parent / t).resolve()
            if not tgt.exists(): bad.append("%s -> %s" % (rel, m.group(1)))
    out = ["link check on %s" % repo.name, "documents in scope: %d, relative links checked: %d, missing targets: %d" % (n_files, n_links, len(bad))] + bad
    Path(a.out).write_text("\n".join(out) + "\n"); print("\n".join(out[:2])); [print(b) for b in bad[:40]]
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
