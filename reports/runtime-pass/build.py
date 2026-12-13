"""Use the same JDK, game data and checks to measure two clean builds."""
from pathlib import Path
import sys
import hashlib
import os
import subprocess as sp
import tempfile

here = Path(__file__).resolve().parent
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
lib = here/'lib'
base = '6c4661b817f7bad05eacf66a9d97d87abffd629b'
root = Path.cwd()
out = Path(tempfile.mkdtemp(prefix='rkern-runtime-pass-')).resolve()
print('Results',out,flush=True)

for row in (here/'sha256.txt').read_text().splitlines():
    expected,filename = row.split()
    jar = lib/filename
    if not jar.is_file() or hashlib.sha256(jar.read_bytes()).hexdigest() != expected:
        raise SystemExit('Run fetch.py and check '+filename)

def compile_java(sources, dest, cp):
    dest.mkdir()
    args = dest.with_suffix('.args')
    args.write_text(''.join('"'+str(p)+'"\n' for p in sorted(sources)))
    if args.stat().st_size == 0:
        raise RuntimeError('No Java files')
    with dest.with_suffix('.err').open('wb') as stderr:
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','-J-Xmx2500m','--enable-preview','--release','21','-proc:none',
                '-encoding','UTF-8','-sourcepath','','-cp',cp,'-d',dest,'@'+str(args)],
               stderr=stderr,cwd=dest.parent,check=True,timeout=420)

with (out/'base.tar').open('wb') as archive:
    sp.run(['git','archive',base,'src'],cwd=root,stdout=archive,check=True)
sp.run(['tar','xf','base.tar'],cwd=out,check=True)
with (out/'fixture.tar').open('wb') as archive:
    sp.run(['git','archive','d14a28fd8de72c4a6bd599e3e6b2978e28c74382',
            'reports/data/tests/fixture'],cwd=root,stdout=archive,check=True)
sp.run(['tar','xf','fixture.tar'],cwd=out,check=True)
tests=out/'reports/data/tests'

def build(version,src):
    wd = out/version
    wd.mkdir()
    files = list(src.rglob('*.java'))
    compile_java(files, wd/'production', str(lib/'*'))
    print('COMPILED',version,len(files),flush=True)
    cp = os.pathsep.join(map(str,[wd/'production',lib/'*']))
    # Only the isolated runtime gets a test map and a local ID counter.
    ids = (src/'l1j/server/server/IdFactory.java').read_text()
    if ids.count('loadState();') != 1:
        raise RuntimeError('Review IdFactory test setup')
    (wd/'IdFactory.java').write_text(ids.replace('loadState();','_curId = FIRST_ID;'))
    compile_java([tests/'fixture/MapReader.java',wd/'IdFactory.java'], wd/'fixture',cp)

for v,src in [('before',out/'src'),('after',root/'src')]:
    build(v,src)
