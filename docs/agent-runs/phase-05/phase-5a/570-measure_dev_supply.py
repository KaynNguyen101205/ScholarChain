"""Read-only: measure development-pair supply under er-evaluation-v1 §10 (a)-(d). Prints counts only."""
import glob, importlib.util, os, sys, collections
POOL = "/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/pool"
spec = importlib.util.spec_from_file_location("bb", os.path.join(POOL, "build_blind_package_b2.py"))
bb = importlib.util.module_from_spec(spec); spec.loader.exec_module(bb)
cfg = bb.load(os.path.join(POOL, "blind-package-b2-01.config.json"))
H_K, H_P, H_rec, all4e, _ = bb.heldout_set(cfg)
base, rows = bb.verify_candidate_run(cfg["base_run"], cfg["expect_base_completion_sha256"])
up = base["upstreams"]; dirs = {}
for role, comp in (("DBLP_EXTRACT", "run-completion.json"), ("SOURCE_NORMALIZE", "source-run-completion.json")):
    hits = glob.glob(os.path.join(cfg["upstream_root"], "**", "run=" + up[role]["runId"], comp), recursive=True)
    assert len(hits) == 1; d = os.path.dirname(hits[0]); bb.verify_upstream_dir(role, d, up[role]); dirs[role] = d
side_works, _ = bb.load_side(dirs["DBLP_EXTRACT"], dirs["SOURCE_NORMALIZE"])
snap = {"DBLP": up["DBLP_EXTRACT"]["snapshot"], "OPENALEX": up["SOURCE_NORMALIZE"]["snapshot"]}
info = {}
for c in rows:
    L, el = bb.resolve(c, "left", side_works, snap); R, er = bb.resolve(c, "right", side_works, snap)
    if el or er: continue
    K, P = bb.key_of(c, L, R)
    if K: info[c["candidateId"]] = (c["subjectKind"], K, P)
issued = [l.strip() for l in open(os.path.join(POOL, "blind-package-b2-01.membership.txt")) if l.strip()]
heldout_ids = set(l.strip() for l in open(cfg["heldout_membership"]) if l.strip())
assert all(i in info for i in issued)
S_K = set(H_K) | {info[i][1] for i in issued}
S_P = set(H_P) | {info[i][2] for i in issued}
S_D = set(H_rec["DBLP"]) | {info[i][2][0] for i in issued}
S_O = set(H_rec["OPENALEX"]) | {info[i][2][1] for i in issued}
excl = collections.Counter(); kept = collections.Counter()
for cid, (kind, K, P) in info.items():
    if cid in heldout_ids or cid in issued: excl[("a_member", kind)] += 1
    elif K in S_K or P in S_P: excl[("b_K_or_P", kind)] += 1
    elif P[0] in S_D or P[1] in S_O: excl[("c_record_overlap", kind)] += 1
    else: kept[kind] += 1
print("base rows", len(rows), "resolved", len(info))
print("protected sets: K", len(S_K), "P", len(S_P), "DBLP records", len(S_D), "OpenAlex works", len(S_O))
print("DBLP records in base run sides:", len({v[2][0] for v in info.values()}), "OpenAlex works:", len({v[2][1] for v in info.values()}))
for k in sorted(excl): print("excluded", k, excl[k])
print("development supply after (a)-(c) (d is a subset of b/c):", dict(kept))
