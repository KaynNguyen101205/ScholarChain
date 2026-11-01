import json,glob,os
O='/home/namkhanh/ScholarChain/target/phase-2b-logs/deps/'
M=json.load(open(O+'resolved-modules.json'))
tot={}
print('== non-provided, non-test (bundled/runtime):')
for m in M:
    if any(s.endswith(':compile') or s.endswith(':runtime') for s in m['in']):
        print('  ',m['o'],m['n'],m['v'],[s for s in m['in'] if not s.endswith(':test')])
print('== test-only:')
for m in M:
    if all(s.endswith(':test') for s in m['in']): print('  ',m['o'],m['n'],m['v'])
print('== hits')
import collections
sev=collections.Counter(); hits=0
for m in M:
    pkg=m['o']+':'+m['n']; f=O+'osv-resolved/%s__%s__%s.json'%(m['o'],m['n'],m['v'])
    if not os.path.exists(f): print('MISSING',pkg);continue
    d=json.load(open(f)); vs=d.get('vulns',[])
    if d.get('next_page_token'): print('PAGED',pkg)
    if not vs: continue
    hits+=1
    print(pkg,m['v'],m['in'] if len(m['in'])<4 else m['in'][:3]+['...'],len(vs))
    for v in vs:
        s=v.get('database_specific',{}).get('severity'); sev[s]+=1
        fx=sorted({e['fixed'] for a in v.get('affected',[]) if a['package']['name']==pkg for r in a.get('ranges',[]) for e in r.get('events',[]) if 'fixed' in e})
        cve=[a for a in v.get('aliases',[]) if a.startswith('CVE')]
        print('    ',v['id'],cve,s,'fixed',fx,(v.get('summary') or '')[:70])
print('modules with hits',hits,'of',len(M),sev)
