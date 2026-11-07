# Independent oracle for the F1 test rows: bytes, signed vs unsigned order, digests.
import hashlib
def row(title, run):
    return ('{"schemaVersion":"work-v1","workId":"dblp:graph-export/f1/sort-trap","source":"DBLP",'
            '"sourceRecordId":"graph-export/f1/sort-trap","title":"' + title + '","normalizedTitle":"'
            + title.lower() + '","year":2002,"venueId":null,"doi":null,"arxivId":null,'
            '"recordType":"inproceedings","sourceUrls":[],"authors":[],"abstractTextRef":null,'
            '"provenance":{"schemaVersion":"provenance-v1","producer":"DblpExtractJob","sources":'
            '[{"sourceType":"DBLP","snapshot":"graph-export-f1","recordId":"graph-export/f1/sort-trap"}],'
            '"sourcesPointer":null,"runId":"' + run + '","policyVersion":"dblp-slice-v2",'
            '"modelVersion":null,"promptVersion":null,"textHash":null}}')
T, E = "Sort Trap ~", "Sort Trap é"
mt, me = row(T, "MASKED-RUN-ID").encode(), row(E, "MASKED-RUN-ID").encode()
i = next(k for k in range(min(len(mt), len(me))) if mt[k] != me[k])
print("first differing index", i, "bytes %02X vs %02X" % (mt[i], me[i]))
print("signed bytes", mt[i] if mt[i] < 128 else mt[i]-256, me[i] if me[i] < 128 else me[i]-256)
print("bare", T.encode().hex(" "), "|", E.encode().hex(" "))
def dig(lines): return "sha256:" + hashlib.sha256(b"".join(l + b"\n" for l in lines)).hexdigest()
print("unsigned order (tilde, e-acute)", dig([mt, me]), len(mt)+len(me)+2)
print("signed order   (e-acute, tilde)", dig([me, mt]))
