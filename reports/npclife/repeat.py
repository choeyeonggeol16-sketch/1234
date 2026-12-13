"""Repeat rejection and callback tests against both existing clean builds."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile
root=Path.cwd()
here=Path(__file__).resolve().parent
java=Path(os.environ['JAVA_HOME'])/'bin'/'java' if os.getenv('JAVA_HOME') else 'java'
out=Path(sys.argv[1]).resolve()
n=0
for round_no in range(1,3):
    for version in ('before','after'):
        wd=out/version
        src=(out if version=='before' else root)/'src'
        cp=os.pathsep.join(str(p) for p in (wd/'checks',wd/'fixture',wd/'production',here/'lib'/'*',src))
        for name in ('CombatLifetimeCheck','ChaseLifetimeCheck','TimerLifetimeCheck','InboxLifetimeCheck','IceLifetimeCheck'):
            command=[java,'--enable-preview','-XX:ActiveProcessorCount=4','-Xmx768m','-ea',
                     '-Drkern.npcai=true','-Drkern.lifetime2='+str(version=='after').lower(),'-cp',cp,name,src]
            with tempfile.TemporaryDirectory(prefix='npc-repeat-') as tmp:
                result=sp.check_output(command,cwd=tmp,timeout=120,text=True)
            expected=(wd/name/'out.txt').read_text()
            if 'PASS ' not in expected or result!=expected:
                raise AssertionError((name,version,expected,result))
            print('PASS repeat',round_no,version,name,flush=True)
            for line in result.splitlines():
                if line.startswith('OBSERVATION'): print(line)
            n+=1
print('PASS repeated JVMs',n)
