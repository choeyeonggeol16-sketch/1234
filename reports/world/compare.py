"""Compare ordered world results and measure separate JVMs. Run at the repository root."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile
root=Path.cwd()
here=Path(__file__).resolve().parent
out=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
model='l1j.server.server.model.'
old=['CellLiveCheck','RegistryLiveCheck','KnownLiveCheck']
new=['IndexCostCheck','PlayerIndexCheck','WorldLoadCheck','DedupWorldCheck','DenseWorldCheck']
perf=set(new[2:])
mode = sys.argv[2] if len(sys.argv)>2 else 'all'
if mode not in ('all','verify','measure'): raise ValueError(mode)
prior='f807512f4128f2b0d5b6b52a61d675b6f8f35255'
with (out/'runtime.tar').open('wb') as f:
    sp.run(['git','archive',prior,'reports/runtime/tests'],check=True,stdout=f)
sp.run(['tar','xf','runtime.tar'],cwd=out,check=True)
sources=sorted((here/'tests').glob('*.java'))+[out/'reports/runtime/tests'/(name+'.java') for name in old]
assert {p.stem for p in sources}==set(old+new)
def qualified(name): return name if name=='KnownLiveCheck' else model+name
def compile_checks(ver):
    work=out/ver
    target=work/'checks'
    target.mkdir(exist_ok=True)
    cp=os.pathsep.join(map(str,[work/'production',here/'lib'/'*']))
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
            '-encoding','UTF-8','-proc:none','-sourcepath','','-cp',cp,'-d',target,*sources],
           cwd=work,timeout=150,check=True)
    for name in old:
        manifest=work/(name+'.mf')
        manifest.write_text('Premain-Class: '+qualified(name)+'\n')
        sp.run([jdk/'jar','cfm',work/(name+'.jar'),manifest,'-C',target,
                qualified(name).replace('.','/')+'.class'],check=True,cwd=work,timeout=90)
def exercise(ver,name):
    work=out/ver
    src=(out if ver=='before' else root)/'src'
    cp=os.pathsep.join(map(str,[work/'checks',work/'fixture',work/'production',here/'lib'/'*',src]))
    args=[jdk/'java','--enable-preview','-ea','-Xmx768m','-XX:ActiveProcessorCount=3',
          '-Drkern.world='+str(ver=='after').lower()]
    if name in old: args.append('-javaagent:'+str(work/(name+'.jar')))
    if name in perf: args.append('-Xbatch')
    args.extend(['-cp',cp,qualified(name),src])
    with tempfile.TemporaryDirectory(prefix='world-check-') as wd:
        result=sp.run(args,stdout=sp.PIPE,stderr=sp.PIPE,cwd=wd,timeout=240,text=True)
    if result.returncode!=0 or 'PASS ' not in result.stdout:
        raise AssertionError((ver,name,result.stdout,result.stderr))
    if result.stderr: print('stderr',name,ver,result.stderr,file=sys.stderr)
    return result.stdout

def fixed(log):
    return [s for s in log.splitlines() if s.startswith('PASS ')]
def stable(log):
    return [s for s in log.splitlines() if s.startswith('PASS ') or
            (s.startswith('OBSERVATION') and 'cpuNsPerScan=' not in s)]
if mode!='measure':
    for ver in ('before','after'): compile_checks(ver)
chosen=[n for n in new+old if mode=='all' or (n in perf)==(mode=='measure')]
for name in chosen:
    results=[]
    for ver in ('before','after'):
        data=exercise(ver,name)
        (out/ver/(name+'.txt')).write_text(data)
        print('PASS',ver,name,flush=True)
        results.append(fixed(data))
    if not results[0] or results[0]!=results[1]: raise AssertionError((name,results))
    print('MATCH',name,flush=True)
print('PASS comparisons',len(chosen),flush=True)
for iteration in (1,2):
    for name in chosen:
        if name in old: continue
        for ver in (('after','before') if iteration==1 else ('before','after')):
            data=exercise(ver,name)
            if stable(data)!=stable((out/ver/(name+'.txt')).read_text()):
                raise AssertionError((name,ver,data))
            (out/ver/(name+str(iteration)+'.txt')).write_text(data)
            print('PASS repeat',iteration,ver,name,flush=True)
print('PASS repeat JVMs',4*sum(n in new for n in chosen))
