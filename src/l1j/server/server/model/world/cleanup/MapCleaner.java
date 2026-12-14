// 지도에서 정리 대상인 몬스터와 바닥 아이템, 보물 상자 등을 제거한다.
package l1j.server.server.model.world.cleanup;

import java.util.ArrayList;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.treasure.CTreasureChest;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.world.effect.CSkillVisual;
import l1j.server.server.model.world.instance.CInstantZoneWork;
import l1j.server.server.model.world.instance.shared.CLiftGate;
import l1j.server.server.shared.CObjectType;

public final class MapCleaner implements Runnable {
    public static void cleanup(CMap map, MapCleanerFilter filter) {
        final MapCleaner cleaner = new MapCleaner(map, filter);
        if (!CInstantZoneWork.tryExecute(cleaner) && !CInstantZoneWork.isClosed())
            CInstantZoneWork.scheduleRequired(cleaner, 1L);
    }

    public static void cleanupNow(CMap map, MapCleanerFilter filter) {
        new MapCleaner(map, filter).run();
    }

    public static void removeGroundItems(CMap map) {
        if (map == null || map.isNull()) return;
        final CWorld world = CWorld.getInstance();

        ArrayList<CItem> items = null;
        for (CWorldObject object : world.getMapObjects(map.getId())) {
            if (object instanceof CItem item && item.getMap() == map) {
                if (items == null) items = new ArrayList<>();
                items.add(item);
            }
        }
        if (items == null) return;
        for (CItem item : items) {
            if (item.getMap() != map) continue;
            final CGroundInventory ground = world.findGroundInventory(item.getX(), item.getY(), item.getMapId());
            if (ground != null && ground.getMap() == map) ground.DeleteItemAmount(item);
        }
    }

    private final CMap map;
    private final MapCleanerFilter filter;

    private MapCleaner(CMap map, MapCleanerFilter filter) {
        this.map = map;
        this.filter = filter;
    }

    @Override public void run() {
        for (CWorldObject object : CWorld.getInstance().snapshotZoneOccupants(map)) {
            if (object == null || object.getMap() != map || (filter != null && filter.isFilter(object))) continue;
            if (object instanceof CSkillVisual effect) {
                effect.deleteMe();
            } else if (object.instanceOf(CObjectType.NPC)) {
                ((CNPC) object).deleteMe();
            } else if (object.instanceOf(CObjectType.INVENTORY)) {
                ((CInventory) object).clearItems();
            } else if (filter != null && object.instanceOf(CObjectType.LIFT)) {
                ((CLiftGate) object).dispose();
            } else if (filter != null && object.instanceOf(CObjectType.TREASURE_CHEST)) {
                ((CTreasureChest) object).dispose();
            }
        }
    }
}
