import json,glob,os,re,sys
import xml.etree.ElementTree as ET
O='/home/namkhanh/ScholarChain/target/phase-2b-logs/deps'
print("== maven metadata")
for f in sorted(glob.glob(O+'/maven/*.xml')):
    r=ET.parse(f).getroot()
    vs=[v.text for v in r.findall('.//versions/version')]
    lat=r.findtext('.//latest'); rel=r.findtext('.//release'); upd=r.findtext('.//lastUpdated')
    print(os.path.basename(f).replace('.maven-metadata.xml',''),'latest',lat,'release',rel,'updated',upd,'n',len(vs))
    print('   tail:',vs[-14:])
print("== control")
for f in sorted(glob.glob(O+'/osv-control/*.json')):
    d=json.load(open(f)); print(os.path.basename(f),[v['id'] for v in d.get('vulns',[])])
print("== package-wide")
for f in sorted(glob.glob(O+'/osv-package/*.json')):
    d=json.load(open(f)); vs=d.get('vulns',[])
    print(os.path.basename(f),len(vs),'next_page' if d.get('next_page_token') else '')
    for v in vs:
        name=os.path.basename(f)[:-5].replace('__',':')
        rs=[]
        for a in v.get('affected',[]):
            if a.get('package',{}).get('name')!=name: continue
            for rg in a.get('ranges',[]):
                rs.append([ {k:x for k,x in e.items()} for e in rg.get('events',[])])
        sev=v.get('database_specific',{}).get('severity')
        print('  ',v['id'],sev,v.get('aliases'),(v.get('summary') or '')[:90],rs,'withdrawn' if v.get('withdrawn') else '')
