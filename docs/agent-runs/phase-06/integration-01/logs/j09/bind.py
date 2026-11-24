import json,hashlib,sys,os
def sha(p): return hashlib.sha256(open(p,'rb').read()).hexdigest()
for c,p in [("B2","/home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0/resolution-run-completion.json"),("4e","/home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/4e/j11/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-5a728000000000000000000000004ec0/resolution-run-completion.json")]:
    print("==",c,p); print("sha256",sha(p))
    d=json.load(open(p))
    print("runId",d.get("runId"),"snapshot",d.get("snapshot"))
    print("keys",list(d.keys()))
    for k,v in d.items():
        if 'upstream' in k.lower():
            print(k, json.dumps(v,indent=1))
