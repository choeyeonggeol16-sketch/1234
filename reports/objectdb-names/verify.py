"""Build the same probes once, then run them on both isolated classpaths."""
import os
import re
import subprocess as sp
import sys
import tempfile
from pathlib import Path

here = Path(__file__).resolve().parent
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
build = Path(sys.argv[1]).resolve()
checks = build/'object-check'
checks.mkdir(exist_ok=True)
roots = {'before':build/'src', 'after':Path.cwd()/'src'}
base = Path('l1j/server/server')
db = base/'datatables/CObjectDB.java'

def labels(src):
    txt = (src/db).read_text()
    body = txt.split('switch (impl) {',1)[1].split('default ->',1)[0]
    return {s:t for a,t in re.findall(r'case\s+([^;]+?) -> (NPC_\w+);',body)
                for s in re.findall(r'"(\w+)"',a)}

old, new = map(labels,roots.values())
removed = {s for s in old if s.startswith('L1')}
assert len(removed)==82 and len(new)==47 and {k:v for k,v in old.items() if k not in removed}==new
for name in (db,base/'datatables/NpcSpawnTable.java',base/'model/network/core/cs/packet/CS_GiveItem.java'):
    assert 'L1' not in (roots['after']/name).read_text()
print('PASS switch retained=47 removed=82 changedMappings=0 legacyNamesInThreePaths=0')
for file,values in [('current',new),('retired',removed)]:
    (checks/file).write_text('\n'.join(sorted(values))+'\n')
npc = Path('script/definitions/npc.tsv')
assert (roots['before']/npc).read_bytes()==(roots['after']/npc).read_bytes()
lines = (roots['after']/npc).read_text().splitlines()
idx = lines[1].split('\t')[1:].index('impl')
row = lines[3].split('\t')
assert row[0]=='1' and row[idx]=='CMonster'
row[idx]='L1Merchant'
lines[3]='\t'.join(row)
bad = checks/'invalid.tsv'
bad.write_text('\n'.join(lines)+'\n')

def cp(side):
    return os.pathsep.join(map(str,[checks,build/side/'fixture',build/side/'production',here/'lib'/'*',roots[side]]))

item = checks/'ItemIndexCheck.java'
item.write_bytes(sp.check_output(['git','show','a59336894df4f82f3b2a84203425c73f9c7b6c62:reports/runtime-pass/runtime/ItemIndexCheck.java']))
sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21','-encoding','UTF-8',
    '-sourcepath','','-proc:none','-cp',cp('before'),'-d',checks,here/'NpcCheck.java',item],check=True)
mf = checks/'agent.mf'
mf.write_text('Premain-Class: ItemIndexCheck\n')
jar = checks/'agent.jar'
sp.run([jdk/'jar','cfm',jar,mf,'-C',checks,'ItemIndexCheck.class'],check=True)
for main in ['NpcCheck','ItemIndexCheck']:
    out = []
    for side,src in roots.items():
        print('==',side,main,'==',flush=True)
        with tempfile.TemporaryDirectory(prefix='objectdb-') as wd:
            (Path(wd)/'config').mkdir()
            (Path(wd)/'config/bug_race.properties').touch()
            cmd=[jdk/'java','--enable-preview','-ea','-XX:TieredStopAtLevel=1','-XX:ActiveProcessorCount=2',
                '-Xmx1100m','-Duser.home='+wd,'-Djava.util.prefs.userRoot='+wd+'/prefs',
                '-Drkern.definition.mapids='+str(src/'script/definitions/mapids.tsv'),'-cp',cp(side)]
            if main=='NpcCheck':
                cmd += [main,side,checks/'current',checks/'retired',bad]
            else:
                cmd += ['-javaagent:'+str(jar),'--add-opens','java.base/java.util=ALL-UNNAMED',main]
            result = sp.run(cmd,cwd=wd,text=True,capture_output=True,timeout=120)
            (checks/(side+'-'+main+'.err')).write_text(result.stderr)
            if result.returncode or 'Exception in thread' in result.stderr or 'AssertionError' in result.stderr:
                raise AssertionError((side,main,result.stdout[-800:],result.stderr[-2000:]))
            lines = [s for s in result.stdout.splitlines() if s.startswith(('PASS ','ALIAS '))]
            print(*lines,sep='\n',flush=True)
            if main=='NpcCheck':
                assert len(lines)==7 and sum(s.startswith('ALIAS ') for s in lines)==1
            else:
                assert any(s.startswith('PASS SHA-256 ') for s in lines)
            out.append([s for s in lines if s.startswith('PASS ')])
    assert out[0] == out[1], out
    print('MATCH',main,flush=True)

with tempfile.TemporaryDirectory(prefix='objectdb-first-') as wd:
    args = [jdk/'java','--enable-preview','-ea','-XX:TieredStopAtLevel=1','-Xmx1100m',
            '-Duser.home='+wd,'-Drkern.definition.npc='+str(bad),
            '-Drkern.definition.mapids='+str(roots['after']/'script/definitions/mapids.tsv'),
            '-cp',cp('after'),'NpcCheck','startup']
    sp.run(args,cwd=wd,check=True,timeout=60)
