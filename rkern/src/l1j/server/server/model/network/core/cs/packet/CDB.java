package l1j.server.server.model.network.core.cs.packet;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.inventory.warehouse.WarehouseManager;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.storage.cached.CUser;
import l1j.server.server.storage.cached.CUser.CharacterSnapshot;
import l1j.server.server.storage.cached.CWareHouse;
import l1j.server.server.storage.cached.CTransaction;

public final class CDB {
    private static final int CHARACTER_IDENTITY_LANE = CacheD.accountOrderKey("$character-create");

    private CDB() {}

    // The existing transaction writes through CacheD. Its callback is invoked
    // after durable commit and inventory replay on the original CIO owner.
    public static void RequestUseItem(L1PcInstance pc, L1InventoryTransaction tx,
            Runnable afterCommitted) {
        // Effects can unequip gear, start a new receipt or save character
        // progression. Run them on the validated CIO owner only AFTER both the
        // inventory reservation and CacheD's owner-apply barrier are retired.
        tx.commitAfterInventoryRelease(() -> User.OnReplyUseItemPacket(pc, afterCommitted));
    }

    /** True means the snapshot was accepted, unchanged or skipped during stat reset. */
    public static boolean SendSaveCharacterInfo(L1PcInstance pc) {
        pc.lockUserState();
        try {
            if (pc.rst != null && pc.getReturnStat() != 0) return true;
            return CacheD.getInstance().saveCharacter(new CharacterSnapshot(pc));
        } finally {
            pc.unlockUserState();
        }
    }

    public static L1PcInstance RequestLoadCharacter(String name, LoginVitals vitals) throws SQLException {
        final L1PcInstance pc = CUserDb.getInstance().GetUser(name, vitals);
        if (pc == null) return null;
        final L1Map map = L1WorldMap.getInstance().getMap(pc.getMapId());
        if (map == null || !map.isInMap(pc.getX(), pc.getY())) {
            pc.setX(33087);
            pc.setY(33396);
            pc.setMap((short) 4);
        }
        return pc;
    }

    public static ArrayList<L1ItemInstance> RequestLoadItems(int characterId) throws Exception {
        return CWareHouse.LoadItems(characterId);
    }

    /** Reserves this session's lane before capturing the two existing slot ID lists. */
    public static boolean SaveCharacterSlotInfo(L1PcInstance pc) {
        final int id = pc.getId();
        return CacheD.getInstance().submitSessionDbJobRetryOrdered(id, pc.getCacheDSessionEpoch(), () -> {
            final List<Integer> first = pc.getSlotItems(0);
            final List<Integer> second = pc.getSlotItems(1);
            final int firstCount = first.size();
            final int[] ids = new int[firstCount + second.size()];
            int index = 0;
            for (int item : first) ids[index++] = item;
            for (int item : second) ids[index++] = item;
            return () -> {
                try {
                    CUser.SaveSlots(id, ids, firstCount);
                } catch (SQLException failure) {
                    throw new IllegalStateException("Character slot save failed: " + id, failure);
                }
            };
        });
    }

    public static void RestoreCharacterSlots(L1PcInstance pc, int[] slots) {
        if (pc == null || slots == null) return;
        for (int i = 0; i + 1 < slots.length; i += 2) {
            pc.addSlotItem(slots[i], slots[i + 1], false);
        }
    }

    static void RequestCreateCharacter(L1PcInstance pc, CTransaction.Mutation initialState,
            Consumer<Throwable> failed, Consumer<CacheD.WarehouseMove> committed) {
        final int accountLane = CacheD.accountOrderKey(pc.getAccountName());
        try (var move = CacheD.beginEconomyMove(accountLane, CHARACTER_IDENTITY_LANE)) {
            move.onError(failed);
            move.stageWarehouseSql(con -> {
                CTransaction.requireTransactionalTables(con, "accounts", "characters",
                        "character_items", "character_skills", "character_teleport");
                CUserDb.getInstance().CreateUser(con, pc);
                initialState.apply(con);
            });
            move.commit(() -> committed.accept(move));
        }
    }

    public static void RequestDeleteCharacter(String accountName, String name) throws Exception {
        CUserDb.getInstance().DeleteChar(accountName, name);
    }

    public static boolean RequestRenameCharacter(L1PcInstance pc, String newName,
            Runnable committed, Runnable failed) {
        final String oldName = pc.getName();
        final String account = pc.getAccountName();
        final int id = pc.getId();
        final int accountLane = CacheD.accountOrderKey(account);
        final CUserDb users = CUserDb.getInstance();
        try (var tx = L1InventoryTransaction.beginOrderedResource(pc, CHARACTER_IDENTITY_LANE,
                accountLane == CHARACTER_IDENTITY_LANE ? new int[0] : new int[] {accountLane})) {
            if (!tx.debit(408991, 1)) return false;
            tx.requireTables("characters", "character_items", "tb_kda");
            tx.sql(con -> users.RenameCharacter(con, id, oldName, newName));
            tx.onDurableCommit(() -> users.publishIdentity(id, newName, account));
            tx.onFailure(failed);
            tx.commitAfterInventoryRelease(committed);
            return true;
        }
    }

    public static List<L1ItemInstance> RestoreInventory(L1PcInstance pc, List<L1ItemInstance> loadedItems,
                                  List<List<L1ItemInstance>> warehouseItems) {
        if (loadedItems == null) {
            throw new IllegalStateException("Missing character inventory snapshot: " + pc.getName());
        }
        final ArrayList<L1ItemInstance> loadedEquipment = new ArrayList<>(16);
        if (warehouseItems == null || warehouseItems.size() != 5) {
            throw new IllegalStateException("Missing warehouse snapshots: " + pc.getName());
        }
        long warehouseLease = 0L;
        try {
            for (List<L1ItemInstance> items : warehouseItems) {
                if (items == null) throw new IllegalStateException("Incomplete warehouse snapshots: " + pc.getName());
            }
            warehouseLease = pc.beginWarehouseCacheLease();
            pc.getInventory().loadItems(loadedItems, loadedEquipment);
            WarehouseManager manager = WarehouseManager.getInstance();
            manager.bindPrivateWarehouse(pc.getAccountName(), warehouseLease).installLoadedSnapshot(warehouseItems.get(0));
            manager.bindElfWarehouse(pc.getAccountName(), warehouseLease).installLoadedSnapshot(warehouseItems.get(1));
            pc.getDwarfForPackageInventory().installLoadedSnapshot(warehouseItems.get(2));
            manager.bindSupplementaryService(pc.getAccountName(), warehouseLease).installLoadedSnapshot(warehouseItems.get(3));
            manager.bindSpecialWarehouse(pc.getName(), warehouseLease).installLoadedSnapshot(warehouseItems.get(4));
            return loadedEquipment;
        } catch (SQLException e) {
            throw new IllegalStateException("Warehouse restore failed: " + pc.getName(), e);
        } finally {
            if (warehouseLease != 0L && pc.isLogoutStarted())
                WarehouseManager.getInstance().releaseSessionWarehouses(
                        pc.getAccountName(), pc.getName(), warehouseLease);
        }
    }

    /** Detached login state; some saved health or mana may require equipped items or active buffs. */
    public static final class LoginVitals {
        private int savedHp, savedMp, initialHp, initialMp;

        public void capture(int hp, int mp, L1PcInstance pc) {
            savedHp = hp;
            savedMp = mp;
            initialHp = pc.getCurrentHp();
            initialMp = pc.getCurrentMp();
        }

        public void restore(L1PcInstance pc) {
            int hp = Math.max(0, Math.min(savedHp, pc.getMaxHp()) - initialHp);
            int mp = Math.max(0, Math.min(savedMp, pc.getMaxMp()) - initialMp);
            savedHp = savedMp = 0;
            pc.restoreLoginVitalOverflow(hp, mp);
        }
    }
}
