# Read-only: pair Parquet part files of two runs by UUID-normalized path, report size, sha256,
# number of differing bytes and the differing offset ranges (from cmp -l equivalent in Python).
import hashlib, os, re, sys, json
UUID = re.compile(r"-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
def parts(root):
    out = {}
    for d, _, fs in os.walk(root):
        for f in fs:
            if f.endswith(".parquet"):
                p = os.path.join(d, f)
                out[UUID.sub("", os.path.relpath(p, root))] = p
    return out
def ranges(offs):
    r = []
    for o in offs:
        if r and o == r[-1][1] + 1: r[-1][1] = o
        else: r.append([o, o])
    return r
a, b = parts(sys.argv[1]), parts(sys.argv[2])
res = []
for k in sorted(set(a) & set(b)):
    x, y = open(a[k], "rb").read(), open(b[k], "rb").read()
    offs = [i for i in range(min(len(x), len(y))) if x[i] != y[i]]
    res.append({"key": k, "a": a[k], "b": b[k], "lenA": len(x), "lenB": len(y),
                "shaA": hashlib.sha256(x).hexdigest(), "shaB": hashlib.sha256(y).hexdigest(),
                "diffBytes": len(offs) + abs(len(x) - len(y)), "ranges": ranges(offs)})
json.dump(res, sys.stdout, indent=1)
