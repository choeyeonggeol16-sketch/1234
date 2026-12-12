package l1j.server.server.model.network.core.connection;

import java.lang.management.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class PoolCheck {
    static final int[] CAPACITIES = {67,17,67,17,64,16};
    static final int[] SIZES = {4096,65536,16384,65536,16384,65536};
    static final CIOBufferPool pool = new CIOBufferPool(67,67,17,17,4);
    static final AtomicInteger count = new AtomicInteger();
    static final AtomicInteger interrupted = new AtomicInteger();
    static final class EndTask extends RuntimeException {}
    static final BufferPoolMXBean direct = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream().filter(b -> b.getName().equals("direct")).findFirst().orElseThrow();
    static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
    static CIOBufferEx next(int bucket,int worker) {
        return switch(bucket) {
            case 0 -> worker%2==0 ? pool.acquireRecv() : pool.acquireRecv(worker%4);
            case 1 -> worker%2==0 ? pool.acquireLargeRecv() : pool.acquireLargeRecv(worker%4);
            case 2 -> pool.acquireSend(100);
            case 3 -> pool.acquireSend(32000);
            case 4 -> pool.acquireSharedSource(100);
            case 5 -> pool.acquireSharedSource(32000);
            default -> throw new IllegalArgumentException();
        };
    }
    static void verify(CIOBufferEx lease, int bucket) {
        check(pool.owns(lease),"ownership");
        check(lease.reserved(), "reserve");
        check(lease.buffer().isDirect(),"direct");
        check(lease.buffer().capacity()==SIZES[bucket],"buffer size");
        check(lease.wireLength()==0,"wire length");
        if (bucket==2 || bucket==3) {
            check(lease.writer()!=null,"send writer");
            lease.publish();
            lease.unpublish();
        }
        count.incrementAndGet();
    }
    static void idle() {
        check(pool.usedSendSlots()==0 && pool.usedRecvSlots()==0 && pool.usedSharedSourceSlots()==0,"active leases");
        int i = 0;
        for (var row: pool.snapshot()) {
            check(row[0] == SIZES[i] && row[1] == CAPACITIES[i], "pool capacities");
            check(row[2]==0, "slot still in use");
            check(row[3]==SIZES[i]*CAPACITIES[i],"allocated");
            i++;
        }
        check(pool.allocatedDirectBytes() == pool.maxDirectBytes(),"direct memory");
    }
    static void fullCycle() {
        var leases = new ArrayList<CIOBufferEx>();
        try {
            for (int bucket=0;bucket<6;bucket++) {
                for (int i=0;i<CAPACITIES[bucket];i++) {
                    var lease=next(bucket,i);
                    check(lease!=null,"exhausted early");
                    leases.add(lease);
                    verify(lease,bucket);
                }
                check(next(bucket,0)==null,"pool exceeded capacity");
            }
            check(pool.usedRecvSlots()==84 && pool.usedSendSlots()==84 && pool.usedSharedSourceSlots()==80, "occupied slots");
        } finally {
            for (var lease: leases) pool.release(lease);
        }
        idle();
    }
    public static void main(String[] args) throws Exception {
        check(pool.allocatedDirectBytes()==0,"lazy pool");
        fullCycle();
        long warmedBytes=direct.getTotalCapacity(), warmedCount=direct.getCount();
        for (int i=1;i<100;i++) fullCycle();
        System.out.println("100 full cycles OK slots=248 across 6 buckets, direct bytes="+pool.allocatedDirectBytes()+", max="+pool.maxDirectBytes()+", idle=0 active");
        var start = new CyclicBarrier(8);
        try (var executor = Executors.newFixedThreadPool(8)) {
            var jobs = new ArrayList<Future<Void>>();
            for (int i=0;i<8;i++) {
                int worker=i;
                jobs.add(executor.submit(() -> {
                    start.await();
                    for (int j=0;j<12000;j++) {
                        int bucket=j%6;
                        var lease=next(bucket,worker);
                        check(lease!=null,"missing concurrent slot");
                        try {
                            verify(lease,bucket);
                            if (j%101==0) throw new EndTask();
                        } catch (EndTask expected) {
                            interrupted.incrementAndGet();
                        } finally {
                            pool.release(lease);
                        }
                    }
                    return null;
                }));
            }
            for (var job:jobs) job.get();
        }
        idle();
        System.out.println("8 workers x 12000 OK interrupted="+interrupted.get()+", total leases="+count.get()+", usedRecv="+pool.usedRecvSlots()+", usedSend="+pool.usedSendSlots()+", usedShared="+pool.usedSharedSourceSlots()+", direct bytes="+pool.allocatedDirectBytes());
        System.out.println("JVM direct pool delta from warmup: capacity="+(direct.getTotalCapacity()-warmedBytes)+", buffers="+(direct.getCount()-warmedCount));
    }
}
