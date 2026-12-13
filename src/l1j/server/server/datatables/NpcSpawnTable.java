// NPC의 출현 정보를 불러와 배치한다.
package l1j.server.server.datatables;

import gnu.trove.TCollections;
import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.set.TIntSet;
import gnu.trove.set.hash.TIntHashSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CNPCClassConst;

public class NpcSpawnTable {

	private static final Logger _log = Logger.getLogger(NpcSpawnTable.class.getName());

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
        try (var row = CDefinitionScript.open("spawnlist_npc")) {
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
                final CNPCClassConst template = CObjectDB.GetNPC(npcId);
                if (template == null) {
                    _log.warning("mob data for id:" + npcId + " missing in npc table");
                    continue;
                }
                final String impl = template.getImpl();
                final boolean merchant = "CShopKeeper".equalsIgnoreCase(impl) || "L1Merchant".equalsIgnoreCase(impl);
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

    private static CNpcMaker readMaker(CDefinitionScript.Rows row, int id, CNPCClassConst template, int count)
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

	public void storeSpawn(User pc, CNPCClassConst npc) {
        try {
            CDefinitionScript.addSpawn("spawnlist_npc", Map.of(
                    "location", npc.get_name(), "count", 1, "npc_templateid", npc.get_npcId(),
                    "locx", pc.getX(), "locy", pc.getY(), "heading", pc.getHeading(), "mapid", pc.getMapId()));
        } catch (Exception e) {
            _log.log(Level.SEVERE, "NpcSpawnTable storeSpawn error", e);
            throw new IllegalStateException("Cannot store NPC spawn", e);
        }
    }

    public synchronized void removeSpawn(CNPC npc) {
        if (npc == null || npc.isDestroyed() || CWorld.getInstance().findObject(npc.getId()) != npc) return;
        final Snapshot before = snapshot;
        final CNpcMaker owner = npc.getSpawn();
        if (owner != null && before.makers().get(owner.getId()) != owner) return;

        final int npcId = owner == null ? npc.getNpcId() : owner.getNpcId();
        final int map = owner == null ? npc.getMapId() : owner.getMapId();
        final int x = owner == null ? npc.getX() : owner.getLocX();
        final int y = owner == null ? npc.getY() : owner.getLocY();
        final int removed;
        try {
            removed = CDefinitionScript.removeNpcSpawn(npcId, map, x, y, owner == null ? null : owner.getId());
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
