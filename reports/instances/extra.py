"""Run against the two builds from compare.py in isolated JVMs."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile
from names import rename

here=Path(__file__).resolve().parent
results=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
outputs=[]
with tempfile.TemporaryDirectory(prefix='rkern-actor-extra-') as d:
    for version in ('before','after'):
        compiled=results/version
        run=Path(d)/version
        run.mkdir()
        src=(results if version=='before' else Path.cwd())/'src'
        cp=os.pathsep.join(map(str,[run,compiled/'checks',compiled/'fixture',compiled/'production',here/'lib/*',src]))
        cases=['ActorPacketCheck']
        if version=='after': cases.append('TowerRetirementCheck')
        for name in cases:
            source=(here/'extras'/(name+'.java')).read_text()
            if version=='after': source=rename(source)
            (run/(name+'.java')).write_text(source)
        sp.run([jdk/'javac','--enable-preview','--release','21','-encoding','UTF-8','-sourcepath','','-proc:none',
                '-cp',cp,'-d',run,*sorted(run.glob('*.java'))],cwd=run,check=True,timeout=100)
        for name in cases:
            output=sp.check_output([jdk/'java','--enable-preview','-Xmx512m','-ea','-cp',cp,name],cwd=run,timeout=100,text=True)
            passed=[s for s in output.splitlines() if s.startswith('PASS ')]
            if not passed: raise AssertionError(name)
            print(version,name,*passed,sep='\n',flush=True)
            if name=='ActorPacketCheck': outputs.append(passed)
if len(outputs)!=2 or outputs[0]!=outputs[1]: raise AssertionError('packet mismatch')
print('PASS matching actor packet digests and fighter notifications')
