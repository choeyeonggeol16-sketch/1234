"""Alternate whole blocks between clean JVMs, with the same work as the functional probes."""
from pathlib import Path
import os
import statistics
import subprocess as sp
import sys
import tempfile

here = Path(__file__).resolve().parent
root = Path.cwd()
out = Path(sys.argv[1]).resolve()
jdk = Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
model = 'l1j.server.server.model.'
cases = [
    ('WorldCounterLoad',model,40000),
    ('NetworkCheck',model+'network.core.connection.',100000),
    ('GameplayCheck',model+'character.action.',4096),
    ('QueryLoad','',1024)
]
# Inject the block reader into temporary test copies only. Both tested source
# trees and compiled production classes stay untouched.
body = '''
    private static void paired() throws Throwable {
        SETUP
        var in=new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
        var meter=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        if (!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        System.out.println("READY");
        boolean capturing=false;
        for(String cmd;(cmd=in.readLine())!=null;) {
            if (cmd.equals("start")) {
                capturing=(boolean)Class.forName("l1j.server.diagnostics.CProfile").getMethod("StartProfile").invoke(null);
                check(capturing);
                continue;
            }
            if (cmd.equals("stop")) {
                Class.forName("l1j.server.diagnostics.CProfile").getMethod("StopProfile").invoke(null);
                capturing=false;
                continue;
            }
            int n=Integer.parseInt(cmd);
            int wrappers=0;
            long start = meter.getCurrentThreadCpuTime(), a=meter.getCurrentThreadAllocatedBytes();
            WORK
            long allocated=meter.getCurrentThreadAllocatedBytes()-a;
            long cpu=meter.getCurrentThreadCpuTime()-start;
            if (capturing) check((boolean)Class.forName("l1j.server.diagnostics.CProfile").getMethod("IsActive").invoke(null));
            System.out.println("RESULT "+cpu+" "+allocated+" "+wrappers);
        }
        CLEANUP
    }
    public static void main(String[] args) {
        try {paired();}catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
'''

def generate(directory,name):
    original=(here/'tests'/(name+'.java')).read_text()
    prefix=original[:original.index('    public static void main(')]
    end=''
    if name=='WorldCounterLoad':
        init=original.split('static void run() {',1)[1].split('measure("registerRetire"',1)[0]
        work=original.split('measure("registerEnterLeaveRetire",120000,n->{',1)[1].split('return success;',1)[0]
        work+='check(success==n);'
    elif name=='NetworkCheck':
        init=original.split('public static void main(String[] args) throws Exception {',1)[1].split('try {',1)[0]
        init+='Work w=new Work(socket,lease);'
        work='long sum=0; for(int i=0;i<n;i++)sum+=w.step();sink=sum;check(sum==n*5L);'
        end='pool.release(lease);check(pool.usedSendSlots()==0);'
    elif name=='GameplayCheck':
        init='var game=new GameplayCheck();'
        work='check(n==ITERATIONS);game.batch();'
    elif name=='QueryLoad':
        init=original.split('check(!Boolean.getBoolean("l1j.jdbc.trace"));',1)[1].split('try (HikariDataSource',1)[0]
        init+='var ds=new HikariDataSource(config);pool.set(null,ds);'
        work='check(n==CALLS);wrappers=batch();'
        end='check(ds.getHikariPoolMXBean().getActiveConnections()==0);pool.set(null,null);ds.close();'
    source=directory/(name+'.java')
    source.write_text(prefix + body.replace('SETUP',init).replace('WORK',work).replace('CLEANUP',end))
    return source

def measure(folder,name,package,calls):
    workers=[]
    try:
        for v in ('before','after'):
            wd = folder/v
            wd.mkdir(exist_ok=True)
            src = (root if v=='after' else out)/'src'
            cp = os.pathsep.join(map(str,[folder,out/v/'fixture',out/v/'production',here/'lib'/'*',src]))
            proc=sp.Popen([jdk/'java','-Xbatch','-ea','--enable-preview','-Xmx512m',
                           '-XX:ActiveProcessorCount=2','-Dl1j.jdbc.trace=false','-cp',cp,package+name],
                          text=True,stdin=sp.PIPE,stdout=sp.PIPE,cwd=wd)
            workers.append(proc)
            assert any(line.strip()=='READY' for line in proc.stdout),name
        for phase in (['idle'] if name=='WorldCounterLoad' else ['idle','start','stop']):
            if phase!='idle':print(phase,file=workers[1].stdin,flush=True)
            times=[[],[]]
            allocation=[[],[]]
            sampled=0
            for i in range(-10,24):
                for k in (i&1,1-(i&1)):
                    w=workers[k]
                    print(calls,file=w.stdin,flush=True)
                    fields=w.stdout.readline().split()
                    assert fields[0]=='RESULT',fields
                    cpu,size,wrappers=map(int,fields[1:])
                    if i>=0:
                        times[k].append(cpu/calls)
                        allocation[k].append(size)
                        sampled+=wrappers
            if name=='QueryLoad':assert (sampled>0)==(phase=='start')
            a,b=times
            med=statistics.median
            pairs=list(zip(a,b))
            delta=med(y-x for x,y in pairs)
            ratio=med(y/x for x,y in pairs)
            print(name,phase,'callsPerBlock',calls,'beforeNs',round(med(a),2),'afterNs',round(med(b),2),
                  'pairedDeltaNs',round(delta,2),'pairedRatio',round(ratio,3),
                  'medianBytesPerBlock',*map(med,allocation),'maxBytesPerBlock',*map(max,allocation),
                  'sampledCheckouts',sampled,flush=True)
            for v,row in zip(('before','after'),times):
                print(v,','.join(str(round(n,2)) for n in row))
        for w in workers:
            w.stdin.close()
            assert w.wait(timeout=30)==0
    finally:
        for w in workers:
            if w.poll() is None:w.kill()
            w.wait()

with tempfile.TemporaryDirectory(prefix='paired-rkern-') as wd:
    folder=Path(wd)
    files=[generate(folder,name) for name,_,_ in cases]
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
            '-proc:none','-encoding','UTF-8','-sourcepath','','-d',folder,
            '-cp',os.pathsep.join(map(str,[out/'after/production',here/'lib'/'*'])),*files],check=True)
    for case in cases:measure(folder,*case)
print('PASS 10 comparisons with 10 warmups and 24 measured pairs each')
