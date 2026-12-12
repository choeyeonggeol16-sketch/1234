package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;


public final class MapsTable {

    private static final Logger _log = Logger.getLogger(MapsTable.class.getName());

    // 인스턴스는 volatile로 가시성 확보
    private static volatile MapsTable _instance;

    // 맵 데이터는 불변 객체로
    private static final class MapData {
        final String mapName;
        final int startX, endX, startY, endY;
        final double monster_amount;
        final double dropRate;
        final boolean isUnderwater;
        final boolean markable;
        final boolean teleportable;
        final boolean escapable;
        final boolean isUseResurrection;
        final boolean isUsePainwand;
        final boolean isEnabledDeathPenalty;
        final boolean isTakePets;
        final boolean isRecallPets;
        final boolean isUsableItem;
        final boolean isUsableSkill;
        final boolean is_ruler;
		public long monster_respawn_seconds = 40000L;

        MapData(CDefinitionScript.Rows rs) throws SQLException {
            this.mapName = rs.getString("locationname");
            this.startX = rs.getInt("startX");
            this.endX = rs.getInt("endX");
            this.startY = rs.getInt("startY");
            this.endY = rs.getInt("endY");
            this.monster_amount = rs.getDouble("monster_amount");
            this.dropRate = rs.getDouble("drop_rate");
            this.isUnderwater = rs.getBoolean("underwater");
            this.markable = rs.getBoolean("markable");
            this.teleportable = rs.getBoolean("teleportable");
            this.escapable = rs.getBoolean("escapable");
            this.isUseResurrection = rs.getBoolean("resurrection");
            this.isUsePainwand = rs.getBoolean("painwand");
            this.isEnabledDeathPenalty = rs.getBoolean("penalty");
            this.isTakePets = rs.getBoolean("take_pets");
            this.isRecallPets = rs.getBoolean("recall_pets");
            this.isUsableItem = rs.getBoolean("usable_item");
            this.isUsableSkill = rs.getBoolean("usable_skill");
            this.is_ruler = rs.getBoolean("is_ruler");
        }
    }

    private volatile Map<Integer, MapData> _maps = new HashMap<>();

    private MapsTable() {
        _maps = readMapsFromScript();
    }

    public static MapsTable getInstance() {
        MapsTable inst = _instance;
        if (inst == null) {
            synchronized (MapsTable.class) {
                inst = _instance;
                if (inst == null) {
                    inst = new MapsTable();
                    _instance = inst;
                }
            }
        }
        return inst;
    }

    private static Map<Integer, MapData> readMapsFromScript() {
        final Map<Integer, MapData> tmp = new HashMap<>(512);
        try (var rs = CDefinitionScript.open("mapids")) {
            while (rs.next()) {
                final int mapId = rs.getInt("mapid");
                final MapData data = new MapData(rs);
                if (data.startX > data.endX || data.startY > data.endY
                        || !Double.isFinite(data.monster_amount) || data.monster_amount < 0
                        || !Double.isFinite(data.dropRate) || data.dropRate < 0
                        || tmp.putIfAbsent(mapId, data) != null)
                    throw new SQLException("Invalid map definition " + mapId);
            }
            if (tmp.isEmpty()) throw new SQLException("Empty map definitions");
            return java.util.Collections.unmodifiableMap(tmp);
        } catch (SQLException e) {
            throw new IllegalStateException("맵 정의 로드 실패", e);
        }
    }

    /** Existing terrain and instance policy are copied at map creation. Only live metadata can be swapped. */
    public static synchronized void reload() {
        final MapsTable current = getInstance();
        final Map<Integer, MapData> old = current._maps;
        final Map<Integer, MapData> next = readMapsFromScript();
        if (!old.keySet().equals(next.keySet()))
            throw new IllegalStateException("맵 ID 추가·삭제는 서버 재시작이 필요합니다.");
        for (var e : old.entrySet()) {
            if (!sameTerrainPolicy(e.getValue(), next.get(e.getKey())))
                throw new IllegalStateException("맵 " + e.getKey() + " 좌표 범위·속성 변경은 서버 재시작이 필요합니다.");
        }
        current._maps = next;
    }

    private static boolean sameTerrainPolicy(MapData a, MapData b) {
        return a.startX == b.startX && a.endX == b.endX && a.startY == b.startY && a.endY == b.endY
                && a.isUnderwater == b.isUnderwater && a.markable == b.markable
                && a.teleportable == b.teleportable && a.escapable == b.escapable
                && a.isUseResurrection == b.isUseResurrection && a.isUsePainwand == b.isUsePainwand
                && a.isEnabledDeathPenalty == b.isEnabledDeathPenalty && a.isTakePets == b.isTakePets
                && a.isRecallPets == b.isRecallPets && a.isUsableItem == b.isUsableItem
                && a.isUsableSkill == b.isUsableSkill && a.is_ruler == b.is_ruler;
    }

	public Map<Integer, MapData> getMaps() {
		return _maps;
	}

    public int getStartX(int mapId) {
        MapData map = _maps.get(mapId);
        return (map == null) ? 0 : map.startX;
    }

    public int getEndX(int mapId) {
        MapData map = _maps.get(mapId);
        return (map == null) ? 0 : map.endX;
    }

    public int getStartY(int mapId) {
        MapData map = _maps.get(mapId);
        return (map == null) ? 0 : map.startY;
    }

    public int getEndY(int mapId) {
        MapData map = _maps.get(mapId);
        return (map == null) ? 0 : map.endY;
    }

    public double getMonsterAmount(int mapId) {
        MapData map = _maps.get(mapId);
        return (map == null) ? 0 : map.monster_amount;
    }

    public double getDropRate(int mapId) {
        MapData map = _maps.get(mapId);
        return (map == null) ? 0 : map.dropRate;
    }

    public boolean isUnderwater(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isUnderwater;
    }

    public boolean isMarkable(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.markable;
    }

    public boolean isTeleportable(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.teleportable;
    }

    public boolean isEscapable(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.escapable;
    }

    public boolean isUseResurrection(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isUseResurrection;
    }

    public boolean isUsePainwand(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isUsePainwand;
    }

    public boolean isEnabledDeathPenalty(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isEnabledDeathPenalty;
    }

    public boolean isTakePets(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isTakePets;
    }

    public boolean isRecallPets(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isRecallPets;
    }

    public boolean isUsableItem(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isUsableItem;
    }

    public boolean isUsableSkill(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.isUsableSkill;
    }

    public String getMapName(int mapId) {
        MapData map = _maps.get(mapId);
        return (map == null) ? null : map.mapName;
    }

    public boolean isRuler(int mapId) {
        MapData map = _maps.get(mapId);
        return map != null && map.is_ruler;
    }
	public long get_monster_respawn_seconds(int mapId){
		MapData map = _maps.get(mapId);
		return map == null ? 40000L : map.monster_respawn_seconds;
	}

}
