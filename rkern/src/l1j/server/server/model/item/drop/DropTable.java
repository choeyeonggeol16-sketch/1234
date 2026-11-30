package l1j.server.server.model.item.drop;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.npc.ai.CNpcItemUse;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Drop;
import l1j.server.server.templates.L1Item;

/** DB loader and class-level binding owner. Combat uses the NPC template's
 * stable reference, not this registry. The L1 independent probability model
 * and database schema are deliberately retained, not L2's multi-drop groups. */
public final class DropTable {
    private static final Logger LOG = Logger.getLogger(DropTable.class.getName());
    private static final long MAX_STACKABLE = 2_000_000_000L;
    private static final DropTable INSTANCE = new DropTable();

    // Only template binding, legacy ID queries and reload touch this registry.
    private final TIntObjectMap<CNpcClassDropData> classes = new TIntObjectHashMap<>(4096);
    private volatile boolean loaded;

    private DropTable() {}

    public static DropTable getInstance() {
        if (!INSTANCE.loaded) INSTANCE.EnsureLoaded();
        return INSTANCE;
    }

    private synchronized void EnsureLoaded() {
        if (!loaded) Load();
    }

    public static void reload() {
        INSTANCE.Load();
    }

    /** No SQL here: NPC definitions can bind while their JDBC cursor is open.
     * Both old and new NPC template generations retain this same holder. */
    public static CNpcClassDropData BindClassDropData(int npcId) {
        return INSTANCE.Bind(npcId);
    }

    private synchronized CNpcClassDropData Bind(int npcId) {
        CNpcClassDropData holder = classes.get(npcId);
        if (holder == null) {
            holder = new CNpcClassDropData(npcId);
            classes.put(npcId, holder);
        }
        return holder;
    }

    public static final class CNpcClassDropData {
        private final int classId;
        private volatile DropDefinition snapshot = DropDefinition.EMPTY;

        private CNpcClassDropData(int classId) { this.classId = classId; }
        public int GetClassId() { return classId; }
        public DropDefinition GetSnapshot() { return snapshot; }
    }

    /** Complete immutable definition, published as one reference. */
    public static final class DropDefinition {
        private static final DropDefinition EMPTY = new DropDefinition(new ItemDropStruct[0], null);
        private final ItemDropStruct[] items;
        private final ItemDropStruct adena;
        private final int[] displayIds;
        private final boolean liveInventory;

        private DropDefinition(ItemDropStruct[] items, ItemDropStruct adena) {
            this.items = items;
            this.adena = adena;
            final int[] sorted = new int[items.length];
            boolean live = false;
            for (int i = 0; i < items.length; i++) {
                final int id = items[i].itemClassId();
                sorted[i] = id;
                // Preserve the original living NPC's real potion/light inventory.
                final L1Item item = CObjectDB.GetItem(id);
                live |= id == L1ItemId.POTION_OF_HEALING
                        || id == L1ItemId.POTION_OF_EXTRA_HEALING
                        || id == L1ItemId.POTION_OF_GREATER_HEALING
                        || CNpcItemUse.IsHastePotion(id)
                        || (item != null && item.getType2() == 0 && item.getType() == 2);
            }
            liveInventory = live;
            Arrays.sort(sorted);
            displayIds = new int[Math.min(15, sorted.length)];
            for (int i = 0; i < displayIds.length; i++)
                displayIds[i] = sorted[sorted.length - 1 - i];
        }

        public boolean RequiresLiveInventory() { return liveInventory; }
        public int GetDisplayItemCount() { return displayIds.length; }
        public int GetDisplayItemClassId(int index) { return displayIds[index]; }
    }

    /** Complete both SQL reads and compile every definition before publication.
     * A failed read/compile leaves all old definitions intact. No old map is cleared. */
    private synchronized void Load() {
        final TIntObjectMap<ArrayList<ItemDropStruct>> normal = new TIntObjectHashMap<>(2048);
        final TIntObjectMap<ItemDropStruct> adena = new TIntObjectHashMap<>(1024);
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("SELECT * FROM droplist");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    final int id = rs.getInt("mobId");
                    ArrayList<ItemDropStruct> rows = normal.get(id);
                    if (rows == null) {
                        rows = new ArrayList<>(8);
                        normal.put(id, rows);
                    }
                    rows.add(ReadDrop(rs));
                }
            }
            try (PreparedStatement ps = con.prepareStatement("SELECT * FROM droplist_adena");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) adena.put(rs.getInt("mobId"), ReadDrop(rs));
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(DropTable.class, "Load", failure);
            throw new IllegalStateException("NPC drop reload failed; previous definitions retained", failure);
        }

        final TIntObjectMap<DropDefinition> next = new TIntObjectHashMap<>(Math.max(16, normal.size() + adena.size()));
        for (int id : normal.keys())
            next.put(id, new DropDefinition(normal.get(id).toArray(ItemDropStruct[]::new), adena.get(id)));
        for (int id : adena.keys()) {
            if (!next.containsKey(id)) next.put(id, new DropDefinition(DropDefinition.EMPTY.items, adena.get(id)));
        }
        // Allocate any new holders before replacing a published definition.
        for (int id : next.keys()) Bind(id);
        for (int id : classes.keys()) {
            final DropDefinition definition = next.get(id);
            classes.get(id).snapshot = definition == null ? DropDefinition.EMPTY : definition;
        }
        loaded = true;
    }

    private static ItemDropStruct ReadDrop(ResultSet rs) throws SQLException {
        return new ItemDropStruct(rs.getInt("itemId"), rs.getInt("min"),
                rs.getInt("max"), rs.getInt("chance"));
    }

    public synchronized DropDefinition GetDropDefinition(int npcId) {
        final CNpcClassDropData holder = classes.get(npcId);
        return holder == null ? DropDefinition.EMPTY : holder.GetSnapshot();
    }

    // Existing ID-based read APIs stay available to administrative callers.
    // They return detached L1Drop DTOs, never the published immutable rows.
    public ArrayList<L1Drop> getDropList(int monid) {
        final ItemDropStruct[] rows = GetDropDefinition(monid).items;
        if (rows.length == 0) return null;
        final ArrayList<L1Drop> list = new ArrayList<>(rows.length);
        for (ItemDropStruct row : rows) list.add(ToLegacy(monid, row));
        return list;
    }

    public boolean isDropListItem(int monid, int itemid) {
        for (ItemDropStruct row : GetDropDefinition(monid).items)
            if (row.itemClassId() == itemid) return true;
        return false;
    }

    public L1Drop getDrop(int monid, int itemid) {
        for (ItemDropStruct row : GetDropDefinition(monid).items)
            if (row.itemClassId() == itemid) return ToLegacy(monid, row);
        return null;
    }

    private static L1Drop ToLegacy(int npcId, ItemDropStruct row) {
        return new L1Drop(npcId, row.itemClassId(), row.dropMin(), row.dropMax(), row.dropProb());
    }

    // Existing public entry points for callers outside the death worker.
    public void setDrop(L1NpcInstance npc, CInventory inventory) {
        if (npc == null || inventory == null || npc.getNpcTemplate() == null) return;
        DropItemToInventory(npc, inventory, npc.getNpcTemplate().GetDropData().GetSnapshot());
    }

    public void append_drop_adena(L1PcInstance lastAttacker, L1NpcInstance monster) {
        if (monster == null || monster.getNpcTemplate() == null) return;
        DropItemAdenaToInventory(monster, monster.getInventory(), monster.getNpcTemplate().GetDropData().GetSnapshot());
    }

    public void DropItemAdenaToInventory(L1NpcInstance monster, CInventory inventory, DropDefinition definition) {
        if (Config.STANDBY_SERVER || monster == null || inventory == null || definition == null
                || definition.adena == null || monster.isResurrect()) return;
        if (Config.RATE_DROP_ADENA <= 0 || Config.RATE_DROP_ITEMS <= 0) return;
        final ItemDropStruct drop = definition.adena;
        final double amount = DropItemTable.getInstance().getDropAmount(L1ItemId.ADENA);
        final long min = (long) (drop.dropMin() * amount * Config.RATE_DROP_ADENA);
        final long max = (long) (drop.dropMax() * amount * Config.RATE_DROP_ADENA);
        final long count = RollAmount(min, max);
        if (count > 0) StoreGeneratedItem(inventory, L1ItemId.ADENA, count);
    }

    public void DropItemToInventory(L1NpcInstance npc, CInventory inventory, DropDefinition definition) {
        if (Config.STANDBY_SERVER || npc == null || inventory == null || definition == null
                || definition.items.length == 0) return;
        double droprate = Config.RATE_DROP_ITEMS;
        double adenarate = Config.RATE_DROP_ADENA;
        if (droprate < 0) droprate = 0;
        if (adenarate < 0) adenarate = 0;
        if (droprate <= 0 && adenarate <= 0) return;
        final double mapRate = MapsTable.getInstance().getDropRate(npc.getMap().getBaseMapId());
        for (ItemDropStruct drop : definition.items) {
            final int itemId = drop.itemClassId();
            if (adenarate == 0 && itemId == L1ItemId.ADENA) continue;
            final int randomChance = GameRandom.nextInt(0x0f4240) + 1;
            final double rateOfItem = DropItemTable.getInstance().getDropRate(itemId);
            final double chance = drop.dropProb() * droprate * mapRate * rateOfItem;
            if (droprate == 0 || chance < randomChance) continue;
            final double amount = DropItemTable.getInstance().getDropAmount(itemId);
            long min = (long) (drop.dropMin() * amount);
            long max = (long) (drop.dropMax() * amount);
            if (itemId == L1ItemId.ADENA) {
                min = (long) (min * adenarate);
                max = (long) (max * adenarate);
            }
            final long count = RollAmount(min, max);
            if (count <= 0) continue;
            if (CObjectDB.GetItem(itemId) == null) {
                LOG.info("[DropTable] unknown itemId=" + itemId);
                continue;
            }
            StoreGeneratedItem(inventory, itemId, count);
        }
    }

    private static long RollAmount(long min, long max) {
        long count = min;
        final long add = max - min + 1;
        if (add > 1) count += GameRandom.nextInt((int) Math.min(Integer.MAX_VALUE, add));
        return Math.min(count, MAX_STACKABLE);
    }

    /** Retain the existing CreateOrAddItem path and roll semantics. A merged
     * or rejected newly registered object must not remain in CWorld. */
    private static void StoreGeneratedItem(CInventory inventory, int itemId, long count) {
        final L1ItemInstance item = CObjectDB.CreateItem(itemId, false);
        if (item == null) return;
        item.setCount((int) count);
        try {
            inventory.CreateOrAddItem(item);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "NPC drop insertion failed: " + itemId, failure);
        } finally {
            if (!inventory.HasItemInstance(item)) CWorld.getInstance().removeObject(item);
        }
    }
}
