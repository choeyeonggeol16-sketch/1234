package l1j.server.server.model.inventory;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import l1j.server.Config;
import l1j.server.TextMapReader;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.L1Location;
import l1j.server.server.model.L1Object;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.templates.L1EtcItem;
import sun.misc.Unsafe;

public final class ItemLocationRegression {
    public static void main(String[] args) throws Exception {
        installMapMetadata();
        final L1Map mapZero = terrain(0);
        L1WorldMap.getInstance().addMap(mapZero);
        try {
            defaultCoordinates(mapZero);
            concurrentMaterialization(mapZero);
            rollbackRetainsExposedLocation();
        } finally {
            L1WorldMap.getInstance().removeMap(0);
        }
        System.out.println("PASS item location defaults, terrain identity, materialization and rollback");
    }

    private static void defaultCoordinates(L1Map mapZero) throws Exception {
        final Field location = field(L1Object.class, "_loc");
        final L1ItemInstance first = item(891001);
        final L1ItemInstance second = item(891002);
        final Object empty = location.get(first);
        require(empty == location.get(second) && first.getX() == 0 && first.getY() == 0
                && first.getMap() == L1Map.newNull(), "fresh items share their default representation");
        first.setX(0);
        first.setY(0);
        first.setMap(L1Map.newNull());
        require(location.get(first) == empty, "default writes do not create a mutable location");
        final CInventory inventory = new CInventory();
        require(inventory.CreateOrAddItem(first) == first && inventory.storeTradeItem(second) == second,
                "inventory admits both items");
        require(first.getMap() == mapZero && second.getMap() == mapZero
                && location.get(first) == location.get(second), "inventory preserves real map-zero lazily");

        final L1Location visible = first.getLocation();
        require(visible == first.getLocation() && visible != location.get(second),
                "item exposes a persistent private location");
        visible.set(38, 42, mapZero);
        require(first.getX() == 38 && first.getY() == 42 && second.getX() == 0 && second.getY() == 0,
                "exposed coordinate edits are visible only on that item");

        final L1Map replacement = terrain(0);
        L1WorldMap.getInstance().addMap(replacement);
        final L1ItemInstance newer = item(891003);
        require(inventory.storeTradeItem(newer) == newer && newer.getMap() == replacement
                && second.getMap() == mapZero, "real map-zero markers preserve distinct generations");
    }

    private static void concurrentMaterialization(L1Map exactTerrain) throws InterruptedException {
        final L1ItemInstance item = item(891004);
        item.setMap(exactTerrain);
        final L1Location[] positions = new L1Location[12];
        final Thread[] readers = new Thread[positions.length];
        final CountDownLatch go = new CountDownLatch(1);
        for (int i = 0; i < readers.length; i++) {
            final int index = i;
            readers[i] = Thread.ofPlatform().start(() -> {
                try {
                    go.await();
                    positions[index] = item.getLocation();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        go.countDown();
        for (Thread reader : readers) reader.join();
        for (L1Location position : positions)
            require(position == item.getLocation() && position.getMap() == exactTerrain,
                    "every racing caller acquires one materialized identity");
    }

    private static void rollbackRetainsExposedLocation() {
        final L1Map previous = terrain(0);
        final L1Map different = terrain(0);
        final CInventory source = new CInventory();
        final L1ItemInstance item = item(891005);
        require(source.storeTradeItem(item) == item, "source holds the item");
        final L1Location exposed = item.getLocation();
        exposed.set(9, 12, previous);
        final CInventory rejected = new CInventory() {
            @Override public synchronized L1ItemInstance storeTradeItem(L1ItemInstance incoming) {
                incoming.setItemLocation(20, 22, different);
                return null;
            }
        };
        require(source.tradeItem(item, 1, rejected) == null, "destination rejects the transfer");
        require(source.GetByServerID(item.getId()) == item && item.getLocation() == exposed
                && item.getMap() == previous && item.getX() == 9 && item.getY() == 12,
                "compensation restores exact terrain and coordinates on the original location");
    }

    private static L1ItemInstance item(int id) {
        final L1EtcItem template = new L1EtcItem();
        template.setItemId(id);
        final L1ItemInstance item = new L1ItemInstance(template);
        item.setId(id + 10);
        return item;
    }

    private static L1Map terrain(int id) {
        return new L1V1Map(id, new byte[64][64], 0, 0,
                false, true, true, true, true, true, true, true, true, true, true, false);
    }

    private static void installMapMetadata() throws ReflectiveOperationException {
        final Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        final MapsTable maps = (MapsTable) unsafe.allocateInstance(MapsTable.class);
        field(MapsTable.class, "_maps").set(maps, Map.of());
        field(MapsTable.class, "_instance").set(null, maps);
        Arrays.fill((int[][]) field(TextMapReader.class, "MAP_INFO").get(null), null);
        Config.CACHE_MAP_FILES = false;
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        final Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void require(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
