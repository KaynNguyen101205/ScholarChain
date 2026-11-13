"""Orchestrator's independent recomputation of the published report's metrics from its aggregate cells only
(EV §4.1 formulas and pinned Wilson steps). Reads only the published JSON report. Prints aggregate values only."""
import json, math, sys
from decimal import Decimal, ROUND_HALF_UP
R = json.load(open(sys.argv[1]))
L, D = ("SAME", "DIFFERENT", "UNCERTAIN"), ("accepted", "rejected", "unresolved", "conflict")

def wilson(k, N):
    n = float(N); p = k / n; z = 1.96; z2 = z * z; d = 1.0 + z2 / n
    c = (p + z2 / (2.0 * n)) / d
    h = (z / d) * math.sqrt(p * (1.0 - p) / n + z2 / ((4.0 * n) * n))
    return [0.0 if k == 0 else max(0.0, c - h), 1.0 if k == N else min(1.0, c + h)]

def pct(x):
    return "N/A" if x is None else str(Decimal(100.0 * x).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)) + "%"

def metrics(cells):
    n = {(l, d): cells[l][d] for l in L for d in D}
    tp, fp = n["SAME", "accepted"], n["DIFFERENT", "accepted"]
    same = sum(n["SAME", d] for d in D); tot = sum(n.values())
    out = {}
    def q(name, num, den):
        out[name] = (num, den, None if den == 0 else num / den)
    q("precision", tp, tp + fp); q("recall", tp, same)
    q("coverage", sum(n[l, "accepted"] + n[l, "rejected"] for l in L), tot)
    q("unresolvedRate", sum(n[l, "unresolved"] for l in L), tot)
    q("conflictRate", sum(n[l, "conflict"] for l in L), tot)
    P, Rc = out["precision"][2], out["recall"][2]
    f1 = None if P is None or Rc is None else (0.0 if P == 0 and Rc == 0 else 2 * P * Rc / (P + Rc))
    out["f1"] = (2 * tp, 2 * tp + fp + (same - tp), f1)
    return out, tot, n

def check(where, block, expect_n=None):
    mine, tot, n = metrics(block["table"]["cells"])
    t = block["table"]
    marg = (t["n"] == tot and all(t["rowTotals"][l] == sum(n[l, d] for d in D) for l in L)
            and all(t["columnTotals"][d] == sum(n[l, d] for l in L) for d in D) and (expect_n is None or tot == expect_n))
    bad = []
    for m, (num, den, v) in mine.items():
        j = block[m]
        if m != "f1" and (j["num"], j["den"]) != (num, den): bad.append(m + " num/den")
        jv = None if j.get("value") is None else float(j["value"])
        if m == "f1":
            ok = (v is None and jv is None) or (v is not None and jv is not None and (v == jv or abs(v - jv) <= 2.3e-16)) 
            if not ok: bad.append("f1 value")
        elif v != jv: bad.append(m + " value")
        if j.get("printed") != pct(v): bad.append(m + " printed")
        if m != "f1" and den > 0 and [float(x) for x in j["wilson95"]] != wilson(num, den): bad.append(m + " wilson")
    row = {m: (f"{mine[m][0]}/{mine[m][1]}", pct(mine[m][2])) for m in ("precision", "recall", "f1", "coverage", "unresolvedRate", "conflictRate")}
    print(f"{where:28s} n={tot:3d} marginals {'OK' if marg else 'MISMATCH'} recompute {'EQUAL' if not bad else 'DIFF ' + str(bad)}")
    print("   ", "  ".join(f"{k} {v[1]} ({v[0]})" for k, v in row.items()))
    return not bad and marg

ok = True
for s in R["findings"]:
    total = 0
    for k in s["kinds"]:
        ok &= check(f"{s['set']} {k['kind']} pair", k["headline"])
        total += k["headline"]["table"]["n"]
    ok &= check(f"{s['set']} MENTION cluster", s["clusterLevel"]["headline"])
    print(f"    {s['set']} rows {total} (return-file rows {s['returnFile']['rows']})")
for k in (R["pooled"] if isinstance(R["pooled"], list) else R["pooled"].values()):
    ok &= check(f"pooled {k.get('kind','?')}", k["headline"] if "headline" in k else k)
print("ALL EQUAL" if ok else "SOME DIFFERENCE")
