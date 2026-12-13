"""Run baseline and actor tests on disposable JVMs, with no server or database."""
from pathlib import Path
import os
import re
import subprocess as sp
import sys
import tempfile

here=Path(__file__).resolve().parent
build=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
roots={'before':build/'src','after':Path.cwd()/'src'}
stats={}
same={}
for side,src in roots.items():
    folder=build/side
    target=folder/'checks'
    target.mkdir(exist_ok=True)
    deps=[folder/'fixture',folder/'production',here/'lib'/'*',src]
    def compile_files(dest,sources):
        dest.mkdir(exist_ok=True)
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21','-encoding','UTF-8',
                '-sourcepath','','-proc:none','-cp',os.pathsep.join(map(str,deps)),'-d',dest,*sources],check=True,timeout=90)
    code=(here/'AllocationCheck.java').read_text()
    if side=='before':
        code=code.replace('AFTER = true','AFTER = false').replace(
            'CCreatureController.ActionBroadcastSkillUse(actor,id,120000);',
            'old[i]=CEffectSpawn.getInstance().spawnEffect(id,120000,actor.getX(),actor.getY(),actor.getMapId());')
    path=folder/'AllocationCheck.java'
    path.write_text(code)
    compile_files(target,[here/'EffectSpawnCheck.java',here/'FireWallCheck.java',path])
    def run(main,classes,*args):
        print(side,main,flush=True)
        with tempfile.TemporaryDirectory(prefix='rk-effect-') as wd:
            (Path(wd)/'config').mkdir()
            (Path(wd)/'config/bug_race.properties').touch()
            proc=sp.run([jdk/'java','--enable-preview','-ea','-XX:TieredStopAtLevel=1','-XX:ActiveProcessorCount=2',
                         '-Xms128m','-Xmx950m','-Dfile.encoding=UTF-8','-Duser.home='+wd,
                         '-Drkern.definition.mapids='+str(src/'script/definitions/mapids.tsv'),
                         '-cp',os.pathsep.join(map(str,[classes,*deps])),'l1j.server.server.model.'+main,*args],
                        text=True,capture_output=True,cwd=wd,timeout=150)
            (folder/(main+'.err')).write_text(proc.stderr)
            print(proc.stdout.strip(),flush=True)
            if proc.returncode or 'PASS' not in proc.stdout or 'Exception in thread' in proc.stderr:
                raise AssertionError((main,proc.returncode,proc.stderr[-1800:]))
            return proc.stdout
    for main,args in [('EffectSpawnCheck',['after']),('FireWallCheck',[])]:
        obs=run(main,target,*args)
        if side=='before':same[main]=obs
        elif same[main]!=obs:raise AssertionError('Mismatch '+main)
        else:print('MATCH',main)
    stats[side]=int(re.search(r'medianBytes=(\d+)',run('AllocationCheck',target))[1])
    network=folder/'broadcast'
    compile_files(network,sorted((here/'broadcast').glob('*.java')))
    delivery=run('BroadcastCheck',network)
    if side=='before':
        same['network']=delivery
    elif same['network']!=delivery:
        raise AssertionError('Mismatch BroadcastCheck')
    else:
        print('MATCH BroadcastCheck')
    if side=='after':
        wire=folder/'wire'
        compile_files(wire,[here/'CUserSocket.java',here/'ActorEffectCheck.java',here/'ShockStunCheck.java'])
        results=run('ActorEffectCheck',wire)
        if not 'PASS non-player' in results:raise AssertionError('packet test')
if not stats['after']<stats['before']:raise AssertionError(stats)
print('PASS caller allocation reduction %.2f%%' % (100*(1-stats['after']/stats['before'])))
