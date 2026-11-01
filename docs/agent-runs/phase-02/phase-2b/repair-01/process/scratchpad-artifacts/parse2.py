import json,glob,os
O='/home/namkhanh/ScholarChain/target/phase-2b-logs/deps/osv-transitive/'
for f in sorted(glob.glob(O+'*.json')):
    d=json.load(open(f)); pv=os.path.basename(f)[:-5]; print(pv,len(d.get('vulns',[])))
    name,_,ver=pv.replace('__',':',1).rpartition('__')
    for v in d.get('vulns',[]):
        fx=[e['fixed'] for a in v.get('affected',[]) if a['package']['name']==name for r in a.get('ranges',[]) for e in r.get('events',[]) if 'fixed' in e]
        cve=[a for a in v.get('aliases',[]) if a.startswith('CVE')]
        print('   ',v['id'],cve,v.get('database_specific',{}).get('severity'),'fixed',fx,(v.get('summary') or '')[:80])
