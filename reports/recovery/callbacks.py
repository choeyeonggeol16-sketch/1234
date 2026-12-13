"""Compile the late-callback check against the test helpers built by compare.py."""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

here=Path(__file__).resolve().parent
out=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
for version in ['before','after']:
    with tempfile.TemporaryDirectory(prefix='rkern-commands-') as tmp:
        folder=Path(tmp)
        wd=out/version
        src=out/'src' if version=='before' else Path.cwd()/'src'
        cp=os.pathsep.join(map(str,[folder,wd/'checks',wd/'fixture',wd/'production',here/'lib/*',src]))
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','-proc:none','--release','21',
                '--enable-preview','-encoding','UTF-8','-cp',cp,'-sourcepath','','-d',folder,
                here/'tests/commands/SummonCallbackCheck.java'],check=True,cwd=folder,timeout=90)
        print(version,flush=True)
        sp.run([jdk/'java','-ea','--enable-preview','-XX:TieredStopAtLevel=1','-Xmx512m',
                '-Drkern.recovery='+str(version=='after').lower(),'-cp',cp,'SummonCallbackCheck'],
               cwd=folder,check=True,timeout=90)
