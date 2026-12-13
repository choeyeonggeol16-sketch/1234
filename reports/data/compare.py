"""Use the same JDK, game data and checks to measure two clean builds."""
from pathlib import Path
import hashlib
import os
import re
import subprocess as sp
import tempfile

here = Path(__file__).resolve().parent
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
lib = here/'lib'
base = '2b732e77904ddfcd9720014bbbd6ae0a92c6151d'
root = Path.cwd()
out = Path(tempfile.mkdtemp(prefix='rkern-data-')).resolve()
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
        sp.run([jdk/'javac','-J-Xmx2500m','--enable-preview','--release','21','-proc:none',
                '-encoding','UTF-8','-sourcepath','','-cp',cp,'-d',dest,'@'+str(args)],
               stderr=stderr,cwd=dest.parent,check=True,timeout=420)

tests = here/'tests'
model = 'l1j.server.server.model.'
book = model+'monsterbook.'
checks = [
    ('ObjectDbCheck',True),
    ('ItemStatsCheck',True),
    (model+'character.animation.SpriteCheck',True),
    (model+'character.TileOccupancy.TileCapacity',True),
    (book+'BookIndexCheck',True),
    (book+'BookWireCheck',False),
    ('AllDefinitions',False),
    ('ScriptCheck',False),
]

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
    compile_java(tests.glob('*.java'), wd/'checks', cp)
    compile_java((tests/'wire').glob('*.java'), wd/'wire', cp)
    for main,agent in checks:
        name = main.rsplit('.',1)[-1]
        run = wd/name
        run.mkdir()
        args = [jdk/'java','--enable-preview','-Xmx768m','-ea']
        if agent:
            manifest = run/'agent.mf'
            manifest.write_text('Premain-Class: '+main+'\n')
            jar = run/'size.jar'
            sp.run([jdk/'jar','--create','--file',jar,'--manifest',manifest,'-C',wd/'checks','.'],
                   cwd=run,timeout=30,check=True)
            args.append('-javaagent:'+str(jar))
        if name == 'ObjectDbCheck':
            args.extend(['--add-opens','java.base/java.util=ALL-UNNAMED'])
        checks_dir = wd/('wire' if name=='BookWireCheck' else 'checks')
        paths = [checks_dir,wd/'fixture',wd/'production',lib/'*',src]
        args.extend(['-cp',os.pathsep.join(map(str,paths)),main,src])
        with (run/'out.txt').open('wb') as stdout,(run/'out.err').open('wb') as stderr:
            sp.run(args,cwd=run,stdout=stdout,stderr=stderr,timeout=200,check=True)
        print('PASS',version,name,flush=True)

def log(version,name):
    return (out/version/name/'out.txt').read_text()

def measure(name,pat):
    a,b = [int(re.search(pat,log(v,name))[1]) for v in ('before','after')]
    label = 'SpecialStats' if name == 'ItemStatsCheck' else pat.split('(')[0]
    print(label,a,'->',b,'bytes, saved',a-b, f'({(a-b)*100/a:.2f}%)')
    if b >= a:
        raise AssertionError('No reduction on this configuration: '+name)

with (out/'base.tar').open('wb') as archive:
    sp.run(['git','archive',base,'src'],cwd=root,stdout=archive,check=True)
sp.run(['tar','xf','base.tar'],cwd=out,check=True)
for version,src in [('before',out/'src'),('after',root/'src')]:
    build(version,src)

for main,_ in checks:
    name = main.rsplit('.',1)[-1]
    def results(version):
        return [x for x in log(version,name).splitlines() if x.startswith('PASS')]
    if not results('before') or results('before') != results('after'):
        raise AssertionError(name+' output mismatch')
    print('MATCH',name)
measure('ObjectDbCheck',r'SIZE names bytes=(\d+)')
measure('ObjectDbCheck',r'SIZE drops bytes=(\d+)')
measure('ItemStatsCheck',r'SIZE containers=6185 arrays=\d+ objects=\d+ bytes=(\d+)')
measure('SpriteCheck',r'SIZE generation=(\d+)')
measure('TileCapacity',r'maps=292 actors=34238 npcBytes=(\d+)')
measure('TileCapacity',r'onePlayerPerMapBytes=(\d+)')
measure('BookIndexCheck',r'size mixed entries=100 stages=1 bytes=(\d+)')
measure('BookIndexCheck',r'size complete entries=637 stages=3 bytes=(\d+)')
measure('ScriptCheck',r'ALLOC sumOfMedians=(\d+)')
print('PASS all 8 comparisons')
