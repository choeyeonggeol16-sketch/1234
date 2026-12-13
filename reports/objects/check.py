"""Run from the project root under Xvfb after build.py. Each scenario uses its own JVM."""
import os,sys,tempfile,re,subprocess as sp
from pathlib import Path

base=Path(sys.argv[1]).resolve()
here=Path(__file__).resolve().parent
mode=sys.argv[2] if len(sys.argv)>2 else 'all'
tests=here/'tests'
dest=base/'checks'
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
agent=base/'measure.jar'
sides=('before','after')
def path(side):
    source=(base if side=='before' else Path.cwd())/'src'
    cp=os.pathsep.join(map(str,[dest,base/side/'fixture',base/side/'production',here/'lib'/'*',source]))
    return source,cp
if mode in ('compile','all'):
    dest.mkdir(exist_ok=True)
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21','-encoding','UTF-8',
            '-proc:none','-sourcepath','','-cp',path('before')[1],'-d',dest,*sorted(tests.glob('*.java'))],
            check=True,timeout=90)
    manifest=base/'measure.mf'
    manifest.write_text('Premain-Class: CreatureDataCheck\n')
    sp.run([jdk/'jar','cfm',agent,manifest,'-C',dest,'CreatureDataCheck.class'],check=True)
    print('PASS compiled',len(list(tests.glob('*.java'))),'checks on baseline classes')
def run(side,name,*args,extra=(),full=False):
    source,cp=path(side)
    print('==',side,name,'==',flush=True)
    with tempfile.TemporaryDirectory(prefix='objects-test-') as folder:
        wd=Path(folder)
        (wd/'config').mkdir()
        (wd/'config/bug_race.properties').touch()
        flags=[] if full else ['-XX:TieredStopAtLevel=1']
        cmd=[jdk/'java','--enable-preview','-ea','-Xmx768m','-XX:ActiveProcessorCount=3',
            '-Dfile.encoding=UTF-8','-Duser.timezone=UTC','-Duser.home='+folder,
            '-Djava.util.prefs.userRoot='+folder+'/prefs','-Drkern.definition.mapids='+str(source/'script/definitions/mapids.tsv'),
            *flags,*extra,'-cp',cp,name,*args]
        p=sp.run(cmd,cwd=wd,timeout=180,text=True,capture_output=True)
        if p.returncode or 'PASS ' not in p.stdout or 'Exception in thread' in p.stderr or 'AssertionError' in p.stderr:
            raise AssertionError((side,name,p.returncode,p.stdout[-1500:],p.stderr[-1700:]))
        print(p.stdout.strip(),flush=True)
        return p.stdout
def records(data,prefix):
    rows=[s for s in data.splitlines() if s.startswith(prefix)]
    assert rows,prefix
    return rows

assert mode in ('compile','items','load','create','creature','event','storage','ai','buff','pages','all')
if mode in ('create','all'):
    out=[run(v,'ItemCreateCheck') for v in sides]
    assert out[0]==out[1]
if mode in ('event','all'):
    for v in sides:run(v,'EventDataCheck',v)
if mode in ('creature','all'):
    out=[run(v,'CreatureDataCheck',v,extra=['-Xms256m','-javaagent:'+str(agent)],full=True) for v in sides]
    for key in ('DIGEST ','LAYOUT '):
        assert records(out[0],key)==records(out[1],key)
if mode in ('pages','all'):
    page_agent=base/'page.jar'
    manifest=base/'page.mf'
    manifest.write_text('Premain-Class: PageLifetimeCheck\n')
    sp.run([jdk/'jar','cfm',page_agent,manifest,'-C',dest,'PageLifetimeCheck.class'],check=True)
    for side in sides:run(side,'PageLifetimeCheck',side,extra=['-javaagent:'+str(page_agent)])
if mode in ('load','all'):
    checks=[run(v,'ItemLoadCheck',extra=['-XX:+UseSerialGC','-Xms128m','-Xmx512m']) for order in (sides,sides[::-1],sides) for v in order]
    assert len(set(checks))==1
if mode in ('items','all'):
    for order in (sides,sides[::-1],sides):
        out=[run(v,'l1j.server.server.model.Instance.ItemMemoryCheck',full=True,
              extra=['-Xms128m','-Xmx256m','-Xbatch','-XX:-UsePerfData','-Drkern.after='+str(v=='after').lower()]) for v in order]
        assert records(out[0],'CHECK ')==records(out[1],'CHECK ')
# Both builds already contain the inventory and decision changes from 8101ab5.
if mode in ('storage','all'):
    out=[run(v,'InventorySaveCheck','after') for v in sides]
    assert out[0]==out[1]
if mode in ('ai','all'):
    out=[run(v,'DecisionCheck',extra=['-Drkern.decision=true']) for v in sides]
    assert out[0]==out[1]
if mode in ('buff','all'):
    for v in sides:run(v,'l1j.server.server.datatables.BuffSaveCheck',full=True,extra=['-Xbatch'])
print('PASS completed',mode)
