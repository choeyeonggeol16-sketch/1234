"""Alternate equal batches between the two JVMs after compare.py."""
from pathlib import Path
import os
from statistics import median
import subprocess as sp
import sys
import tempfile

here=Path(__file__).resolve().parent
out=Path(sys.argv[1]).resolve()
root=Path.cwd()
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
versions=('before','after')
probes=['busyScreen','cellCrossingOnly','crossingAndRead','mixed512','mixed1536','moveCrowd']
workers={}
def start(v,folder):
    work=out/v
    classes=folder/v
    classes.mkdir()
    cp=os.pathsep.join(map(str,[classes,work/'checks',work/'fixture',work/'production',
                                here/'lib'/'*',(root if v=='after' else out)/'src']))
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
            '-encoding','UTF-8','-proc:none','-sourcepath','','-cp',cp,'-d',classes,
            here/'paired/PairProbe.java'],check=True,cwd=classes,timeout=90)
    p=sp.Popen([jdk/'java','--enable-preview','-ea','-Xmx768m','-XX:ActiveProcessorCount=3',
                '-Xbatch','-cp',cp,'l1j.server.server.model.PairProbe'],
               stdin=sp.PIPE,stdout=sp.PIPE,cwd=classes,text=True)
    workers[v]=p
    for s in p.stdout:
        if s.strip()=='READY':return
    raise RuntimeError(v+' startup failed')

with tempfile.TemporaryDirectory(prefix='world-pairs-') as folder:
    try:
        for v in versions:start(v,Path(folder))
        for op,name in enumerate(probes):
            samples={v:[] for v in versions}
            for turn in range(-8,16):
                sums=[]
                for v in (versions if turn%2==0 else versions[::-1]):
                    worker=workers[v]
                    print(op,file=worker.stdin,flush=True)
                    fields=worker.stdout.readline().strip().split()
                    assert fields[:2]==['BLOCK',str(op)],fields
                    sums.append(int(fields[2]))
                    if turn>=0:samples[v].append(int(fields[3]))
                assert sums[0]==sums[1] and sums[0]>=0,(name,sums)
            for v,values in samples.items():
                print(name,v,'cpuNsPerScan='+','.join(map(str,values)),'median='+str(median(values)),flush=True)
            pairs=list(zip(*samples.values()))
            print(name,'fasterPairs='+str(sum(b<a for a,b in pairs)),
                  'medianRatio='+str(round(median(b/a for a,b in pairs),3)),flush=True)
        for worker in workers.values():
            worker.stdin.close()
            assert worker.wait(timeout=30)==0
    finally:
        for worker in workers.values():
            if worker.poll() is None:worker.kill()
            worker.wait()
print('PASS 6 paired cases with 8 warmups and 16 measured pairs each')
