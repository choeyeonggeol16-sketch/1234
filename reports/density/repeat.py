"""Repeat full TSV parsing separately from instrumentation and compilation."""
from pathlib import Path
from statistics import median
import os, subprocess as sp, sys, tempfile

here=Path(__file__).resolve().parent
jdk=Path(os.environ['JAVA_HOME'])/'bin'
results=Path(sys.argv[1]).resolve()
samples={'before':[], 'after':[]}
with tempfile.TemporaryDirectory() as d:
    cp={}
    for version,src in [('before',results/'src'),('after',Path.cwd()/'src')]:
        wd=results/version
        cp[version]=os.pathsep.join(map(str,[d,wd/'checks',wd/'production',here/'lib/*',src]))
    sp.run([jdk/'javac','--enable-preview','--release','21','-proc:none','-sourcepath','',
            '-cp',cp['before'],'-d',d,here/'bench/ReadTime.java'],check=True)
    for version in ['before','after','after','before']*3:
        src=(results if version=='before' else Path.cwd())/'src'
        args=[jdk/'java','--enable-preview','-Xbatch','-Xms512m','-Xmx512m','-cp',cp[version],'ReadTime',src]
        elapsed,cpu=map(int,sp.check_output(args,cwd=d,text=True,timeout=100).split())
        print(version, 'wallNs',elapsed,'threadCpuNs',cpu,flush=True)
        samples[version].append((elapsed,cpu))
for version,runs in samples.items():
    wall,cpu=zip(*runs)
    print(version,'median wallMs',round(median(wall)/1e6,3),'threadCpuMs',round(median(cpu)/1e6,3))
