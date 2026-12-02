package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import javax.management.ObjectName;

import l1j.server.Config;
import l1j.server.TextMapReader;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.TileOccupancy.TileOccupancy;
import l1j.server.server.model.character.TileOccupancy.TileOccupancyNpc;
import l1j.server.server.model.character.animation.NpcSpeedData;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.npc.chat.NpcChatTable;
import l1j.server.server.templates.L1Npc;
import sun.misc.Unsafe;

/** Run in a fresh HotSpot JVM. Pass --baseline to measure the old allocation behavior. */
public final class NpcMakerPlacementRegression {
    private static final short MAP_ID = 30061;
    private static final int INVALID_SLOTS = 96;
    private static final Pattern MONSTER_ROW = Pattern.compile(
            "^\\s*\\d+:\\s+(\\d+)\\s+\\d+\\s+" + Pattern.quote(L1MonsterInstance.class.getName()) + "(?:\\s.*)?$",
            Pattern.MULTILINE);

    public static void main(String[] args) throws Exception {
        boolean baseline = args.length == 1 && "--baseline".equals(args[0]);
        if (args.length != 0 && !baseline) throw new IllegalArgumentException("expected --baseline");
        prepareWorld();
        var terrain = new FixtureMap();
        L1WorldMap.getInstance().addMap(terrain);
        var world = CWorld.getInstance();
        var npcServer = CNPCServer.getInstance();
        npcServer.start();
        try {
            invalidSlots(world, terrain, baseline);
            validPlacements(world, terrain);
            occupiedRetry(world, terrain, baseline);
            System.out.println("PASS initial and repeated invalid placements, fixed/random/area placement, PC/NPC tile occupancy and public spawn entry point");
        } finally {
            npcServer.shutdown();
            CIOThreadCallback.getInstance().shutdown();
            L1WorldMap.getInstance().removeMap(terrain.getId());
        }
    }

    private static void invalidSlots(CWorld world, FixtureMap terrain, boolean baseline) throws Exception {
        var template = new CountedTemplate();
        var maker = maker(template, 900001, 999, 999);
        maker.setAmount(INVALID_SLOTS);
        check(monsterHistogramCount() == 0, "test JVM begins with zero monster objects");
        maker.init();
        int firstRetryPass = terrain.invalidProbes.get() + INVALID_SLOTS * (baseline ? 51 : 1);
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (terrain.invalidProbes.get() < firstRetryPass && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        check(terrain.invalidProbes.get() >= firstRetryPass, "real NPC owner retried invalid placements");
        check(maker.npcMakerPendingCount() == INVALID_SLOTS && maker.npcMakerActiveCount() == 0,
                "invalid slots remain pending");
        check(world.objectCount() == 0, "invalid spawn never registered a world object");
        int constructed = template.constructed.get();
        long heap = monsterHistogramCount();
        System.out.printf("invalid_slots=%d monster_constructions=%d monster_objects=%d world_objects=%d%n",
                INVALID_SLOTS, constructed, heap, world.objectCount());
        if (baseline) {
            check(constructed >= INVALID_SLOTS * 2, "baseline allocates for initial placements and retries");
        } else {
            check(constructed == 0 && heap == 0, "invalid placements never construct a monster");
        }
    }

    private static void validPlacements(CWorld world, FixtureMap terrain) throws Exception {
        var template = new CountedTemplate();
        var fixed = maker(template, 900002, 100, 100);
        assertSpawn(world, fixed, 901001, 100, 100, 100, 100);

        var area = maker(template, 900003, 112, 112);
        area.setLocX1(109);
        area.setLocY1(109);
        area.setLocX2(111);
        area.setLocY2(111);
        terrain.rejectArea = true;
        try {
            assertSpawn(world, area, 901002, 112, 112, 112, 112);
        } finally {
            terrain.rejectArea = false;
        }

        var random = maker(template, 900004, 119, 119);
        random.setRandomx(2);
        random.setRandomy(3);
        assertSpawn(world, random, 901003, 117, 121, 116, 122);
        check(template.constructed.get() == 3, "one monster constructed for each successful placement");
    }

    private static void occupiedRetry(CWorld world, FixtureMap terrain, boolean baseline) throws Exception {
        var template = new CountedTemplate();
        var maker = maker(template, 900005, 100, 100);
        var npc = world.findObject(901001);
        var npcTiles = TileOccupancyNpc.getInstance();
        check(npcTiles.tryOccupyNow(terrain, 100, 100, npc.getId()), "fixture NPC occupies the fixed tile");
        try {
            maker.doSpawn(1, 901004);
            check(world.findObject(901004) == null, "NPC occupant blocks spawn");
        } finally {
            npcTiles.releaseNow(terrain, 100, 100, npc.getId());
            world.leaveAndRemoveObject(npc);
        }

        var player = new L1PcInstance();
        player.setName("SpawnTileFixture");
        player.setId(902001);
        world.storeObject(player);
        var playerTiles = TileOccupancy.getInstance();
        try {
            check(playerTiles.tryOccupyNow(terrain, 100, 100, player.getId()), "fixture player occupies the fixed tile");
            maker.doSpawn(1, 901004);
            check(world.findObject(901004) == null, "player occupant blocks spawn");
        } finally {
            playerTiles.releaseNow(terrain, 100, 100, player.getId());
            world.removeObject(player);
        }
        assertSpawn(world, maker, 901004, 100, 100, 100, 100);
        check(template.constructed.get() == (baseline ? 3 : 1), "only an available tile needs a monster instance");
    }

    private static void assertSpawn(CWorld world, CNpcMaker maker, int id, int minX, int maxX, int minY, int maxY) {
        maker.doSpawn(1, id);
        check(world.findObject(id) instanceof L1MonsterInstance, "spawn registered supplied object ID " + id);
        var monster = (L1MonsterInstance) world.findObject(id);
        check(monster.getMapId() == MAP_ID && monster.getX() >= minX && monster.getX() <= maxX
                && monster.getY() >= minY && monster.getY() <= maxY, "valid placement for " + id);
        check(monster.getX() == monster.getHomeX() && monster.getY() == monster.getHomeY()
                && monster.getSpawn() == maker && monster.getSpawnNumber() == 1 && monster.isReSpawn(),
                "spawn metadata for " + id);
    }

    private static CNpcMaker maker(L1Npc template, int id, int x, int y) throws Exception {
        var maker = new CNpcMaker(template);
        maker.setId(id);
        maker.setMapId(MAP_ID);
        maker.setLocX(x);
        maker.setLocY(y);
        return maker;
    }

    private static long monsterHistogramCount() throws Exception {
        String histogram = (String) ManagementFactory.getPlatformMBeanServer().invoke(
                new ObjectName("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram",
                new Object[] { new String[] { "-all" } }, new String[] { String[].class.getName() });
        var row = MONSTER_ROW.matcher(histogram);
        return row.find() ? Long.parseLong(row.group(1)) : 0L;
    }

    private static void prepareWorld() throws Exception {
        var unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        var maps = (MapsTable) unsafe.allocateInstance(MapsTable.class);
        field(MapsTable.class, "_maps").set(maps, Map.of());
        field(MapsTable.class, "_instance").set(null, maps);
        Arrays.fill((int[][]) field(TextMapReader.class, "MAP_INFO").get(null), null);
        field(NpcSpeedData.class, "m_npc_speed_data").set(null, new HashMap<>());
        field(Class.forName(CObjectDB.class.getName() + "$NpcDrops"), "loaded").setBoolean(null, true);
        var chats = NpcChatTable.class.getDeclaredConstructor();
        chats.setAccessible(true);
        field(NpcChatTable.class, "instance").set(null, chats.newInstance());
        Config.CACHE_MAP_FILES = false;
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class CountedTemplate extends L1Npc {
        final AtomicInteger constructed = new AtomicInteger();

        CountedTemplate() {
            setImpl("L1Monster");
            set_npcId(900099);
            set_name("Spawn fixture");
            set_nameid("Spawn fixture");
            set_hp(100);
            set_level(10);
        }

        @Override
        public String get_name() {
            // CopyFrom reads this when constructing the NPC; the spawn maker does not.
            constructed.incrementAndGet();
            return super.get_name();
        }
    }

    private static final class FixtureMap extends L1V1Map {
        final AtomicInteger invalidProbes = new AtomicInteger();
        boolean rejectArea;

        FixtureMap() {
            super(MAP_ID, new byte[32][32], 96, 96, false, true, true, true,
                    true, true, true, true, true, true, true, false);
        }

        @Override
        public boolean isInMap(int x, int y) {
            if (x == 999 && y == 999) invalidProbes.incrementAndGet();
            return super.isInMap(x, y);
        }

        @Override
        public boolean isPassable(int x, int y) {
            return !rejectArea || x < 109 || x > 110 || y < 109 || y > 110;
        }
    }
}
