import json,os,time
B='/home/namkhanh/ScholarChain/'
O=B+'target/phase-2b-logs/deps/'
P={'core':'modules/core/target/scala-3.3.9/update/update_cache_3/output','core212':'.variants/core212/target/scala-2.12/update/update_cache_2.12/output','hadoop':'modules/hadoop/target/scala-3.3.9/update/update_cache_3/output','sparkAnalytics':'modules/spark/target/scala-2.12/update/update_cache_2.12/output','services':'modules/services/target/scala-3.3.9/update/update_cache_3/output'}
res={}
for p,f in P.items():
    d=json.load(open(B+f))
    print(p,time.strftime('%F %T',time.localtime(os.path.getmtime(B+f))),'top keys',list(d.keys())[:6] if isinstance(d,dict) else type(d))
    cfgs=d['configurations']
    for c in cfgs:
        name=c['configuration']['name'] if isinstance(c['configuration'],dict) else c['configuration']
        if name not in('compile','runtime','provided','test'): continue
        mods=[(m['module']['organization'],m['module']['name'],m['module']['revision']) for m in c['modules'] if not m.get('evicted')]
        print('   ',name,len(mods))
        for x in mods: res.setdefault(x,set()).add(p+':'+name)
json.dump([{'o':k[0],'n':k[1],'v':k[2],'in':sorted(v)} for k,v in sorted(res.items())],open(O+'resolved-modules.json','w'),indent=0)
print('unique',len(res))
with open(O+'resolved-modules.tsv','w') as f:
    for k in sorted(res): f.write('%s:%s\t%s\n'%(k[0],k[1],k[2]))
