"""Independent randomized effect oracle. Uses only public effect APIs."""
from pathlib import Path
import os, subprocess as sp, sys

here=Path(__file__).resolve().parent
base=Path(sys.argv[1]).resolve()
jdk=Path(os.environ["JAVA_HOME"])/'bin'
observations=[]
for version in ('before','after'):
    tree=base/version
    run=tree/'EffectHistoryCheck'
    run.mkdir(exist_ok=True)
    src=base/'src' if version=='before' else Path.cwd()/'src'
    cp=os.pathsep.join(map(str,[run,tree/'fixture',tree/'production',here/'lib'/'*',src]))
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--release','21','--enable-preview',
            '-proc:none','-sourcepath','','-cp',cp,'-d',run,here/'tests/extra/EffectHistoryCheck.java'],
           cwd=run,check=True,timeout=120)
    result=sp.run([jdk/'java','-ea','--enable-preview','-Xmx768m','-cp',cp,'EffectHistoryCheck'],
                  cwd=run,check=True,text=True,stdout=sp.PIPE,timeout=120)
    passed=[line for line in result.stdout.splitlines() if line.startswith('PASS ')]
    if len(passed)!=2: raise AssertionError(result.stdout)
    print(version,*passed,sep='\n')
    observations.append(passed)
if observations[0]!=observations[1]: raise AssertionError(observations)
print('MATCH 100000 effect operations per version')
