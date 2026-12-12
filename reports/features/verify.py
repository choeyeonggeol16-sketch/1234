"""Linux / JDK 21. Compare the source in this checkout with c5e0713 in isolated JVMs."""
import hashlib, os, re, shutil, subprocess as sp, sys, tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

here = Path(__file__).resolve().parent
lib = here / 'lib'
base = 'c5e07130bcdd2141901469e5b542c8dbeee865b9'
reports = {'memory':'be805e9003165c5e0a36fcc747275f75de1a6bd9',
           'off':'def6750f413f6a0783a6d5e84bca8317477a8aed',
           'gameplay':'3fa8917667356477e612787a9fd3089c93aaef78'}
for line in (here/'sha256.txt').read_text().splitlines():
    digest, name=line.split()
    if not (lib/name).exists() or hashlib.sha256((lib/name).read_bytes()).hexdigest()!=digest:
        raise SystemExit('Run fetch.py and check '+name)
if not os.getenv('DISPLAY'):
    raise SystemExit('Use xvfb-run -a or set DISPLAY for the GUI tests.')
out=Path(tempfile.mkdtemp(prefix='rkern-features-')).resolve()
print('Results',out,flush=True)
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path('')
checkout=Path.cwd()
jobs=int(os.getenv('JOBS','3'))
def tool(name):
    return str(jdk/name)
def run(args,folder,log,timeout=300):
    with log.with_suffix('.log').open('wb') as stdout, log.with_suffix('.err').open('wb') as stderr:
        sp.run(args,cwd=folder,stdout=stdout,stderr=stderr,timeout=timeout,check=True)
def compile_java(files, dest, cp):
    dest.mkdir()
    argfile=dest.with_suffix('.args')
    argfile.write_text(''.join('"'+str(p)+'"\n' for p in files))
    run([tool('javac'),'-J-Xmx2500m','--enable-preview','--release','21','-proc:none',
         '-encoding','UTF-8','-sourcepath','','-cp',cp,'-d',dest,'@'+str(argfile)],dest.parent,dest)
def fetch_source():
    # Extract only tracked source paths. Never write into the two production trees.
    old=out/'baseline'
    old.mkdir()
    with (out/'base.tar').open('wb') as f:
        sp.run(['git','archive',base,'src'],stdout=f,check=True)
    sp.run(['tar','xf',out/'base.tar','-C',old],check=True)
    return old/'src'
def unpack_tests():
    old=out/'history'
    old.mkdir()
    for name,rev in reports.items():
        prefix='reports/'+name+'/tests'
        with (old/(name+'.tar')).open('wb') as f:
            sp.run(['git','archive',rev,prefix],stdout=f,check=True)
        sp.run(['tar','xf',old/(name+'.tar'),'-C',old],check=True)
    return old/'reports'
source={'before':fetch_source(),'after':checkout/'src'}
history=unpack_tests()
rename={a:b for _,a,b in (line.split('\t') for line in (here/'types.tsv').read_text().splitlines()[1:]) if a.startswith('L1')}
pattern=re.compile(r'\b('+'|'.join(rename)+r')\b')
def rename_text(s):
    return pattern.sub(lambda m:rename[m[0]],s)
def adapt(directory):
    # The NPC alias test intentionally feeds literal L1 names to both servers.
    for p in list(directory.rglob('*.java')):
        s=p.read_text()
        if p.name=='CatalogEquivalence.java':
            s=s.replace('L1WorldMap','CWorldMap').replace('L1V1Map','CTileMap')
        elif p.name=='PledgeSize.java':
            s=rename_text(s).replace('bytes: CPledge=','bytes: L1Clan=')
        else:
            s=rename_text(s)
        p.write_text(s)
        if p.stem in rename: p.rename(p.with_name(rename[p.stem]+'.java'))
def build(v):
    folder=out/v
    folder.mkdir()
    files=sorted(source[v].rglob('*.java'))
    if not files: raise RuntimeError('Empty source')
    compile_java(files,folder/'production',str(lib/'*'))
    print(v,len(files),'sources compiled',flush=True)
def check_tree():
    tree=source['after']
    files=list(tree.rglob('*.java'))
    assert not [f for f in files if f.stem.startswith('L1')]
    assert len({p.stem.casefold() for p in files})==len(files)
    for name,col in [('npc',4),('trap',2)]:
        old,new=[(src/'script/definitions'/(name+'.tsv')).read_bytes().splitlines(keepends=True) for src in source.values()]
        assert old[:3]==new[:3] and len(old)==len(new)
        for line1,line2 in zip(old[3:],new[3:],strict=True):
            a,b=line1.split(b'\t'),line2.split(b'\t')
            assert not b[col].startswith(b'L1')
            a[col]=b[col]
            assert a==b
        print('PASS',name,len(new)-3,'only implementation labels changed',flush=True)

check_tree()
with ThreadPoolExecutor(max_workers=jobs) as pool:
    list(pool.map(build,source))
route=out/'router'
route.mkdir()
sp.run([sys.executable,here/'route_fixtures.py',route,tool('javap'),out/'before/production'],check=True)
def prepare(v):
    wd=out/v
    cp=f'{wd}/production:{lib}/*'
    src=source[v]/'l1j/server/server'
    tests=wd/'tests'
    shutil.copytree(here/'tests',tests)
    shutil.copytree(route/'stubs',tests/'route',dirs_exist_ok=True)
    shutil.copytree(history/'memory/tests',tests/'memory')
    if v=='after':
        for key in ('off','gameplay'):
            shutil.copytree(history/key/'tests',tests/key)
        adapt(tests)
    ids=(src/'IdFactory.java').read_text()
    assert ids.count('loadState();')==1
    (tests/'memory/IdFactory.java').write_text(ids.replace('loadState();','_curId = FIRST_ID;'))
    compile_java(sorted((tests/'memory').glob('*.java')),wd/'memory',cp)
    for group in ('common','route','card','effects','ranking')+(('party',) if v=='after' else ()):
        compile_java(sorted((tests/group).rglob('*.java')),wd/group,cp)
    if v=='before':return
    off=tests/'off'
    compile_java([p for p in off.glob('*.java') if p.stem not in ('RaceEquivalence','CInstanceWork')],wd/'off',cp)
    (wd/'size.mf').write_text('Premain-Class: l1j.server.server.model.PledgeSize\n')
    run([tool('jar'),'--create','--file','size.jar','--manifest','size.mf','-C','off',
         'l1j/server/server/model/PledgeSize.class'],wd,wd/'jar')
    rng=(src/'shared/GameRandom.java').read_text()
    marker='private GameRandom() {}'
    assert marker in rng and 'ThreadLocalRandom.current()' in rng
    (wd/'GameRandom.java').write_text(rng.replace('ThreadLocalRandom.current()','seeded').replace(
        marker,marker+'\n    private static final Random seeded = new Random(72112L);'))
    compile_java([wd/'GameRandom.java',off/'RaceEquivalence.java',off/'CInstanceWork.java'],wd/'track',cp)
    game=tests/'gameplay'
    compile_java(sorted(game.glob('*.java')),wd/'gameplay',cp)
    for key in ('box','join','enchant'):
        compile_java(sorted((game/key).glob('*.java')),wd/key,cp)
with ThreadPoolExecutor(max_workers=jobs) as pool:
    list(pool.map(prepare,source))
print('Compiled isolated checks',flush=True)

from run_checks import exercise
exercise(out,here,source,jobs,tool('java'),rename_text)
from api_check import compare_api
compare_api(here,out,source,tool('javap'))
