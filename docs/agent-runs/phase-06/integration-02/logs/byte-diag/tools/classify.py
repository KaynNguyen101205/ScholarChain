# Read-only: classify every differing byte range of paired Parquet files (pairdiff.py output).
# Checks: same length; difference inside the footer (FileMetaData); each range is exactly two adjacent
# bytes swapped between the files; the range lies inside a Thrift-compact list<i32> whose header
# (0xN5) immediately precedes the list, i.e. ColumnMetaData field 2 "encodings" (list<Encoding>);
# decodes the zigzag varint Encoding values of the list in both files.
import json, struct, sys
ENC = {0:"PLAIN",2:"PLAIN_DICTIONARY",3:"RLE",4:"BIT_PACKED",5:"DELTA_BINARY_PACKED",
       6:"DELTA_LENGTH_BYTE_ARRAY",7:"DELTA_BYTE_ARRAY",8:"RLE_DICTIONARY",9:"BYTE_STREAM_SPLIT"}
def zz(b): return (b >> 1) ^ -(b & 1)
tot = dict(files=0, differing=0, lenDiffer=0, ranges=0, outsideFooter=0, notSwap=0, notEncList=0)
sets = {}
for fn in sys.argv[1:]:
    for e in json.load(open(fn)):
        tot["files"] += 1
        x = open(e["a"], "rb").read(); y = open(e["b"], "rb").read()
        if len(x) != len(y): tot["lenDiffer"] += 1; continue
        if not e["ranges"]: continue
        tot["differing"] += 1
        fs = len(x) - 8 - struct.unpack("<i", x[-8:-4])[0]
        for a, b in e["ranges"]:
            tot["ranges"] += 1
            if a < fs: tot["outsideFooter"] += 1
            if not (b == a + 1 and x[a] == y[b] and x[b] == y[a]): tot["notSwap"] += 1
            # find the list header: scan back up to 8 bytes for 0xN5 with N = list size, items all
            # one-byte varints, and the swapped pair inside the list
            ok = False
            for h in range(a - 1, max(fs, a - 9), -1):
                n = x[h] >> 4
                if x[h] & 0x0F == 5 and 1 <= n <= 9 and h + n >= b and all(v < 0x80 for v in x[h+1:h+1+n]):
                    la = tuple(ENC.get(zz(v), zz(v)) for v in x[h+1:h+1+n])
                    lb = tuple(ENC.get(zz(v), zz(v)) for v in y[h+1:h+1+n])
                    if sorted(la) == sorted(lb) and la != lb:
                        ok = True; sets[(la, lb)] = sets.get((la, lb), 0) + 1
                    break
            if not ok: tot["notEncList"] += 1
print(json.dumps(tot))
for k, v in sorted(sets.items(), key=lambda t: -t[1]): print(v, "A", k[0], "B", k[1])
