"""Independent pure-Python oracle for the PHASE-06-LOCAL-PREP-01 synthetic fixture.
Fixture evidence only; never real researcher evidence. No Spark, no repository code."""
import itertools, json
from fractions import Fraction as F
from collections import defaultdict, deque

WORKS = [("w1", 2020, ["A", "B", "C"]), ("w2", 2020, ["D", "E", "F"]), ("w3", 2021, ["C", "D"]),
         ("w4", 2021, ["A", "B"]), ("w5", 2021, ["D", "E_alias_1", "E_alias_2"]), ("w6", 2021, ["G"])]
MAP = {"E_alias_1": "E", "E_alias_2": "E"}
PARTITION = [{"A", "B", "C"}, {"D", "E", "F"}, {"G"}]


def analyse(lo, hi):
    teams = {}
    for w, y, ms in WORKS:
        if lo <= y <= hi:
            teams[w] = (y, sorted({MAP.get(m, m) for m in ms}))  # distinct canonical authors
    nodes = sorted({r for _, t in teams.values() for r in t})  # rule: >=1 authorship in window
    edges = defaultdict(list)
    for w, (y, t) in teams.items():
        for a, b in itertools.combinations(t, 2):  # sorted -> canonical order, no self pairs
            edges[(a, b)].append((w, y))
    E = {k: {"weight": len(v), "first": min(y for _, y in v), "last": max(y for _, y in v),
             "works": sorted(w for w, _ in v)} for k, v in sorted(edges.items())}
    adj = defaultdict(set)
    for a, b in E:
        adj[a].add(b); adj[b].add(a)
    metrics = {}
    for r in nodes:
        mine = {w: len(t) - 1 for w, (y, t) in teams.items() if r in t}
        M = max(mine.values())
        metrics[r] = {"P": len(mine), "C": len(adj[r]), "T": sum(mine.values()),
                      "A": str(F(sum(mine.values()), len(mine))), "M": M,
                      "M_works": sorted(w for w, c in mine.items() if c == M),
                      "maxTeamSize": M + 1,
                      "W": sum(E[tuple(sorted((r, o)))]["weight"] for o in adj[r])}
    seen, comps = set(), []
    for r in nodes:
        if r in seen: continue
        q, c = deque([r]), set()
        while q:
            x = q.popleft()
            if x in c: continue
            c.add(x); q.extend(adj[x] - c)
        seen |= c; comps.append(sorted(c))
    comps.sort(key=lambda c: (-len(c), c))
    # coreness by peeling
    deg = {r: len(adj[r]) for r in nodes}; core = {}; rem = set(nodes); k = 0
    while rem:
        k = max(k, min(deg[r] for r in rem))
        peel = [r for r in rem if deg[r] <= k]
        while peel:
            x = peel.pop()
            if x not in rem: continue
            rem.discard(x); core[x] = k
            for o in adj[x]:
                if o in rem:
                    deg[o] -= 1
                    if deg[o] <= k: peel.append(o)

    def path(s, t):
        if s not in nodes or t not in nodes:
            return {"status": "MISSING_RESEARCHER", "missing": [x for x in (s, t) if x not in nodes]}
        prev, q = {s: None}, deque([s])
        while q:
            x = q.popleft()
            for o in sorted(adj[x]):
                if o not in prev: prev[o] = x; q.append(o)
        if t not in prev: return {"status": "UNREACHABLE"}
        p = [t]
        while prev[p[-1]] is not None: p.append(prev[p[-1]])
        p.reverse()
        return {"status": "REACHABLE", "hops": len(p) - 1, "path": p,
                "evidence": [E[tuple(sorted(e))]["works"] for e in zip(p, p[1:])]}

    def part_of(r):
        return next(i for i, s in enumerate(PARTITION) if r in s)
    bridges = {}
    for r in nodes:
        k_r = len(adj[r]); by = defaultdict(int)
        for o in adj[r]: by[part_of(o)] += 1
        cross = sum(v for c, v in by.items() if c != part_of(r))
        pc = "0 (isolate convention)" if k_r == 0 else str(1 - sum(F(v, k_r) ** 2 for v in by.values()))
        bridges[r] = {"crossDegree": cross, "externalCommunities": len([c for c in by if c != part_of(r)]),
                      "participation": pc}
    return {"window": [lo, hi], "nodes": nodes, "nodeCount": len(nodes), "edges": {f"{a}-{b}": v for (a, b), v in E.items()},
            "edgeCount": len(E), "totalWeight": sum(v["weight"] for v in E.values()),
            "sumDegree": sum(m["C"] for m in metrics.values()), "sumWeightedDegree": sum(m["W"] for m in metrics.values()),
            "metrics": metrics, "components": comps,
            "largestComponentFraction": str(F(len(comps[0]), len(nodes))),
            "largestComponentTie": len(comps) > 1 and len(comps[0]) == len(comps[1]),
            "singletons": sum(1 for c in comps if len(c) == 1), "coreness": dict(sorted(core.items())),
            "pathAF": path("A", "F"), "pathAG": path("A", "G"), "pathAC": path("A", "C"),
            "suppliedPartitionBridges": bridges}


out = {w: analyse(*w) for w in [(2020, 2020), (2021, 2021), (2020, 2021)]}
print(json.dumps({f"{lo}-{hi}": v for (lo, hi), v in out.items()}, indent=1))
