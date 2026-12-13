"""Isolated clock, registry and queue tests using compare.py test helpers."""
from pathlib import Path
import os
import subprocess as sp
import sys

here=Path(__file__).resolve().parent
out=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
for version in ('after','before'):
    wd=out/version
    run=wd/'extra'
    run.mkdir(exist_ok=True)
    src=out/'src' if version=='before' else Path.cwd()/'src'
    names=['PetTrainingCheck'] if '--training' in sys.argv[2:] else ['PetDeathClockCheck']
    if version=='after' and '--training' not in sys.argv[2:]: names+=['ActorTimerQueueCheck','PetDeadlineLiveCheck']
    cp=os.pathsep.join(map(str,[run,wd/'checks',wd/'fixture',wd/'production',here/'lib/*',src]))
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','-proc:none','--release','21',
            '--enable-preview','-encoding','UTF-8','-cp',cp,'-sourcepath','','-d',run,
            *(here/'tests/extra'/(name+'.java') for name in names)],check=True,cwd=run,timeout=150)
    for name in reversed(names):
        print(version,name,flush=True)
        sp.run([jdk/'java','-ea','--enable-preview','-XX:ActiveProcessorCount=4',
                '-XX:TieredStopAtLevel=1','-Xmx512m','-Drkern.repaired='+str(version=='after').lower(),
                '-cp',cp,name],cwd=run,check=True,timeout=140)
