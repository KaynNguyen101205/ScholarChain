#!/usr/bin/env python3
"""Verify the retained dataset samples against the SHA-256 values recorded in their own metadata.

Read-only: no network, no writes. Exit 0 when every check matches, 1 otherwise. Run from the repository root:
    python3 -I datasets/scripts/verify_retained_samples.py
Prints one line per check: OK or MISMATCH, the file, the recorded and the computed digest.
Covers the DBLP real sample, the ORCID CSV lookup, the Crossref DOI cohort (provenance file and every listed part)
and the two API pilot samples. Bulk dumps are not retained in this repository and are therefore not checked here.
"""
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
S = ROOT / "datasets" / "samples"


def sha(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def load(rel):
    return json.loads((S / rel).read_text(encoding="utf-8"))


def checks():
    d = load("dblp-real/dblp-real-sample.meta.json")
    yield "dblp-real sample", ROOT / d["sample"]["path"], d["sample"]["sha256"]
    d = load("orcid-csv/orcid-csv-lookup.meta.json")
    yield "orcid-csv lookup", S / "orcid-csv/orcid-csv-lookup.csv", d["response"]["raw_body_sha256"]
    d = load("crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.meta.json")
    pf = d["provenance_file"]
    yield "crossref cohort provenance", ROOT / pf["path"], pf["sha256"]
    for p in d.get("parts", []):
        if isinstance(p, dict) and "path" in p and "sha256" in p:
            yield "crossref cohort part", ROOT / p["path"], p["sha256"]
    for src in ("openalex", "crossref"):
        d = load("api-pilot/%s/%s-works.minimized.meta.json" % (src, src))
        yield "api-pilot %s sample" % src, ROOT / d["sample"]["path"], d["sample"]["sha256"]


def main():
    bad = 0
    n = 0
    for name, path, want in checks():
        n += 1
        got = sha(path) if path.is_file() else "MISSING"
        ok = got == want
        bad += 0 if ok else 1
        print("%s  %s  %s  recorded=%s  computed=%s" % ("OK      " if ok else "MISMATCH", name, path.relative_to(ROOT), want[:16], got[:16]))
    print("checked %d, mismatches %d" % (n, bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
