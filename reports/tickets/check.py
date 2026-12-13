"""Repository root, JDK 21. Run with xvfb-run and the directory printed by build.py."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile

here = Path(__file__).resolve().parent
root = Path.cwd()
result = Path(sys.argv[1]).resolve()
mode = sys.argv[2] if len(sys.argv)>2 else 'all'
assert mode in ('all','compile','retention','compat','isolation')
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
lib = here/'lib'/'*'
tests = here/'tests'
checks = result/'checks'
sync = result/'sync'
if mode in ('compile','all'):
    for dest,files in [(checks,sorted(tests.glob('*Check.java'))),(sync,[tests/'CacheD.java'])]:
        dest.mkdir(exist_ok=True)
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
                '-encoding','UTF-8','-proc:none','-sourcepath','','-cp',
                os.pathsep.join(map(str,[result/'after/production',lib])),'-d',dest,*files],check=True,timeout=120)
    print('PASS compiled 4 checks and isolated synchronous storage fixture')

def run(version,name,*args):
    source=(root if version=='after' else result)/'src'
    parts=[checks,result/version/'fixture',result/version/'production',lib,source]
    if args[-1:] == ('purchase',): parts.insert(0,sync)
    cp=os.pathsep.join(map(str,parts))
    mem=['-XX:+UseSerialGC','-Xms256m','-Xmx512m'] if name in ('TicketRetentionCheck','TicketCancelCheck') else ['-Xmx768m']
    print('==',version,name,*args,'==',flush=True)
    with tempfile.TemporaryDirectory(prefix='ticket-check-') as td:
        work=Path(td)
        (work/'config').mkdir()
        (work/'config/bug_race.properties').touch()
        cmd=[jdk/'java','--enable-preview','-ea','-XX:TieredStopAtLevel=1','-XX:ActiveProcessorCount=2',
             *mem,'-Dfile.encoding=UTF-8','-Duser.home='+td,'-Djava.util.prefs.userRoot='+td+'/prefs','-cp',cp,name,*args]
        p=sp.run(cmd,cwd=work,text=True,capture_output=True,timeout=150)
        if p.returncode or 'PASS ' not in p.stdout or 'Exception in thread' in p.stderr or 'AssertionError' in p.stderr:
            raise AssertionError((name,version,p.returncode,p.stdout[-1500:],p.stderr[-2200:]))
        if name=='TicketIsolationCheck':
            assert p.stderr.count('DogFightTicketIdManager.do_update failed')==2
            assert p.stderr.count('DogFightTicketIdManager.collect_live_ids failed')==1
        print(p.stdout.strip(),flush=True)

if mode in ('retention','all'):
    for pair in [('before','after'),('after','before'),('before','after')]:
        for version in pair:
            for name in ['TicketRetentionCheck','TicketCancelCheck']:
                run(version,name,version)
if mode in ('compat','all'):
    for version in ['before','after']:
        for scenario in ['empty','boot','manager','collision','single','purchase']:
            run(version,'DogFightCompatibilityCheck',version,scenario)
if mode in ('isolation','all'):
    run('after','TicketIsolationCheck')
print('PASS completed',mode)
