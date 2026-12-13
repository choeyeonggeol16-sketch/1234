package l1j.server.diagnostics;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.List;
import l1j.server.Server;

/** Only called from a status or report worker. No heap walks, forced GC or thread dumps. */
public final class CReport {
    private CReport() {}
    private static final List<GarbageCollectorMXBean> GC = ManagementFactory.getGarbageCollectorMXBeans();
    private static final List<BufferPoolMXBean> BUFFERS =
            ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class);
    private static final long MIB = 1024 * 1024;

    public static String GetGCStatus() {
        long time = 0, count = 0;
        boolean supported = false;
        for (var bean : GC) {
            long n = bean.getCollectionCount();
            if (n < 0) continue;
            count += n;
            time += Math.max(0, bean.getCollectionTime());
            supported = true;
        }
        return supported ? "GC 누적 " + count + "회 · " + time + " ms" : "GC 통계 미지원";
    }

    private static String Size(long bytes) {
        return bytes < 0 ? "미지원" : bytes / MIB + " MiB";
    }

    public static String ReportMemory() {
        var bean = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = bean.getHeapMemoryUsage(), nativePool = bean.getNonHeapMemoryUsage();
        var threads = ManagementFactory.getThreadMXBean();
        StringBuilder out = new StringBuilder(640);
        out.append("힙 사용 ").append(Size(heap.getUsed())).append("   확보 ").append(Size(heap.getCommitted()))
           .append("   상한 ").append(Size(heap.getMax())).append('\n')
           .append("비힙 사용 ").append(Size(nativePool.getUsed())).append("   확보 ")
           .append(Size(nativePool.getCommitted())).append('\n');
        for (var pool : BUFFERS)
            out.append(pool.getName()).append(" 버퍼   ").append(pool.getCount())
               .append("개   사용 ").append(Size(pool.getMemoryUsed())).append('\n');
        out.append(GetGCStatus()).append("   수집기 집계 시간\n");
        for (var collector : GC) {
            out.append("  ").append(collector.getName()).append("   ").append(collector.getCollectionCount())
               .append("회   ").append(collector.getCollectionTime()).append(" ms\n");
        }
        out.append("JVM 스레드 ").append(threads.getThreadCount()).append("개   최고 ")
           .append(threads.getPeakThreadCount()).append("개   로드된 클래스 ")
           .append(ManagementFactory.getClassLoadingMXBean().getLoadedClassCount()).append("개\n");
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            long cpu = os.getProcessCpuTime();
            if (cpu >= 0) out.append("JVM 누적 CPU ").append(cpu / 1_000_000).append(" ms\n");
        }
        return out.append("힙 사용량에는 회수 대기 중인 객체도 포함됩니다. GC 시간은 정지 시간과 다를 수 있습니다.\n")
                  .toString();
    }

    public static String ReportPacketBufferUsage() {
        return CNetworkReport.ReportPacketBufferUsage() + "\nI/O 대기 진입 누적 " + Server.GetSleepCount()
                + "회\n" + Server.ReportBufferPool();
    }

    public static String ReportInstance() {
        return ReportMemory() + "\n" + CWorldReport.ReportClassWorkRefCount();
    }
}
