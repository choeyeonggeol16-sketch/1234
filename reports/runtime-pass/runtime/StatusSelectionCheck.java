import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.function.IntPredicate;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer;

public final class StatusSelectionCheck {
    private static final int[] RESTRICTIONS = {
        CSkillId.SHOCK_STUN, CSkillId.BONE_BREAK, CSkillId.EMPIRE, CSkillId.MOB_SHOCKSTUN_30,
        CSkillId.MOB_RANGESTUN_18, CSkillId.MOB_RANGESTUN_19, CSkillId.MOB_RANGESTUN_20,
        CSkillId.Mob_RANGESTUN_30, CSkillId.ANTA_SHOCKSTUN, CSkillId.OMAN_STUN,
        CSkillId.Maeno_STUN, CSkillId.ANTA_MESSAGE_6, CSkillId.ANTA_MESSAGE_7,
        CSkillId.ANTA_MESSAGE_8, CSkillId.EARTH_BIND, CSkillId.ICE_LANCE,
        CSkillId.MOB_BASILL, CSkillId.MOB_COCA, CSkillId.STATUS_FREEZE,
        CSkillId.DARK_BLIND, CSkillId.PHANTASM, CSkillId.FOG_OF_SLEEPING,
        CSkillId.THUNDER_GRAB, CSkillId.POWERRIP, CSkillId.DESPERADO,
        CSkillId.DESERT_SKILL2, CSkillId.SILENCE, CSkillId.AREA_OF_SILENCE,
        CSkillId.STATUS_POISON_SILENCE, CSkillId.CONFUSION, CSkillId.ABSOLUTE_BARRIER,
        CSkillId.NPC_MURYAN_HOLD, CSkillId.쉐도우제약
    };
    private static final ThreadMXBean MX = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private static volatile SkillEffectContainer.ActiveSnapshot out;
    private static final int BASE = 1300000;

    private static void require(boolean value) {
        if (!value) throw new AssertionError();
    }

    private static void history(CCreature owner) {
        var effects = new SkillEffectContainer(owner);
        var ids = Arrays.copyOf(RESTRICTIONS, RESTRICTIONS.length + 12);
        int[] extras = {CSkillId.FAUST_SPIRIT_SHOCK_STUN, CSkillId.MOB_TIKAL_RANGE_STUN,
            CSkillId.MOB_RANGE_STUN_ALT_19, CSkillId.PONOS_SHOCK_STUN, CSkillId.COUNTER_BARRIER,
            Integer.MIN_VALUE, Integer.MAX_VALUE, 0, CSkillId.EMERALD_YES, CSkillId.HASTE,
            CSkillId.MORTAL_BODY, CSkillId.INFERNO};
        System.arraycopy(extras, 0, ids, RESTRICTIONS.length, extras.length);
        var expected = new HashSet<Integer>();
        var rng = new Random(4719);
        for (int i = 0; i < 10000; i++) {
            int id = ids[rng.nextInt(ids.length)];
            if (i % 517 == 0) { effects.clear(); expected.clear(); }
            else if (rng.nextBoolean()) { effects.put(id, rng.nextInt()); expected.add(id); }
            else require(effects.remove(id, false) == expected.remove(id));
            for (int key : ids) require(effects.contains(key) == expected.contains(key));
        }
        effects.clear();
        effects.put(CSkillId.MOB_TIKAL_RANGE_STUN, 5000);
        require(effects.containsActiveSkillFlag(1L << 34));
        require(!effects.contains(CSkillId.MOB_SHOCKSTUN_30));
        effects.put(CSkillId.ERASE_MAGIC, 5000);
        require(effects.claimWard(CSkillId.ERASE_MAGIC) != 0);
        require(!effects.contains(CSkillId.ERASE_MAGIC));
        require(effects.snapshotActive(id -> true, 0, 0).effects().length == 1);
    }

    private static void selection() {
        var owner = new CCreature();
        owner.publishTransform(123);
        var s = new SkillEffectContainer(owner);
        var rng = new Random(49);
        for (int count = 0; count <= 160; count++) {
            if (count > 0) s.put(BASE + count - 1, 1000 * count);
            for (int i = 0; i < 24; i++) {
                int n = 0;
                boolean[] picked = new boolean[count];
                long[] wanted = new long[count];
                for (int j = 0; j < count; j++) {
                    if (picked[j] = i == 1 || (i > 1 && rng.nextBoolean()))
                        wanted[n++] = (long)(BASE + j) << 32 | j + 1;
                }
                int[] calls = {0};
                var a = s.snapshotActive(id -> {
                    require(id == BASE + calls[0]++);
                    return picked[id - BASE];
                }, BASE + 63, BASE + 64);
                require(calls[0] == count && Arrays.equals(a.effects(), Arrays.copyOf(wanted, n)));
                require(a.spriteId() == ((count > 63 && picked[63] || count > 64 && picked[64]) ? 123 : 0));
                if (n == 0) require(a == SkillEffectContainer.ActiveSnapshot.EMPTY);
            }
        }
        var fail = new IllegalArgumentException();
        try { s.snapshotActive(id -> {throw fail;}, 0, 0); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { require(expected == fail); }
        boolean[] retry = {true};
        var changed = s.snapshotActive(id -> {
            if (retry[0]) { retry[0] = false; s.clear(); s.put(BASE, 8000); }
            return true;
        }, 0, 0);
        require(Arrays.equals(changed.effects(), new long[]{(long)BASE << 32 | 8}));
    }

    private static void concurrent() throws Exception {
        var state = new SkillEffectContainer(new CCreature());
        for (int i = 0; i < 63; i++) state.put(BASE + i, 3000);
        try (var queue = Executors.newFixedThreadPool(3)) {
            var writer = queue.submit(() -> {
                for (int i = 0; i < 20000; i++) {
                    state.put(CSkillId.ABSOLUTE_BARRIER, 7000);
                    state.put(CSkillId.DESPERADO, 9000);
                    state.remove(CSkillId.DESPERADO, false);
                    state.remove(CSkillId.ABSOLUTE_BARRIER, false);
                }
            });
            Runnable work = () -> {
                for (int i = 0; i < 20000; i++) {
                    state.contains(CSkillId.DESPERADO);
                    long[] got = state.snapshotActive(id -> id < BASE, 0, 0).effects();
                    require(got.length <= 2);
                    if (got.length > 0) require(got[0] == ((long) CSkillId.ABSOLUTE_BARRIER << 32 | 7));
                    if (got.length > 1) require(got[1] == ((long) CSkillId.DESPERADO << 32 | 9));
                }
            };
            var a = queue.submit(work);
            var b = queue.submit(work);
            writer.get(); a.get(); b.get();
        }
    }

    private static void measure(int n, int saved) {
        var state = new SkillEffectContainer(new CCreature());
        for (int i = 0; i < n; i++) state.put(BASE + i, 6000);
        IntPredicate predicate = id -> id >= BASE + n - saved;
        long[] bytes = new long[9];
        int cycles = 5000;
        for (int k = -7; k < bytes.length; k++) {
            long prior = MX.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < cycles; i++) out = state.snapshotActive(predicate, -1, -1);
            if (k >= 0) bytes[k] = MX.getCurrentThreadAllocatedBytes() - prior;
            require(out.effects().length == saved);
            for (int j = 0; j < saved; j++)
                require(out.effects()[j] == (((long)(BASE + n - saved + j) << 32) | 6));
        }
        Arrays.sort(bytes);
        System.out.printf("OBSERVATION active=%d selected=%d bytesPerSnapshot=%d%n", n, saved, bytes[4] / cycles);
    }

    public static void main(String[] args) {
        try {
            history(new CCreature()); history(new User()); selection(); concurrent();
            for (int n : new int[]{8, 32, 64, 65}) {
                measure(n, 0); measure(n, 4); measure(n, n);
            }
            System.out.println("PASS 900000 status checks, 0-160 filtered slots, exact NPC stun, ward, retry, exception, 40000 concurrent reads");
        } catch (Throwable error) { error.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
