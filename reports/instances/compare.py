"""Use the same JDK, game data and checks to measure two clean builds."""
from pathlib import Path
from names import rename
import hashlib
import os
import re
import subprocess as sp
import tempfile

here = Path(__file__).resolve().parent
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
lib = here/'lib'
base = '3e324a1dacf9047353a7871f56523a68a4196737'
root = Path.cwd()
out = Path(tempfile.mkdtemp(prefix='rkern-instances-')).resolve()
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
prior = {
    'data':'d14a28fd8de72c4a6bd599e3e6b2978e28c74382',
    'density':'70df32e5278fa50090bdd41a76391c427e7f9539',
    'runtime':'f807512f4128f2b0d5b6b52a61d675b6f8f35255',
}
for suite,revision in prior.items():
    with (out/'history.tar').open('wb') as archive:
        sp.run(['git','archive',revision,'reports/'+suite+'/tests'],cwd=root,stdout=archive,check=True)
    sp.run(['tar','xf','history.tar'],cwd=out,check=True)
tests = out/'reports/data/tests'
# Compare the same data after undoing ONLY the two name changes for digests.
# The runtime is always fed its own unmodified files. audit.py checks every byte.
labels = '(s.equals("CControlTower") ? "CTower" : s.equals("CSignBoard") ? "CSignboard" : s)'
for path,old,new in [
    (tests/'AllDefinitions.java','out.writeUTF(s);','out.writeUTF(table.equals("npc") && i==5 ? '+labels+' : s);'),
    (out/'reports/density/tests/NpcTextCheck.java','out.writeUTF(value);',
        'out.writeUTF(i==2 ? '+re.sub(r"\bs\b","value",labels)+' : value);')
]:
    data=path.read_text()
    if data.count(old)!=1: raise AssertionError(path)
    path.write_text(data.replace(old,new))

model = 'l1j.server.server.model.'
book = model+'monsterbook.'
checks = [
    ('ActorFactoryCheck',False),
    ('TowerCheck',False),
    (model+'TriggerCheck',False),
    ('CraftSlotCheck',False),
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
    previous = [p for suite in prior for p in (out/'reports'/suite/'tests').glob('*.java')]
    new = wd/'tests'
    new.mkdir()
    for p in (here/'tests').glob('*.java'):
        text = p.read_text()
        if version=='after' and p.name!='ActorFactoryCheck.java':
            text = rename(text)
        (new/p.name).write_text(text)
    compile_java([*previous, *new.glob('*.java')], wd/'checks', cp)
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
for metric in ('triggerMove','triggerAction'):
    measure('TriggerCheck','ALLOC '+metric+r' bytes=(\d+)')
print('PASS all',len(checks),'comparisons')
