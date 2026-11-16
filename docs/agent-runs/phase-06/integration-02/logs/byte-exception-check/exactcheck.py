# Read-only exact check of the owner's record-29 byte exception for two fixture-run output trees.
# For every Parquet part file: (1) pair by relative path with the write UUID removed, refusing any
# ambiguous key; (2) equal lengths; (3) parse the footer FileMetaData with a Thrift compact-protocol
# walker and locate exactly the element bytes of every row_groups[*].columns[*].meta_data.encodings
# list (FileMetaData.4 -> RowGroup.1 -> ColumnChunk.3 -> ColumnMetaData.2, list<i32>);
# (4) both files must have the same list locations and the same multiset per list; (5) sort ONLY the
# elements of those lists (in place, by value) in both files and require the results to be
# byte-identical. Any other byte difference fails. Nothing is written except the JSON report.
import hashlib, json, os, re, struct, sys
UUID = re.compile(r"-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
class R:
    def __init__(s, b, p): s.b, s.p = b, p
    def byte(s):
        v = s.b[s.p]; s.p += 1; return v
    def varint(s):
        sh = v = 0
        while True:
            c = s.byte(); v |= (c & 0x7F) << sh; sh += 7
            if not c & 0x80: return v
def zz(v): return (v >> 1) ^ -(v & 1)
ENC_PATH = (4, None, 1, None, 3, 2)
def skip(r, t, path, out):
    if t in (1, 2): return
    if t == 3: r.p += 1
    elif t in (4, 5, 6): r.varint()
    elif t == 7: r.p += 8
    elif t == 8: n = r.varint(); r.p += n
    elif t in (9, 10):
        h = r.byte(); n = h >> 4; et = h & 0x0F
        if n == 15: n = r.varint()
        elems = []
        for i in range(n):
            if et in (1, 2): r.p += 1; continue
            st = r.p; skip(r, et, path + (i,), out)
            elems.append((st, r.p))
        if len(path) == 6 and all(m is None or m == path[k] for k, m in enumerate(ENC_PATH)) and et == 5:
            out.append(elems)
    elif t == 11:
        n = r.varint()
        if n:
            kv = r.byte()
            for _ in range(n): skip(r, kv >> 4, path, out); skip(r, kv & 0x0F, path, out)
    elif t == 12: struct_(r, path, out)
    else: raise ValueError("bad thrift type %d at %d" % (t, r.p))
def struct_(r, path, out):
    last = 0
    while True:
        h = r.byte()
        if h == 0: return
        d, t = h >> 4, h & 0x0F
        fid = last + d if d else zz(r.varint())
        last = fid
        skip(r, t, path + (fid,), out)
def enc_lists(b):
    n = struct.unpack("<i", b[-8:-4])[0]; fs = len(b) - 8 - n
    assert b[:4] == b"PAR1" and b[-4:] == b"PAR1"
    r = R(b, fs); out = []; struct_(r, (), out)
    assert r.p == len(b) - 8, "footer not fully consumed"
    # path filter: only lists at depth 6 matching ENC_PATH were collected
    return fs, out
def canon(b, lists):
    c = bytearray(b)
    for elems in lists:
        vals = sorted((zz(R(b, s).varint()), bytes(b[s:e])) for s, e in elems)
        spans = [b[s:e] for s, e in elems]; start = elems[0][0] if elems else 0
        if elems:
            seq = b"".join(v[1] for v in vals); end = elems[-1][1]
            assert end - start == len(seq); c[start:end] = seq
    return bytes(c)
def parts(root):
    m = {}
    for d, _, fs in os.walk(root):
        for f in fs:
            if f.endswith(".parquet"):
                p = os.path.join(d, f); k = UUID.sub("", os.path.relpath(p, root))
                m.setdefault(k, []).append(p)
    return m
a, b = parts(sys.argv[1]), parts(sys.argv[2])
rep = {"a": sys.argv[1], "b": sys.argv[2], "files": [], "ambiguousKeys": sorted(k for k, v in list(a.items()) + list(b.items()) if len(v) != 1),
       "onlyInA": sorted(set(a) - set(b)), "onlyInB": sorted(set(b) - set(a))}
ok = not rep["ambiguousKeys"] and not rep["onlyInA"] and not rep["onlyInB"]
for k in sorted(set(a) & set(b)):
    pa, pb = a[k][0], b[k][0]; x = open(pa, "rb").read(); y = open(pb, "rb").read()
    e = {"key": k, "a": pa, "b": pb, "lenA": len(x), "lenB": len(y),
         "shaA": hashlib.sha256(x).hexdigest(), "shaB": hashlib.sha256(y).hexdigest()}
    e["equalLength"] = len(x) == len(y)
    fa, la = enc_lists(x); fb, lb = enc_lists(y)
    e["encListsA"], e["encListsB"] = len(la), len(lb)
    e["sameListLocations"] = [l for l in la] == [l for l in lb]
    e["sameMultisets"] = e["sameListLocations"] and all(
        sorted(x[s:t] for s, t in p) == sorted(y[s:t] for s, t in q) for p, q in zip(la, lb))
    inside = set(i for l in la for s, t in l for i in range(s, t))
    diff = [i for i in range(min(len(x), len(y))) if x[i] != y[i]]
    e["diffBytes"] = len(diff); e["diffBytesOutsideEncLists"] = sum(1 for i in diff if i not in inside)
    cx, cy = canon(x, la), canon(y, lb)
    e["canonicalIdentical"] = cx == cy
    e["canonicalSha"] = hashlib.sha256(cx).hexdigest()
    e["rawIdentical"] = x == y
    e["pass"] = e["equalLength"] and e["sameListLocations"] and e["sameMultisets"] and e["diffBytesOutsideEncLists"] == 0 and e["canonicalIdentical"]
    ok = ok and e["pass"]; rep["files"].append(e)
rep["summary"] = {"files": len(rep["files"]), "pass": sum(f["pass"] for f in rep["files"]),
                  "rawIdentical": sum(f["rawIdentical"] for f in rep["files"]),
                  "encListsTotalA": sum(f["encListsA"] for f in rep["files"]),
                  "diffBytes": sum(f["diffBytes"] for f in rep["files"]),
                  "diffBytesOutsideEncLists": sum(f["diffBytesOutsideEncLists"] for f in rep["files"]),
                  "ALL_PASS": ok}
json.dump(rep, sys.stdout, indent=1)
