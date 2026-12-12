package l1j.server.server.model.network.core.cs.packet;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathDB;
import l1j.server.server.model.character.slot.SwapSlotItems;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.inventory.warehouse.WarehouseManager;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.storage.cached.CAccount;
import l1j.server.server.storage.cached.CUser;
import l1j.server.server.storage.cached.CUser.CharacterSnapshot;
import l1j.server.server.storage.cached.CWareHouse;
import l1j.server.server.storage.cached.CTransaction;

public final class CDB {
    private static final int CHARACTER_IDENTITY_LANE = CacheD.accountOrderKey("$character-create");

    private CDB() {}

    // The existing transaction writes through CacheD. Its callback is invoked
    // after durable commit and inventory replay on the original CIO owner.
    public static void RequestUseItem(User pc, CInventoryTransaction tx,
            Runnable afterCommitted) {
        // Effects can unequip gear, start a new receipt or save character
        // progression. Run them on the validated CIO owner only AFTER both the
        // inventory reservation and CacheD's owner-apply barrier are retired.
        tx.commitAfterInventoryRelease(() -> CUserPacketHandler.OnReplyUseItemPacket(pc, afterCommitted));
    }

    /** True means the snapshot was accepted, unchanged or skipped during stat reset. */
    public static boolean SendSaveCharacterInfo(User pc) {
        pc.lockUserState();
        try {
            if (pc.rst != null && pc.getReturnStat() != 0) return true;
            return CacheD.getInstance().saveCharacter(new CharacterSnapshot(pc));
        } finally {
            pc.unlockUserState();
        }
    }

    public static User RequestLoadCharacter(String name, LoginVitals vitals) throws SQLException {
        final User pc = CUserDb.getInstance().GetUser(name, vitals);
        if (pc == null) return null;
        final CMap map = CWorldMap.getInstance().getMap(pc.getMapId());
        if (map == null || !map.isInMap(pc.getX(), pc.getY())) {
            pc.setX(33087);
            pc.setY(33396);
            pc.setMap((short) 4);
        }
        return pc;
    }

    public static ArrayList<CItem> RequestLoadItems(int characterId) throws Exception {
        return CWareHouse.LoadItems(characterId);
    }

    public static ArrayList<CItem> RequestLoadItemSnapshot(int characterId) throws Exception {
        return CWareHouse.loadItemSnapshot(characterId);
    }

    public static boolean SaveCharacterSlotInfo(User pc) {
        return pc.SaveInventorySlotIndex();
    }

    public static boolean RequestSaveInventorySlotIndex(User pc, SwapSlotItems slots, int mask) {
        final int id = pc.getId();
        return CacheD.getInstance().submitSessionDbJobRetryOrdered(id, pc.getCacheDSessionEpoch(), () -> {
            final int firstCount = (mask & 1) == 0 ? 0 : slots.getSlotRaw(0).size();
            final int[] ids = slots.MakeSlotIndexPacket(mask);
            return () -> {
                try {
                    CUser.SaveSlots(id, ids, firstCount, mask);
                } catch (SQLException failure) {
                    throw new IllegalStateException("Character slot save failed: " + id, failure);
                }
            };
        });
    }

    public static void RestoreCharacterSlots(User pc, int[] slots) {
        if (pc != null) pc.RestoreCharacterSlots(slots);
    }

    static void RequestCreateCharacter(User pc, CTransaction.Mutation initialState,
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

    public static boolean RequestDeleteExpiredCharacter(String accountName, CAccount.CharacterInfo candidate)
            throws Exception {
        return CUserDb.getInstance().DeleteExpiredChar(accountName, candidate);
    }

    public static boolean RequestRenameCharacter(User pc, String newName,
            Runnable committed, Runnable failed) {
        final CUserKillDeathDB killDeath = CUserKillDeathDB.getLoadedInstance();
        if (killDeath == null) return reserveCharacterRename(pc, newName, committed, failed, null);
        synchronized (killDeath) {
            return reserveCharacterRename(pc, newName, committed, failed, killDeath);
        }
    }

    private static boolean reserveCharacterRename(User pc, String newName,
            Runnable committed, Runnable failed, CUserKillDeathDB killDeath) {
        final String oldName = pc.getName();
        final String account = pc.getAccountName();
        final int id = pc.getId();
        final int accountLane = CacheD.accountOrderKey(account);
        final CUserDb users = CUserDb.getInstance();
        boolean killDeathFenced = false;
        boolean submitted = false;
        try (var tx = CInventoryTransaction.beginOrderedResource(pc, CHARACTER_IDENTITY_LANE,
                renameOrderKeys(id, accountLane))) {
            if (!tx.debit(408991, 1)) return false;
            if (killDeath != null) {
                if (!killDeath.beginRename(id)) return false;
                killDeathFenced = true;
                tx.onConfirmedRollback(() -> killDeath.finishRename(id, null));
            }
            tx.requireTables("characters", "character_items", "kda", "character_buddys");
            tx.sql(con -> users.RenameCharacter(con, id, oldName, newName));
            tx.onDurableCommit(() -> {
                users.publishIdentity(id, newName, account);
                final var clan = pc.getClan();
                if (clan != null) clan.renameRosterMember(id, oldName, newName);
                if (killDeath != null) killDeath.finishRename(id, newName);
            });
            tx.onFailure(failed);
            tx.commitAfterInventoryRelease(committed);
            submitted = true;
            return true;
        } finally {
            if (killDeathFenced && !submitted) killDeath.finishRename(id, null);
        }
    }

    private static int[] renameOrderKeys(int id, int accountLane) {
        final int killDeathLane = CUserKillDeathDB.orderKey();
        final boolean accountIncluded = accountLane == id || accountLane == CHARACTER_IDENTITY_LANE;
        final boolean killDeathIncluded = killDeathLane == id || killDeathLane == CHARACTER_IDENTITY_LANE;
        if (accountIncluded) {
            return killDeathIncluded ? new int[0] : new int[] {killDeathLane};
        }
        if (killDeathIncluded || killDeathLane == accountLane) {
            return new int[] {accountLane};
        }
        return new int[] {Math.min(killDeathLane, accountLane), Math.max(killDeathLane, accountLane)};
    }

    public static List<CItem> RestoreInventory(User pc, List<CItem> loadedItems) {
        if (loadedItems == null) {
            throw new IllegalStateException("Missing character inventory snapshot: " + pc.getName());
        }
        final ArrayList<CItem> loadedEquipment = new ArrayList<>(16);
        long warehouseLease = 0L;
        try {
            warehouseLease = pc.beginWarehouseCacheLease();
            pc.getInventory().loadItems(loadedItems, loadedEquipment);
            WarehouseManager manager = WarehouseManager.getInstance();
            manager.bindPrivateWarehouse(pc.getAccountName(), warehouseLease).prepareLazySession(warehouseLease);
            manager.bindElfWarehouse(pc.getAccountName(), warehouseLease).prepareLazySession(warehouseLease);
            manager.bindSupplementaryService(pc.getAccountName(), warehouseLease).prepareLazySession(warehouseLease);
            manager.bindSpecialWarehouse(pc.getName(), warehouseLease).prepareLazySession(warehouseLease);
            return loadedEquipment;
        } finally {
            if (warehouseLease != 0L && pc.isLogoutStarted())
                WarehouseManager.getInstance().releaseSessionWarehouses(
                        pc.getAccountName(), pc.getName(), warehouseLease);
        }
    }

    /** Detached login state; some saved health or mana may require equipped items or active buffs. */
    public static final class LoginVitals {
        private int savedHp, savedMp, initialHp, initialMp;

        public void capture(int hp, int mp, User pc) {
            savedHp = hp;
            savedMp = mp;
            initialHp = pc.getCurrentHp();
            initialMp = pc.getCurrentMp();
        }

        public void restore(User pc) {
            int hp = Math.max(0, Math.min(savedHp, pc.getMaxHp()) - initialHp);
            int mp = Math.max(0, Math.min(savedMp, pc.getMaxMp()) - initialMp);
            savedHp = savedMp = 0;
            pc.restoreLoginVitalOverflow(hp, mp);
        }
    }
}
