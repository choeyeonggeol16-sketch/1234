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
    common = [f for f in test.glob('*.java') if version=='after' or f.name!='AuctionSnapshotTest.java']
    compile_java(common+[work/'IdFactory.java'],cp,work/'checks')
    for group in ('join','box','enchant'):
        compile_java(sorted((test/group).glob('*.java')),cp,work/group)
    print(version,'compiled',len(files),'Java sources',flush=True)

def execute(pair):
    version,name = pair
    work=out/version
    folder=work/name
    folder.mkdir()
    src=sources[version]
    group={'JoinCheck':'join','BoxCheck':'box','EnchantCheck':'enchant'}.get(name)
    path=(test/group if group else test)/(name+'.java')
    cls=re.search(r'^package ([^;]+);',path.read_text(),re.M)
    main=(cls.group(1)+'.' if cls else '') + name
    cp=f'{work}/checks:{work}/classes:{lib}/*:{src}'
    if group:
        cp=f'{work}/{group}:{cp}'
    run(['java','--enable-preview','-ea','-Xmx768m','-Dtest.src='+str(src),
         '-Duser.language=en','-Duser.country=US','-cp',cp,main,version],folder,work/(name+'.log'))

def public_api():
    changed=[]
    for java in sources['before'].rglob('*.java'):
        rel=java.relative_to(sources['before'])
        other=sources['after']/rel
        if not other.is_file():
            raise AssertionError('Missing '+str(rel))
        if java.read_bytes()!=other.read_bytes():
            changed.append('.'.join(rel.with_suffix('').parts))
    def read(version):
        folder=out/version
        run(['javap','-public','-classpath',str(folder/'classes'),*sorted(changed)],folder,folder/'api.log')
        surface=set()
        for line in (folder/'api.log').read_text().splitlines():
            if line.endswith('{'):
                owner=line
            elif line.startswith('  public '):
                surface.add((owner,line.replace(' synchronized ', ' ')))
        return surface
    before=read('before')
    missing=before-read('after')
    if missing: raise AssertionError(sorted(missing))
    print('PASS public API',len(changed),'changed top-level files,',len(before),'existing public members')

names=['RecipeCheck','MonsterBookCheck','AuctionEquivalence','JoinCheck','BoxCheck','EnchantCheck']
with ThreadPoolExecutor(max_workers=int(os.getenv('JOBS','2'))) as pool:
    list(pool.map(build,sources))
    tasks=[(v,n) for v in sources for n in names+['BoxAllocation']]
    list(pool.map(execute,tasks+[('after','AuctionSnapshotTest')]))
public_api()
for name in names:
    a,b=[(out/v/(name+'.log')).read_bytes() for v in sources]
    if name=='MonsterBookCheck':
        for suffix in ('0.bin','1.bin','2.bin','rewards.txt'):
            old,new=[(out/v/name/(v+'-'+suffix)).read_bytes() for v in sources]
            if not old or old!=new: raise AssertionError(suffix)
        for old,new in [(b'distinct threshold objects=637',b'distinct threshold objects=4'),
                        (b'old reward list size after dispose=0',b'old reward list size after dispose=1')]:
            if old not in a or new not in b: raise AssertionError(new)
            a=a.replace(old,new)
    if not a or a!=b:
        raise AssertionError(f'Different output for {name}. See {out}')
    print('PASS',name,hashlib.sha256(b).hexdigest())
for v in sources:
    print((out/v/'BoxAllocation.log').read_text().strip())
print((out/'after/AuctionSnapshotTest.log').read_text().strip())
