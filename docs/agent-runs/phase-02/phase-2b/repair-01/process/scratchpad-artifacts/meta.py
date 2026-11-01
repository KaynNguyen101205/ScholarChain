import json
B='/home/namkhanh/ScholarChain/'
d=json.load(open(B+'project/target/scala-2.12/sbt-1.0/update/update_cache_2.12/output'))
s=set()
names=[]
for c in d['configurations']:
    n=c['configuration']['name'] if isinstance(c['configuration'],dict) else c['configuration']
    names.append((n,len(c['modules'])))
    for m in c['modules']:
        if m.get('evicted'): continue
        s.add((m['module']['organization'],m['module']['name'],m['module']['revision']))
print(names,len(s))
open(B+'target/phase-2b-logs/deps/resolved-meta.tsv','w').write(''.join('%s:%s\t%s\n'%(a,b,c) for a,b,c in sorted(s)))
