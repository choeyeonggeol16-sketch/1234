// 격리 지형에서 화염벽의 배치, 중첩 제거, 피해와 삭제를 검증한다.
package l1j.server.server.model;

import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.world.effect.CEffectSpawn;

public final class FireWallCheck {
    private static final int X = 32768;
    private static final int FIRE = 81157;
    private static final CEffectSpawn SPAWN = CEffectSpawn.getInstance();
    private static CWorld world;
    private static CMap map;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static CMap terrain(int id) {
        byte[][] tiles = new byte[64][64];
        for (byte[] row : tiles) Arrays.fill(row, (byte) 15);
        var result = new CTileMap(id, tiles, X - 32, X - 32,
                false, true, true, true, true, true, true, true, true, true, true, false);
        CWorldMap.getInstance().addMap(result);
        return result;
    }

    private static CEffect seed(int npc, int dx, int dy, int mapId) {
        var created = SPAWN.spawnEffect(npc, 300000, X + dx, X + dy, (short) mapId);
        check(created != null && created.getMapId() == mapId, "seed");
        return created;
    }

    private static void state(CEffect effect, boolean live) {
        check((world.findObject(effect.getId()) == effect) == live, "world ownership");
        check(effect.isDestroyed() != live, "destroyed flag");
        if (live) check(effect.npcDeleteDeadlineMs() > 0, "timed deletion");
        var origin = new CWorldObject();
        origin.SetPos(effect.getX(), effect.getY(), effect.getMap());
        check(world.getClusterGrid().queryNearby(origin, 0).contains(effect) == live, "grid ownership");
    }

    private static CEffect[] cast(CCreature caster, int distance) {
        int length = Math.min(8, distance);
        var row = new CEffect[length];
        var grid = world.getClusterGrid();
        var outer = grid.borrowNearby(caster, -1);
        try {
            var before = outer.toArray();
            SPAWN.doSpawnFireWall(caster, X + distance, X);
            check(Arrays.equals(before, outer.toArray()), "outer query changed");
        } finally {
            grid.releaseNearby(outer);
        }
        for (var obj : world.values()) {
            if (!(obj instanceof CEffect effect) || effect.getNpcId() != FIRE
                    || effect.getMapId() != 0 || effect.getY() != X) continue;
            int i = effect.getX() - X - 1;
            check(i >= 0 && i < length, "invalid extent");
            check(row[i] == null, "duplicate fire tile");
            state(effect, true);
            row[i] = effect;
        }
        for (int i = 0; i < length; i++) check(row[i] != null, "missing tile " + (i + 1));
        return row;
    }

    private static final class Target extends CMonster {
        final AtomicInteger hits = new AtomicInteger();
        final CountDownLatch first = new CountDownLatch(1);
        volatile CCreature source;
        volatile int damage;

        Target(int id, int y) {
            super(CObjectDB.GetNPC(1));
            setId(id);
            SetPos(X + 1, y, map);
        }

        @Override public void receiveDamageWithMotion(CCreature attacker, int amount) {
            var grid = world.getClusterGrid();
            var inner = grid.borrowNearby(this, 0);
            try {
                source = attacker;
                damage = amount;
                hits.incrementAndGet();
            } finally {
                grid.releaseNearby(inner);
            }
            first.countDown();
        }
    }

    private static void damage(CCreature caster) throws Exception {
        var grid = world.getClusterGrid();
        var victim = new Target(81001, X);
        var adjacent = new Target(81002, X + 1);
        int expected = CSkillEffect_i_m_attack.calcFireWallDamage(CSkillDB.getInstance(), victim);
        check(expected > 0, "fire damage");
        grid.enterSilently(victim);
        grid.enterSilently(adjacent);
        try {
            var effect = cast(caster, 1)[0];
            check(victim.first.await(4, TimeUnit.SECONDS), "scheduled fire damage");
            check(victim.source == effect && victim.damage == expected, "wrong damage or source");
            check(adjacent.hits.get() == 0, "adjacent damage");
            effect.deleteMe();
            state(effect, false);
            int hits = victim.hits.get();
            effect.TimerExpired(FIRE, 1);
            check(victim.hits.get() == hits, "damage after deletion");
        } finally {
            grid.leaveSilently(victim);
            grid.leaveSilently(adjacent);
        }
    }

    private static void run() throws Exception {
        map = terrain(0);
        terrain(1);
        world = CWorld.getInstance();
        CNPCServer.getInstance().start();
        var caster = new CCreature();
        caster.SetPos(X, X, map);
        caster.setHeading(2);
        check(caster.isAttackPosition(X + 1, X, 1) && map.isArrowPassable(X + 1, X, 2), "terrain");
        var old = seed(FIRE, 2, 0, 0);
        var duplicate = seed(FIRE, 2, 0, 0);
        var different = seed(5137, 2, 0, 0);
        var otherTile = seed(FIRE, 2, 1, 0);
        var otherMap = seed(FIRE, 2, 0, 1);
        var shortWall = cast(caster, 3);
        state(old, false);
        state(duplicate, false);
        var longWall = cast(caster, 12);
        for (var effect : shortWall) state(effect, false);
        for (var effect : longWall) {
            effect.deleteMe();
            effect.deleteMe();
            state(effect, false);
        }
        for (var effect : new CEffect[]{different, otherTile, otherMap}) {
            state(effect, true);
            effect.deleteMe();
            state(effect, false);
        }
        check(world.values().isEmpty(), "wall residue");
        System.out.println("PASS fire wall target=3 maximum=8 duplicates=2 replaced=3 preserved=3");
        damage(caster);
        check(world.values().isEmpty() && world.getClusterGrid().getCellCount() == 0, "damage residue");
        System.out.println("PASS fire wall scheduled damage, adjacent exclusion and deletion");
    }

    public static void main(String[] args) {
        try { run(); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
