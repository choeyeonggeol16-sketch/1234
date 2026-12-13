"""Compile on the baseline once. Isolate packet doubles from the other checks."""
from pathlib import Path
import os,subprocess as sp,sys,tempfile,hashlib
here=Path(__file__).resolve().parent
build=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
def run(args,**kw):
    p=sp.run(args,timeout=180,text=True,capture_output=True,**kw)
    if p.returncode or 'Exception in thread' in p.stderr or 'AssertionError' in p.stderr:
        raise AssertionError((args[0],p.returncode,p.stdout[-1000:],p.stderr[-1600:]))
    return p.stdout
for group,mains in [('focus',['ItemBindingCheck','PetBindingCheck','BoundsCheck','TileEdgeCheck','AttrCheck','l1j.server.server.model.world.trap.MinorCheck',
            'l1j.server.server.model.ai.core.PathStraightCheck']),
        ('packets',['l1j.server.server.packets.Protocol.MainServer.Proto.PacketCheck'])]:
    folders=build/('tests-'+group)
    def cp(side):
        return os.pathsep.join(map(str,[folders,build/side/'fixture',build/side/'production',here/'lib'/'*']))
    folders.mkdir(exist_ok=True)
    run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21','-encoding','UTF-8',
         '-sourcepath','','-proc:none','-cp',cp('before'),'-d',folders,*sorted((here/group).glob('*.java'))])
    for main in mains:
        logs=[]
        for side in ('before','after'):
            src=(build if side=='before' else Path.cwd())/'src'
            with tempfile.TemporaryDirectory(prefix='cleanup-test-') as td:
                wd=Path(td)
                (wd/'config').mkdir()
                (wd/'config/bug_race.properties').touch()
                flags=['-Xbatch'] if main.endswith(('PathStraightCheck','TileEdgeCheck')) else ['-XX:TieredStopAtLevel=1']
                data=run([jdk/'java','--enable-preview','-Xmx768m','-XX:ActiveProcessorCount=2','-ea',*flags,
                    '-Duser.timezone=UTC','-Dfile.encoding=UTF-8','-Duser.home='+td,'-Djava.util.prefs.userRoot='+td+'/prefs',
                    '-Drkern.definition.mapids='+str(src/'script/definitions/mapids.tsv'),
                    '-Drkern.definition.npc_mark='+str(src/'script/definitions/npc_mark.tsv'),
                    '-cp',cp(side)+os.pathsep+str(src),main],cwd=wd)
                if 'PASS' not in data: raise AssertionError(main)
                logs.append(data)
                print(side,main,hashlib.sha256(data.encode()).hexdigest(),flush=True)
        if logs[0]!=logs[1]:raise AssertionError((main,*logs))
        print(logs[1].rstrip(),flush=True)
print('PASS all 8 before/after stdout comparisons')
