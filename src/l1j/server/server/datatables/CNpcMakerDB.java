package l1j.server.server.datatables;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import gnu.trove.TCollections;
import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.set.TIntSet;
import gnu.trove.set.hash.TIntHashSet;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.templates.L1Npc;
import l1j.server.server.utils.NumberUtil;

public class CNpcMakerDB {
	private static final Logger _log = Logger.getLogger(CNpcMakerDB.class.getName());

    private volatile TIntObjectMap<CNpcMaker> _spawntable = new TIntObjectHashMap<>();
    private int _highestId;

    private static class SingletonHolder {
        private static final CNpcMakerDB INSTANCE = new CNpcMakerDB();
    }

    private record SpawnRows(List<CNpcMaker> makers, TIntSet ids) {}

    public static CNpcMakerDB getInstance() {
        return SingletonHolder.INSTANCE;
    }

    private CNpcMakerDB() {
        reloadDefinitions(null);
    }

    public static void reload() {
        getInstance().reloadDefinitions(null);
    }

    public static void reloadMap(int mapId) {
        getInstance().reload(mapId);
    }

    public static void despawnForReload(Iterable<CWorldObject> members, int mapId) {
        for (CWorldObject member : members) {
            if (member instanceof L1MonsterInstance monster && monster.getMapId() == mapId
                    && monster.getHiddenStatus() == 0 && !monster.isDead()) {
                monster.re();
            }
        }
    }

    public void reload(int mapId) {
        reloadDefinitions(mapId);
    }

    private synchronized void reloadDefinitions(Integer mapId) {
        final SpawnRows rows = readDefinitions(mapId);
        final var retired = makerSet();
        final int capacity = mapId == null ? rows.makers().size() : Math.max(_spawntable.size(), rows.makers().size());
        final var next = new TIntObjectHashMap<CNpcMaker>(capacity);
        _spawntable.forEachEntry((id, old) -> {
            if (mapId == null || old.getMapId() == mapId || rows.ids().contains(id)) retired.add(old);
            else next.put(id, old);
            return true;
        });

        retireMakers(retired);
        int spawnCount = 0;
        for (CNpcMaker maker : rows.makers()) {
            maker.init();
            next.put(maker.getId(), maker);
            _highestId = Math.max(_highestId, maker.getId());
            spawnCount += maker.getAmount();
        }
        _spawntable = TCollections.unmodifiableMap(next);
        _log.config("총 monster 수: " + spawnCount + "마리 로드 완료");
    }

    private static SpawnRows readDefinitions(Integer mapId) {
        final String sql = mapId == null ? "SELECT * FROM spawnlist" : "SELECT * FROM spawnlist WHERE mapid = ?";
        final var makers = new ArrayList<CNpcMaker>();
        final var ids = new TIntHashSet();
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement statement = con.prepareStatement(sql)) {
            if (mapId != null) statement.setInt(1, mapId);
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    final int id = row.getInt("id");
                    if (!ids.add(id)) throw new IllegalStateException("Duplicate spawnlist definition: " + id);
                    final int npcId = row.getInt("npc_templateid");
                    final L1Npc template = CObjectDB.GetNPC(npcId);
                    if (template == null) {
                        _log.warning("mob data for id:" + npcId + " missing in npc table");
                        continue;
                    }
                    final int configuredCount = row.getInt("count");
                    if (configuredCount == 0) continue;
                    final short definitionMap = row.getShort("mapid");
                    final int count = calcCount(template, configuredCount,
                            MapsTable.getInstance().getMonsterAmount(definitionMap));
                    if (count == 0) continue;
                    checkCount(id, count);
                    makers.add(readMaker(row, id, template, definitionMap, count));
                }
            }
        } catch (Exception failure) {
            final String message = "CNpcMakerDB failed to read spawn definitions"
                    + (mapId != null ? " for map " + mapId : "");
            _log.log(Level.SEVERE, message, failure);
            throw new IllegalStateException(message, failure);
        }
        return new SpawnRows(makers, ids);
    }

    private static CNpcMaker readMaker(ResultSet row, int id, L1Npc template, short mapId, int count)
            throws SQLException, ClassNotFoundException {
        final CNpcMaker maker = new CNpcMaker(template);
        maker.setId(id);
        maker.setAmount(count);
        maker.setGroupId(row.getInt("group_id"));
        maker.setLocX(row.getInt("locx"));
        maker.setLocY(row.getInt("locy"));
        maker.setRandomx(row.getInt("randomx"));
        maker.setRandomy(row.getInt("randomy"));
        maker.setLocX1(row.getInt("locx1"));
        maker.setLocY1(row.getInt("locy1"));
        maker.setLocX2(row.getInt("locx2"));
        maker.setLocY2(row.getInt("locy2"));
        maker.setHeading(row.getInt("heading"));
        maker.setMinRespawnDelay(row.getInt("min_respawn_delay"));
        maker.setMaxRespawnDelay(row.getInt("max_respawn_delay"));
        maker.setMapId(mapId);
        maker.setRespawnScreen(row.getBoolean("respawn_screen"));
        maker.setMovementDistance(row.getInt("movement_distance"));
        maker.setRest(row.getBoolean("rest"));
        maker.setName(template.get_name());
        if (count > 1 && maker.getLocX1() == 0) {
            final int range = Math.min(count * 6, 30);
            maker.setLocX1(maker.getLocX() - range);
            maker.setLocY1(maker.getLocY() - range);
            maker.setLocX2(maker.getLocX() + range);
            maker.setLocY2(maker.getLocY() + range);
        }
        return maker;
    }

    static void checkCount(int id, int count) {
        if (count < 0 || count == Integer.MAX_VALUE)
            throw new IllegalStateException("Invalid spawn count " + count + " for definition " + id);
    }

    static Set<CNpcMaker> makerSet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    static void retireMakers(Set<CNpcMaker> retired) {
        if (retired.isEmpty()) return;
        for (CNpcMaker maker : retired) maker.retire();
        for (L1NpcInstance npc : CWorld.getInstance().getAllNpc()) {
            if (retired.contains(npc.getSpawn())) npc.retireSpawnActor();
        }
    }

    public CNpcMaker getTemplate(int id) {
        return _spawntable.get(id);
    }

    public synchronized void delspawntable(int id) {
        final CNpcMaker previous = _spawntable.get(id);
        if (previous == null) return;
        final var next = new TIntObjectHashMap<>(_spawntable);
        next.remove(id);
        retireMakers(Set.of(previous));
        _spawntable = TCollections.unmodifiableMap(next);
    }

    public synchronized void addNewSpawn(CNpcMaker spawn) {
        spawn.setId(++_highestId);
        final var next = new TIntObjectHashMap<>(_spawntable);
        next.put(spawn.getId(), spawn);
        _spawntable = TCollections.unmodifiableMap(next);
    }

	public static void storeSpawn(L1PcInstance pc, L1Npc npc) {
		int count = 1;
		int randomXY = 12;
		int minRespawnDelay = 60;
		int maxRespawnDelay = 120;
		String note = npc.get_name();

		String sql = "INSERT INTO spawnlist SET location=?, count=?, npc_templateid=?, group_id=?, locx=?, locy=?, randomx=?, randomy=?, heading=?, min_respawn_delay=?, max_respawn_delay=?, mapid=?";

		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {

			pstm.setString(1, note);
			pstm.setInt(2, count);
			pstm.setInt(3, npc.get_npcId());
			pstm.setInt(4, 0);
			pstm.setInt(5, pc.getX());
			pstm.setInt(6, pc.getY());
			pstm.setInt(7, randomXY);
			pstm.setInt(8, randomXY);
			pstm.setInt(9, pc.getHeading());
			pstm.setInt(10, minRespawnDelay);
			pstm.setInt(11, maxRespawnDelay);
			pstm.setInt(12, pc.getMapId());
			pstm.execute();

		} catch (Exception e) {
			_log.log(Level.SEVERE, "CNpcMakerDB storeSpawn error", e);
		}
	}

	private static int calcCount(L1Npc npc, int count, double rate) {
		if (rate == 0) {
			return 0;
		}
		if (rate == 1 || npc.isAmountFixed()) {
			return count;
		} else {
			return NumberUtil.randomRound((count * rate));
		}
	}
}
