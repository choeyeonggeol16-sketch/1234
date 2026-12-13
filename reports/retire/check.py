"""Run from repository root using xvfb-run, JDK 21 and the clean outputs from build.py."""
import os
from pathlib import Path
import re
import subprocess as sp
import sys
import tempfile

root=Path.cwd()
here=Path(__file__).resolve().parent
lib=here/'lib'
result=Path(sys.argv[1]).resolve()
mode=sys.argv[2] if len(sys.argv)>2 else 'all'
assert mode in ('all','compile','retire','menu','lifetime','resize','repeat','profile')
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
checks=result/'checks'
if mode in ('all','compile'):
    tests=sorted((here/'tests').glob('*.java'))
    assert len(tests)==9
    checks.mkdir(exist_ok=True)
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
            '-proc:none','-encoding','UTF-8','-sourcepath','','-d',checks,'-cp',
            os.pathsep.join(map(str,[result/'after/production',lib/'*'])),*tests],check=True,timeout=150)
    print('PASS compiled',len(tests),'checks')

def run(name,ver='after',argument=None,soft=False):
    source=(result if ver=='before' else root)/'src'
    cp=os.pathsep.join(map(str,[checks,result/ver/'fixture',result/ver/'production',lib/'*',source]))
    print('==',ver,name,'software' if soft else 'default','==',flush=True)
    with tempfile.TemporaryDirectory(prefix='retire-check-') as directory:
        work=Path(directory)
        args=[jdk/'java','--enable-preview','-ea','-Xmx768m','-XX:ActiveProcessorCount=2',
              '-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-Djava.util.prefs.userRoot='+directory+'/prefs']
        if soft:args+=['-Dsun.java2d.xrender=false','-Dsun.java2d.pmoffscreen=false']
        if name.endswith('ManagerDataCheck'):args+=['-Xlog:class+init=info:file=init.log']
        args+=['-cp',cp,name]
        if argument:args.append(argument)
        proc=sp.run(args,capture_output=True,text=True,cwd=work,timeout=240)
        if proc.returncode or 'PASS ' not in proc.stdout or 'Exception in thread' in proc.stderr or 'AssertionError' in proc.stderr:
            raise AssertionError((name,ver,proc.returncode,proc.stdout[-1500:],proc.stderr[-2400:]))
        for line in proc.stdout.splitlines():
            if line.startswith(('PASS ','OBSERVATION ','QUEUED ')):print(line)
        if name.endswith('ManagerDataCheck'):
            initialized=(work/'init.log').read_text()
            assert not re.search(r"Initializing.*(CWorldMap|CWorld'|DatabaseFactory|HikariDataSource|PathMaker|CGameTime)",initialized)
            assert not (work/'data/pathnode-l1').exists()
            print('PASS no world, DB, game clock or PathMaker initialization, no pathnode cache created')
        return proc.stdout

swing='l1j.server.swing.'
model='l1j.server.server.model.'
if mode in ('all','retire'):
    for case in ('PcTimerRetireCheck',model+'NpcRetirementCheck',model+'EffectSpawnCheck'):
        for ver in ('before','after'):run(case,ver,ver)
if mode in ('all','menu'):
    run(swing+'ManagerSettingsCheck')
    run(model+'ai.core.ManagerDataCheck')
    run(swing+'ManagerMenuCheck')
if mode in ('all','lifetime'):
    for ver in ('before','after'):run(swing+'WindowRetireCheck',ver,ver,soft=True)
if mode in ('all','resize'):
    for soft in (True,False):
        values=[]
        for ver in ('before','after'):
            log=run(swing+'ManagerMemoryCheck',ver,soft=soft)
            values.append(int(re.search(r'edtBytes=(\d+)',log)[1]))
        print('OBSERVATION resize', 'software' if soft else 'default',*values)
if mode in ('all','repeat'):
    # Two additional pairs, reversing order on the second pair overall.
    for order in (('after','before'),('before','after')):
        for soft in (True,False):
            values={}
            for ver in order:
                log=run(swing+'ManagerMemoryCheck',ver,soft=soft)
                values[ver]=int(re.search(r'edtBytes=(\d+)',log)[1])
            print('OBSERVATION resize', 'software' if soft else 'default',values['before'],values['after'])
if mode in ('all','profile'):
    run(swing+'ManagerProfileCheck',soft=True)
print('PASS completed',mode)
