"""Run with xvfb-run from the repository root and the directory from build.py."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile

here = Path(__file__).resolve().parent
root = Path.cwd()
result = Path(sys.argv[1]).resolve()
mode = sys.argv[2] if len(sys.argv)>2 else 'all'
assert mode in ('all','compile','broadcast','neighbor','storage','ai','buff','world','index','probe')
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
lib = here/'lib'/'*'
tests = here/'tests'
checks = result/'checks'
net = result/'net'
endpoint = result/'endpoint'
probe = result/'probe'
model = 'l1j.server.server.model.'
versions = ('before','after')

def compile_java(dest,files,version):
    dest.mkdir(exist_ok=True)
    cp=os.pathsep.join(map(str,[result/version/'fixture',result/version/'production',lib]))
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
            '-encoding','UTF-8','-proc:none','-sourcepath','','-cp',cp,'-d',dest,*files],check=True,timeout=120)

if mode in ('compile','all'):
    ordinary=[f for f in sorted(tests.glob('*Check.java')) if f.name not in ('BroadcastCheck.java','NeighborWorldCheck.java')]
    ordinary.append(tests/'NpcDeleteReentry.java')
    compile_java(checks,ordinary,'after')
    # No replacement socket in any other JVM.
    compile_java(net,[tests/'BroadcastCheck.java',tests/'CUserSocket.java'],'before')
    compile_java(endpoint,[tests/'NeighborWorldCheck.java',tests/'CSpawnUtil.java'],'before')
    # Keep the spawn endpoint out of the callback JVM.
    (checks/'l1j/server/server/model').mkdir(parents=True,exist_ok=True)
    for f in (endpoint/'l1j/server/server/model').glob('NeighborWorldCheck*.class'):
        (checks/'l1j/server/server/model'/f.name).write_bytes(f.read_bytes())
    print('PASS compiled',len(ordinary)+2,'checks and isolated the socket and spawn fixtures')

def run(version,name,*args,flags=(),dest=checks,perf=False):
    source=(root if version=='after' else result)/'src'
    cp=os.pathsep.join(map(str,[dest,result/version/'fixture',result/version/'production',lib,source]))
    print('==',version,name,*args,'==',flush=True)
    with tempfile.TemporaryDirectory(prefix='common-') as td:
        work=Path(td)
        (work/'config').mkdir()
        (work/'config/bug_race.properties').touch()
        vm=['-Xbatch'] if perf else ['-XX:TieredStopAtLevel=1']
        cmd=[jdk/'java','--enable-preview','-ea','-Xmx768m','-XX:ActiveProcessorCount=2',
             *vm,*flags,'-Dfile.encoding=UTF-8','-Duser.home='+td,'-Djava.util.prefs.userRoot='+td+'/prefs',
             '-Drkern.definition.mapids='+str(source/'script/definitions/mapids.tsv'),'-cp',cp,name,*args]
        p=sp.run(cmd,cwd=work,text=True,capture_output=True,timeout=210)
        if p.returncode or 'PASS ' not in p.stdout or 'Exception in thread' in p.stderr or 'AssertionError' in p.stderr:
            raise AssertionError((name,version,p.returncode,p.stdout[-1500:],p.stderr[-2200:]))
        print(p.stdout.strip(),flush=True)
        return p.stdout

if mode in ('ai','all'):
    for ver in versions:
        run(ver,'DecisionCheck',flags=['-Drkern.decision='+str(ver=='after').lower()])
if mode in ('storage','all'):
    for order in (versions,versions[::-1],versions):
        for ver in order:run(ver,'InventorySaveCheck',ver)
if mode in ('buff','all'):
    for ver in versions:run(ver,'l1j.server.server.datatables.BuffSaveCheck',perf=True)
if mode in ('neighbor','all'):
    run('after',model+'NeighborCheck')
if mode in ('broadcast','all'):
    for order in (versions,versions[::-1],versions):
        for ver in order:
            log=run(ver,model+'BroadcastCheck',dest=net,perf=True,flags=['-Drkern.alloc=true',
                    '-Drkern.before='+str(ver=='before').lower()])
            assert log.count('ALLOC route=')==21
if mode in ('world','all'):
    for case in ('callbacks','presence'):
        outputs=[run(ver,model+'NeighborWorldCheck',case,dest=endpoint if case=='presence' else checks)
                 for ver in versions]
        assert outputs[0]==outputs[1]
if mode in ('index','all'):
    for test in ('PlayerIndexCheck','NpcDeleteReentry'):
        out=[run(ver,model+test,flags=['-Drkern.world=true','-Xmx1g','-XX:ActiveProcessorCount=3']) for ver in versions]
        assert out[0]==out[1]
if mode=='probe':
    # Rejected alternative, only in a temporary offline benchmark.
    probe.mkdir(exist_ok=True)
    original=(result/'src/l1j/server/server/model/LocalWorldMap.java').read_text()
    guard='if (!(origin instanceof User) || result.getClass() != ArrayList.class) return false;'
    assert original.count(guard)==1
    path=probe/'LocalWorldMap.java'
    path.write_text(original.replace(guard,guard.replace('origin instanceof User','origin instanceof User || origin instanceof CNPC')))
    compile_java(probe,[path,here/'probes/NpcMoveProbe.java'],'before')
    for args in [('11',),('11',),('9','raw')]:
        run('before',model+'NpcMoveProbe',*args,perf=True,dest=probe,flags=['-Xms512m','-Xmx1152m','-XX:CICompilerCount=2'])
print('PASS completed',mode)
