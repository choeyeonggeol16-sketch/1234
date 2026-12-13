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
if a[0] != b[0] or not a[1] <= b[1]:
    raise AssertionError((sorted(a[0]^b[0])[:10],sorted(a[1]-b[1])[:10]))
extra=b[1]-a[1]
expected={
    'public static void scheduleActorTimer(long, long, java.util.function.LongConsumer, java.util.function.LongConsumer);',
    'public static void retryActorTimers();',
}
if (len(extra)!=len(expected) or {m.strip() for _,m in extra}!=expected
    or any('class l1j.server.server.model.world.CWorldWork ' not in owner for owner,_ in extra)):
    raise AssertionError(extra)
print('PASS javap -public',len(a[0]),'public types and',len(a[1]),'existing public members preserved')
for owner,method in sorted(extra):
    print('PASS new CWorldWork method',method.strip())
