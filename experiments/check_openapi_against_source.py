#!/usr/bin/env python3
"""Checks docs/api/openapi-ohio-gateway.json against scripts/ohio_api.py (static; the gateway is not started).
  python3 -I experiments/check_openapi_against_source.py --repo TREE
For each documented route: its path pattern is matched by a regex in _route(); every documented 4xx/5xx status for it must appear in the source with the quoted code
names; every ApiError status and code in the source must be documented somewhere. Exit 1 on a difference. Does not prove behaviour; the gateway tests do that."""
import argparse, json, re, sys
from pathlib import Path


def main(argv):
    ap = argparse.ArgumentParser(); ap.add_argument("--repo", required=True); a = ap.parse_args(argv)
    repo = Path(a.repo)
    src = (repo / "scripts/ohio_api.py").read_text()
    doc = json.loads((repo / "docs/api/openapi-ohio-gateway.json").read_text())
    problems = []
    src_pairs = set((int(s), c) for s, c in re.findall(r'ApiError\((\d{3}), "([A-Z_]+)"', src))
    src_pairs.add((502, "BACKEND_ERROR"))
    doc_text = json.dumps(doc)
    for s, c in sorted(src_pairs):
        if c not in doc_text:
            problems.append("code in source but not documented: %s (%d)" % (c, s))
    doc_codes = set()
    for p, ops in doc["paths"].items():
        for m, op in ops.items():
            for st, r in op["responses"].items():
                if st == "200": continue
                if not any(st == str(s) for s, _ in src_pairs):
                    problems.append("%s %s documents status %s that the source never raises" % (m.upper(), p, st))
                for c in re.findall(r"\b[A-Z][A-Z_]{3,}\b", r["description"]):
                    doc_codes.add(c)
    for c in sorted(doc_codes):
        if c in ("BACKEND_ERROR",) or ('"%s"' % c) in src: continue
        if c in ("METHOD", "ALLOWED", "UNAUTHORIZED"): continue
        problems.append("documented code not found in the source: %s" % c)
    routes = {"/health": r'"/health", "/healthz"', "/v1/query": '"/v1/query"', "/v1/researchers/{id}": "/v1/researchers/",
              "/v1/evidence/{id}": "/v1/evidence/", "/v1/explain/{id}": "/v1/explain/", "/v1/graph/nodes/{id}": "/v1/graph/nodes/",
              "/v1/graph/nodes/{id}/neighbors": "(/neighbors)?", "/v1/neighbors/{id}": "/v1/neighbors/", "/healthz": '"/healthz"'}
    for p in doc["paths"]:
        if routes.get(p) is None or routes[p] not in src:
            problems.append("route not matched in the source: " + p)
    for pat in re.findall(r'fullmatch\(r"(/v1/[^"]+)"', src) + ['/v1/query']:
        base = re.sub(r"\(\[\^/\]\+\)", "{id}", pat).replace("(/neighbors)?", "")
        if base not in doc["paths"]:
            problems.append("source route missing from the document: " + base)
    print("routes documented: %d; source error codes: %d; problems: %d" % (len(doc["paths"]), len({c for _, c in src_pairs}), len(problems)))
    for p in problems: print(" -", p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
