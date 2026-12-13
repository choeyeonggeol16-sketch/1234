"""Repeat the original, unpaced ownership regression on otherwise isolated JVMs."""
from pathlib import Path
import hashlib
import os
import subprocess as sp
import sys
import tempfile
root=Path.cwd()
here=Path(__file__).resolve().parent
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
out,regression=map(lambda arg:Path(arg).resolve(),sys.argv[1:3])
memory=regression/'after/memory'
if not (memory/'l1j/server/server/storage/CacheOwnershipTest.class').is_file():
    raise SystemExit('Complete regression.py first')
def manifest(v):
    directory=out/v/'production/l1j/server/server/storage'
    return {p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in directory.glob('CacheD*.class')}
a,b=manifest("before"),manifest("after")
if not a or a!=b: raise AssertionError('Inspect changed CacheD bytecode')
print('MATCH',len(a),'CacheD class files')
success={'before':0,'after':0}
for attempt in range(1,4):
    for v in (('before','after') if attempt%2 else ('after','before')):
        src=(out if v=='before' else root)/'src'
        with tempfile.TemporaryDirectory(prefix='npc-cache-') as tmp:
            cp=os.pathsep.join(str(p) for p in (memory,out/v/'production',here/'lib'/'*',src))
            command=[jdk/'java','--enable-preview','-XX:TieredStopAtLevel=1','-Xmx768m','-ea','-Dfixed=true',
                     '-Dtest.src='+str(src),'-Djava.util.prefs.userRoot='+str(Path(tmp)/'prefs'),'-cp',cp,
                     'l1j.server.server.storage.CacheOwnershipTest']
            run=sp.run(command,cwd=tmp,timeout=150,text=True,capture_output=True)
            if run.returncode:
                if 'CacheD DB request backlog is full' not in run.stderr:
                    raise AssertionError((run.stdout,run.stderr))
                print('REJECTED',attempt,v,'CacheD DB request backlog is full',flush=True)
            else:
                if 'jobs=3000 accounts=0 activeUsers=0 itemOwners=0 queued=0 deferredRelease=OK' not in run.stdout:
                    raise AssertionError(run.stdout)
                print('PASS',attempt,v,run.stdout.strip(),flush=True)
                success[v]+=1
print('Completed 6 cache runs',success)
