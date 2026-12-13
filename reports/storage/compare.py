"""Use the same JDK, game data and checks to measure two clean builds."""
from pathlib import Path
import sys
import hashlib
import time
import os
from concurrent.futures import ThreadPoolExecutor
import subprocess as sp

here = Path(__file__).resolve().parent
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
lib = here/'lib'
root = Path.cwd()
out = Path(sys.argv[1]).resolve()
print('Results',out,flush=True)

for row in (here/'sha256.txt').read_text().splitlines():
    expected,filename = row.split()
    jar = lib/filename
    if not jar.is_file() or hashlib.sha256(jar.read_bytes()).hexdigest() != expected:
        raise SystemExit('Run fetch.py and check '+filename)

def compile_java(sources, dest, cp):
    dest.mkdir(exist_ok=True)
    args = dest.with_suffix('.args')
    args.write_text(''.join('"'+str(p)+'"\n' for p in sorted(sources)))
    if args.stat().st_size == 0:
        raise RuntimeError('No Java files')
    with dest.with_suffix('.err').open('wb') as stderr:
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','-J-Xmx2500m','--enable-preview','--release','21','-proc:none',
                '-encoding','UTF-8','-sourcepath','','-cp',cp,'-d',dest,'@'+str(args)],
               stderr=stderr,cwd=dest.parent,check=True,timeout=420)

# Reuse the pinned prior tests and their isolated map/ID fixtures.
prior = {
    'npclife':'95955c0e267536521246ff980491af891082ce25',
    'npcai':'4b813dc8df8053555faa00a21123e98f2244035a',
    'combat':'b5872264d4d6c474c12efa849980645176cd3acb',
    'timers':'56f3f6a7f5063c82554f424af34ba9ab8786c3d0',
    'recovery':'fe0ff5f492c2a28fdc444e8907cbc7205a82e18e',
    'lifetime':'db5fec7150533a61be17dbd0e8bf92a7e5ebd119',
    'data':'d14a28fd8de72c4a6bd599e3e6b2978e28c74382',
    'density':'70df32e5278fa50090bdd41a76391c427e7f9539',
    'runtime':'f807512f4128f2b0d5b6b52a61d675b6f8f35255',
}
for suite,revision in prior.items():
    with (out/'history.tar').open('wb') as archive:
        sp.run(['git','archive',revision,'reports/'+suite+'/tests'],cwd=root,stdout=archive,check=True)
    sp.run(['tar','xf','history.tar'],cwd=out,check=True)
tests = out/'reports/data/tests'
instances='26dcad35dde1e3c520386079733a65c7082bb8c2'
with (out/'actors.tar').open('wb') as archive:
    sp.run(['git','archive',instances,'reports/instances'],cwd=root,stdout=archive,check=True)
sp.run(['tar','xf','actors.tar'],cwd=out,check=True)
actors=out/'reports/instances'
sys.path.insert(0,str(actors))
from names import rename

model = 'l1j.server.server.model.'
book = model+'monsterbook.'
checks = [
    ('CapacityDbCheck',False),
    ('OwnerDbCheck',False),
    ('AccountDbCheck',False),
    ('ItemDbCheck',False),
    ('SocialDbCheck',False),
    ('HadinDbCheck',False),
    ('SaveDbCheck',False),
    ('CombatLifetimeCheck',False),
    ('ChaseLifetimeCheck',False),
    ('DesireLifetimeCheck',True),
    ('TimerLifetimeCheck',False),
    ('InboxLifetimeCheck',False),
    ('IceLifetimeCheck',False),
    ('ParameterAiCheck',False),
    ('DesireAiCheck',True),
    ('EventAiCheck',False),
    ('RouteAiCheck',True),
    ('ControllerAiCheck',False),
    ('NpcTimerAiCheck',False),
    ('HateSlotsCheck',True),
    ('EffectSlotsCheck',True),
    ('EffectCostCheck',False),
    ('PartySlotsCheck',False),
    ('ContributeCheck',False),
    ('DualTimerCheck',False),
    ('PetCapacityCheck',False),
    ('SummonCallbackCheck',False),
    ('SummonRecoveryCheck',False),
    ('SummonTimerCheck',False),
    ('PetRelogCheck',False),
    ('TargetSnapshotCheck',False),
    ('DogRetirementCheck',False),
    ('PetTriggerCheck',True),
    ('PetLootCheck',False),
    ('PetRetirementCheck',False),
    ('PetOfflineCheck',False),
    ('SummonCheck',False),
    ('OwnerRosterCheck',False),
    ('RosterMapCheck',False),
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
    if '--parallel-build' in sys.argv[2:]:
        limit=time.monotonic()+600
        while not all((wd/'fixture/l1j/server'/f).is_file() for f in ('MapReader.class','server/IdFactory.class')):
            if time.monotonic()>limit:
                raise TimeoutError('Build missing for '+version)
            time.sleep(1)

    cp=os.pathsep.join(map(str,[wd/'production',lib/'*']))
    previous = [p for suite in prior for p in (out/'reports'/suite/'tests').glob('*.java')]
    previous.extend((out/'reports/recovery/tests/commands').glob('*.java'))
    new = wd/'tests'
    new.mkdir(exist_ok=True)
    for p in (actors/'tests').glob('*.java'):
        text = p.read_text()
        if p.name!='ActorFactoryCheck.java':
            text = rename(text)
        (new/p.name).write_text(text)
    compile_java([*previous, *new.glob('*.java'), *(here/'tests').glob('*.java')], wd/'checks', cp)
    compile_java((tests/'wire').glob('*.java'), wd/'wire', cp)
    # Only PetOfflineCheck gets the controlled CacheD admission boundary.
    compile_java((out/'reports/lifetime/tests/offline').rglob('*.java'), wd/'offline', cp)
    compile_java((out/'reports/recovery/tests/relog').rglob('*.java'), wd/'relog', cp)
    for main,agent in checks:
        name = main.rsplit('.',1)[-1]
        run = wd/name
        run.mkdir(exist_ok=True)
        args = [jdk/'java','-Drkern.baseline=false','-Drkern.recovery=true','-Drkern.repaired=true','-Drkern.combat=true','-Drkern.npcai=true','-Drkern.lifetime2=true','-Drkern.dbwork='+str(version=='after').lower(),'--enable-preview','-Xmx768m','-ea']
        if name.endswith('DbCheck'):
            args.append('-XX:TieredStopAtLevel=1')
        if name in ('SaveDbCheck','CapacityDbCheck','SummonTimerCheck','DualTimerCheck','NpcTimerAiCheck','TimerLifetimeCheck','InboxLifetimeCheck','IceLifetimeCheck'):
            args.append('-XX:ActiveProcessorCount=4')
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
        checks_dir = wd/{'PetRelogCheck':'relog','BookWireCheck':'wire','PetOfflineCheck':'offline'}.get(name,'checks')
        paths = [checks_dir,wd/'fixture',wd/'production',lib/'*',src]
        args.extend(['-cp',os.pathsep.join(map(str,paths)),main,src])
        with (run/'out.txt').open('wb') as stdout,(run/'out.err').open('wb') as stderr:
            sp.run(args,cwd=run,stdout=stdout,stderr=stderr,timeout=200,check=True)
        print('PASS',version,name,flush=True)

def log(version,name):
    return (out/version/name/'out.txt').read_text()

with ThreadPoolExecutor(max_workers=2) as pool:
    jobs=[pool.submit(build,v,src) for v,src in [('before',out/'src'),('after',root/'src')]]
    for job in jobs:
        job.result()

for main,_ in checks:
    name = main.rsplit('.',1)[-1]
    def results(version):
        return [x for x in log(version,name).splitlines() if x.startswith('PASS')]
    if not results('before') or results('before') != results('after'):
        raise AssertionError(name+' output mismatch')
    print('MATCH',name)
print('PASS all',len(checks),'comparisons')
