"""Compare javap public declarations including public nested classes in two compiled trees."""
from pathlib import Path
import os
import subprocess as sp
import sys

jdk = Path(os.environ["JAVA_HOME"])/'bin' if os.getenv('JAVA_HOME') else Path()

def signatures(folder):
    names = sorted('.'.join(f.relative_to(folder).with_suffix('').parts) for f in folder.rglob('*.class'))
    if not names:
        raise RuntimeError('Missing production classes at '+str(folder))
    owners = set()
    members = set()
    for pos in range(0,len(names),220):
        args = [jdk/'javap','-J-Duser.language=en','-public','-classpath',folder,*names[pos:pos+220]]
        data = sp.check_output(args,text=True,timeout=100)
        current = None
        for line in data.splitlines():
            if line.endswith('{'):
                current = line if line.startswith('public ') else None
                if current:
                    owners.add(current)
            elif current and line.startswith('  public '):
                members.add((current,line))
    return owners,members

base = Path(sys.argv[1]).resolve()
a,b = (signatures(base/v/'production') for v in ('before','after'))
for x,y in zip(a,b):
    if x != y:
        raise AssertionError((sorted(x-y)[:10],sorted(y-x)[:10]))
print('PASS javap -public identical for',len(a[0]),'public types and',len(a[1]),'public members')
