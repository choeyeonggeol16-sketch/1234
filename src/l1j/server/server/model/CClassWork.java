package l1j.server.server.model;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicLong;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.trap.CWorldTrap;

/** Counts factory registrations, not Java references. No actor or ID is retained. */
final class CClassWork {
    private static final String[] TYPES = {
            "CItem", "User", "CMonster", "CPet", "CSummon", "CMerchant",
            "CEffect", "CDoor", "기타 CNPC", "CMagicDoll", "CWorldTrap", "기타 객체"
    };
    private static final int STRIDE = TYPES.length * 2;
    private static final VarHandle VALUE = MethodHandles.arrayElementVarHandle(long[].class);
    private static final AtomicLong NEXT_GENERATION = new AtomicLong();
    private final long generation = NEXT_GENERATION.incrementAndGet();
    private final long[] counts;

    CClassWork(int stripes) {
        counts = new long[stripes * STRIDE];
    }

    private static int GetType(Object object) {
        if (object instanceof CItem) return 0;
        if (object instanceof User) return 1;
        if (object instanceof CMonster) return 2;
        if (object instanceof CPet) return 3;
        if (object instanceof CSummon) return 4;
        if (object instanceof CMerchant) return 5;
        if (object instanceof CEffect) return 6;
        if (object instanceof CDoor) return 7;
        if (object instanceof CNPC) return 8;
        if (object instanceof CMagicDoll) return 9;
        if (object instanceof CWorldTrap) return 10;
        return 11;
    }

    // One writer under the existing factory slot lock. A replacement retires its old owner.
    void Record(int stripe, Object object, boolean retired) {
        final int index = stripe * STRIDE + GetType(object) * 2 + (retired ? 1 : 0);
        VALUE.setRelease(counts, index, counts[index] + 1L);
    }

    private long Sum(int offset) {
        long result = 0;
        for (int i = offset; i < counts.length; i += STRIDE)
            result += (long) VALUE.getAcquire(counts, i);
        return result;
    }

    long GetItemCount() {
        final long retired = Sum(1);
        return Sum(0) - retired;
    }

    long[] GetClassWork() {
        final long[] sample = new long[STRIDE + 1];
        sample[STRIDE] = generation;
        for (int i = 0; i < STRIDE; i += 2) {
            sample[i + 1] = Sum(i + 1);
            sample[i] = Sum(i);
        }
        return sample;
    }

    static String ReportClassWorkDelta(long[] start, long[] end) {
        if (start == null || end == null || start.length != STRIDE + 1 || end.length != STRIDE + 1)
            return "월드 초기화 전 표본은 비교할 수 없습니다.";
        if (start[STRIDE] != end[STRIDE]) return "월드가 교체되어 이전 표본과 비교할 수 없습니다.";
        final StringBuilder out = new StringBuilder(512);
        out.append("월드 등록소 변화    유형    현재 / 구간 등록 / 구간 해제 / 순증감\n");
        boolean changed = false;
        for (int i = 0; i < STRIDE; i += 2) {
            final long added = end[i] - start[i];
            final long removed = end[i + 1] - start[i + 1];
            if (added < 0 || removed < 0) return "표본 순서 오류로 월드 증감을 계산할 수 없습니다.";
            if (added == 0 && removed == 0) continue;
            changed = true;
            out.append(TYPES[i / 2]).append("    ").append(end[i] - end[i + 1]).append(" / ")
                    .append(added).append(" / ").append(removed).append(" / ");
            if (added > removed) out.append('+');
            out.append(added - removed).append('\n');
        }
        if (!changed) out.append("구간 내 등록과 해제 없음\n");
        return out.append("등록소 증감만으로 메모리 누수를 판정할 수 없습니다.").toString();
    }

    void Report(StringBuilder out) {
        out.append("등록소 유형    현재 / 누적 등록 / 누적 해제\n");
        for (int i = 0; i < TYPES.length; i++) {
            // Count departures first so a concurrent install and retirement cannot go negative.
            final long retired = Sum(2 * i + 1);
            final long registered = Sum(2 * i);
            out.append(TYPES[i]).append("    ").append(registered - retired).append(" / ")
                    .append(registered).append(" / ").append(retired).append('\n');
        }
        out.append("월드 등록과 해제를 집계합니다. 해제 후 JVM 메모리 회수 여부는 별도입니다.\n");
    }
}
