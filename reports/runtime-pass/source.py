"""Check file boundaries, preserved metadata, header policy, and imports on all sources."""
from pathlib import Path
import os,sys,subprocess as sp,tempfile
here=Path(__file__).resolve().parent
src=Path('src')
base=Path(sys.argv[1]).resolve()/'src'
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
def resources(folder):
    return {p.relative_to(folder) for p in folder.rglob('*') if p.is_file()}
files=resources(src)
if files!=resources(base): raise AssertionError('path set')
modified=[]
for p in sorted(files):
    old=(base/p).read_bytes()
    new=(src/p).read_bytes()
    if old==new: continue
    if p.suffix!='.java' or old.split(b'\n',1)[0]!=new.split(b'\n',1)[0]: raise AssertionError(p)
    modified.append(p)
    print('CHANGED',p)
print('PASS same',len(files),'source paths and preserved first lines, modified',len(modified),'Java sources')
with tempfile.TemporaryDirectory(prefix='source-verify-') as dest:
    exports=['--add-exports','jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED',
        '--add-exports','jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED']
    sp.run([jdk/'javac','-encoding','UTF-8',*exports,'-d',dest,here/'SourceCheck.java'],check=True)
    sp.run([jdk/'java','-XX:TieredStopAtLevel=1',*exports,'-cp',dest,'SourceCheck',base,src,'audit'],check=True)
