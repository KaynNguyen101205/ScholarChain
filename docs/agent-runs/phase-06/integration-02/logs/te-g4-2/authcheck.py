# Independent check of canonical-authorships against J09 mentions + projected J11 ACCEPTED rows.
import json, glob, os, sys, collections
c, j09, j11, dump = sys.argv[1:5]
ms = {}
for p in glob.glob(os.path.join(j09, 'authorships', '**', 'part-*'), recursive=True):
    for l in open(p):
        if l.strip(): r = json.loads(l); ms[r['mentionId']] = r['workId']
exp = collections.defaultdict(set)
for p in glob.glob(os.path.join(j11, 'ResearcherResolutionJob/output/authorships/part-*')):
    for l in open(p):
        if not l.strip(): continue
        r = json.loads(l)
        if r['provenance']['sources'][0]['sourceType'] == 'DBLP' and r['mentionId'] in ms and r['resolution'] == 'ACCEPTED':
            exp[(r['workId'], r['researcherId'])].add(r['mentionId'])
got = {}
for l in open(os.path.join(dump, 'canonical-authorships.jsonl')):
    r = json.loads(l); got[(r['canonicalWorkId'], r['researcherId'])] = set(r['supportingMentionIds'])
print(c, 'expected', len(exp), 'got', len(got), 'distinctResearchers', len({k[1] for k in exp}),
      'equal', {k: sorted(v) for k, v in exp.items()} == {k: sorted(v) for k, v in got.items()})
