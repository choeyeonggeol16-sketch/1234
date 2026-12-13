package l1j.server.diagnostics;

import l1j.server.server.model.CWorld;

/** Manager entry points. Neither request boots the game world. */
public final class CWorldReport {
    private CWorldReport() {}

    public static String GetNpcCount() {
        return CWorld.GetNpcCount();
    }

    public static String ReportClassWorkRefCount() {
        return CWorld.ReportDistribution();
    }

    /** Primitive sample only. Keeping a baseline must never keep an old world alive. */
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
