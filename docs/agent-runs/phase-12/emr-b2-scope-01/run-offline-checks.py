import pathlib,subprocess,hashlib,json,os,time,re,concurrent.futures
e=pathlib.Path(__file__).resolve().parent
root=pathlib.Path('/home/namkhanh/ScholarChain')
base=e/'baseline';cand=e/'candidate'
pre=json.loads((e/'pre-state.json').read_text())
env={k:v for k,v in os.environ.items() if not k.startswith(('AWS_','TF_'))}
env['PYTHONDONTWRITEBYTECODE']='1'
results={}
def run(name,args,cwd,project=None,timeout=600):
 en=env.copy()
 if project:en['CLAUDE_PROJECT_DIR']=str(project)
 else:en.pop('CLAUDE_PROJECT_DIR',None)
 t=time.monotonic()
 r=subprocess.run(args,cwd=cwd,env=en,capture_output=True,text=True,timeout=timeout)
 (e/(name+'.log')).write_text(r.stdout+r.stderr)
 return {'exitCode':r.returncode,'elapsedSeconds':round(time.monotonic()-t,3),'log':name+'.log','summary':(r.stdout+r.stderr).splitlines()[-3:]}
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
 jobs={pool.submit(run,n,['bash',str(p/'.claude/hooks/test-guard.sh')],p):n for n,p in [('baseline-guard',base),('candidate-guard',cand)]}
 for f in concurrent.futures.as_completed(jobs):
  n=jobs[f];results[n]=f.result();print(n,json.dumps(results[n]),flush=True)
for n,p in [('baseline-validator',base),('candidate-validator',cand)]:
 results[n]=run(n,['bash',str(p/'.claude/hooks/validate-agent-files.sh')],p,p)
 print(n,json.dumps(results[n]),flush=True)
syntax=[];modes=[];jsons=[]
for p in (base,cand):
 for f in sorted((p/'.claude/hooks').glob('*.sh')):
  r=subprocess.run(['bash','-n',str(f)],capture_output=True,text=True,env=env)
  syntax.append({'copy':p.name,'path':str(f.relative_to(p)),'exitCode':r.returncode,'stderr':r.stderr})
  modes.append({'copy':p.name,'path':str(f.relative_to(p)),'executable':os.access(f,os.X_OK),'mode':oct(f.stat().st_mode & 0o777)})
 for rel in ['.claude/settings.json','.mcp.json']:
  json.loads((p/rel).read_text());jsons.append({'copy':p.name,'path':rel,'parsed':True})
results['shellSyntax']=syntax;results['executableModes']=modes;results['jsonParsing']=jsons
roles=[f.stem for f in (cand/'.claude/agents').glob('*.md')]
focus=[]
def guard(copy,tool,role,rel,expected):
 payload={'tool_name':tool,'agent_type':role,'agent_id':'simulated-scope-agent','cwd':str(copy),'tool_input':{'file_path':str(copy/rel)}}
 for cwd in [copy,pathlib.Path('/'),pathlib.Path('/tmp')]:
  en=env.copy();en['CLAUDE_PROJECT_DIR']=str(copy)
  r=subprocess.run(['bash',str(copy/'.claude/hooks/guard-dangerous.sh')],input=json.dumps(payload),text=True,capture_output=True,env=en,cwd=cwd)
  focus.append({'copy':copy.name,'tool':tool,'role':role,'relativePath':rel,'processCwd':str(cwd),'expected':expected,'observed':r.returncode,'pass':r.returncode==expected,'stderr':r.stderr.strip()})
for tool in ['Write','Edit']:
 guard(base,tool,'infra-engineer','infra/emr-b2/main.tf',2)
 for role in roles:
  guard(cand,tool,role,'infra/emr-b2/main.tf',0 if role=='infra-engineer' else 2)
  guard(cand,tool,role,'infra/emr-b2-other/main.tf',2)
 for rel in ['infra/emr-b20/main.tf','infra/emr-b2/../emr-b2-other/main.tf']:
  guard(cand,tool,'infra-engineer',rel,2)
results['focusedCases']=focus
changes=[]
for name,h in pre['controlledBeforeSha256'].items():
 old=(base/name).read_bytes();new=(cand/name).read_bytes()
 if old!=new:changes.append(name)
 assert hashlib.sha256((root/name).read_bytes()).hexdigest()==h,'LIVE CONTROLLED DRIFT '+name
results['liveControlledUnchanged']=len(pre['controlledBeforeSha256'])
results['changedControlledPaths']=changes
results['existingToolFencesUnchanged']=all((base/'.claude/agents'/f.name).read_text().split('tools:',1)[1].splitlines()[0]==f.read_text().split('tools:',1)[1].splitlines()[0] for f in (cand/'.claude/agents').glob('*.md'))
results['settingsUnchanged']=(base/'.claude/settings.json').read_bytes()==(cand/'.claude/settings.json').read_bytes()
results['mcpUnchanged']=(base/'.mcp.json').read_bytes()==(cand/'.mcp.json').read_bytes()
results['otherHooksUnchanged']=all((base/'.claude/hooks'/f.name).read_bytes()==f.read_bytes() for f in (cand/'.claude/hooks').glob('*.sh') if f.name!='guard-dangerous.sh')
vm=root/'infra/terraform/FILE-MANIFEST.sha256'
vok=0
for line in vm.read_text().splitlines():
 if not line.strip() or line.startswith('#'):continue
 h,n=line.split(maxsplit=1);assert hashlib.sha256((vm.parent/n.lstrip('*')).read_bytes()).hexdigest()==h,n;vok+=1
results['vectorManifestMatchCount']=vok
results['indexEmpty']=not subprocess.check_output(['git','-C',str(root),'diff','--cached','--name-only'],text=True).strip()
results['trackedClean']=not subprocess.check_output(['git','-C',str(root),'diff','--name-only'],text=True).strip()
results['pass']=all(results[n]['exitCode']==0 for n in ['baseline-guard','candidate-guard','baseline-validator','candidate-validator']) and all(x['exitCode']==0 for x in syntax) and all(x['executable'] for x in modes) and all(x['pass'] for x in focus) and results['existingToolFencesUnchanged'] and results['settingsUnchanged'] and results['mcpUnchanged'] and results['otherHooksUnchanged'] and results['indexEmpty'] and results['trackedClean']
(e/'OFFLINE-RESULTS.json').write_text(json.dumps(results,indent=2)+'\n')
print('FINAL',json.dumps({'pass':results['pass'],'focusedInvocations':len(focus),'focusedPass':sum(x['pass'] for x in focus),'shellSyntaxChecks':len(syntax),'jsonParses':len(jsons),'liveControlledUnchanged':results['liveControlledUnchanged'],'vectorManifestMatch':vok}),flush=True)
raise SystemExit(0 if results['pass'] else 1)
