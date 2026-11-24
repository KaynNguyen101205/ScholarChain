import json, hashlib, os, sys
def sha(p): return "sha256:"+hashlib.sha256(open(p,'rb').read()).hexdigest()
cohort, rundir, uprundir, exp_up_run, exp_snap, exp_export_run = sys.argv[1:7]
out = os.path.join(rundir, "GraphCandidateExportJob", "output")
mp = os.path.join(out, "graph-export-manifest.json")
m = json.load(open(mp))
o = json.load(open(os.path.join(rundir, "run-outcome.json")))
rm = json.load(open(os.path.join(rundir, "run-manifest.json")))
ok = True
def check(label, cond):
    global ok
    print(("PASS " if cond else "FAIL ") + label)
    ok = ok and cond
print("cohort", cohort)
print("exportRoot", out)
for f in ["graph-export-manifest.json","job-completion.json","_SUCCESS"]:
    print("file", f, sha(os.path.join(out,f)), os.path.getsize(os.path.join(out,f)))
for f in ["run-manifest.json","run-outcome.json"]:
    print("file", f, sha(os.path.join(rundir,f)), os.path.getsize(os.path.join(rundir,f)))
print("tmp/revoked present:", [n for n in os.listdir(out) if n.startswith("_graph-export") or n.endswith(".revoked")])
check("schemaVersion graph-export-manifest-v1", m["schemaVersion"]=="graph-export-manifest-v1")
r = m["run"]; u = r["upstream"]; c = m["content"]
check("run.exportRunId == "+exp_export_run, r["exportRunId"]==exp_export_run)
check("run.upstream.runId == "+exp_up_run, u["runId"]==exp_up_run)
check("run.upstream.snapshot == "+exp_snap, u["snapshot"]==exp_snap)
check("content.snapshot == "+exp_snap, c["snapshot"]==exp_snap)
check("upstream runCompletionSha256 == live DBLP run-completion.json", u["runCompletionSha256"]==sha(os.path.join(uprundir,"run-completion.json")))
check("upstream runOutcomeSha256 == live DBLP run-outcome.json", u["runOutcomeSha256"]==sha(os.path.join(uprundir,"run-outcome.json")))
check("upstream runManifestSha256 == live DBLP run-manifest.json", u["runManifestSha256"]==sha(os.path.join(uprundir,"run-manifest.json")))
for j,h in u["jobCompletionSha256s"].items():
    check("upstream %s job-completion == live"%j, h==sha(os.path.join(uprundir,j,"output","job-completion.json")))
check("exportJobCompletionSha256 == job-completion.json", r["exportJobCompletionSha256"]==sha(os.path.join(out,"job-completion.json")))
check("outcome.exportManifestSha256 == manifest sha", o["exportManifestSha256"]==sha(mp))
check("outcome SUCCEEDED/exit 0/published/COMMITTED", o["outcome"]=="SUCCEEDED" and o["exitCode"]==0 and o["exportPublished"] is True and o["exportRunCompletion"]=="COMMITTED")
check("outcome runId/snapshot/upstream", o["runId"]==exp_export_run and o["snapshot"]==exp_snap and o["upstream"]=={"runId":exp_up_run,"snapshot":exp_snap})
check("run-manifest runId/snapshot", rm["runId"]==exp_export_run and rm["snapshot"]==exp_snap)
total=0; lf={}
listed=set()
for f in r["files"]:
    p=os.path.join(out,f["path"]); listed.add(f["path"])
    b=open(p,'rb').read()
    total+=len(b)
    good = len(b)==f["bytes"] and "sha256:"+hashlib.sha256(b).hexdigest()==f["sha256"] and (len(b)==0 or b.endswith(b"\n"))
    if not good: check("file "+f["path"], False)
    lf[f["table"]]=lf.get(f["table"],0)+b.count(b"\n")
check("all %d listed files: bytes, sha256, trailing LF"%len(r["files"]), True)
check("listed bytes %d == outcome.exportBytes %d"%(total,o["exportBytes"]), total==o["exportBytes"])
ondisk=set()
for t in c["tables"]:
    for dp,dn,fn in os.walk(os.path.join(out,t["name"])):
        for n in fn:
            ondisk.add(os.path.relpath(os.path.join(dp,n),out))
print("on-disk table files not listed:", sorted(ondisk-listed)[:10], "count", len(ondisk-listed))
for t in c["tables"]:
    ps=sum(p["rowCount"] for p in t["partitions"])
    check("table %s rowCount %d == LF %d == partition sum %d (partitions %d, schema %s)"%(t["name"],t["rowCount"],lf.get(t["name"],0),ps,len(t["partitions"]),t["recordSchemaVersion"]), t["rowCount"]==lf.get(t["name"],0)==ps)
print("counts workNodeCount=%s mentionNodeCount=%s authoredEdgeCount=%s mentionPairEdgeCount=%s isolatedMentionCount=%s zeroAuthorWorkCount=%s"%(c["workNodeCount"],c["mentionNodeCount"],c["authoredEdgeCount"],c["mentionPairEdgeCount"],c["isolatedMentionCount"],c["zeroAuthorWorkCount"]))
print("content level=%s source=%s evidenceClass=%s matchDecisions=%s upstreamPolicyVersion=%s exportPolicyVersion=%s producingCommit=%s"%(c["level"],c["source"],c["evidenceClass"],c["matchDecisions"],c["upstreamPolicyVersion"],c["exportPolicyVersion"],r["producingCommit"]))
print("RESULT", "ALL PASS" if ok else "FAILURES")
sys.exit(0 if ok else 1)
