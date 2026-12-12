import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.L1GroundInventory;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.world.instance.raid.compensator.ItemCompensator;
import l1j.server.server.shared.builder.DropItemBuilder;

public final class GroundTest {
    static final int X = 32768;
    static final short MAP = 0;
    static final CWorld world = CWorld.getInstance();
    static final L1Map map = L1WorldMap.getInstance().findMap(MAP);
    static boolean fixed;

    static void check(boolean pass, String label) {
        if (!pass) throw new AssertionError(label);
    }

    static DropItemBuilder drop(int id, int count) {
        return new DropItemBuilder().setItemId(id).setMinCount(count).setMaxCount(count);
    }

    static void run(String test, Runnable action, int total, int baseLeaks) {
        int before = world.objectCount();
        int first = IdFactory.getInstance().nextId() + 1;
        action.run();
        int ids = IdFactory.getInstance().nextId() - first;
        int rows = 0, amount = 0, emptyTiles = 0;
        for (int y = X - 3; y <= X + 3; y++) {
            for (int x = X - 3; x <= X + 3; x++) {
                L1GroundInventory tile = world.findGroundInventory(x,y,MAP);
                if (tile == null) continue;
                if (tile.getSize() == 0) emptyTiles++;
                for (var item : tile.getItems()) {
                    check(world.findObject(item.getId()) == item, "unregistered item");
                    check(item.isPublishedIn(map), "unpublished item");
                    amount += item.getCount();
                    rows++;
                }
                tile.clearItems();
                check(world.findGroundInventory(x,y,MAP) == null, "tile not retired");
            }
        }
        int retained = world.objectCount() - before;
        System.out.printf("%s stored=%d rows=%d ids=%d emptyTiles=%d retainedAfterClear=%d%n",
                test,amount,rows,ids,emptyTiles,retained);
        check(total == amount, test + " incorrect total");
        if (fixed) {
            check(retained == 0 && emptyTiles == 0, "leak " + test);
        } else if (baseLeaks >= 0) {
            check(retained == baseLeaks, "unexpected baseline " + test);
        } else {
            check(retained == ids - rows && retained > 0, "baseline merge count");
        }
    }

    public static void main(String[] args) throws Exception {
        fixed = args[0].equals("after");
        Config.ALT_ITEM_DELETION_TYPE = "off";
        Config.MAX_NPC_ITEM = 100;
        Config.RATE_WEIGHT_LIMIT_PET = 1;
        CompanionClassInfo.do_load();
        check(CObjectDB.GetItem(40308).isStackable(), "templates");
        run("tournament", () -> {
            var builder = drop(40308, 2);
            var first = builder.build(X,X,map);
            for (int i=1; i<1000; i++) {
                var stored = builder.build(X,X,map);
                if (fixed) check(first == stored, "returned discarded item");
            }
        }, 2000, 999);
        run("zero-count", () -> {
            for (int i=0; i<100; i++) drop(40308,0).build(X,X,map);
        },0,100);
        run("nonstack-invalid", () -> {
            for (int i=0; i<100; i++) drop(40005,2).build(X,X,map);
        },0,100);
        run("raid", () -> {
            var raid = new ItemCompensator(600254,2,100);
            for (int i=0; i<1000; i++) raid.compensate(new int[]{MAP,X,X});
        },2000,-1);
        run("parallel", () -> {
            try (var workers = Executors.newFixedThreadPool(8)) {
                List<Future<?>> jobs = new ArrayList<>();
                for (int w=0; w<8; w++) jobs.add(workers.submit(() -> {
                    var builder = drop(40308,1);
                    for (int i=0;i<250;i++) builder.build(X,X,map);
                }));
                for (var job : jobs) job.get();
            } catch (Exception failure) { throw new RuntimeException(failure); }
        },2000,1999);
        run("separate-objects", () -> {
            for (int i=0;i<10;i++) drop(40005,1).build(X,X,map);
        },10,0);
        run("zero-rate", () -> new ItemCompensator(600254,2,0).compensate(new int[]{MAP,X,X}),0,0);
        run("unknown-template", () -> new ItemCompensator(999999999,2,100).compensate(new int[]{MAP,X,X}),0,0);
        if (fixed) {
            run("stale-map", () -> {
                L1Map stale = ((l1j.server.server.model.map.L1V1Map)map).copyMap(MAP);
                check(drop(40308,1).build(X,X,stale) == null, "stale terrain");
            },0,0);
            run("overflow", () -> {
                drop(40308,CInventory.MAX_AMOUNT).build(X,X,map);
                check(drop(40308,1).build(X,X,map) == null, "overflow");
            },CInventory.MAX_AMOUNT,0);
        }
    }
}
