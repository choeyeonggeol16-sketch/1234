package l1j.server.server.model;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.list.array.TIntArrayList;
import gnu.trove.map.TIntLongMap;
import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntLongHashMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.world.residence.L1HouseLocation;
import l1j.server.server.shared.GameRandom;

/** Published views of the escape rules and the per-map restart overrides. */
public final class CSetting {
    private static final Logger LOG = Logger.getLogger(CSetting.class.getName());
    public static final long NO_RESTART_POINT = -1L;

    private static final long DEFAULT_ESCAPE = PackRestartPoint(33442, 32798, 4);
    private static final long DEFAULT_RESTART = PackRestartPoint(33437, 32812, 4);
    private static final long RESTART_TABLE = 1L << 62;
    private static final AtomicReference<CSetting> ACTIVE = new AtomicReference<>(
            new CSetting(new TIntObjectHashMap<>(0), null, null, null));

    private final TIntObjectMap<RestartPointGroup> groups;
    private final TIntLongMap restartPoints;
    private final int[] wideEscapePoints;
    private final int[] wideRestartPoints;

    private CSetting(TIntObjectMap<RestartPointGroup> groups, TIntLongMap restartPoints,
            int[] wideEscapePoints, int[] wideRestartPoints) {
        this.groups = groups;
        this.restartPoints = restartPoints;
        this.wideEscapePoints = wideEscapePoints;
        this.wideRestartPoints = wideRestartPoints;
    }

    public static CSetting getInstance() {
        return ACTIVE.get();
    }

    public static CSetting getRestartSettings() {
        final CSetting settings = getInstance();
        return settings.restartPoints != null ? settings : loadRestartPoints(true);
    }

    public static void loadGetBack() {
        final TIntObjectMap<RestartPointGroup> groups = new TIntObjectHashMap<>(1024);
        final TIntArrayList wide = new TIntArrayList(0);
        try (var rows = CDefinitionScript.open("getback")) {
            rows.orderByInt(true, "area_x1");
            while (rows.next()) {
                final RestartTerritory rule = new RestartTerritory(rows, wide);
                final int mapId = rows.getInt("area_mapid");
                RestartPointGroup group = groups.get(mapId);
                if (group == null) {
                    group = new RestartPointGroup();
                    groups.put(mapId, group);
                }
                group.add(rule);
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load escape definitions", failure);
        }
        for (RestartPointGroup group : groups.valueCollection()) group.compact();
        final int[] widePoints = wide.isEmpty() ? null : wide.toArray();
        ACTIVE.updateAndGet(old -> new CSetting(groups, old.restartPoints, widePoints, old.wideRestartPoints));
    }

    public static void loadRestartPoints() {
        loadRestartPoints(false);
    }

    private static CSetting loadRestartPoints(boolean firstLoad) {
        final TIntLongMap points = new TIntLongHashMap(64, 0.5f, 0, NO_RESTART_POINT);
        final TIntArrayList wide = new TIntArrayList(0);
        try (var rows = CDefinitionScript.open("getback_restart")) {
            while (rows.next()) {
                final int mapId = rows.getInt("area");
                final long point = storePoint(rows.getInt("locx"), rows.getInt("locy"),
                        rows.getShort("mapid"), wide, RESTART_TABLE);
                points.put(mapId, point);
            }
            LOG.config("귀환/리스폰 정보 " + points.size() + "건 로드 완료");
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot load restart definitions", failure);
        }
        final int[] widePoints = wide.isEmpty() ? null : wide.toArray();
        return ACTIVE.updateAndGet(old -> firstLoad && old.restartPoints != null ? old
                : new CSetting(old.groups, points, old.wideEscapePoints, widePoints));
    }

    /** Decode the point with the same settings view that selected it. */
    public long GetEscapePoint(L1PcInstance pc) {
        return pc == null ? DEFAULT_ESCAPE : getEscapePoint(pc, pc.getMapId(), pc.getX(), pc.getY());
    }

    private RestartPointGroup GetRestartPointGroup(int mapId) {
        return groups.get(mapId);
    }

    private long getEscapePoint(L1PcInstance pc, int mapId, int x, int y) {
        if (pc.isInParty() && pc.isDead()) pc.getParty().refresh(pc);

        final RestartPointGroup group = GetRestartPointGroup(mapId);
        if (group == null) return DEFAULT_ESCAPE;
        final RestartTerritory rule = group.find(x, y);
        if (rule == null) return DEFAULT_ESCAPE;

        // The territory draw also occurs when a town override supplies the result.
        final long point = rule.point(GameRandom.nextInt(3));
        if (pc.isElf() && rule.elfTown > 0) return L1TownLocation.getTownRestartPoint(rule.elfTown);
        if (pc.isDarkelf() && rule.darkElfTown > 0) return L1TownLocation.getTownRestartPoint(rule.darkElfTown);
        if (rule.town > 0) return L1TownLocation.getTownRestartPoint(rule.town);
        return GetRestartX(point) == 0 || GetRestartY(point) == 0 ? DEFAULT_ESCAPE : point;
    }

    /** Login keeps coordinates on these maps only when no restart rule overrides them. */
    public static boolean IsKeepPositionMap(int mapId) {
        return mapId == 4 || mapId == 3 || mapId == 0 || mapId == 445 || mapId == 63;
    }

    /** A map override is also used by login independently of death-return rules. */
    public long GetRestartPointForMap(int mapId) {
        return restartPoints == null ? NO_RESTART_POINT : restartPoints.get(mapId);
    }

    public long GetRestartPoint(L1PcInstance pc) {
        return pc == null ? DEFAULT_RESTART : GetRestartPoint(pc, pc.getMapId(), pc.getX(), pc.getY());
    }

    public long GetRestartPoint(L1PcInstance pc, int currentMapId, int x, int y) {
        try {
            final long override = GetRestartPointForMap(currentMapId);
            if (override != NO_RESTART_POINT) return override;

            final long point = getEscapePoint(pc, currentMapId, x, y);
            if (pc.getClanid() != 0) {
                final L1Clan clan = CWorld.getInstance().getClan(pc.getClanid());
                if (clan != null) {
                    final int castleId = clan.getCastleId();
                    final int houseId = clan.getHouseId();
                    if (castleId != 0) return L1CastleLocation.getCastleRestartPoint(castleId);
                    if (houseId != 0) return L1HouseLocation.getHouseRestartPoint(houseId);
                }
            }
            return point;
        } catch (Exception failure) {
            return DEFAULT_RESTART;
        }
    }

    /** For built-in map points whose coordinates fit the existing world position format. */
    public static long PackRestartPoint(int x, int y, int mapId) {
        final long point = inlinePoint(x, y, mapId);
        if (point == NO_RESTART_POINT) throw new IllegalArgumentException("Restart point exceeds world position format");
        return point;
    }

    private static long inlinePoint(int x, int y, int mapId) {
        final long point = LocalWorldMap.packPosition(mapId, x, y);
        return point >= 0 && LocalWorldMap.positionX(point) == x && LocalWorldMap.positionY(point) == y
                && LocalWorldMap.positionMap(point) == mapId ? point : NO_RESTART_POINT;
    }

    private static long storePoint(int x, int y, int mapId, TIntArrayList wide, long source) {
        final long point = inlinePoint(x, y, mapId);
        if (point != NO_RESTART_POINT) return point;

        // SQL permits coordinates wider than the world format. Retain those raw values in
        // the same published view so a reload cannot change how a pending point decodes.
        final int offset = wide.size();
        wide.add(x);
        wide.add(y);
        wide.add(mapId);
        return Long.MIN_VALUE | source | offset;
    }

    public int GetRestartX(long point) {
        return point >= 0 ? LocalWorldMap.positionX(point) : wideCoordinate(point, 0);
    }

    public int GetRestartY(long point) {
        return point >= 0 ? LocalWorldMap.positionY(point) : wideCoordinate(point, 1);
    }

    public int GetRestartMap(long point) {
        return point >= 0 ? LocalWorldMap.positionMap(point) : wideCoordinate(point, 2);
    }

    private int wideCoordinate(long point, int component) {
        if (point == NO_RESTART_POINT) throw new IllegalArgumentException("Missing restart point");
        final int[] points = (point & RESTART_TABLE) == 0 ? wideEscapePoints : wideRestartPoints;
        return points[(int) point + component];
    }

    private static final class RestartTerritory {
        final int x1, y1, x2, y2;
        final int town, elfTown, darkElfTown;
        final long point1, point2, point3;

        RestartTerritory(CDefinitionScript.Rows row, TIntArrayList wide) throws SQLException {
            x1 = row.getInt("area_x1");
            y1 = row.getInt("area_y1");
            x2 = row.getInt("area_x2");
            y2 = row.getInt("area_y2");
            final int mapId = row.getInt("getback_mapid");
            point1 = storePoint(row.getInt("getback_x1"), row.getInt("getback_y1"), mapId, wide, 0);
            point2 = storePoint(row.getInt("getback_x2"), row.getInt("getback_y2"), mapId, wide, 0);
            point3 = storePoint(row.getInt("getback_x3"), row.getInt("getback_y3"), mapId, wide, 0);
            town = row.getInt("getback_townid");
            elfTown = row.getInt("getback_townid_elf");
            darkElfTown = row.getInt("getback_townid_darkelf");
        }

        long point(int slot) {
            return slot == 0 ? point1 : slot == 1 ? point2 : point3;
        }
    }

    private static final class RestartPointGroup {
        private RestartTerritory defaultRule;
        private RestartTerritory[] areas;
        private int areaCount;

        void add(RestartTerritory rule) {
            if (rule.x1 == 0 || rule.y1 == 0 || rule.x2 == 0 || rule.y2 == 0) {
                if (defaultRule == null) defaultRule = rule;
                return;
            }
            if (areas == null) areas = new RestartTerritory[4];
            if (areaCount == areas.length) areas = Arrays.copyOf(areas, areaCount * 2);
            areas[areaCount++] = rule;
        }

        RestartTerritory find(int x, int y) {
            for (int i = 0; i < areaCount; i++) {
                final RestartTerritory rule = areas[i];
                if (rule.x1 <= x && x <= rule.x2 && rule.y1 <= y && y <= rule.y2) return rule;
            }
            return defaultRule;
        }

        void compact() {
            if (areas != null && areaCount < areas.length) areas = Arrays.copyOf(areas, areaCount);
        }
    }
}
