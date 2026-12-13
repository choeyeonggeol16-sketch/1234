"""Quantify the cost of re-growing a previously released queue after compare.py."""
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
for label in ('before','prototype','after'):
    version='before' if label=='before' else 'after'
    wd=out/version
    src=(out if version=='before' else root)/'src'
    with tempfile.TemporaryDirectory(prefix='npc-cost-') as tmp:
        cp=os.pathsep.join(str(p) for p in (tmp,wd/'checks',wd/'fixture',wd/'production',here/'lib'/'*',src))
        if label=='prototype':
            java=Path(tmp)/'CDesirePQ.java'
            java.write_bytes(sp.check_output(['git','show',
                    '02f34ee6bf34e31e8fe0bd8ccb48162eab16e850:src/l1j/server/server/model/npc/ai/CDesirePQ.java']))
            sp.run([jdk/'javac','--release','21','--enable-preview','-proc:none','-sourcepath','','-cp',cp,'-d',tmp,
                    java],cwd=tmp,check=True,timeout=100)
        sp.run([jdk/'javac','--release','21','--enable-preview','-proc:none','-sourcepath','','-cp',cp,'-d',tmp,
                here/'tests/extra/DesireCycleCost.java'],cwd=tmp,check=True,timeout=100)
        command=[jdk/'java','--enable-preview','-XX:ActiveProcessorCount=4','-Xmx768m','-ea',
                 '-javaagent:'+str(wd/'DesireLifetimeCheck/size.jar'),
                 '-Drkern.prototype='+str(label=='prototype').lower(),'-Drkern.lifetime2='+str(version=='after').lower(),'-cp',cp,'DesireCycleCost']
        print('== '+label+' ==',flush=True)
        data=sp.check_output(command,cwd=tmp,timeout=180,text=True)
        print(data,end='',flush=True)
        checks.append([s for s in data.splitlines() if s.startswith('PASS ')])
if not checks[0] or not checks[0]==checks[1]==checks[2]: raise AssertionError(checks)
print('PASS cycle comparison')
