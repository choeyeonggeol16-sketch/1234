"""Re-run the independent party membership and visibility checks from the combat suite."""
from pathlib import Path
import os
import sys
import subprocess as sp
import tempfile

here = Path(__file__).resolve().parent
out = Path(sys.argv[1]).resolve()
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
commit = 'b5872264d4d6c474c12efa849980645176cd3acb'
body = sp.check_output(['git','show',commit+':reports/combat/tests/PartySlotsCheck.java'])
expected = None
for version in ('before','after'):
    with tempfile.TemporaryDirectory(prefix='party-slots-') as scratch:
        work = Path(scratch)
        file = work/'PartySlotsCheck.java'
        file.write_bytes(body)
        src = (out if version == 'before' else Path.cwd())/'src'
        cp = os.pathsep.join(map(str,[work,out/version/'fixture',out/version/'production',here/'lib'/'*',src]))
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
                '-encoding','UTF-8','-proc:none','-sourcepath','','-cp',cp,'-d',work,file],
               check=True,cwd=work,timeout=90)
        log = sp.check_output([jdk/'java','--enable-preview','-ea','-Xmx768m','-XX:ActiveProcessorCount=4',
                               '-cp',cp,'PartySlotsCheck'],cwd=work,timeout=150,text=True)
        checks = [s for s in log.splitlines() if s.startswith('PASS party slots,')]
        if len(checks)!=1 or (expected is not None and checks!=expected):
            raise AssertionError(log)
        expected = checks
        print(version,checks[0],flush=True)
print('MATCH PartySlotsCheck')
