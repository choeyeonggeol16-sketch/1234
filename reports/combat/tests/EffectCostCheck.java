import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.SkillEffectContainer;

/** Compare full construction including discarded arrays, plus a mixed hit/miss lookup. */
public final class EffectCostCheck {
    private static final int BASE = 1_200_000;
    private static final int SAMPLES = 8192;
    private static final int LOOKUPS = 1 << 18;
    private static volatile SkillEffectContainer published;
    private static final ThreadMXBean BEAN = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    private static void build(CCreature owner, int count) {
        for (int sample = 0; sample < SAMPLES; sample++) {
            var state = new SkillEffectContainer(owner);
            for (int i = 0; i < count; i++) state.put(BASE + i, 1000 * (i + 1));
            published = state;
        }
    }

    private static void construction(CCreature owner, int count) {
        long thread = Thread.currentThread().threadId();
        build(owner, count);
        build(owner, count);
        long before = BEAN.getThreadAllocatedBytes(thread);
        build(owner, count);
        long bytes = BEAN.getThreadAllocatedBytes(thread) - before;
        if (published.snapshotActive(id -> true, 0, 0).effects().length != count || bytes <= 0)
            throw new AssertionError("effect construction");
        System.out.println("OBSERVATION effectConstruction owner=" + owner.getClass().getSimpleName()
                + " effects=" + count + " allocated=" + Math.round((double) bytes / SAMPLES));
    }

    private static void lookup(CCreature owner, int count) {
        var state = new SkillEffectContainer(owner);
        for (int i = 0; i < count; i++) state.put(BASE + i, 1000 * (i + 1));
        // Every second key is absent. Use ordinary, unindexed IDs.
        long[] cpu = new long[7];
        long expected = (long) (LOOKUPS / (count * 2)) * ((long) count * (count + 1) / 2 - count);
        for (int pass = -7; pass < cpu.length; pass++) {
            long start = BEAN.getCurrentThreadCpuTime();
            long sum = 0;
            for (int i = 0; i < LOOKUPS; i++) {
                int key = (i * 31) & (count * 2 - 1);
                sum += state.getRemainingTimeSec(BASE + key);
            }
            long elapsed = BEAN.getCurrentThreadCpuTime() - start;
            if (sum != expected) throw new AssertionError(sum + " vs " + expected);
            if (pass >= 0) cpu[pass] = elapsed;
        }
        Arrays.sort(cpu);
        System.out.println("OBSERVATION effectLookup effects=" + count + " queries=" + LOOKUPS
                + " medianThreadCpuNs=" + cpu[cpu.length/2]);
    }

    public static void main(String[] args) {
        try {
            if (!BEAN.isThreadAllocatedMemoryEnabled()) BEAN.setThreadAllocatedMemoryEnabled(true);
            var creature = new CCreature();
            var user = new User();
            for (int n : new int[]{0, 1, 2, 3, 8, 9}) {
                construction(creature, n);
                construction(user, n);
            }
            for (int n : new int[]{1, 2, 8, 16, 32, 64}) lookup(creature, n);
            System.out.println("PASS effect construction, growth and half-hit remaining-time lookup checksums");
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
