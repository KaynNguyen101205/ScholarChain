#!/usr/bin/env python3
"""Verifies, location by location, the secret-scanner hits that the V1 self-check reported (K01 current files, K02 history).
  python3 -I experiments/verify_scanner_hits.py --repo TREE --v1-stdout FILE --out NEWFILE
For each reported location it reads the real line in the tree (K01) or in the named commit (K02) and classifies the matched text:
  EXAMPLE   the AWS documentation example access key id AKIAIOSFODNN7EXAMPLE
  SYNTHETIC a key-shaped value that is visibly made up (AKIAABC..., ASIAIOS...)
  PEM-HEADER-ONLY a private-key header line with no key body in the next two lines
  UNCLASSIFIED anything else: this needs a person; the script never calls it harmless
It does not disable or change the scanner. Key-shaped values are printed with most characters hidden. Refuses to overwrite."""
import argparse, re, subprocess, sys
from pathlib import Path

KEY = re.compile(r"\b(AKIA|ASIA)[0-9A-Z]{16}\b")
PEM = re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----")
B64 = re.compile(r"^[A-Za-z0-9+/=]{40,}$")


def git(repo, *a):
    return subprocess.run(["git", "-C", repo] + list(a), capture_output=True, text=True).stdout


def hide(s):
    return KEY.sub(lambda m: m.group(0)[:7] + "*" * 13, s)


def classify(lines, idx):
    line = lines[idx]
    kinds = set()
    for m in KEY.finditer(line):
        tok = m.group(0)
        if tok == "AKIAIOSFODNN7EXAMPLE":
            kinds.add("EXAMPLE")
        elif tok.startswith(("AKIAABC", "ASIAIOS")):
            kinds.add("SYNTHETIC")
        else:
            kinds.add("UNCLASSIFIED")
    if PEM.search(line):
        body = [x.strip() for x in lines[idx + 1: idx + 3]]
        kinds.add("UNCLASSIFIED" if any(B64.match(b) for b in body) else "PEM-HEADER-ONLY")
    return sorted(kinds) or ["NO-MATCH-ON-THIS-LINE"]


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", required=True); ap.add_argument("--v1-stdout", required=True); ap.add_argument("--out", required=True)
    a = ap.parse_args(argv)
    if Path(a.out).exists():
        print("refusing to overwrite", a.out, file=sys.stderr); return 2
    text = Path(a.v1_stdout).read_text(errors="replace")
    rows, sec = [], None
    for l in text.splitlines():
        m = re.match(r"\[(?:FAIL|ok  |warn|info)\] (K0[12])\b", l)
        if m: sec = m.group(1); continue
        if re.match(r"\[(?:FAIL|ok  |warn|info)\] ", l): sec = None; continue
        if sec == "K01":
            m = re.match(r"\s+- (.+?):(\d+): (.+)$", l)
            if m: rows.append(("K01", m.group(1), int(m.group(2)), None, m.group(3)))
        elif sec == "K02":
            m = re.match(r"\s+- commit ([0-9a-f]+), (.+?): (.+)$", l)
            if m: rows.append(("K02", m.group(2), None, m.group(1), m.group(3)))
    out = ["# Secret-scanner hits, verified location by location\n",
           "Input: the K01 and K02 lists of the V1 self-check output. Each location below was read in the tree (K01) or in the named commit (K02). The scanner is unchanged.\n",
           "| Check | Location | Reported as | Found on that line | Class |", "|---|---|---|---|---|"]
    unclassified = 0; counts = {}
    for chk, path, ln, commit, kind in rows:
        if chk == "K01":
            blob = Path(a.repo, path).read_text(errors="replace").splitlines() if Path(a.repo, path).is_file() else []
            idxs = [ln - 1] if ln and ln - 1 < len(blob) else []
        else:
            blob = git(a.repo, "show", "%s:%s" % (commit, path)).splitlines()
            idxs = [i for i, x in enumerate(blob) if KEY.search(x) or PEM.search(x)]
        if not idxs:
            cls, shown = ["LOCATION-NOT-FOUND"], ""
        else:
            cls = sorted({c for i in idxs for c in classify(blob, i)})
            shown = hide(blob[idxs[0]].strip())[:90].replace("|", "\\|")
        if any(c in ("UNCLASSIFIED", "LOCATION-NOT-FOUND", "NO-MATCH-ON-THIS-LINE") for c in cls): unclassified += 1
        for c in cls: counts[c] = counts.get(c, 0) + 1
        loc = "%s:%s" % (path, ln) if ln else "%s @ %s" % (path, commit)
        out.append("| %s | `%s` | %s | `%s` | %s |" % (chk, loc, kind, shown, ", ".join(cls)))
    out.append("\nTotal locations: %d. Classes: %s. Locations needing a person: **%d**." % (len(rows), counts, unclassified))
    Path(a.out).write_text("\n".join(out) + "\n")
    print("rows", len(rows), "classes", counts, "needs-a-person", unclassified)
    return 0 if unclassified == 0 else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
