package l1j.server.server.model;

import java.util.Random;
import l1j.server.server.types.Point;

/** Compare the old Point-based attack test with the production primitive overload. */
public final class AttackPositionRegression {
    private static final class Probe extends L1Character {
        int calls, lastX, lastY;
        boolean visible;

        @Override public boolean glanceCheck(int x, int y) {
            ++calls;
            lastX = x;
            lastY = y;
            return visible;
        }
    }

    private static boolean legacy(Probe actor, int x, int y, int range) {
        if (range >= 7) {
            if (actor.getLocation().getTileDistance(new Point(x, y)) > range) return false;
        } else {
            if (actor.getLocation().getTileLineDistance(new Point(x, y)) > range) return false;
        }
        return actor.glanceCheck(x, y);
    }

    private static void compare(Probe actor, int x, int y, int range, boolean visible) {
        actor.visible = visible;
        actor.calls = 0;
        boolean before = legacy(actor, x, y, range);
        int calls = actor.calls;
        actor.calls = 0;
        boolean after = actor.isAttackPosition(x, y, range);
        if (before != after || actor.calls != calls ||
                (calls != 0 && (actor.lastX != x || actor.lastY != y))) {
            throw new AssertionError("Attack position differs: " + x + "," + y + " range=" + range);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Probe actor = new Probe();
        L1Location original = actor.getLocation();
        int comparisons = 0;
        actor.setX(32768);
        actor.setY(32768);
        for (int dx = -24; dx <= 24; dx++) {
            for (int dy = -24; dy <= 24; dy++) {
                for (int range : new int[]{-1, 0, 1, 2, 3, 6, 7, 8, 15, 22, 24}) {
                    compare(actor, 32768 + dx, 32768 + dy, range, true);
                    compare(actor, 32768 + dx, 32768 + dy, range, false);
                    comparisons += 2;
                }
            }
        }

        Random random = new Random(20261202L);
        for (int i = 0; i < 100000; i++) {
            actor.setX(random.nextInt());
            actor.setY(random.nextInt());
            compare(actor, random.nextInt(), random.nextInt(), random.nextInt(), random.nextBoolean());
            comparisons++;
        }

        actor.setX(100); actor.setY(100);
        Probe target = new Probe();
        target.setX(101); target.setY(101);
        actor.calls = target.calls = 0;
        actor.visible = target.visible = true;
        check(actor.isAttackPosition(target, 1) && actor.calls == 1 && target.calls == 1,
                "character overload preserves reciprocal line of sight");
        actor.calls = target.calls = 0;
        actor.visible = false;
        check(!actor.isAttackPosition(target, 1) && actor.calls == 1 && target.calls == 0,
                "blocked origin short-circuits reciprocal line of sight");
        check(actor.getLocation() == original, "live position identity preserved");
        System.out.println("PASS " + comparisons + " attack position comparisons, reciprocal LOS and position identity");
    }
}
