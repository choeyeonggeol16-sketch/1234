"""Build either revision and run each in-memory test in an isolated JVM (Linux, JDK 21)."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import hashlib, os, re, subprocess as sp, sys, tempfile

here=Path(__file__).resolve().parent
if len(sys.argv)!=3 or sys.argv[1] not in ('before','after'):
    raise SystemExit("python3 run.py before|after /path/to/checkout")
mode=sys.argv[1]
after=mode=='after'
fixed=str(after).lower()
root=Path(sys.argv[2]).resolve()
source=root/'src'
paths=sorted(source.rglob('*.java'))
if not paths: raise SystemExit(f'No Java files in {source}')
lib=here/'lib'
for entry in (here/'sha256.txt').read_text().splitlines():
    expected,name=entry.split()
    jar=lib/name
    if not jar.exists() or hashlib.sha256(jar.read_bytes()).hexdigest()!=expected:
        raise SystemExit(f'Please install matching dependency {jar}')
if not os.getenv('DISPLAY'): raise SystemExit('An X display is required for the two GUI tests. Use xvfb-run -a.')
out=Path(tempfile.mkdtemp(prefix=f'memory-{mode}-')).resolve()
print(f'Output {out}',flush=True)
prod=out/'production'
tests=out/'test'
prod.mkdir()
tests.mkdir()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path('')
def tool(name):
    return str(jdk/name)
def build(files, dest, cp):
    with (out/(dest.name+'.log')).open('w') as log:
        args=[tool('javac'),'-J-Xmx2g','--enable-preview','--release','21','-encoding','UTF-8',
              '-proc:none','-sourcepath','','-cp',cp,'-d',str(dest)]
        entries=out/(dest.name+'.args')
        entries.write_text(''.join('"'+str(p)+'"\n' for p in files))
        sp.run(args+['@'+str(entries)],cwd=out,stdout=log,stderr=sp.STDOUT,check=True)
    print(f'compiled {len(files)} {dest.name} files',flush=True)
build(paths,prod,str(lib/'*'))
id_source=(source/'l1j/server/server/IdFactory.java').read_text(encoding='utf8')
if id_source.count('loadState();')!=1:raise RuntimeError('Check the ID fixture against this revision')
fixture=out/'IdFactory.java'
fixture.write_text(id_source.replace('loadState();','_curId = FIRST_ID;'),encoding='utf8')
files=sorted((here/'tests').glob('*.java'))
if not after: files.remove(here/'tests/RaceConcurrent.java')
build(files+[fixture],tests,f'{prod}:{lib}/*')
cp=f'{tests}:{prod}:{lib}/*:{source}'
jobs=[]
def add(name,*args):
    content=(here/'tests'/(name+'.java')).read_text(encoding='utf8')
    pkg=re.search(r'^package ([^;]+);',content,re.M)
    cls=(pkg.group(1)+'.' if pkg else '')+name
    jobs.append((name+('-'+args[0] if name=='TimerTest' else ''),cls,args))
for k in ('RaceQuit','RaceRetention','RankRetention','RankReload'):add(k,mode)
if after:add('RaceConcurrent')
for k in ('normal','near','far'):add('TimerTest',k,fixed)
for k in ('PrideTest','TicketTest','InnKeyTest','ProtectionTest','ManagerListTest'):add(k,fixed)
for k in ('RaceTest','NpcLifecycle','WorldEventTest','ZoneTest','CacheOwnershipTest','PoolCheck','ScratchCheck','AdditionalScratch'):add(k)
# Both revisions contain the previous item-lifetime fixes.
for k in ('GrantTest','GroundTest','GiveUiTest'):add(k,'after')
add('WarehouseTest','true')
add('DisplayTest','0')
add('GroundEdges')
def run(job):
    name,cls,args=job
    cwd=out/name
    cfg=cwd/'config'
    cfg.mkdir(parents=True)
    (cfg/'bug_race.properties').touch()
    (cfg/'pride_system.properties').write_text('UseSystem=true\nPrideItemId=4100205\nNeedAdenaCount=1000000\n')
    with (out/(name+'.log')).open('w') as log:
        try:
            r=sp.run([tool('java'),'-Xmx768m','-ea','--enable-preview','-Dfixed='+fixed,
                '-Djava.util.prefs.userRoot='+str(cwd/'prefs'),'-cp',cp,cls,*args],cwd=cwd,
                stdout=log,stderr=sp.STDOUT,timeout=65)
            ok=r.returncode==0
        except sp.TimeoutExpired:
            ok=False
    print(('PASS ' if ok else 'FAIL ')+name,flush=True)
    return ok
with ThreadPoolExecutor(max_workers=int(os.environ.get('JOBS','2'))) as pool:
    success=sum(pool.map(run,jobs))
print(f'{mode} {success}/{len(jobs)} tests completed, see {out}',flush=True)
if success!=len(jobs):sys.exit(1)
