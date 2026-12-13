// 월드에 배치된 객체의 현황을 집계한다.
package l1j.server.diagnostics;

import l1j.server.server.model.CWorld;

public final class CWorldReport {
    private CWorldReport() {}

    public static String GetNpcCount() {
        return CWorld.GetNpcCount();
    }

    public static String ReportClassWorkRefCount() {
        return CWorld.ReportDistribution();
    }

    public static long[] GetClassWork() {
        return CWorld.GetClassWork();
    }

    public static String ReportClassWorkDelta(long[] start) {
        return ReportClassWorkDelta(start, GetClassWork());
    }

    public static String ReportClassWorkDelta(long[] start, long[] end) {
        return CWorld.ReportClassWorkDelta(start, end);
    }
}
