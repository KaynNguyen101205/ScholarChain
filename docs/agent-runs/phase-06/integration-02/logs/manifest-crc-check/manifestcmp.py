# Read-only: compare two run manifests leaf by leaf (JSON paths; list items keyed by index), and report
# every differing leaf path with the write UUID removed from the path text; classify by final key.
# Also compare every .crc sidecar pair (UUID-stripped key) and every non-parquet, non-crc file.
import json, os, re, sys, hashlib, collections
UUID = re.compile(r"-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
def leaves(o, p=""):
    if isinstance(o, dict):
        for k, v in o.items(): yield from leaves(v, p + "/" + k)
    elif isinstance(o, list):
        for i, v in enumerate(o): yield from leaves(v, p + "/" + str(i))
    else: yield p, o
def files(root):
    m = collections.defaultdict(list)
    for d, _, fs in os.walk(root):
        for f in fs:
            p = os.path.join(d, f); m[UUID.sub("", os.path.relpath(p, root))].append(p)
    return m
A, B = sys.argv[1], sys.argv[2]
fa, fb = files(A), files(B)
man = [k for k in fa if k.endswith("collab-graph-run-manifest.json")]
assert len(man) == 1 and len(fa[man[0]]) == 1 and len(fb[man[0]]) == 1
ja = dict(leaves(json.load(open(fa[man[0]][0])))); jb = dict(leaves(json.load(open(fb[man[0]][0]))))
diff = sorted(set(k for k in set(ja) | set(jb) if ja.get(k, "<absent>") != jb.get(k, "<absent>")))
cls = collections.Counter()
for k in diff:
    last = k.rsplit("/", 1)[-1]
    if last.isdigit(): last = k.rsplit("/", 2)[-2] + "[]"
    cls[last] += 1
# value differences that are not only a UUID inside a path
uuid_only = sum(1 for k in diff if isinstance(ja.get(k), str) and isinstance(jb.get(k), str) and UUID.sub("", ja[k]) == UUID.sub("", jb[k]))
other = {}
for k in sorted(set(fa) | set(fb)):
    if k.endswith(".parquet"): continue
    if len(fa.get(k, [])) != 1 or len(fb.get(k, [])) != 1: other[k] = "ambiguous-or-unmatched"; continue
    ha = hashlib.sha256(open(fa[k][0], "rb").read()).hexdigest(); hb = hashlib.sha256(open(fb[k][0], "rb").read()).hexdigest()
    kind = "crc-of-parquet" if k.endswith(".parquet.crc") else ("_SUCCESS" if k.endswith("_SUCCESS") or k.endswith("_SUCCESS.crc") else os.path.basename(k))
    other.setdefault("__counts__", collections.Counter())[kind + (":same" if ha == hb else ":differs")] += 1
print(json.dumps({"manifestLeavesA": len(ja), "manifestLeavesB": len(jb), "differingLeaves": len(diff),
                  "differingByKey": dict(cls), "differingStringLeavesEqualAfterUuidRemoval": uuid_only,
                  "differingLeafPaths": diff, "nonParquetFiles": {k: (dict(v) if isinstance(v, collections.Counter) else v) for k, v in other.items()}}, indent=1, default=str))
