import sys, os, json, collections
run = sys.argv[1]
def files(p):
    if os.path.isfile(p): return [p]
    return sorted(os.path.join(p,f) for f in os.listdir(p) if not f.startswith(('_','.')) and not f.endswith('.crc'))
agg = collections.Counter(); cnt = collections.Counter()
tot_all = tot_mixed = 0
for lvl in (0,1,2):
    sp = os.path.join(run, f"BlockKeyL{lvl}Job","output","stats")
    if not os.path.exists(sp): print("level", lvl, "no stats output"); continue
    for fp in files(sp):
        for line in open(fp, encoding="utf-8"):
            o = json.loads(line)
            if o.get("kind") != "block": cnt["nonblock:"+str(o.get("kind"))]+=1; continue
            d, o_ = o["dblp"], o["openAlex"]
            single = "D-only" if o_==0 else ("O-only" if d==0 else "mixed")
            k = (o["level"], o["disposition"], o["blockInput"], single)
            w = o["withinSourcePairs"]
            agg[k]+=w; cnt[k]+=1
            tot_all += w
            if o["blockInput"]: tot_mixed += w
            # independent recompute
            c2 = lambda n: n*(n-1)//2
            exp = (c2(d)+c2(o_)) if o["disposition"]=="EXPANDED" else 0
            assert exp == w, (k, w, exp)
            assert o["blockInput"] == (o["disposition"]=="EXPANDED" and d>0 and o_>0)
for k in sorted(agg, key=str): print("level=%s disposition=%s blockInput=%s sides=%s blocks=%d withinSourcePairs=%d" % (*k, cnt[k], agg[k]))
for k,v in cnt.items():
    if isinstance(k,str): print(k, v)
print("SUM all blocks:", tot_all, " SUM blockInput blocks:", tot_mixed, " difference:", tot_all-tot_mixed)
oc = json.load(open(os.path.join(run,"run-outcome.json")))
print("outcome.withinSourcePairsNotEmitted:", oc["withinSourcePairsNotEmitted"])
for j in oc["jobs"]:
    for key in ("counters",):
        if key in j:
            for n,v in (j[key].items() if isinstance(j[key],dict) else []):
                if "WITHIN_SOURCE" in n: print("job", j.get("job") or j.get("name"), n, v)
