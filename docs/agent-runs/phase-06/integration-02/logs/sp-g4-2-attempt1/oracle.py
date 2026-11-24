#!/usr/bin/env python3
"""SP-G4-2 independent, read-only hand derivation of G4-RESOLVED-PAIRS-v0 counts.

Not production code and not a verifier: a driver-side cross-check over small local cohort inputs
(100 and 10 works). Reads the J09 export (works, authorships, pairs) and the J11 authorships
(DBLP-source rows only, the dblp-source-projection-v0 scope), writes nothing but stdout.

usage: python3 -I oracle.py <J09 export dir> <J11 run dir> <windowStart> <windowEnd>
"""
import collections
import glob
import json
import sys

j09, j11, ws, we = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])


def rows(pattern):
    for f in sorted(glob.glob(pattern)):
        with open(f, encoding="utf-8") as fh:
            for line in fh:
                if line.strip():
                    yield json.loads(line)


works = {}
for r in rows(j09 + "/works/year=*/part-*"):
    works.setdefault(r["workId"], set()).add(r["year"])
mentions = {}  # mentionId -> (workId, year)
for r in rows(j09 + "/authorships/year=*/part-*"):
    mentions[r["mentionId"]] = (r["workId"], r["year"])
pairs = set()
for r in rows(j09 + "/pairs/year=*/part-*"):
    a, b = sorted((r["mentionIdA"], r["mentionIdB"]))
    pairs.add((r["workId"], a, b, r["year"]))

mapping = {}
for r in rows(j11 + "/ResearcherResolutionJob/output/authorships/part-*"):
    srcs = r["provenance"]["sources"]
    if not srcs or srcs[0]["sourceType"] != "DBLP":
        continue
    if r["mentionId"] in mentions:
        mapping.setdefault(r["mentionId"], set()).add((r["resolution"], r["researcherId"]))

print("input.works", len(works), "years", min(min(v) for v in works.values()), max(max(v) for v in works.values()))
print("input.mentions", len(mentions))
print("input.j08Pairs", len(pairs))
print("j11.dblpRowsOnExportMentions", sum(len(v) for v in mapping.values()), "mentionsMapped", len(mapping))
print("j11.mentionsWithoutRow", len(set(mentions) - set(mapping)))
amb = [m for m, v in mapping.items() if len(v) > 1]
print("j11.ambiguousMentions", len(amb))


def status(m):
    v = mapping.get(m)
    if not v:
        return "NO_ROW", None
    (res, rid), = v
    return (res or "UNCOVERED"), rid


st = collections.Counter(status(m)[0] for m in mentions)
print("mentions.byStatus", dict(sorted(st.items())))

by_work = collections.defaultdict(list)
for m, (w, _) in mentions.items():
    by_work[w].append(m)

cand = collections.Counter()
endpoint = collections.Counter()
contrib = collections.defaultdict(set)  # (w, ra, rb) -> mention pairs
incomplete = set()
for w, ms in by_work.items():
    ms = sorted(ms)
    if any(status(m)[0] != "ACCEPTED" for m in ms):
        incomplete.add(w)
    for i in range(len(ms)):
        for j in range(i + 1, len(ms)):
            a, b = ms[i], ms[j]
            sa, ra = status(a)
            sb, rb = status(b)
            if sa != "ACCEPTED" or sb != "ACCEPTED":
                cand["PAIR_EXCLUDED_UNRESOLVED_ENDPOINT"] += 1
                for s in {sa, sb} - {"ACCEPTED"}:
                    endpoint[s] += 1
            elif ra == rb:
                cand["PAIR_EXCLUDED_CANONICAL_SELF_PAIR"] += 1
            else:
                cand["PAIR_KEPT"] += 1
                x, y = sorted((ra, rb))
                contrib[(w, x, y)].add((a, b))
print("candidates", sum(cand.values()), dict(sorted(cand.items())))
print("candidates.endpointStatus", dict(sorted(endpoint.items())))
print("works.withNonAccepted(incomplete)", len(incomplete), "complete", len(by_work) - len(incomplete))
print("works.noMentions", len(set(works) - set(by_work)))
print("workContributions", len(contrib), "consolidatedDuplicateMentionPairs",
      sum(len(v) - 1 for v in contrib.values()), "withConsolidation",
      sum(1 for v in contrib.values() if len(v) > 1))
year = {w: min(v) for w, v in works.items()}
edges = collections.defaultdict(set)
for (w, x, y) in contrib:
    if ws <= year[w] <= we:
        edges[(x, y)].add(w)
print("window", "%d-%d" % (ws, we), "edges", len(edges), "totalWeight", sum(len(v) for v in edges.values()))
print("evidenceRows(inWindow)", sum(len(v) for (w, x, y), v in contrib.items() if ws <= year[w] <= we))
out = sorted(w for w in works if not (ws <= year[w] <= we))
print("worksOutsideWindow", len(out), [(w, year[w], len(by_work.get(w, [])),
      sum(1 for k in contrib if k[0] == w)) for w in out])
# FX-COMPLETE-WORK-1 comparison: complete works only
fx = collections.defaultdict(set)
for (w, x, y) in contrib:
    if w not in incomplete and ws <= year[w] <= we:
        fx[(x, y)].add(w)
print("compare.fxCompleteWorkEdges", len(fx))
