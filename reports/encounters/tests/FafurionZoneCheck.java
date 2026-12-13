import java.lang.reflect.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.*;
import l1j.server.server.model.world.instance.raid.*;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.model.world.instance.raid.objects.RaidFafurion;
import l1j.server.server.task.COwnedWork;

public final class FafurionZoneCheck {
    static final boolean updated = Boolean.getBoolean("rkern.encounters");
    static final CWorld world = CWorld.getInstance();
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static final class Raid extends RaidFafurion {
        final List<CNPC> spawned = new ArrayList<>();
        int failedCleanup;
        boolean inject;
        Raid(CInstantZone<RaidObject> zone) throws Exception {
            super(new User(), new RaidType());
            zone.bind(this);
            field(RaidObject.class,"zone").set(this, zone);
            _copyMap = zone.map();
            _boss = CObjectDB.CreateNPC(14212120);
            _boss.setMap((short)0);
            _boss.setX(32768);
            _boss.setY(32768);
            _state = RS_START;
        }
        @Override @SuppressWarnings("unchecked")
        protected void scheduleProduct(Runnable task, long delay) {
            spawned.clear();
            for (var o : world.snapshotZoneOccupants(_copyMap))
                if (o instanceof CNPC npc) spawned.add(npc);
            check(spawned.size() == 10 && delay == 650L);
            for (CNPC npc : spawned) check(world.findObject(npc.getId()) == npc && !npc.isDestroyed());
            if (inject) {
                try {
                    var list = (ArrayList<CNPC>)field(task.getClass(), "_pearlList").get(task);
                    list.add(0, new CNPC(CObjectDB.GetNPC(14212124)) {
                        @Override public void deleteMe() {
                            failedCleanup++;
                            throw new IllegalStateException("injected cleanup error");
                        }
                    });
                } catch (Exception e) { throw new AssertionError(e); }
            }
            super.scheduleProduct(task, delay);
        }
        void wave() throws Exception {
            var type = Class.forName(RaidFafurion.class.getName() + "$SpawnProductTask");
            var ctor = type.getDeclaredConstructor(RaidFafurion.class);
            ctor.setAccessible(true);
            try { ctor.newInstance(this); }
            catch (InvocationTargetException e) {
                if (e.getCause() instanceof RejectedExecutionException rejection) throw rejection;
                throw e;
            }
        }
        int left() {
            int n = 0;
            for (CNPC npc : spawned) if (world.findObject(npc.getId()) == npc) n++;
            return n;
        }
        void verify(int expected) {
            check(left() == expected);
            int visible = 0;
            for (var o : world.snapshotZoneOccupants(_copyMap)) if (o instanceof CNPC) visible++;
            check(visible == expected);
            for (CNPC npc : spawned) check(npc.isDestroyed() == (expected == 0));
            check(_state == RS_START && !_boss.isDestroyed() && !_boss.isDead());
        }
    }
    static void exercise(String src) throws Exception {
        for (String key : List.of("npc", "npc_born", "mjraid_skills", "mjraid_combo", "mjraid_compensators"))
            System.setProperty("rkern.definition." + key, Path.of(src,"script","definitions",key+".tsv").toString());
        // Keep the same templates for both runs. Only the baseline requires explicit IDs.
        if (updated) {
            var parse=RaidLoadManager.class.getDeclaredMethod("loadSpawnConfig",java.util.Properties.class);
            parse.setAccessible(true);
            parse.invoke(null,new java.util.Properties());
        } else {
            RaidLoadManager.MRS_SP_5COLOR_PEARL_ID = 14212121;
            RaidLoadManager.MRS_SP_MYST_5COLOR_PEARL_ID = 14212122;
            RaidLoadManager.MRS_SP_TORNAR_ID = 14212123;
            RaidLoadManager.MRS_SP_SAEL1_ID = 14212124;
            RaidLoadManager.MRS_SP_SAEL2_ID = 14212125;
        }
        RaidLoadManager.MRS_SP_PRODUCT_DESTTIME = 700;
        var manager = new CInstantZoneManager<RaidObject>(1);
        var zone = manager.tryOpen(0,0,0,0);
        check(zone != null);
        var raid = new Raid(zone);
        var work = (COwnedWork)field(CInstantZoneWork.class,"WORK").get(null);
        int permits = 0;
        try {
            while (work.reserveTimer()) permits++;
            check(permits == 32768);
            for (boolean inject : new boolean[]{false, true}) {
                raid.inject = inject;
                try { raid.wave(); throw new AssertionError(); }
                catch (RejectedExecutionException e) {
                    check(e.getSuppressed().length == (updated && inject ? 1 : 0));
                }
                raid.verify(updated ? 0 : 10);
                System.out.printf("OBSERVATION Fafurion timer refusal injected=%s spawned=10 remaining=%d%n",
                        inject, raid.left());
                if (!updated) for (CNPC npc : raid.spawned) npc.deleteMe();
            }
            check(raid.failedCleanup == (updated ? 1 : 0));
        } finally {
            for (int i = 0; i < permits; ++i) work.releaseTimer();
        }
        System.out.println("PASS Fafurion real timer saturation, rejection propagated, cleanup failure isolation");
        raid.inject = false;
        long before = System.nanoTime();
        raid.wave();
        raid.verify(10);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while ((raid.left() > 0 || work.pendingTimers() != 0) && System.nanoTime() < end) Thread.sleep(10);
        check(System.nanoTime() - before >= 500_000_000L && work.pendingTimers() == 0);
        raid.verify(0);
        zone.close(() -> {});
        check(manager.size() == 0);
        System.out.println("PASS Fafurion normal deadline clears 10 products, keeps live boss and releases timer");
    }
    public static void main(String[] args) {
        try { exercise(args[0]); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
