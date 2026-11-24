# Negative controls: mutate a COPY of the b2 dumps and confirm recompute.py reports differences.
import json, shutil, sys, os, subprocess
src, base = sys.argv[1], sys.argv[2]
J, K = sys.argv[3], sys.argv[4]
def rows(p): return [json.loads(l) for l in open(p) if l.strip()]
def wr(p, rs): open(p, 'w').write(''.join(json.dumps(r) + '\n' for r in rs))
muts = {
 'M1-drop-edge': ('coauthor-edges', lambda rs: rs[1:]),
 'M2-weight+1': ('coauthor-edges', lambda rs: [dict(rs[0], weight=rs[0]['weight'] + 1)] + rs[1:]),
 'M3-lastYear': ('coauthor-edges', lambda rs: [dict(rs[0], lastYear=rs[0]['lastYear'] + 1)] + rs[1:]),
 'M4-extra-edge': ('coauthor-edges', lambda rs: rs + [dict(rs[0], researcherB='scr1:zzzz', edgeId='ce1:x')]),
 'M5-drop-evidence': ('edge-evidence', lambda rs: rs[1:]),
 'M6-dup-evidence': ('edge-evidence', lambda rs: rs + [rs[0]]),
 'M7-cand-status': ('mention-pair-candidates', lambda rs: [dict(rs[0], pairStatus='PAIR_KEPT' if rs[0]['pairStatus'] != 'PAIR_KEPT' else 'PAIR_EXCLUDED_UNRESOLVED_ENDPOINT')] + rs[1:]),
 'M8-work-coverage': ('work-inclusion', lambda rs: [dict(rs[0], resolutionCoverage='COMPLETE' if rs[0]['resolutionCoverage'] != 'COMPLETE' else 'RESOLVED_SUBSET')] + rs[1:]),
 'M9-evidence-lineage': ('edge-evidence', lambda rs: [dict(rs[0], resolutionRunId='run-x')] + rs[1:]),
}
ok = 0
for name, (t, f) in muts.items():
    d = os.path.join(base, name); shutil.rmtree(d, ignore_errors=True); shutil.copytree(src, d)
    p = os.path.join(d, t + '.jsonl'); wr(p, f(rows(p)))
    subprocess.run([sys.executable, '-I', 'recompute.py', 'b2', J, K, '1973', '2025', d, d + '.json'], check=True, capture_output=True)
    n = len(json.load(open(d + '.json'))['comparison']['allDiffs'])
    print(name, 'diffs=%d' % n, 'DETECTED' if n else 'MISSED'); ok += bool(n)
print('detected %d/%d' % (ok, len(muts)))
