// 창고에 보관한 아이템을 조회하고 저장한다.
package l1j.server.server.storage.cached;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.KeyTable;
import l1j.server.server.model.CPendingCredit;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CItemFactory;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.storage.CacheD;

public final class CWareHouse {
    public final Int2IntOpenHashMap itemOwners = new Int2IntOpenHashMap();
    public final Int2ObjectOpenHashMap<IntOpenHashSet> pendingItemIds = new Int2ObjectOpenHashMap<>();
    public final IntOpenHashSet releasingOwnerIds = new IntOpenHashSet();
    private final Int2ObjectOpenHashMap<IntOpenHashSet> ownerItemIds = new Int2ObjectOpenHashMap<>();

    private static void addId(Int2ObjectOpenHashMap<IntOpenHashSet> index,
            int ownerId, int itemId, int expected) {
        IntOpenHashSet ids = index.get(ownerId);
        if (ids == null) {
            ids = new IntOpenHashSet(expected);
            index.put(ownerId, ids);
        }
        ids.add(itemId);
    }

    public void addPendingId(int ownerId, int itemId) {
        addId(pendingItemIds, ownerId, itemId, 1);
    }

    public void removePendingId(int ownerId, int itemId) {
        removeId(pendingItemIds, ownerId, itemId);
    }

    private static void removeId(Int2ObjectOpenHashMap<IntOpenHashSet> index, int ownerId, int itemId) {
        IntOpenHashSet ids = index.get(ownerId);
        if (ids == null) return;
        ids.remove(itemId);
        if (ids.isEmpty()) index.remove(ownerId);
    }

    public void trackItemOwner(int itemId, int ownerId) {
        int previous = itemOwners.get(itemId);
        if (previous == ownerId) return;
        if (previous > 0) removeId(ownerItemIds, previous, itemId);
        if (ownerId > 0) {
            itemOwners.put(itemId, ownerId);
            addId(ownerItemIds, ownerId, itemId, Hash.DEFAULT_INITIAL_SIZE);
        } else {
            itemOwners.remove(itemId);
        }
    }

    public void clearCharacterOwners(int characterId) {
        IntOpenHashSet ids = ownerItemIds.remove(characterId);
        if (ids == null) return;
        for (IntIterator it = ids.iterator(); it.hasNext();) {
            int id = it.nextInt();
            if (itemOwners.get(id) == characterId) itemOwners.remove(id);
        }
    }

    public void trackPendingItem(CCachedItem item, int ownerId) {
        if (item.ownerId == ownerId) return;
        if (item.pendingOwners == null) {
            item.pendingOwners = new IntOpenHashSet(2);
            item.pendingOwners.add(item.ownerId);
        }
        item.pendingOwners.add(ownerId);
        item.ownerId = ownerId;
        addPendingId(ownerId, item.id);
    }

    public void completePendingItem(CCachedItem item) {
        IntOpenHashSet history = item.pendingOwners;
        if (history != null) {
            for (IntIterator it = history.iterator(); it.hasNext();) {
                removeId(pendingItemIds, it.nextInt(), item.id);
            }
            item.pendingOwners = null;
        } else {
            removeId(pendingItemIds, item.ownerId, item.id);
        }
    }

    private static final Logger _log = Logger.getLogger(CWareHouse.class.getName());

    public static ArrayList<CItem> LoadItems(int objId) throws Exception {
        ArrayList<CItem> items = loadItemSnapshot(objId);
        CacheD.getInstance().registerLoadedItemOwners(objId, items);
        return items;
    }

    public static ArrayList<CItem> loadItemSnapshot(int objId) throws Exception {
        if (!CacheD.getInstance().flushItemsByCharacter(objId, 30000L)) {
            throw new SQLException("CacheD item flush timeout before loadItems: " + objId);
        }
        CPendingCredit.recoverBeforeLoad(objId);
        final String sql = CPetDB.itemCardSelect("character_items", "char_id");
        ArrayList<CItem> items = new ArrayList<>();
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, objId);
            HashMap<Integer, CItem> bossKeys = null;
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    CItem item = CCachedItem.LoadUnpublished(rs);
                    if (item == null) continue;
                    if (item.getItemId() == 80500) {
                        if (bossKeys == null) bossKeys = new HashMap<>();
                        bossKeys.put(item.getId(), item);
                    }
                    items.add(item);
                }
            }
            CItemFactory.InitInventory(items);
            if (bossKeys != null) KeyTable.loadInventoryKeys(con, objId, bossKeys);
        } catch (SQLException e) {
            _log.log(Level.SEVERE, "loadItems error for char_id: " + objId, e);
            throw e;
        }
        return items;
    }
}
