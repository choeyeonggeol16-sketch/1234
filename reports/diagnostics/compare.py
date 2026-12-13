"""Run from a full source checkout under Xvfb after build.py. Results go into the build folder."""
import os
from pathlib import Path
import re
import subprocess as sp
import sys
import tempfile

root=Path.cwd()
here=Path(__file__).resolve().parent
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
out=Path(sys.argv[1]).resolve()
mode=sys.argv[2] if len(sys.argv)>2 else 'all'
if mode not in ('all','compile','ui','functional','measure','resize'):
    raise ValueError(mode)
def launch(phase):
    return mode in ('all',phase)
checks=out/'checks'
if launch('compile'):
    checks.mkdir(exist_ok=True)
    cp=os.pathsep.join(map(str,[out/'after/production',here/'lib'/'*']))
    tests=sorted((here/'tests').glob('*.java'))
    assert len(tests)==10
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
            '-encoding','UTF-8','-proc:none','-sourcepath','','-cp',cp,'-d',checks,*tests],
           check=True,timeout=200)
    print('PASS compiled',len(tests),'checks')
prefix='l1j.server.'
model=prefix+'server.model.'
names={
    'ManagerMemoryCheck':prefix+'swing.',
    'ManagerProfileCheck':prefix+'swing.',
    'NetworkCheck':model+'network.core.connection.',
    'GameplayCheck':model+'character.action.',
    'WorldCounterLoad':model,
    'DistributionCheck':model,
    'ProfileCheck':prefix+'diagnostics.',
    'ProfileLoad':prefix+'diagnostics.',
    'QueryCheck':'','QueryLoad':'',
}
def run(name,version='after',arg=None,software=False,tag='',timed=False):
    src=(out if version=='before' else root)/'src'
    v=out/version
    cp=os.pathsep.join(map(str,[checks,v/'fixture',v/'production',here/'lib'/'*',src]))
    with tempfile.TemporaryDirectory(prefix='diagnostic-test-') as wd:
        args=[jdk/'java','--enable-preview','-ea','-Xmx512m','-XX:ActiveProcessorCount=2',
              '-Djava.util.prefs.userRoot='+wd+'/prefs','-Dfile.encoding=UTF-8','-Dl1j.jdbc.trace=false']
        if timed:args.append('-Xbatch')
        else:args.append('-XX:TieredStopAtLevel=1')
        if software:args.extend(['-Dsun.java2d.xrender=false','-Dsun.java2d.pmoffscreen=false'])
        args.extend(['-cp',cp,names[name]+name])
        if arg:args.append(arg)
        proc=sp.run(args,cwd=wd,capture_output=True,text=True,timeout=320)
    log=proc.stdout
    if proc.returncode or ('PASS ' not in log and not (name=='NetworkCheck' and 'OBSERVATION network baseline' in log)):
        raise RuntimeError((name,version,proc.returncode,log[-1800:],proc.stderr[-1800:]))
    if 'Exception in thread' in proc.stderr or 'AssertionError' in proc.stderr:
        raise RuntimeError(proc.stderr[-2000:])
    print('==',version,name,tag or arg or 'main','==')
    for s in log.splitlines():
        if s.startswith(('PASS ','OBSERVATION ')):
            print(s)
    return log

if launch('ui'):
    run('ManagerProfileCheck',software=True)
if launch('resize'):
    for soft in (True,False):
        values=[]
        for v in ('before','after'):
            log=run('ManagerMemoryCheck',v,v,soft,'software' if soft else 'default')
            values.append(int(re.search(r'edtBytes=(\d+)',log)[1]))
        print('OBSERVATION resize', 'software' if soft else 'default', *values)
        if soft and values[1]>=values[0]:
            raise AssertionError('Software rendering allocations did not decline')
if launch('functional'):
    for name in ('ProfileCheck','DistributionCheck','QueryCheck','NetworkCheck'):
        run(name)
if launch('measure'):
    run('ProfileLoad',timed=True)
    for name in ('WorldCounterLoad','GameplayCheck','NetworkCheck','QueryLoad'):
        for v in ('before','after'):
            argument = None
            if name=='NetworkCheck':argument='baseline' if v=='before' else 'measure'
            if name=='QueryLoad':argument='off'
            run(name,v,argument,timed=True)
    run('QueryLoad','after','on',timed=True)
print('PASS completed',mode)
