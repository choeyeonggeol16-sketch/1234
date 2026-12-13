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
base = 'd43b09a3840bd9126643b2faaa99e9280a286276'
root = Path.cwd()
out = Path(tempfile.mkdtemp(prefix='rkern-runtime-')).resolve()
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

# Reuse the pinned prior tests and their isolated map/ID fixtures.
previous = 'd14a28fd8de72c4a6bd599e3e6b2978e28c74382'
with (out/'history.tar').open('wb') as archive:
    sp.run(['git','archive',previous,'reports/data/tests'],cwd=root,stdout=archive,check=True)
sp.run(['tar','xf','history.tar'],cwd=out,check=True)
tests = out/'reports/data/tests'
density = '70df32e5278fa50090bdd41a76391c427e7f9539'
with (out/'density.tar').open('wb') as archive:
    sp.run(['git','archive',density,'reports/density/tests'],cwd=root,stdout=archive,check=True)
sp.run(['tar','xf','density.tar'],cwd=out,check=True)
density_tests = out/'reports/density/tests'
model = 'l1j.server.server.model.'
book = model+'monsterbook.'
checks = [
    (model+'RegistryLiveCheck',True),
    (model+'CellLiveCheck',True),
    ('InventoryLiveCheck',True),
    (model+'character.itemreuse.DelayLiveCheck',True),
    ('KnownLiveCheck',True),
    ('AiLiveCheck',True),
    ('PathLiveCheck',True),
    ('NpcTextCheck',True),
    ('FieldsCheck',True),
    ('MobSkillCheck',True),
    ('PortalCheck',True),
    (model+'shop.ShopDataCheck',True),
    ('DesireCheck',True),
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
    compile_java([*tests.glob('*.java'), *density_tests.glob('*.java'), *(here/'tests').glob('*.java')], wd/'checks', cp)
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
        if name in ('FieldsCheck','NpcTextCheck','MobSkillCheck'):
            args.extend(['--add-opens','java.base/java.lang=ALL-UNNAMED'])
        if name in ('ObjectDbCheck','ShopDataCheck'):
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
    label = pat.split('(')[0]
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
sizes={
    'RegistryLiveCheck':['one','fullLeaf','mapObjects','onePlayerPerMap'],
    'CellLiveCheck':['cells4096'],
    'InventoryLiveCheck':['oneDirty'],
    'DelayLiveCheck':['both1','both8'],
    'KnownLiveCheck':['knownSmall','knownMixed','knownCrowd','knownDense'],
    'AiLiveCheck':['combat','crowded97'],
    'PathLiveCheck':['path-'+m for m in ('fresh','direct','follow','chase','both')],
}
allocations={
    'RegistryLiveCheck':['oneRangeChurn'],
    'CellLiveCheck':['cellMoves'],
    'InventoryLiveCheck':['oneDirtyCycle','unequipped5','objects6','missing5','oneType'],
    'DelayLiveCheck':['growth'],
    'KnownLiveCheck':['knownCycles'],
    'AiLiveCheck':['pqCycles'],
}
for tag,metrics in [('SIZE',sizes),('ALLOC',allocations)]:
    for test,labels in metrics.items():
        for label in labels:
            measure(test,tag+' '+label+r' bytes=(\d+)')
for test,labels in [('InventoryLiveCheck',['cleanTracker','twoDirty']),('CellLiveCheck',['retiredBuckets']),
                    ('RegistryLiveCheck',['empty','twoRanges','backToOneRange','retired'])]:
    for label in labels:
        a,b = [int(re.search('SIZE '+label+r' bytes=(\d+)',log(v,test))[1]) for v in ('before','after')]
        print('OTHER',label,a,'->',b,'bytes')
print('PASS all',len(checks),'comparisons')
