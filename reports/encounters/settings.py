"""Run an isolated configuration lookup against both source trees using temporary files only."""
from pathlib import Path
import os, sys, tempfile
import subprocess as sp
here=Path(__file__).resolve().parent
root=Path.cwd()
out=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
logs=[]
for version in ('before','after'):
    wd=out/version
    src=(out if version=='before' else root)/'src'
    with tempfile.TemporaryDirectory(prefix='raid-template-') as tmp:
        cp=os.pathsep.join(map(str,[tmp,wd/'fixture',wd/'production',here/'lib'/'*',src]))
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
                '-sourcepath','','-proc:none','-cp',cp,'-d',tmp,here/'tests/extra/SpawnIdCheck.java'],
               cwd=tmp,check=True,timeout=120)
        data=sp.check_output([jdk/'java','-XX:TieredStopAtLevel=1','--enable-preview','-ea',
                              '-Xmx768m','-Drkern.encounters='+str(version=='after').lower(),'-cp',cp,'SpawnIdCheck',src],cwd=tmp,timeout=120,text=True)
        logs.append([line for line in data.splitlines() if line.startswith('PASS ')])
        print(version, data, sep='\n', end='')
if logs[0]!=logs[1]: raise AssertionError('Check spawn data change')
print('PASS both configurations compared')
