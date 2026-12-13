"""Exercise all four queued grant types on the NPC owner in an isolated JVM."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile
root=Path.cwd()
here=Path(__file__).resolve().parent
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
out=Path(sys.argv[1]).resolve()
checks=[]
for v in ('before','after'):
    wd=out/v
    src=(out if v=='before' else root)/'src'
    with tempfile.TemporaryDirectory(prefix='npc-grant-') as tmp:
        cp=os.pathsep.join(str(p) for p in (tmp,wd/'checks',wd/'fixture',wd/'production',here/'lib'/'*',src))
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--release','21','--enable-preview','-proc:none',
                '-sourcepath','','-cp',cp,'-d',tmp,here/'tests/extra/GrantLifeCheck.java'],cwd=tmp,check=True,timeout=100)
        command=[jdk/'java','--enable-preview','-XX:TieredStopAtLevel=1','-XX:ActiveProcessorCount=4','-Xmx768m',
                 '-ea','-Drkern.lifetime2='+str(v=='after').lower(),'-cp',cp,'GrantLifeCheck']
        print('== '+v+' ==',flush=True)
        data=sp.check_output(command,cwd=tmp,timeout=120,text=True)
        print(data,end='',flush=True)
        checks.append([s for s in data.splitlines() if s.startswith('PASS ')])
if not checks[0] or checks[0]!=checks[1]: raise AssertionError(checks)
print('PASS owner grant comparison')
