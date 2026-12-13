import java.util.ArrayList;
import java.util.Random;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.SkillEffectContainer;

/** Compare a sequence of updates to an independent list of immutable records. */
public final class EffectHistoryCheck {
    private record Row(int id, int duration) {}
    private static final int START = 1_670_000;
    private static final int[] MILLIS = {-1, 0, 1, 999, 1000, 1999, 2000, 1234567, Integer.MAX_VALUE};
    private static void check(boolean test) {
        if (!test) throw new AssertionError();
    }
    private static int find(ArrayList<Row> rows, int id) {
        for (int i=0; i<rows.size(); i++) if (rows.get(i).id() == id) return i;
        return -1;
    }
    private static long run(CCreature owner) {
        var rng = new Random(512953L);
        var rows = new ArrayList<Row>();
        var effects = new SkillEffectContainer(owner);
        long digest = 19;
        int high = 0;
        for (int turn=0; turn<50000; turn++) {
            int id = START + rng.nextInt(257);
            int index = find(rows,id);
            int op = rng.nextInt(1000);
            if (op < 620) {
                int ms = MILLIS[rng.nextInt(MILLIS.length)];
                effects.put(id,ms);
                var row = new Row(id, ms > 0 ? Math.max(1, ms/1000) : 0);
                if (index < 0) rows.add(row);
                else rows.set(index,row);
            } else if (op < 997) {
                check(effects.remove(id,false) == (index >= 0));
                if (index >= 0) {
                    var tail = rows.remove(rows.size()-1);
                    if (index != rows.size()) rows.set(index,tail);
                }
            } else {
                effects.clear();
                rows.clear();
            }

            high = Math.max(high, rows.size());
            check(effects.isEmpty() == rows.isEmpty());
            int testId = turn % 3 == 0 ? START + rng.nextInt(257) : id;
            int expected = find(rows,testId);
            check(effects.contains(testId) == (expected >= 0));
            check(effects.getRemainingTimeSec(testId) == (expected < 0 ? -1 : rows.get(expected).duration()));
            long[] actual = effects.snapshotActive(k -> true, 0, 0).effects();
            check(actual.length == rows.size());
            boolean timed = false;
            long mask = 0;
            for (int i=0; i<actual.length; i++) {
                Row row = rows.get(i);
                check((int)(actual[i] >> 32) == row.id() && (int)actual[i] == row.duration());
                if (row.id() - START < 64) mask |= 1L << (row.id() - START);
                timed |= row.duration() > 0;
                digest = 31*digest + actual[i];
            }
            check(effects.GetInfectedSkillMaskFromOwner(START,START+63) == mask);
            int generation = effects.tryArmHeartbeat();
            check((generation != 0) == timed);
            if (timed) {
                check(effects.isHeartbeatValid(generation));
                effects.releaseHeartbeat(generation);
                check(!effects.isHeartbeatValid(generation));
            }
        }
        check(high > 128);
        System.out.println("PASS " + owner.getClass().getSimpleName() + " operations=50000 high=" + high
                + " digest=" + Long.toHexString(digest));
        return digest;
    }
    public static void main(String[] args) {
        try {
            check(run(new CCreature()) == run(new User()));
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
