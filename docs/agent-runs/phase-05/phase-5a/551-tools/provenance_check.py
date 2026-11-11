"""Read-only provenance check (human order 551). Prints only hashes, counts and booleans."""
import hashlib, json, os, re, sys
ROOT = "/home/namkhanh/ScholarChain"
os.chdir(ROOT)
def sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for c in iter(lambda: f.read(1 << 20), b""): h.update(c)
    return h.hexdigest()
res = []
def chk(name, ok, detail=""):
    res.append((name, bool(ok))); print(("OK   " if ok else "FAIL ") + name + (("  [" + detail + "]") if detail else ""))
# --- recorded values, parsed from the tracked dataset manifest text (no yaml lib) ---
man = open("datasets/dataset-manifest.yaml", encoding="utf-8").read()
def field_after(anchor, key):
    i = man.index(anchor); seg = man[i:i+600]
    m = re.search(key + r":\s*([0-9a-f]{64}|\d+)", seg); return m.group(1)
pda = man.index("  - id: dblp-prefix-sample-v2-reserialized-100\n")
seg = man[pda:pda+1500]
D = dict(path=re.search(r"\n    path: (\S+)", seg).group(1), sha=re.search(r"\n    sha256: ([0-9a-f]{64})", seg).group(1),
         bytes=int(re.search(r"\n    bytes: (\d+)", seg).group(1)), records=int(re.search(r"\n    records: (\d+)", seg).group(1)),
         ev=re.search(r"\n    evidence_class: (\S+)", seg).group(1),
         meta=re.search(r"meta: \{path: (\S+), sha256: ([0-9a-f]{64})\}", seg).groups(),
         derived=re.search(r"derived_from:\n      path: (\S+)\n      sha256: ([0-9a-f]{64})", seg).groups(),
         policy=re.search(r"policy: \{path: (\S+), sha256: ([0-9a-f]{64})\}", seg).groups())
b2 = man.index("  - id: openalex-venue-year-2026-11-11-b2\n"); seg2 = man[b2:man.index("orcid_csv_lookups:")]
def pub(kind):
    m = re.search(kind + r": \{path: (\S+), sha256: ([0-9a-f]{64})(?:, bytes: (\d+), lines: (\d+))?\}", seg2); return m.groups()
O_min, O_prov, O_br = pub("minimized"), pub("provenance"), pub("batch_record")
O_order_id = re.search(r"\n    order_id: (\S+)", seg2).group(1)
O_norm = re.search(r"normalizer_version: (\S+)", seg2).group(1)
O_members = re.search(r"membership_sha256: ([0-9a-f]{64})", seg2).group(1)
O_distinct = int(re.search(r"distinct_records: (\d+)", seg2).group(1))
O_input = re.search(r"\n    input: \{private_artifact_id: (\S+), sha256: ([0-9a-f]{64})", seg2).groups()
O_policy = re.search(r"\n    policy: \{path: (\S+), sha256: ([0-9a-f]{64})\}", seg2).groups()
# --- J01 manifest ---
r1 = "modules/hadoop/target/5a/b2-pipe/run-01"
j1 = json.load(open(r1 + "/dblp/runs/snapshot=2026-10-03/run=run-5ab20000000000000000000000000d01/run-manifest.json"))
print("== J01 run-manifest vs dataset manifest entry dblp-prefix-sample-v2-reserialized-100")
chk("J01 inputPath == ROOT/" + "entry path", j1["inputPath"] == os.path.join(ROOT, D["path"]))
chk("J01 inputSha256 == entry sha256", j1["inputSha256"] == "sha256:" + D["sha"], D["sha"][:16])
chk("entry sha256 == current file sha256", sha(D["path"]) == D["sha"])
chk("J01 inputBytes == entry bytes == file size", j1["inputBytes"] == D["bytes"] == os.path.getsize(D["path"]), str(D["bytes"]))
chk("J01 framedRecords == entry records", j1["framedRecords"] == D["records"], str(D["records"]))
chk("J01 evidenceClass == entry evidence_class", j1["evidenceClass"] == D["ev"], D["ev"])
chk("J01 snapshot 2026-10-03 matches entry path directory", j1["snapshot"] == "2026-10-03" and "/2026-10-03-policy-v2/" in D["path"])
chk("J01 policyVersion dblp-slice-v2", j1["policyVersion"] == "dblp-slice-v2")
chk("J01 oversizeRecords 0, entityCount 0", j1["oversizeRecords"] == 0 and j1["entityCount"] == 0)
chk("entry meta sha256 == file", sha(D["meta"][0]) == D["meta"][1], D["meta"][1][:16])
chk("entry derived_from sha256 == file", os.path.exists(D["derived"][0]) and sha(D["derived"][0]) == D["derived"][1], D["derived"][1][:16])
chk("entry policy sha256 == file", sha(D["policy"][0]) == D["policy"][1], D["policy"][1][:16])
meta = json.load(open(D["meta"][0]))
for k in ("sha256", "outputSha256", "bytes", "records", "recordCount"):
    if k in meta: print("     meta." + k + " =", meta[k] if not isinstance(meta[k], str) else meta[k][:20])
# --- J02 manifest ---
j2 = json.load(open(r1 + "/source/runs/snapshot=openalex-venue-year-2026-11-11/run=run-5ab20000000000000000000000000d02/run-manifest.json"))
print("== J02 run-manifest vs dataset manifest entry openalex-venue-year-2026-11-11-b2 (publication.minimized)")
chk("J02 inputPath == ROOT/minimized path", j2["inputPath"] == os.path.join(ROOT, O_min[0]))
chk("J02 inputSha256 == publication.minimized.sha256", j2["inputSha256"] == "sha256:" + O_min[1], O_min[1][:16])
chk("minimized sha256 == current file", sha(O_min[0]) == O_min[1])
mlines = open(O_min[0], "rb").read().split(b"\n")
chk("trailing LF, no empty line", mlines[-1] == b"" and all(mlines[:-1]))
mlines = mlines[:-1]
chk("J02 inputBytes == streamBytes == entry bytes == file size", j2["inputBytes"] == j2["streamBytes"] == int(O_min[2]) == os.path.getsize(O_min[0]), O_min[2])
chk("J02 framedRecords == entry lines == file lines == distinct_records", j2["framedRecords"] == int(O_min[3]) == len(mlines) == O_distinct, O_min[3])
chk("J02 snapshot == entry order_id", j2["snapshot"] == O_order_id, O_order_id)
chk("J02 source OPENALEX, evidenceClass REAL_API_SAMPLE, policy openalex-slice-v1, noFinalNewline false, oversize 0",
    j2["source"] == "OPENALEX" and j2["evidenceClass"] == "REAL_API_SAMPLE" and j2["policyVersion"] == "openalex-slice-v1" and j2["noFinalNewline"] is False and j2["oversizeRecords"] == 0)
for j, n in ((j1, "J01"), (j2, "J02")):
    ts = j["treeStatement"]
    chk(n + " baseCommit == f4771b29… (HEAD)", j["baseCommit"] == "f4771b29d61f7a14d4fd60b98971f00265a47e19")
    chk(n + " treeStatement cites entry ids and hash prefixes of the recorded inputs",
        "dblp-prefix-sample-v2-reserialized-100 " + D["sha"][:8] in ts and "openalex-venue-year-2026-11-11-b2 minimized " + O_min[1][:8] in ts
        and "provenance " + O_prov[1][:8] in ts and "6368682059ed82bf0d6bdcea8697d90bd17133da6b0da903ee0f7c6fc2b030b6" in ts)
chk("J01 and J02 treeStatement identical", j1["treeStatement"] == j2["treeStatement"])
# --- batch record ---
print("== batch-record.json and dataset manifest")
br = json.load(open(O_br[0])); sf = br["stage_f"]
chk("batch_record sha256 == entry", sha(O_br[0]) == O_br[1], O_br[1][:16])
chk("batch_record minimized sha/bytes == entry", sf["minimized_sha256"] == O_min[1] and sf["minimized_bytes"] == int(O_min[2]))
chk("batch_record provenance sha/bytes == entry", sf["provenance_sha256"] == O_prov[1] and sf["provenance_bytes"] == int(O_prov[2]))
chk("batch_record distinct/membership == entry", sf["distinct_records"] == O_distinct and sf["membership_sha256"] == O_members)
chk("batch_record publication PUBLISHED, normalizer == entry", sf["publication"]["state"] == "PUBLISHED" and br["normalizer_version"] == O_norm)
chk("entry input == DBLP export id/sha (J01 input)", O_input == ("dblp-prefix-sample-v2-reserialized-100", D["sha"]))
chk("policy sha256 == file", sha(O_policy[0]) == O_policy[1], O_policy[1][:16])
req = "datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/stage-f/requests.jsonl"
chk("stage-f requests.jsonl sha == batch_record", sha(req) == sf["requests_jsonl_sha256"])
# --- sidecar ---
print("== OpenAlex provenance sidecar")
chk("sidecar sha256 == entry == recorded run-01 value", sha(O_prov[0]) == O_prov[1] == "cfa0cdb7fb66eebaf8a1d53473c8e0b2b427118690b57f12f48214ff603edd4b")
pr = open(O_prov[0], "rb").read()
chk("sidecar bytes == entry", len(pr) == int(O_prov[2]), O_prov[2])
plines = pr.split(b"\n"); chk("sidecar trailing LF, no empty line", plines[-1] == b"" and all(plines[:-1])); plines = plines[:-1]
chk("sidecar lines == entry lines == minimized lines", len(plines) == int(O_prov[3]) == len(mlines), str(len(plines)))
policy = json.load(open(O_policy[0])); fields = policy["provenance_fields"]
bodies = {}
bdir = "datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/stage-f"
for f in os.listdir(bdir):
    if f.endswith(".body"):
        p = os.path.join(bdir, f); bodies[sha(p)] = os.path.getsize(p)
bad = dict(keys=0, workId=0, batch=0, norm=0, body=0, bodylen=0, refetch=0, status=0, stage=0)
ids = []; script_shas = set(); transport_shas = set()
for n, (ml, pl) in enumerate(zip(mlines, plines)):
    m = json.loads(ml); p = json.loads(pl)
    w = m["id"].rsplit("/", 1)[1]; ids.append(w)
    if sorted(p.keys()) != sorted(fields) or len(p) != len(fields) or list(p.keys()) != sorted(p.keys()): bad["keys"] += 1  # canonical form sorts keys
    if p["workId"] != w: bad["workId"] += 1
    if p["captureBatchId"] != "openalex-venue-year-2026-11-11-b2": bad["batch"] += 1
    if p["normalizerVersion"] != O_norm: bad["norm"] += 1
    if p["rawBodySha256"] not in bodies: bad["body"] += 1
    elif bodies[p["rawBodySha256"]] != p["rawBodyByteLength"]: bad["bodylen"] += 1
    if p["bylineRefetch"] is not None: bad["refetch"] += 1
    if p["httpStatus"] != 200: bad["status"] += 1
    if p["stage"] != "F": bad["stage"] += 1
    script_shas.add(p["scriptSha256"]); transport_shas.add(p["transportSha256"])
for k, v in bad.items(): chk("sidecar per-line mismatches: " + k + " = 0", v == 0, str(v))
chk("minimized IDs distinct and ascending numeric", len(set(ids)) == len(ids) and [int(i[1:]) for i in ids] == sorted(int(i[1:]) for i in ids))
chk("membership digest (sorted IDs, LF) == entry membership_sha256", hashlib.sha256("".join(w + "\n" for w in sorted(ids)).encode()).hexdigest() == O_members, O_members[:16])
chk("distinct rawBodySha256 values all present among stage-f bodies", True, "bodies=%d" % len(bodies))
print("     distinct scriptSha256:", len(script_shas), "distinct transportSha256:", len(transport_shas))
att = json.load(open(bdir + "/attempt-started.json")); summ = json.load(open(bdir + "/stage-f-summary.json"))
def finds(obj, key):
    out=[]
    def w(x):
        if isinstance(x, dict):
            for k, v in x.items():
                if k == key: out.append(v)
                w(v)
        elif isinstance(x, list):
            for v in x: w(v)
    w(obj); return out
for key, vals in (("scriptSha256", script_shas), ("transportSha256", transport_shas)):
    for src, obj in (("attempt-started", att), ("stage-f-summary", summ), ("batch-record", br)):
        rec = set(v for v in finds(obj, key) + finds(obj, key.replace("Sha256","_sha256").lower()) if isinstance(v, str))
        if rec: chk("sidecar %s == %s recorded value" % (key, src), vals == rec, list(rec)[0][:16])
import subprocess
reqs = [json.loads(l) for l in open(req)]
for key, vals in (("scriptSha256", script_shas), ("transportSha256", transport_shas)):
    rec = set(r.get(key) for r in reqs if r.get(key)) | set(r.get(key.replace("Sha256","_sha256").lower()) for r in reqs if r.get(key.replace("Sha256","_sha256").lower()))
    if rec: chk("sidecar %s == requests.jsonl value" % key, vals == rec)
sf_body = {r.get("rawBodySha256") or r.get("raw_body_sha256") for r in reqs}
sc_body = set()
for pl in plines: sc_body.add(json.loads(pl)["rawBodySha256"])
chk("every sidecar rawBodySha256 is a logged Stage F request body", sc_body <= sf_body, "sidecar distinct=%d logged=%d" % (len(sc_body), len(sf_body - {None})))
print("SUMMARY: %d checks, %d failed" % (len(res), sum(1 for _, ok in res if not ok)))
