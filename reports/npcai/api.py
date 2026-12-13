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
    'l1j.server.server.model.Instance.CNPC':'public final boolean isPendingNpcTimer(int, int);',
    'l1j.server.server.model.npc.ai.CItemDigest':'public synchronized boolean isArmed(int);',
}
if len(extra)!=len(expected) or any(expected.get(owner.split()[2] if ' final class ' not in owner else owner.split()[3])!=method.strip()
                                     for owner,method in extra):
    raise AssertionError(extra)
print('PASS javap -public',len(a[0]),'public types and',len(a[1]),'existing public members preserved')
for owner,method in sorted(extra): print('ADDED',owner.split('{')[0],method.strip())
