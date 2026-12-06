package l1j.server.server.datatables;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.TCollections;
import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.set.TIntSet;
import gnu.trove.set.hash.TIntHashSet;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.templates.L1Npc;

public class NpcSpawnTable {

	private static final Logger _log = Logger.getLogger(NpcSpawnTable.class.getName());
    private static final String MERCHANT_IMPL = "L1Merchant";

    private static final class Holder {
        private static final NpcSpawnTable INSTANCE = new NpcSpawnTable();
    }

    private record SpawnRows(List<CNpcMaker> makers, TIntSet merchantIds) {}
    private record Snapshot(TIntObjectMap<CNpcMaker> makers, TIntSet merchantIds) {}

    private volatile Snapshot snapshot = new Snapshot(new TIntObjectHashMap<>(), new TIntHashSet());

    public static NpcSpawnTable getInstance() {
        return Holder.INSTANCE;
    }

    public static void reload() {
        getInstance().reloadDefinitions(true);
    }

    private NpcSpawnTable() {
        reloadDefinitions(false);
    }

    private synchronized void reloadDefinitions(boolean merchantsOnly) {
        final SpawnRows rows = readDefinitions(merchantsOnly);
        final var retired = CNpcMakerDB.makerSet();
        final Snapshot before = snapshot;
        final var next = new TIntObjectHashMap<CNpcMaker>(Math.max(before.makers().size(), rows.makers().size()));
        before.makers().forEachEntry((id, old) -> {
            if (!merchantsOnly || before.merchantIds().contains(id) || rows.merchantIds().contains(id))
                retired.add(old);
            else next.put(id, old);
            return true;
        });
        CNpcMakerDB.retireMakers(retired);

        int spawnCount = 0;
        for (CNpcMaker maker : rows.makers()) {
            maker.init();
            next.put(maker.getId(), maker);
            spawnCount += maker.getAmount();
        }
        snapshot = freeze(next, rows.merchantIds());
        _log.config("NPC 배치 리스트 " + next.size() + "건 로드");
        _log.fine("총 NPC 수 " + spawnCount + "마리 로드");
    }

    private static SpawnRows readDefinitions(boolean merchantsOnly) {
        final var makers = new ArrayList<CNpcMaker>();
        final var ids = new TIntHashSet();
        final var merchantIds = new TIntHashSet();
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement statement = con.prepareStatement("SELECT * FROM spawnlist_npc");
             ResultSet row = statement.executeQuery()) {
            while (row.next()) {
                if (!Config.ALT_GMSHOP) {
                    final int firstColumn = row.getInt(1);
                    if (firstColumn >= Config.ALT_GMSHOP_MIN_ID && firstColumn <= Config.ALT_GMSHOP_MAX_ID)
                        continue;
                }
                if (!Config.ALT_BASETOWN) {
                    final int firstColumn = row.getInt(1);
                    if (firstColumn >= Config.ALT_BASETOWN_MIN_ID && firstColumn <= Config.ALT_BASETOWN_MAX_ID)
                        continue;
                }
                final int npcId = row.getInt("npc_templateid");
                final L1Npc template = CObjectDB.GetNPC(npcId);
                if (template == null) {
                    _log.warning("mob data for id:" + npcId + " missing in npc table");
                    continue;
                }
                final boolean merchant = MERCHANT_IMPL.equalsIgnoreCase(template.getImpl());
                if (merchantsOnly && !merchant) continue;
                if ((!Config.ALT_FISHEVENT || Config.하이네낚시 == 1)
                        && ((npcId >= 73341 && npcId <= 73348) || npcId == 1010555 || npcId == 1010556))
                    continue;
                final int id = row.getInt("id");
                if (!ids.add(id)) throw new IllegalStateException("Duplicate spawnlist_npc definition: " + id);
                if (merchant) merchantIds.add(id);
                final int count = row.getInt("count");
                if (count == 0) continue;
                CNpcMakerDB.checkCount(id, count);
                makers.add(readMaker(row, id, template, count));
            }
        } catch (Exception failure) {
            final String message = "NpcSpawnTable failed to read "
                    + (merchantsOnly ? "merchant" : "NPC") + " spawn definitions";
            _log.log(Level.SEVERE, message, failure);
            throw new IllegalStateException(message, failure);
        }
        return new SpawnRows(makers, merchantIds);
    }

    private static CNpcMaker readMaker(ResultSet row, int id, L1Npc template, int count)
            throws SQLException, ClassNotFoundException {
        final CNpcMaker maker = new CNpcMaker(template);
        maker.setId(id);
        maker.setAmount(count);
        maker.setLocX(row.getInt("locx"));
        maker.setLocY(row.getInt("locy"));
        maker.setRandomx(row.getInt("randomx"));
        maker.setRandomy(row.getInt("randomy"));
        maker.setHeading(row.getInt("heading"));
        maker.setMinRespawnDelay(row.getInt("respawn_delay"));
        maker.setMapId(row.getShort("mapid"));
        maker.setMovementDistance(row.getInt("movement_distance"));
        maker.setName(template.get_name());
        return maker;
    }

    private static Snapshot freeze(TIntObjectMap<CNpcMaker> makers, TIntSet merchantIds) {
        return new Snapshot(TCollections.unmodifiableMap(makers), TCollections.unmodifiableSet(merchantIds));
    }

	public void storeSpawn(L1PcInstance pc, L1Npc npc) {
		String sql = "INSERT INTO spawnlist_npc SET location=?, count=?, npc_templateid=?, locx=?, locy=?, heading=?, mapid=?";

		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			
			pstm.setString(1, npc.get_name());
			pstm.setInt(2, 1);
			pstm.setInt(3, npc.get_npcId());
			pstm.setInt(4, pc.getX());
			pstm.setInt(5, pc.getY());
			pstm.setInt(6, pc.getHeading());
			pstm.setInt(7, pc.getMapId());
			pstm.execute();
		} catch (Exception e) {
			_log.log(Level.SEVERE, "NpcSpawnTable storeSpawn error", e);
		}
	}

    public synchronized void removeSpawn(L1NpcInstance npc) {
        if (npc == null || npc.isDestroyed() || CWorld.getInstance().findObject(npc.getId()) != npc) return;
        final Snapshot before = snapshot;
        final CNpcMaker owner = npc.getSpawn();
        if (owner != null && before.makers().get(owner.getId()) != owner) return;

        final int npcId = owner == null ? npc.getNpcId() : owner.getNpcId();
        final int map = owner == null ? npc.getMapId() : owner.getMapId();
        final int x = owner == null ? npc.getX() : owner.getLocX();
        final int y = owner == null ? npc.getY() : owner.getLocY();
        final String sql = "DELETE FROM spawnlist_npc WHERE npc_templateid=? AND mapid=? AND locx=? AND locy=?"
                + (owner == null ? "" : " AND id=?");
        final int removed;
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement statement = con.prepareStatement(sql)) {
            statement.setInt(1, npcId);
            statement.setInt(2, map);
            statement.setInt(3, x);
            statement.setInt(4, y);
            if (owner != null) statement.setInt(5, owner.getId());
            removed = statement.executeUpdate();
        } catch (Exception failure) {
            _log.log(Level.SEVERE, "NpcSpawnTable removeSpawn failed", failure);
            throw new IllegalStateException("Cannot remove NPC spawn definition", failure);
        }
        if (removed == 0) return;

        final var retired = CNpcMakerDB.makerSet();
        final var next = new TIntObjectHashMap<CNpcMaker>();
        final var merchantIds = new TIntHashSet(before.merchantIds());
        before.makers().forEachEntry((id, maker) -> {
            if (owner != null ? owner == maker : maker.getNpcId() == npcId && maker.getMapId() == map
                    && maker.getLocX() == x && maker.getLocY() == y) {
                retired.add(maker);
                merchantIds.remove(id);
            } else {
                next.put(id, maker);
            }
            return true;
        });
        CNpcMakerDB.retireMakers(retired);
        snapshot = freeze(next, merchantIds);
    }

    public CNpcMaker getTemplate(int id) {
        return snapshot.makers().get(id);
    }
}
