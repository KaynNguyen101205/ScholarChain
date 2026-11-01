import json,glob,os,collections
O='/home/namkhanh/ScholarChain/target/phase-2b-logs/deps/'
for d_ in ('osv-meta','osv-resolved'):
    ids={}; 
    for f in sorted(glob.glob(O+d_+'/*.json')):
        d=json.load(open(f)); 
        if d.get('next_page_token'): print('PAGED',f)
        for v in d.get('vulns',[]):
            ids.setdefault(v['id'],[v.get('database_specific',{}).get('severity'),set()])[1].add(os.path.basename(f)[:-5])
            if d_=='osv-meta':
                name=os.path.basename(f)[:-5].replace('__',':',1).rsplit('__',1)[0]
                fx=sorted({e['fixed'] for a in v.get('affected',[]) if a['package']['name']==name for r in a.get('ranges',[]) for e in r.get('events',[]) if 'fixed' in e})
                print(os.path.basename(f)[:-5],v['id'],[a for a in v.get('aliases',[]) if a.startswith('CVE')],v.get('database_specific',{}).get('severity'),fx,(v.get('summary') or '')[:70])
    print(d_,'unique ids',len(ids),collections.Counter(s for s,_ in ids.values()))
