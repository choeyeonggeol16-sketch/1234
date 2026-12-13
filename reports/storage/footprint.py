from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile
here=Path(__file__).resolve().parent
out=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
name='FootprintDbCheck'
checks=[]
for v in ('before','after'):
    with tempfile.TemporaryDirectory(prefix='storage-size-') as tmp:
        folder=Path(tmp)
        cp=os.pathsep.join(map(str,[folder,out/v/'production',here/'lib'/'*']))
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21','-proc:none','-sourcepath','',
                '-cp',cp,'-d',folder,here/'tests/extra'/(name+'.java')],cwd=tmp,check=True,timeout=120)
        (folder/'agent.mf').write_text('Premain-Class: '+name+'\n')
        sp.run([jdk/'jar','--create','--file','size.jar','--manifest','agent.mf',name+'.class'],cwd=tmp,check=True,timeout=45)
        print('== '+v+' ==',flush=True)
        output=sp.check_output([jdk/'java','-javaagent:size.jar','-XX:TieredStopAtLevel=1','-Xmx768m','-ea',
                '--enable-preview','-Drkern.dbwork='+str(v=='after').lower(),'-cp',cp,name],cwd=tmp,text=True,timeout=120)
        print(output,end='',flush=True)
        checks.append([s for s in output.splitlines() if s.startswith('PASS ')])
if not checks[0] or checks[0]!=checks[1]: raise AssertionError(checks)
print('PASS footprint comparison')
