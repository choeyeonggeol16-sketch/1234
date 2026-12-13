"""Run after compare.py. Pin to an available CPU to reduce scheduling variance."""
from pathlib import Path
from statistics import median
import os, subprocess as sp, sys, tempfile
here=Path(__file__).resolve().parent
results=Path(sys.argv[1]).resolve()
jdk=Path(os.environ['JAVA_HOME'])/'bin'
samples={'before':[],'after':[]}
n=sys.argv[2] if len(sys.argv)>2 else '300000'
print('Thread CPU ns per cycle. Registry hit + miss (128 / 4096), known hit + miss + remove + add (10 / 60 / 160), item + skill reuse queries (1 / 8).')
print('Known loop length',n)
with tempfile.TemporaryDirectory() as temp:
    cp={}
    src={'before':results/'src','after':Path.cwd()/'src'}
    for v in samples:
        wd=results/v
        cp[v]=os.pathsep.join(map(str,[temp,wd/'checks',wd/'fixture',wd/'production',here/'lib/*',src[v]]))
    sp.run([jdk/'javac','--enable-preview','--release','21','-proc:none','-sourcepath','',
            '-cp',cp['before'],'-d',temp,*sorted((here/'bench').glob('*.java'))],check=True)
    for v in ['before','after','after','before']*2:
        args=[jdk/'java','-Dknown.runs='+n,'-Xbatch','--enable-preview','-Xmx768m','-ea','-cp',cp[v],'RuntimeTiming',src[v]]
        data=sp.check_output(args,cwd=temp,text=True,timeout=120).splitlines()
        if len(data)!=3: raise RuntimeError(data)
        row=[float(x) for x in data[0].split()+[data[1].split()[1],data[2].split()[1]]]
        if len(row)!=7: raise RuntimeError(row)
        print(v,*row,flush=True)
        samples[v].append(row)
for v,rows in samples.items():
    print(v,'median',*(round(median(col),3) for col in zip(*rows)))
