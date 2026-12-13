"""Build probes once against the prior release, run unchanged on both isolated JVM sets."""
from pathlib import Path
import os,subprocess as sp,sys,tempfile
here=Path(__file__).resolve().parent
build=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.environ.get('JAVA_HOME') else Path()
tests=build/'runtime'
tests.mkdir(exist_ok=True)
def cp(side):
    src=(build if side=='before' else Path.cwd())/'src'
    return os.pathsep.join(map(str,[tests,build/side/'fixture',build/side/'production',here/'lib'/'*',src]))
sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21','-encoding','UTF-8',
    '-sourcepath','','-proc:none','-cp',cp('before'),'-d',tests,*sorted((here/'runtime').glob('*.java'))],check=True)
scenarios=['KnownLiveCheck','RouteCellCheck','ItemIndexCheck','l1j.server.server.model.WorldOrderCheck',
           'l1j.server.server.model.network.core.connection.NetworkCheck','StatusSelectionCheck','CapacityCheck']
for main in scenarios:
    common=[]
    flags=['-Xbatch','-XX:CICompilerCount=2']
    if main in ('KnownLiveCheck','RouteCellCheck','ItemIndexCheck'):
        agent=build/(main+'.jar')
        mf=build/(main+'.mf')
        mf.write_text('Premain-Class: '+main+'\n')
        sp.run([jdk/'jar','cfm',agent,mf,'-C',tests,main+'.class'],check=True)
        common.append('-javaagent:'+str(agent))
    if main=='ItemIndexCheck':
        common.extend(['--add-opens','java.base/java.util=ALL-UNNAMED'])
        flags=['-XX:TieredStopAtLevel=1']
    if main=='CapacityCheck':
        common.extend(['-XX:-UsePerfData','-XX:+UseSerialGC'])
    outcomes=[]
    for side in ('before','after'):
        print('==',side,main,'==',flush=True)
        with tempfile.TemporaryDirectory(prefix='verify-runtime-') as td:
            work=Path(td)
            (work/'config').mkdir()
            (work/'config/bug_race.properties').touch()
            src=(build if side=='before' else Path.cwd())/'src'
            proc=sp.run([jdk/'java','--enable-preview','-ea',*common,*flags,'-Xms128m','-Xmx1200m',
                    '-XX:ActiveProcessorCount=2','-Duser.timezone=UTC','-Dfile.encoding=UTF-8','-Duser.home='+td,
                    '-Djava.util.prefs.userRoot='+td+'/prefs','-Drkern.definition.mapids='+str(src/'script/definitions/mapids.tsv'),
                    '-cp',cp(side),main],cwd=work,text=True,capture_output=True,timeout=240)
            print(proc.stdout.strip(),flush=True)
            if proc.returncode or 'Exception in thread' in proc.stderr or 'AssertionError' in proc.stderr:
                raise AssertionError((main,side,proc.returncode,proc.stderr[-1700:]))
            lines=[s for s in proc.stdout.splitlines() if s.startswith(('PASS','RESULT '))]
            if not lines:raise AssertionError((main,side,proc.stderr[-800:]))
            outcomes.append(lines)
    if outcomes[0]!=outcomes[1]: raise AssertionError((main,*outcomes))
    print('MATCH',main,flush=True)
print('PASS all 7 scenario groups, behavior and order')
