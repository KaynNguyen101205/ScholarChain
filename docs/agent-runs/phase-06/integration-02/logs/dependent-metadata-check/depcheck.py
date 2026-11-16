# Read-only check of the record-35 conditions on the nine existing fixture pairings.
# Per run (pre, post, post2 x core, w7, s2):
#  (I1) every manifest outputs[*].files[*] entry: file exists at run/path, size == bytes, sha256 of the
#       exact retained bytes == recorded digest; every Parquet file of the run is listed exactly once.
#  (I2) every .crc sidecar (".<name>.crc") is VALID for its file under Hadoop ChecksumFileSystem
#       format v1: magic b"crc\0", big-endian int bytesPerChecksum, then one big-endian CRC32 (zlib/
#       java.util.zip.CRC32) per bytesPerChecksum chunk of the file; exact length; every file has one.
# Per pairing (post/post2, pre/post, pre/post2):
#  (P1) relative paths match unambiguously after removing the write UUID; nothing unmatched.
#  (P2) files that differ in raw bytes are only Parquet part files (each satisfying the record-29
#       exception per record 30) and their .crc sidecars; every other file, incl. _SUCCESS and its .crc,
#       is byte-identical; a raw-identical Parquet file has an identical .crc.
#  (P3) manifest leaves differ only at: files[*].path (equal after UUID removal), files[*].sha256 of a
#       Parquet file whose raw bytes differ, and the five run-specific fields checkpointDir,
#       runDirectory, spark.app.id, spark.app.startTime, spark.driver.port.
import hashlib, json, os, re, struct, sys, zlib, collections
UUID = re.compile(r"-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
RUNSPEC = {"checkpointDir", "runDirectory", "spark.app.id", "spark.app.startTime", "spark.driver.port"}
def rundir(root):
    ds = [d for d in os.listdir(root) if d.startswith("run=")]; assert len(ds) == 1; return os.path.join(root, ds[0])
def allfiles(rd):
    out = []
    for d, _, fs in os.walk(rd):
        for f in fs: out.append(os.path.relpath(os.path.join(d, f), rd))
    return out
def crc_valid(data, crc):
    if len(crc) < 8 or crc[:4] != b"crc\x00": return False, "bad magic"
    bpc = struct.unpack(">i", crc[4:8])[0]
    if bpc <= 0: return False, "bad bytesPerChecksum"
    chunks = (len(data) + bpc - 1) // bpc
    if len(crc) != 8 + 4 * chunks: return False, "length %d != %d" % (len(crc), 8 + 4 * chunks)
    for i in range(chunks):
        if struct.unpack(">I", crc[8 + 4*i:12 + 4*i])[0] != zlib.crc32(data[i*bpc:(i+1)*bpc]) & 0xFFFFFFFF:
            return False, "chunk %d mismatch" % i
    return True, "ok bpc=%d chunks=%d" % (bpc, chunks)
def leaves(o, p=""):
    if isinstance(o, dict):
        for k, v in o.items(): yield from leaves(v, p + "/" + k)
    elif isinstance(o, list):
        for i, v in enumerate(o): yield from leaves(v, p + "/" + str(i))
    else: yield p, o
def run_checks(root):
    rd = rundir(root); fs = allfiles(rd); res = {"run": rd, "problems": []}
    man = json.load(open(os.path.join(rd, "collab-graph-run-manifest.json")))
    listed = collections.Counter()
    nfiles = 0
    for o in man["outputs"]:
        for f in o.get("files", []):
            nfiles += 1; p = os.path.join(rd, f["path"]); listed[f["path"]] += 1
            if not os.path.isfile(p): res["problems"].append("missing " + f["path"]); continue
            b = open(p, "rb").read()
            if len(b) != f["bytes"]: res["problems"].append("size " + f["path"])
            if "sha256:" + hashlib.sha256(b).hexdigest() != f["sha256"]: res["problems"].append("digest " + f["path"])
    pq = [f for f in fs if f.endswith(".parquet")]
    for f in pq:
        if listed[f] != 1: res["problems"].append("parquet listed %d times: %s" % (listed[f], f))
    if any(v != 1 for v in listed.values()): res["problems"].append("duplicate manifest entries")
    crcs = 0
    for f in fs:
        if f.endswith(".crc"): continue
        side = os.path.join(os.path.dirname(f), "." + os.path.basename(f) + ".crc")
        if side not in fs: res["problems"].append("no crc for " + f); continue
        ok, why = crc_valid(open(os.path.join(rd, f), "rb").read(), open(os.path.join(rd, side), "rb").read())
        crcs += 1
        if not ok: res["problems"].append("crc invalid %s: %s" % (f, why))
    orphan = [f for f in fs if f.endswith(".crc") and os.path.join(os.path.dirname(f), os.path.basename(f)[1:-4]) not in fs]
    res["problems"] += ["orphan crc " + f for f in orphan]
    res.update(manifestFiles=nfiles, parquetFiles=len(pq), filesWithValidCrc=crcs, allFiles=len(fs), ok=not res["problems"])
    return res, rd, fs, man
def pair(A, B):
    ra, rda, fa, ma = run_checks(A); rb, rdb, fb, mb = run_checks(B)
    ka = collections.defaultdict(list); kb = collections.defaultdict(list)
    for f in fa: ka[UUID.sub("", f)].append(f)
    for f in fb: kb[UUID.sub("", f)].append(f)
    prob = []
    amb = [k for k in set(ka) | set(kb) if len(ka.get(k, [])) != 1 or len(kb.get(k, [])) != 1]
    prob += ["ambiguous-or-unmatched " + k for k in amb]
    diffkeys = []
    for k in sorted(set(ka) & set(kb)):
        if k in amb: continue
        x = open(os.path.join(rda, ka[k][0]), "rb").read(); y = open(os.path.join(rdb, kb[k][0]), "rb").read()
        if x != y: diffkeys.append(k)
    differing_pq = set(k for k in diffkeys if k.endswith(".parquet"))
    for k in diffkeys:
        if k.endswith(".parquet"): continue
        if k.endswith(".parquet.crc"):
            base = os.path.join(os.path.dirname(k), os.path.basename(k)[1:-4])
            if base not in differing_pq: prob.append("crc differs but parquet identical: " + k)
            continue
        if k in ("collab-graph-run-manifest.json", ".collab-graph-run-manifest.json.crc"): continue
        prob.append("non-permitted file difference: " + k)
    for k in ka:
        if k.endswith(".parquet") and k not in differing_pq:
            side = os.path.join(os.path.dirname(k), "." + os.path.basename(k) + ".crc")
            if side in diffkeys: prob.append("identical parquet but crc differs: " + k)
    la, lb = dict(leaves(ma)), dict(leaves(mb)); md = collections.Counter()
    for p in sorted(set(la) | set(lb)):
        va, vb = la.get(p, "<absent>"), lb.get(p, "<absent>")
        if va == vb: continue
        last = p.rsplit("/", 1)[-1]
        if last in RUNSPEC: md[last] += 1; continue
        if re.search(r"/outputs/\d+/files/\d+/path$", p) and isinstance(va, str) and isinstance(vb, str) and UUID.sub("", va) == UUID.sub("", vb):
            md["files.path(uuid-only)"] += 1; continue
        if re.search(r"/outputs/\d+/files/\d+/sha256$", p):
            fp = la.get(p[:-len("sha256")] + "path")
            if fp and UUID.sub("", fp) in differing_pq: md["files.sha256(differing parquet)"] += 1; continue
        prob.append("non-permitted manifest difference: %s: %r vs %r" % (p, va, vb))
    return {"a": ra, "b": rb, "differingParquet": len(differing_pq), "differingFiles": len(diffkeys),
            "manifestDifferences": dict(md), "pairProblems": prob, "PASS": ra["ok"] and rb["ok"] and not prob}
print(json.dumps(pair(sys.argv[1], sys.argv[2]), indent=1))
