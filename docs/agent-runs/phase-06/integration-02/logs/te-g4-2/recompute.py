# TE-G4-2 independent recomputation (read-only over inputs and outputs).
# Usage: python3 -I recompute.py <cohort> <j09OutputDir> <j11RunDir> <windowStart> <windowEnd> <dumpDir> <outJson>
# Rules applied here are written from record 00 section 2 (owner G4 rule) and the
# dblp-source-projection-v0 text (integration-01 record 20 section 2). No ScholarChain code is used.
import sys, os, json, glob, hashlib, itertools, collections

cohort, j09, j11, ws, we, dump, outp = sys.argv[1:8]
ws, we = int(ws), int(we)
C = collections.Counter
problems = []


def sha(path):
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for b in iter(lambda: f.read(1 << 20), b''):
            h.update(b)
    return 'sha256:' + h.hexdigest()


def jl(paths):
    out = []
    for p in sorted(paths):
        with open(p) as f:
            for line in f:
                if line.strip():
                    out.append(json.loads(line))
    return out


# ---------------- bindings ----------------
man_path = os.path.join(j09, 'graph-export-manifest.json')
man = json.load(open(man_path))
binding = {'j09ManifestSha256': sha(man_path)}
bad_files = [f['path'] for f in man['run']['files'] if sha(os.path.join(j09, f['path'])) != f['sha256']
             or os.path.getsize(os.path.join(j09, f['path'])) != f['bytes']]
binding['j09FilesListed'] = len(man['run']['files'])
binding['j09FilesMismatch'] = bad_files
listed = {f['path'] for f in man['run']['files']}
on_disk = {os.path.relpath(p, j09) for t in ('works', 'authorships', 'pairs', 'teams')
           for p in glob.glob(os.path.join(j09, t, '**', 'part-*'), recursive=True)}
binding['j09UnlistedPartFiles'] = sorted(on_disk - listed)
binding['j09ListedMissing'] = sorted(listed - on_disk)
comp_path = os.path.join(j11, 'resolution-run-completion.json')
comp = json.load(open(comp_path))
binding['j11CompletionSha256'] = sha(comp_path)
binding['j11RunId'] = comp['runId']
binding['j11Snapshot'] = comp['snapshot']
aut_art = [a for a in comp['artifacts'] if a['artifact'] == 'AUTHORSHIPS'][0]
binding['j11AuthorshipFilesMismatch'] = [f['path'] for f in aut_art['files']
                                         if sha(os.path.join(j11, f['path'])) != f['sha256']]
ups = {u['role']: u for u in comp['upstreams']}
dblp_up, oa_up = ups['DBLP_EXTRACT'], ups['SOURCE_NORMALIZE']
binding['dblpExtract'] = [dblp_up['runId'], dblp_up['snapshot']]
binding['j09Upstream'] = [man['run']['upstream']['runId'], man['run']['upstream']['snapshot']]
binding['j09ExportRunId'] = man['run']['exportRunId']
if binding['dblpExtract'] != binding['j09Upstream']:
    problems.append('DBLP_EXTRACT binding differs from J09 upstream')

# ---------------- J09 inputs ----------------
tbl = lambda t: jl(glob.glob(os.path.join(j09, t, '**', 'part-*'), recursive=True))
works = tbl('works'); auths = tbl('authorships'); pairs = tbl('pairs')
work = {}
for w in works:
    if w['workId'] in work:
        problems.append('duplicate work ' + w['workId'])
    work[w['workId']] = w
# mention rows: from J09 authorships; cross-checked against works[].authors
mention = {}
integ_mention = collections.defaultdict(list)  # workId -> reasons
for a in auths:
    m, wid = a['mentionId'], a['workId']
    if m is None:
        integ_mention[wid].append('NULL_MENTION_ID'); continue
    if m in mention:
        integ_mention[wid].append('DUPLICATE_MENTION ' + m)
    if wid not in work:
        integ_mention[wid].append('MENTION_WORK_NOT_IN_EXPORT ' + m); continue
    if a['year'] != work[wid]['year']:
        integ_mention[wid].append('MENTION_YEAR_MISMATCH ' + m)
    mention[m] = a
from_works = {(au['mentionId'], w['workId']) for w in works for au in w['authors']}
from_auths = {(a['mentionId'], a['workId']) for a in auths}
if from_works != from_auths:
    problems.append('works.authors vs authorships mention sets differ: %d vs %d'
                    % (len(from_works - from_auths), len(from_auths - from_works)))
by_work = collections.defaultdict(list)
for m, a in mention.items():
    by_work[a['workId']].append(m)
j08 = {}
integ_pair = collections.defaultdict(list)
for p in pairs:
    a_, b_, wid = p['mentionIdA'], p['mentionIdB'], p['workId']
    if a_ == b_:
        integ_pair[wid].append('SELF_PAIR'); continue
    if a_ not in mention or b_ not in mention or mention[a_]['workId'] != wid or mention[b_]['workId'] != wid:
        integ_pair[wid].append('DANGLING_MENTION'); continue
    if wid not in work or p['year'] != work[wid]['year']:
        integ_pair[wid].append('YEAR_MISMATCH'); continue
    k = (wid, min(a_, b_), max(a_, b_))
    if k in j08:
        integ_pair[wid].append('DUPLICATE_J08_PAIR')
    j08[k] = p

# ---------------- J11 + projection dblp-source-projection-v0 ----------------
j11rows = jl([os.path.join(j11, f['path']) for f in aut_art['files']])
if len(j11rows) != aut_art['records']:
    problems.append('J11 AUTHORSHIPS count %d != completion %d' % (len(j11rows), aut_art['records']))
proj = C(); inscope = collections.defaultdict(list)
export_works = set(work); export_mentions = set(mention)
for r in j11rows:
    src = r['provenance']['sources']
    if len(src) != 1:
        proj['SOURCE_REF_COUNT_INVALID'] += 1; continue
    st, sn = src[0]['sourceType'], src[0]['snapshot']
    if st == 'DBLP':
        if sn != dblp_up['snapshot']:
            proj['DBLP_SNAPSHOT_NOT_BOUND'] += 1; continue
        inscope[r['mentionId']].append(r)
    elif st == 'OPENALEX':
        if sn != oa_up['snapshot']:
            proj['NON_DBLP_SNAPSHOT_UNDECLARED'] += 1
        elif r['mentionId'] in export_mentions or r['workId'] in export_works:
            proj['NON_DBLP_ROW_IN_EXPORT'] += 1
        else:
            proj['EXCLUDED_OPENALEX'] += 1
    else:
        proj['SOURCE_TYPE_UNDECLARED'] += 1
mapping = {}
for m, rows in inscope.items():
    if len(rows) > 1:
        proj['DUPLICATE_DBLP_MAPPING'] += len(rows); continue
    r = rows[0]
    if m not in mention:
        proj['UNEXPECTED_DBLP_MENTION'] += 1; continue
    if mention[m]['workId'] != r['workId']:
        proj['DBLP_WORK_MISMATCH'] += 1; continue
    proj['MATCHED'] += 1
    status = r['resolution'] if r['resolution'] is not None else 'UNCOVERED'
    if status == 'ACCEPTED' and not r['researcherId']:
        problems.append('malformed ACCEPTED row without researcherId ' + m)
    if status != 'ACCEPTED' and r['researcherId']:
        problems.append('non-ACCEPTED row with researcherId ' + m)
    if r['year'] != mention[m]['year'] or r['position'] != mention[m]['position']:
        problems.append('J11 row year/position differs from J09 for ' + m)
    mapping[m] = (status, r['researcherId'])
proj['MISSING_DBLP_MAPPING'] = sum(1 for m in mention if m not in mapping)

# ---------------- G4 per work ----------------
mention_status = C(mapping[m][0] for m in mention if m in mapping)
work_rows = {}
excluded = {}
for wid, w in work.items():
    ms = by_work.get(wid, [])
    reasons = []
    if integ_mention.get(wid):
        reasons.append('INCOMPLETE_INTEGRITY_REJECTED_MENTION')
    if integ_pair.get(wid):
        reasons.append('INCOMPLETE_INTEGRITY_REJECTED_PAIR')
    if not ms:
        reasons.append('NO_AUTHOR_MENTIONS')
    if reasons:
        excluded[wid] = reasons
    nonacc = [m for m in ms if mapping.get(m, ('MISSING', None))[0] != 'ACCEPTED']
    work_rows[wid] = {'mentions': len(ms), 'nonAccepted': len(nonacc),
                      'coverage': 'NO_MENTIONS' if not ms else ('RESOLVED_SUBSET' if nonacc else 'COMPLETE'),
                      'status': 'EXCLUDED' if reasons else 'INCLUDED', 'reasons': reasons,
                      'distinctResearchers': len({mapping[m][1] for m in ms if mapping.get(m, ('',))[0] == 'ACCEPTED'})}
incomplete_works = sorted(w for w, r in work_rows.items() if r['nonAccepted'] > 0)

cands = {}
cand_status = C(); unresolved_by_pairstatus = C(); unresolved_by_endpoint = C()
j08_missing = []
for wid, ms in by_work.items():
    for a_, b_ in itertools.combinations(sorted(ms), 2):
        sa, ra = mapping[a_]; sb, rb = mapping[b_]
        present = (wid, a_, b_) in j08
        if not present:
            j08_missing.append((wid, a_, b_))
        if wid in excluded:
            st = 'PAIR_ON_EXCLUDED_WORK'
        elif sa != 'ACCEPTED' or sb != 'ACCEPTED':
            st = 'PAIR_EXCLUDED_UNRESOLVED_ENDPOINT'
            unresolved_by_pairstatus['+'.join(sorted([sa, sb]))] += 1
            for s in (sa, sb):
                if s != 'ACCEPTED':
                    unresolved_by_endpoint[s] += 1
        elif ra == rb:
            st = 'PAIR_EXCLUDED_CANONICAL_SELF_PAIR'
        else:
            st = 'PAIR_KEPT'
        cand_status[st] += 1
        cands[(wid, a_, b_)] = {'status': st, 'resA': sa, 'resB': sb, 'ridA': ra, 'ridB': rb,
                                'canA': min(ra, rb) if st in ('PAIR_KEPT', 'PAIR_EXCLUDED_CANONICAL_SELF_PAIR') else None,
                                'canB': max(ra, rb) if st in ('PAIR_KEPT', 'PAIR_EXCLUDED_CANONICAL_SELF_PAIR') else None,
                                'j08': present}
j08_not_candidate = [k for k in j08 if k not in cands]

contrib = collections.defaultdict(list)  # (wid, A, B) -> kept candidates
for (wid, a_, b_), c in cands.items():
    if c['status'] == 'PAIR_KEPT':
        contrib[(wid, c['canA'], c['canB'])].append((a_, b_))
consolidations = sum(len(v) - 1 for v in contrib.values())
contrib_works_with_consolidation = sorted(k for k, v in contrib.items() if len(v) > 1)

window = '%d-%d' % (ws, we)
edges = collections.defaultdict(set)
contrib_in_window = {}
contrib_out_window = []
for (wid, A, B), v in contrib.items():
    y = work[wid]['year']
    if ws <= y <= we:
        edges[(A, B)].add(wid); contrib_in_window[(wid, A, B)] = v
    else:
        contrib_out_window.append((wid, A, B, y))
edge_rows = {}
for (A, B), ws_ in edges.items():
    ys = [work[w]['year'] for w in ws_]
    edge_rows[(window, A, B)] = {'weight': len(ws_), 'firstYear': min(ys), 'lastYear': max(ys),
                                 'supportingWorkIds': sorted(ws_)}

out_of_window_works = sorted(w for w in work if not ws <= work[w]['year'] <= we)

# ---------------- compare with materialized outputs ----------------
D = lambda t: jl([os.path.join(dump, t + '.jsonl')])
mat_edges = D('coauthor-edges'); mat_ev = D('edge-evidence'); mat_cand = D('mention-pair-candidates')
mat_wi = D('work-inclusion'); r4v = D('r4-edge-verification'); r4f = D('r4-failing-evidence')
diffs = []
me = {}
for e in mat_edges:
    k = (e['window'], e['researcherA'], e['researcherB'])
    if k in me:
        diffs.append('duplicate materialized edge %s' % (k,))
    me[k] = e
    if not e['researcherA'] < e['researcherB']:
        diffs.append('edge not canonically ordered %s' % e['edgeId'])
    if (e['windowStart'], e['windowEnd']) != (ws, we):
        diffs.append('edge window fields %s' % e['edgeId'])
missing = sorted(set(edge_rows) - set(me)); extra = sorted(set(me) - set(edge_rows))
diffs += ['MISSING_EDGE %s' % (k,) for k in missing] + ['EXTRA_EDGE %s' % (k,) for k in extra]
field_diffs = 0
for k in set(edge_rows) & set(me):
    e, r = me[k], edge_rows[k]
    got = {'weight': e['weight'], 'firstYear': e['firstYear'], 'lastYear': e['lastYear'],
           'supportingWorkIds': sorted(e['supportingWorkIds'])}
    if got != r:
        field_diffs += 1; diffs.append('EDGE_FIELDS %s exp=%s got=%s' % (k, r, got))
edge_ids = [e['edgeId'] for e in mat_edges]
if len(set(edge_ids)) != len(edge_ids):
    diffs.append('duplicate edgeIds')
# evidence
ev_keys = C(); ev_mpairs = set()
for v in mat_ev:
    k = (v['window'], v['researcherA'], v['researcherB'])
    ck = (v['workId'], v['researcherA'], v['researcherB'])
    ev_keys[ck] += 1
    mp = (v['workId'], min(v['mentionIdA'], v['mentionIdB']), max(v['mentionIdA'], v['mentionIdB']))
    ev_mpairs.add(mp)
    if k not in me or me[k]['edgeId'] != v['edgeId']:
        diffs.append('EVIDENCE_EDGE_LINK %s %s' % (v['edgeId'], v['workId']))
    c = cands.get(mp)
    if c is None or c['status'] != 'PAIR_KEPT' or (c['canA'], c['canB']) != (v['researcherA'], v['researcherB']):
        diffs.append('EVIDENCE_NOT_KEPT_CANDIDATE %s %s' % (v['edgeId'], mp))
    exp_ma = mapping[v['mentionIdA']]; exp_mb = mapping[v['mentionIdB']]
    if (v['resolutionA'], v['researcherIdA'], v['resolutionB'], v['researcherIdB']) != (exp_ma[0], exp_ma[1], exp_mb[0], exp_mb[1]):
        diffs.append('EVIDENCE_MAPPING_FIELDS %s' % v['edgeId'])
    if v['workYear'] != work[v['workId']]['year'] or not v['j08PairPresent']:
        diffs.append('EVIDENCE_YEAR_OR_J08 %s' % v['edgeId'])
    lineage = (v['exportRunId'], v['exportManifestSha256'], v['dblpExtractRunId'], v['dblpExtractSnapshot'],
               v['resolutionRunId'], v['resolutionSnapshot'], v['resolutionPolicySha256'], v['projectionRule'])
    explin = (binding['j09ExportRunId'], binding['j09ManifestSha256'], dblp_up['runId'], dblp_up['snapshot'],
              comp['runId'], comp['snapshot'], comp['policySha256'], 'dblp-source-projection-v0')
    if lineage != explin:
        diffs.append('EVIDENCE_LINEAGE %s %s' % (v['edgeId'], lineage))
    if v['workMentionPairCount'] != len(contrib_in_window.get(ck, [])):
        diffs.append('EVIDENCE_WORK_MENTION_PAIR_COUNT %s %s exp=%d got=%d' % (v['edgeId'], v['workId'], len(contrib_in_window.get(ck, [])), v['workMentionPairCount']))
dup_ev = [k for k, n in ev_keys.items() if n > 1]
diffs += ['EVIDENCE_DUPLICATE_CONTRIBUTION %s' % (k,) for k in dup_ev]
exp_contribs = set(contrib_in_window)
diffs += ['EVIDENCE_MISSING_CONTRIBUTION %s' % (k,) for k in sorted(exp_contribs - set(ev_keys))]
diffs += ['EVIDENCE_EXTRA_CONTRIBUTION %s' % (k,) for k in sorted(set(ev_keys) - exp_contribs)]
# candidates table
mc = {}
for r in mat_cand:
    mc[(r['workId'], r['mentionIdA'], r['mentionIdB'])] = r
cand_diff = []
for k in set(cands) | set(mc):
    if k not in cands or k not in mc:
        cand_diff.append('CANDIDATE_SET %s' % (k,)); continue
    c, r = cands[k], mc[k]
    if (c['status'], c['resA'], c['resB'], c['j08'], c['canA'], c['canB']) != (
            r['pairStatus'], r['resolutionA'], r['resolutionB'], r['j08PairPresent'],
            r.get('canonicalResearcherA'), r.get('canonicalResearcherB')):
        cand_diff.append('CANDIDATE_FIELDS %s exp=%s got=%s' % (k, c, {x: r.get(x) for x in (
            'pairStatus', 'resolutionA', 'resolutionB', 'j08PairPresent', 'canonicalResearcherA', 'canonicalResearcherB')}))
diffs += cand_diff
# work-inclusion
wi_diff = []
for r in mat_wi:
    x = work_rows.get(r['workId'])
    if x is None:
        wi_diff.append('WORK_EXTRA ' + r['workId']); continue
    got = (r['mentionCount'], r['nonAcceptedMentionCount'], r['resolutionCoverage'], r['status'],
           sorted(r['exclusionReasons'] or []), r['distinctResearcherCount'], r['year'])
    exp = (x['mentions'], x['nonAccepted'], x['coverage'], x['status'], sorted(x['reasons']),
           x['distinctResearchers'], work[r['workId']]['year'])
    if got != exp:
        wi_diff.append('WORK_FIELDS %s exp=%s got=%s' % (r['workId'], exp, got))
    for s, f in (('UNRESOLVED', 'unresolvedMentionIds'), ('CONFLICT', 'conflictMentionIds'),
                 ('REJECTED', 'mappingRejectedMentionIds'), ('UNCOVERED', 'uncoveredMentionIds')):
        e_ids = sorted(m for m in by_work.get(r['workId'], []) if mapping[m][0] == s)
        if sorted(r[f] or []) != e_ids:
            wi_diff.append('WORK_%s_IDS %s' % (s, r['workId']))
wi_diff += ['WORK_MISSING ' + w for w in set(work) - {r['workId'] for r in mat_wi}]
diffs += wi_diff
# R4 summary
summ = json.load(open('/home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/attempt2/' + cohort + '/r4/r4-verification-summary.json'))
r4 = {k: summ[k] for k in ('status', 'edgeTableRows', 'totalEdges', 'verifiedEdges', 'failedEdges',
                           'orphanEvidenceKeys', 'evidenceRows', 'failingEvidenceRows')}
r4['violations'] = summ['violations']
r4['lineageAllPassed'] = all(x['passed'] for x in summ['lineage']) and all(x['passed'] for x in summ['contentLineage'])
r4['edgeVerificationRows'] = len(r4v)
r4['edgeVerificationEdgeIdsEqualEdgeTable'] = sorted(x['edgeId'] for x in r4v) == sorted(edge_ids)
r4['edgeVerificationAllVerified'] = C(str(x.get('verified', x.get('status'))) for x in r4v)
r4['failingEvidenceTableRows'] = len(r4f)
if r4['verifiedEdges'] != len(edge_rows) or r4['totalEdges'] != len(edge_rows):
    diffs.append('R4_SUMMARY_COUNTS verified=%s total=%s recomputed=%d' % (r4['verifiedEdges'], r4['totalEdges'], len(edge_rows)))
if r4['failingEvidenceRows'] != 0 or len(r4f) != 0:
    diffs.append('R4_FAILING_EVIDENCE_NONEMPTY')
if r4['evidenceRows'] != len(mat_ev) or len(mat_ev) != len(exp_contribs):
    diffs.append('R4_EVIDENCE_ROWS summary=%s table=%d recomputed=%d' % (r4['evidenceRows'], len(mat_ev), len(exp_contribs)))

res = {
    'cohort': cohort, 'window': window, 'binding': binding, 'inputProblems': problems,
    'counts': {
        'works': len(work), 'mentions': len(mention), 'j08Pairs': len(pairs), 'j08PairsDistinct': len(j08),
        'j11AuthorshipRows': len(j11rows), 'projection': dict(proj),
        'mentionStatus': dict(mention_status),
        'integrityRejectedMentionWorks': len(integ_mention), 'integrityRejectedPairWorks': len(integ_pair),
        'worksExcluded': len(excluded), 'excludedReasons': dict(C(r for v in excluded.values() for r in v)),
        'incompleteWorks': len(incomplete_works),
        'coverage': dict(C(r['coverage'] for r in work_rows.values())),
        'worksOutsideWindow': [(w, work[w]['year'], len(by_work.get(w, []))) for w in out_of_window_works],
        'candidates': len(cands), 'candidateStatus': dict(cand_status),
        'unresolvedCandidatesByEndpointStatusPair': dict(unresolved_by_pairstatus),
        'unresolvedEndpointsByStatus': dict(unresolved_by_endpoint),
        'candidatesWithoutJ08': len(j08_missing), 'j08PairsNotCandidate': len(j08_not_candidate),
        'keptCandidates': cand_status['PAIR_KEPT'], 'contributions': len(contrib),
        'consolidations': consolidations, 'consolidatedContributions': [list(k) for k in contrib_works_with_consolidation],
        'contributionsInWindow': len(contrib_in_window), 'contributionsOutsideWindow': contrib_out_window,
        'edges': len(edge_rows), 'totalWeight': sum(r['weight'] for r in edge_rows.values()),
        'weightHistogram': dict(sorted(C(r['weight'] for r in edge_rows.values()).items())),
        'distinctResearchersOnEdges': len({x for k in edge_rows for x in k[1:]}),
    },
    'materialized': {'edges': len(mat_edges), 'totalWeight': sum(e['weight'] for e in mat_edges),
                     'evidenceRows': len(mat_ev), 'candidateRows': len(mat_cand), 'workRows': len(mat_wi)},
    'comparison': {'missingEdges': len(missing), 'extraEdges': len(extra), 'edgeFieldDiffs': field_diffs,
                   'candidateDiffs': len(cand_diff), 'workInclusionDiffs': len(wi_diff),
                   'evidenceDuplicateContrib': len(dup_ev), 'allDiffs': diffs},
    'r4': r4,
}
json.dump(res, open(outp, 'w'), indent=1, sort_keys=True, default=str)
print(json.dumps({'cohort': cohort, 'counts': {k: v for k, v in res['counts'].items() if k not in ('consolidatedContributions', 'contributionsOutsideWindow')},
                  'materialized': res['materialized'], 'comparison': {k: v for k, v in res['comparison'].items() if k != 'allDiffs'},
                  'nDiffs': len(diffs), 'firstDiffs': diffs[:20], 'problems': problems, 'binding': binding, 'r4': r4}, indent=1, default=str))
