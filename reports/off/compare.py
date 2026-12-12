"""Compare two RKern src trees in isolated JVMs using JDK 21 and local fixtures."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import hashlib
import os
import re
import subprocess as sp
import sys
import tempfile

if len(sys.argv) != 3:
    raise SystemExit('python3 compare.py /path/to/baseline /path/to/candidate')

here = Path(__file__).resolve().parent
test = here / 'tests'
lib = here / 'lib'
for line in (here/'sha256.txt').read_text().splitlines():
    digest, name = line.split()
    if not (lib/name).is_file() or hashlib.sha256((lib/name).read_bytes()).hexdigest() != digest:
        raise SystemExit(f'Check {name} or run fetch.py first.')
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path('')
out = Path(tempfile.mkdtemp(prefix='rkern-compare-')).resolve()
print('Run directory', out, flush=True)
sources = {v: Path(p).resolve()/'src' for v,p in zip(['before','after'],sys.argv[1:])}

def run(args, cwd, log):
    with log.open('wb') as stream, log.with_suffix('.err').open('wb') as err:
        sp.run([str(jdk/args[0]), *args[1:]], cwd=cwd, stdout=stream,
               stderr=err, check=True, timeout=240)

def compile_java(files, cp, dest):
    dest.mkdir()
    argfile = dest.with_suffix('.args')
    argfile.write_text(''.join('"'+str(f)+'"\n' for f in files))
    run(['javac','-J-Xmx2g','--enable-preview','--release','21','-proc:none',
         '-encoding','UTF-8','-sourcepath','','-cp',cp,'-d',dest,'@'+str(argfile)],
        dest.parent,dest.with_suffix('.log'))

def build(version):
    src = sources[version]
    work = out/version
    work.mkdir()
    files = sorted(src.rglob('*.java'))
    if not files:
        raise SystemExit(f'Missing sources in {src}')
    compile_java(files,str(lib/'*'),work/'classes')
    server = src/'l1j/server/server'
    ids = (server/'IdFactory.java').read_text()
    if ids.count('loadState();') != 1:
        raise RuntimeError('Review ID fixture')
    (work/'IdFactory.java').write_text(ids.replace('loadState();','_curId = FIRST_ID;'))
    cp = f'{work}/classes:{lib}/*'
    common = [f for f in test.glob('*.java') if f.name not in ('CInstanceWork.java','RaceEquivalence.java')]
    compile_java(common+[work/'IdFactory.java'],cp,work/'checks')
    # Only the track simulation needs deterministic randomness and a timer recorder.
    rng = (server/'shared/GameRandom.java').read_text()
    marker = 'private GameRandom() {}'
    if marker not in rng or 'ThreadLocalRandom.current()' not in rng:
        raise RuntimeError('Review random fixture')
    (work/'GameRandom.java').write_text(rng.replace('ThreadLocalRandom.current()','seeded').replace(
        marker,marker+'\n    private static final Random seeded = new Random(72112L);'))
    compile_java([work/'GameRandom.java',test/'RaceEquivalence.java',test/'CInstanceWork.java'],
                 f'{work}/checks:{cp}',work/'track')
    (work/'size.mf').write_text('Premain-Class: l1j.server.server.model.PledgeSize\n')
    run(['jar','--create','--file','size.jar','--manifest','size.mf','-C','checks',
         'l1j/server/server/model/PledgeSize.class'],work,work/'jar.log')
    print(version,'compiled',len(files),'Java sources',flush=True)

def execute(pair):
    version, name = pair
    work = out/version
    folder = work/name
    folder.mkdir()
    (folder/'config').mkdir()
    (folder/'config/bug_race.properties').touch()
    src = sources[version]
    cls = re.search(r'^package ([^;]+);',(test/(name+'.java')).read_text(),re.M)
    main = (cls.group(1)+'.' if cls else '') + name
    cp = f'{work}/checks:{work}/classes:{lib}/*:{src}'
    if name=='RaceEquivalence':
        cp=f'{work}/track:{cp}'
    opts = ['-javaagent:'+str(work/'size.jar')] if name=='PledgeSize' else []
    run(['java','--enable-preview','-ea','-Xmx768m','-Dfixed=true','-Dtest.src='+str(src),
          *opts, '-cp',cp,main,version],folder,work/(name+'.log'))

names=['MarketEquivalence','LargeMarket','PledgeTest','PledgeSize','ShopEquivalence','RaceEquivalence',
       'RaceTest','AttendanceCatalogCheck']
with ThreadPoolExecutor(max_workers=int(os.getenv('JOBS','2'))) as pool:
    list(pool.map(build,sources))
    list(pool.map(execute,[(v,n) for v in sources for n in names]))
for name in names:
    a,b=[(out/v/(name+'.log')).read_bytes() for v in sources]
    if name=='AttendanceCatalogCheck':
        for tag in ['default','custom']:
            for group in ['NORMAL','PC_CAFE']:
                x,y = [(out/v/name/f'{v}-{tag}-{group}.bin').read_bytes() for v in sources]
                if not x or x!=y: raise AssertionError((name,tag,group))
        # Forced reload between sends intentionally uses a single version now.
        if b'old normal + new cafe' not in a or b'old normal + old cafe' not in b:
            raise AssertionError('unexpected paired delivery')
        a=a.replace(b'old normal + new cafe',b'old normal + old cafe')
    if not a or a!=b:
        raise AssertionError(f'Different output for {name}. See {out}')
    print('PASS',name,hashlib.sha256(b).hexdigest())
