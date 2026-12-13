"""Run sequential, alternating JVMs to make CPU observations less sensitive to other work."""
from pathlib import Path
import os, re, statistics, subprocess as sp, sys

home=Path(__file__).resolve().parent
base=Path(sys.argv[1]).resolve()
jdk=Path(os.environ["JAVA_HOME"])/'bin'
order=('before','after')
times={}
for trial in range(1,5):
    for which in (order if trial%2 else order[::-1]):
        run=base/which
        src=base/'src' if which=='before' else Path.cwd()/'src'
        cp=os.pathsep.join(map(str,[run/'checks',run/'fixture',run/'production',home/'lib'/'*',src]))
        for name in ('EffectCostCheck','PartySlotsCheck'):
            wd=run/('repeat-'+str(trial)+'-'+name)
            wd.mkdir(exist_ok=True)
            result=sp.run([jdk/'java','--enable-preview','-XX:ActiveProcessorCount=2','-Xbatch',
                    '-Xmx768m','-ea','-cp',cp,name,src],cwd=wd,check=True,capture_output=True,text=True,timeout=120)
            if 'PASS ' not in result.stdout:
                raise AssertionError(name)
            (wd/'out.txt').write_text(result.stdout)
            n=0
            for line in result.stdout.splitlines():
                match=re.match(r'OBSERVATION (effectLookup|party) (?:effects|members)=(\d+) (?:queries|scans)=(\d+) medianThreadCpuNs=(\d+)',line)
                if not match: continue
                kind,size,units,ns=match.groups()
                key=(kind,int(size))
                denom=int(units)*(int(size) if kind=='party' else 1)
                val=int(ns)/denom
                times.setdefault(key,{'before':[],'after':[]})[which].append(val)
                print('trial',trial,which,kind,size,'threadNsPerUnit',round(val,2))
                n+=1
            if n!=(6 if name=='EffectCostCheck' else 3): raise AssertionError(name)
for key,pair in times.items():
    before,after=(statistics.median(pair[which]) for which in order)
    print('MEDIAN',*key,'before',round(before,2),'after',round(after,2),'ns/unit')
print('PASS sequential runs 16')
