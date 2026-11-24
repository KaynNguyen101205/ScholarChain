#!/usr/bin/env python3
"""Read-only diagnostic: replays GraphAlgorithms.coreness's peeling loop (one window) on the G4 kept
edges hand-derived from the raw inputs; prints rounds needed and max coreness. Writes nothing."""
import collections, glob, json, sys
j09, j11, ws, we = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
def rows(p):
    for f in sorted(glob.glob(p)):
        for l in open(f, encoding="utf-8"):
            if l.strip(): yield json.loads(l)
year = {r["workId"]: r["year"] for r in rows(j09 + "/works/year=*/part-*")}
ment = {r["mentionId"]: r["workId"] for r in rows(j09 + "/authorships/year=*/part-*")}
mp = {}
for r in rows(j11 + "/ResearcherResolutionJob/output/authorships/part-*"):
    s = r["provenance"]["sources"]
    if s and s[0]["sourceType"] == "DBLP" and r["mentionId"] in ment and r["resolution"] == "ACCEPTED":
        mp[r["mentionId"]] = r["researcherId"]
byw = collections.defaultdict(set)
for m, w in ment.items():
    if m in mp and ws <= year[w] <= we: byw[w].add(mp[m])
nodes = set().union(*byw.values()) if byw else set()
adj = collections.defaultdict(set)
for rs in byw.values():
    for a in rs:
        for b in rs:
            if a != b: adj[a].add(b)
print("nodes", len(nodes), "edges", sum(len(v) for v in adj.values()) // 2,
      "maxResolvedTeam", max((len(v) for v in byw.values()), default=0))
core = {}; k = 0; rnd = 0
while len(core) < len(nodes):
    rnd += 1
    rem = nodes - set(core)
    peel = {v for v in rem if len(adj[v] & rem) <= k}
    for v in peel: core[v] = k
    if not peel: k += 1
print("roundsNeeded", rnd, "maxCoreness", max(core.values(), default=None))
