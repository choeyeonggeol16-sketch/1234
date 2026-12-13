"""Repeat target dispatch on independent JVMs with normal tiered JIT enabled."""
import os
from pathlib import Path
import re
from statistics import median
import subprocess as sp
import sys
from tempfile import TemporaryDirectory

here=Path(__file__).resolve().parent
root=Path.cwd()
out=Path(sys.argv[1]).resolve()
java=(Path(os.environ['JAVA_HOME'])/'bin/java') if os.getenv('JAVA_HOME') else 'java'
no_ea='--no-ea' in sys.argv[2:]
print('Escape analysis disabled' if no_ea else 'Default JIT')
samples={'before':[],'after':[]}
for i in range(5):
    for version in (('before','after') if i%2==0 else ('after','before')):
        wd=out/version
        src=out/'src' if version=='before' else root/'src'
        cp=os.pathsep.join(map(str,[wd/'checks',wd/'fixture',wd/'production',here/'lib/*',src]))
        args=[java,'--enable-preview','-ea','-Xmx768m','-Drkern.baseline=false',
              '-cp',cp,'OwnerRosterCheck',src]
        if no_ea: args.insert(1,'-XX:-DoEscapeAnalysis')
        with TemporaryDirectory(prefix='rkern-target-') as folder:
            result=sp.run(args,cwd=folder,capture_output=True,text=True,timeout=120)
            if result.returncode or 'PASS 2 owner cleanup scenarios' not in result.stdout:
                raise RuntimeError(result.stdout+result.stderr)
        line=next(s for s in result.stdout.splitlines() if s.startswith('ALLOC targetDispatch '))
        samples[version].append(int(re.search(r'bytes=(\d+)',line)[1]))
        print('round',i+1,version,line,flush=True)
for version,numbers in samples.items():
    print(version,'median',median(numbers),'min',min(numbers),'max',max(numbers))
