import json,csv,collections
O='/home/namkhanh/ScholarChain/target/phase-2b-logs/deps/'
ids={}; 
for src,pkg,v in csv.reader(open(O+'shaded-modules.tsv'),delimiter='\t'):
    d=json.load(open(O+'osv-shaded/%s__%s.json'%(pkg.replace(':','__'),v)))
    vs=d.get('vulns',[])
    if d.get('next_page_token'): print('PAGED',pkg)
    if vs:
        sev=collections.Counter(x.get('database_specific',{}).get('severity') for x in vs)
        print(src,pkg,v,len(vs),dict(sev))
        for x in vs:
            s=x.get('database_specific',{}).get('severity')
            ids.setdefault(x['id'],(s,src))
            if s in('CRITICAL',):
                fx=sorted({e['fixed'] for a in x.get('affected',[]) if a['package']['name']==pkg for r in a.get('ranges',[]) for e in r.get('events',[]) if 'fixed' in e})
                print('    ',x['id'],[a for a in x.get('aliases',[]) if a.startswith('CVE')],s,fx,(x.get('summary') or '')[:80])
print(len(ids),collections.Counter(s for s,_ in ids.values()))
