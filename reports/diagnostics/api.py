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
from compatibility import OWNER, DECLARATIONS
frame="public class "+OWNER+" extends javax.swing.JFrame {"
old={(frame,text) for text in DECLARATIONS}
new={(frame,text) for text in DECLARATIONS.values()}
assert old <= a[1] and new <= b[1]
assert a[1]-b[1] == old, sorted((a[1]-b[1])^old)[:15]
print("PASS only these 15 existing declarations changed, all to volatile")
for line in sorted(DECLARATIONS.values()):print(line)
a=(a[0],a[1]-old|new)
if not a[0]<=b[0] or not a[1]<=b[1]:
    raise AssertionError((sorted(a[0]-b[0])[:10],sorted(a[1]-b[1])[:10]))
print('PASS javap -public retained',len(a[0]),'public types and',len(a[1]),'members')
print('Added',len(b[0]-a[0]),'public types and',len(b[1]-a[1]),'public members')
for name in sorted(b[0]-a[0]):print('+',name)
for name,member in sorted(b[1]-a[1]):print('+',name,member.strip())
