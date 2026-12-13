"""Compare javap public declarations including public nested classes in two compiled trees."""
from pathlib import Path
from names import rename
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
before_types={rename(t) for t in a[0]}
before_methods={(rename(t),rename(member)) for t,member in a[1]}
if len(before_types)!=len(a[0]) or len(before_methods)!=len(a[1]): raise AssertionError('collision')
if before_types!=b[0]: raise AssertionError((before_types-b[0], b[0]-before_types))
owner='public class l1j.server.server.model.world.instance.shared.CBattleTower extends l1j.server.server.model.Instance.CControlTower {'
register='  public void add_damage_listeners(l1j.server.server.shared.listener.DamageListener<l1j.server.server.model.world.instance.shared.CBattleTower>);'
removed=before_methods-b[1]
added=b[1]-before_methods
if removed!={(owner,register)} or added!={(owner,register.replace('public void','public synchronized void')),(owner,'  public void deleteMe();')}:
    raise AssertionError((sorted(removed)[:12],sorted(added)[:12]))
print('PASS javap -public',len(before_types),'public types,',len(before_methods),'->',len(b[1]),'public members')
print('PASS all declarations accounted for after name mapping. CBattleTower adds deleteMe override, synchronizes listener registration.')
print('Scope excludes protected fields. CControlTower._lastattacker was removed.')
