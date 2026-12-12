package l1j.server.server.model.monsterbook;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.monsterbook.UserMonsterBook.MonsterBookUpdate;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info.DeckT;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.eMonsterBookV2DeckState;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CTransaction;

public class UserMonsterBookDB {
    private static final String LOCK_SNAPSHOT =
            "SELECT character_data FROM mbook_characterinfo WHERE character_id=? FOR UPDATE";
    private static final String UPDATE_SNAPSHOT =
            "UPDATE mbook_characterinfo SET character_data=? WHERE character_id=?";
    private static final String INSERT_SNAPSHOT =
            "INSERT INTO mbook_characterinfo (character_id, character_data) VALUES (?, ?) "
                    + "ON DUPLICATE KEY UPDATE character_id=character_id";

    private static final int RESETTING = -1;
    private static final AtomicInteger activePersistence = new AtomicInteger();
    private static volatile int generation;
    private static volatile boolean resetOutcomeUnknown;

    static int generation() { return generation; }

    static boolean beginPersistence(int expectedGeneration) {
        for (;;) {
            int active = activePersistence.get();
            if (active == RESETTING || expectedGeneration != generation) return false;
            if (activePersistence.compareAndSet(active, active + 1)) {
                // A complete reset may have passed through zero before the CAS.
                if (expectedGeneration == generation) return true;
                endPersistence();
                return false;
            }
        }
    }

    static void endPersistence() { activePersistence.decrementAndGet(); }

    static boolean resetFenced() { return activePersistence.get() == RESETTING; }

    private static void checkReadableGeneration(int expected) {
        if (expected != generation || activePersistence.get() == RESETTING)
            throw new IllegalStateException("Monster book system reset is in progress");
    }

    public static void in(L1PcInstance pc){
        LoadMonsterBook(pc)
        .realloc_decks(pc)
        .send_bqs_batch(pc)
        .send_decks_noti(pc);

    }
    
    public static UserMonsterBook readSnapshot(int characterId) {
        final int previousGeneration = generation;
        checkReadableGeneration(previousGeneration);
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "select character_data from mbook_characterinfo where character_id=?")) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    UserMonsterBook book = UserMonsterBook.newInstance(rs);
                    if (!book.has_object_id() || book.get_object_id() != characterId)
                        throw new SQLException("Invalid saved Monster Book owner: " + characterId);
                    checkReadableGeneration(previousGeneration);
                    return book;
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("BQS DB read failed: " + characterId, e);
        }
        UserMonsterBook data = UserMonsterBook.newInstance();
        data.set_object_id(characterId);
        checkReadableGeneration(previousGeneration);
        return data;
    }

    public static void applySnapshot(L1PcInstance pc, UserMonsterBook data) {
        if (data == null) return;
        if (!beginPersistence(data.persistenceGeneration()))
            throw new IllegalStateException("Monster book login crossed a system reset");
        try {
            synchronized (data) {
                pc.SetMonsterBook(data);
                data.send_bqs_batch(pc, false).send_decks_noti(pc);
            }
        } finally {
            endPersistence();
        }
    }

    public static void out(L1PcInstance pc){
        UserMonsterBook bqs = pc.GetMonsterBook();
        if(bqs == null)
            return;
        
        updateMonsterBook(bqs, true, pc.getCacheDSessionEpoch());
        pc.SetMonsterBook(null);
    }
    
    public static UserMonsterBook LoadMonsterBook(L1PcInstance pc){
        try {
            UserMonsterBook data = readSnapshot(pc.getId());
            if (!beginPersistence(data.persistenceGeneration()))
                throw new IllegalStateException("Monster book login crossed a system reset");
            try {
                pc.SetMonsterBook(data);
            } finally {
                endPersistence();
            }
        } catch (RuntimeException failure) {
            DatabaseFactory.logOperationFailure(UserMonsterBookDB.class, "LoadMonsterBook", failure);
        }
        return pc.GetMonsterBook();
    }

    public static void UpdateMonsterBookToDB(UserMonsterBook bqs, boolean isDisposeBqs) {
        updateMonsterBook(bqs, isDisposeBqs, 0L);
    }

    private static void updateMonsterBook(UserMonsterBook bqs, boolean dispose, long logoutEpoch) {
        if (bqs == null) return;
        try {
            synchronized (bqs) {
                if (!bqs.has_object_id()) return;
                if (resetOutcomeUnknown)
                    throw new RejectedExecutionException("Monster book reset outcome must be reconciled");
                final int snapshotGeneration = bqs.persistenceGeneration();
                if (snapshotGeneration != generation) {
                    if (dispose) bqs.dispose();
                    return;
                }
                if (bqs.HasPendingReward()) {
                    bqs.MarkSnapshotRequired();
                    if (dispose) throw new IllegalStateException("Monster book reward is pending");
                    return;
                }
                if (bqs.NeedsPersistence()) {
                    final int characterId = bqs.get_object_id();
                    final MonsterBookUpdate update = bqs._PrepareUpdateMonsterBookDB(dispose);
                    // Capture and admission are ordered under the book monitor.
                    // CacheD keeps the immutable snapshot on the owner's FIFO across SQL failures.
                    final CacheD cache = CacheD.getInstance();
                    final Runnable save = () -> saveCurrentSnapshot(characterId, update, snapshotGeneration);
                    if (logoutEpoch != 0L) {
                        if (!cache.submitLogoutDbJobRetryOrdered(characterId, logoutEpoch, save))
                            throw new RejectedExecutionException("Monster book final save owner is no longer current");
                    } else {
                        cache.submitDbJobRetryOrdered(characterId, save);
                    }
                }
                bqs.MarkSnapshotAdmitted();
                if (dispose) bqs.dispose();
            }
        } catch (Exception e) {
            throw new IllegalStateException("BQS snapshot/save failed", e);
        }
    }

    public static void stageOrdinaryReward(L1InventoryTransaction tx, UserMonsterBook book,
            int characterId, int criteriaId, int achievementId, int level) {
        // Detached bytes, not live card/deck references, cross the CIO/DB boundary.
        // Do not enqueue a separate snapshot before reserving the receipt.
        final byte[] preimage = book.save();
        tx.requireTables("mbook_characterinfo");
        tx.sql(con -> ApplyOrdinaryReward(con, characterId, criteriaId, achievementId, level, preimage));
    }

    static void ApplyOrdinaryReward(Connection con, int characterId,
            int criteriaId, int achievementId, int level, byte[] preimage) throws SQLException {
        if (characterId <= 0 || criteriaId <= 0 || !TrophyTable.hasLevel(level)
                || achievementId != MonsterBookManager.criteriaIdToAchievementId(criteriaId, level + 1))
            throw new SQLException("Invalid ordinary Monster Book claim");
        final UserMonsterBook incoming = UserMonsterBook.load(preimage);
        final UserCard progress = incoming.get_progress(criteriaId);
        final var achievement = incoming.get_achievement(achievementId);
        if (!incoming.has_object_id() || incoming.get_object_id() != characterId
                || progress == null || !progress.has_progress()
                || progress.get_current_ahcievement_level() != level
                || achievement == null || achievement.get_get_reward())
            throw new SQLException("Invalid live Monster Book claim preimage: " + achievementId);

        if (level == 0) {
            // Establish a missing first-claim row inside this very transaction.
            // An existing row is never overwritten by this INSERT. Establish the
            // primary key before locking it, as in ordinary snapshot persistence.
            try (PreparedStatement ps = con.prepareStatement(INSERT_SNAPSHOT)) {
                ps.setInt(1, characterId);
                ps.setBytes(2, preimage);
                ps.executeUpdate();
            }
        }
        final UserMonsterBook saved = lockSnapshot(con, characterId);
        if (saved == null || !saved.has_object_id() || saved.get_object_id() != characterId)
            throw new SQLException("Monster Book claim owner changed: " + characterId);
        final UserCard prior = saved.get_progress(criteriaId);
        final var priorAchievement = saved.get_achievement(achievementId);
        // A missing/older quantity or completion bit can be supplied by the
        // authoritative reserved User, but a durable stage cannot be rewound.
        // Higher stages require the preceding reward to have committed already.
        if ((prior == null ? level != 0
                : !prior.has_progress() || prior.get_current_ahcievement_level() != level
                    || prior.getCurrentQuantity() > progress.getCurrentQuantity())
                || (priorAchievement != null && priorAchievement.get_get_reward()))
            throw new SQLException("Monster Book achievement is not claimable: " + achievementId);

        // Merge only this card and its completion. Do not replace unrelated
        // ordinary cards or a newer/rewarded weekly deck from the durable blob.
        progress.increase_current_achievement_level();
        saved.add_progresses(progress);
        if (priorAchievement == null) {
            achievement.set_get_reward(true);
            saved.add_achievements(achievement);
        } else {
            priorAchievement.set_get_reward(true);
        }
        if (updateSnapshot(con, characterId, saved.save()) != 1)
            throw new SQLException("Monster Book claim was not persisted: " + characterId);
    }

    public static void stageWeeklyReward(L1InventoryTransaction tx, int characterId, long version, int deckIndex) {
        if (characterId <= 0 || version <= 0 || deckIndex < 0)
            throw new IllegalArgumentException("Invalid weekly Monster Book claim");
        tx.requireTables("mbook_characterinfo");
        tx.sql(con -> {
            final UserMonsterBook saved = lockSnapshot(con, characterId);
            if (saved == null || saved.get_object_id() != characterId || saved.get_decks_version() != version)
                throw new SQLException("Weekly Monster Book snapshot changed: " + characterId);
            final DeckT deck = saved.get_deck(deckIndex);
            if (deck == null || deck.get_state() != eMonsterBookV2DeckState.DS_COMPLETED)
                throw new SQLException("Weekly Monster Book deck is not claimable: " + characterId);
            deck.set_state(eMonsterBookV2DeckState.DS_REWARDED);
            if (updateSnapshot(con, characterId, saved.save()) != 1)
                throw new SQLException("Weekly Monster Book claim was not persisted: " + characterId);
        });
    }

    private static UserMonsterBook lockSnapshot(Connection con, int characterId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(LOCK_SNAPSHOT)) {
            ps.setInt(1, characterId);
            try (ResultSet rows = ps.executeQuery()) {
                return rows.next() ? UserMonsterBook.load(rows.getBytes(1)) : null;
            }
        }
    }

    private static int updateSnapshot(Connection con, int characterId, byte[] bytes) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(UPDATE_SNAPSHOT)) {
            ps.setBytes(1, bytes);
            ps.setInt(2, characterId);
            return ps.executeUpdate();
        }
    }

    private static void saveCurrentSnapshot(int characterId, MonsterBookUpdate update, int snapshotGeneration) {
        if (!beginPersistence(snapshotGeneration)) {
            if (snapshotGeneration != generation) return;
            // If the wipe rolls back, CacheD retries this exact image.
            throw new RejectedExecutionException("Monster book system reset is in progress");
        }
        try {
            saveSnapshot(characterId, update);
        } finally {
            endPersistence();
        }
    }

    private static void saveSnapshot(int characterId, MonsterBookUpdate update) {
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            con.setAutoCommit(false);
            try {
                final byte[] bytes = update.body();
                final UserMonsterBook incoming = UserMonsterBook.load(bytes);
                if (!incoming.has_object_id() || incoming.get_object_id() != characterId)
                    throw new SQLException("Invalid Monster Book snapshot owner: " + characterId);
                if (update.changesOnly()) RequestUpdateUserMonsterBook(con, characterId, incoming);
                else saveFullSnapshot(con, characterId, incoming, bytes);
                con.commit();
            } catch (SQLException | RuntimeException failure) {
                try {
                    con.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException | RuntimeException failure) {
            throw new IllegalStateException("BQS DB save failed: " + characterId, failure);
        }
    }

    // Card batches must never be inserted as full books. The owner lane has
    // already admitted the full base, including any pending weekly rollover.
    static void RequestUpdateUserMonsterBook(Connection con, int characterId, UserMonsterBook changes)
            throws SQLException {
        if (!changes.has_object_id() || changes.get_object_id() != characterId || changes.has_decks())
            throw new SQLException("Invalid Monster Book change batch: " + characterId);
        final UserMonsterBook saved = lockSnapshot(con, characterId);
        if (saved == null || !saved.has_object_id() || saved.get_object_id() != characterId)
            throw new SQLException("Monster Book change base missing: " + characterId);
        if (changes.get_decks_version() < saved.get_decks_version()) return;
        if (changes.get_decks_version() != saved.get_decks_version())
            throw new SQLException("Missing Monster Book weekly generation: " + characterId);
        if (saved.MergeChangedCards(changes)) updateSnapshot(con, characterId, saved.save());
    }

    private static void saveFullSnapshot(Connection con, int characterId, UserMonsterBook incoming, byte[] bytes)
            throws SQLException {
        // Establish the key first. Locking a missing row before
        // INSERT could deadlock other first-time character saves.
        try (PreparedStatement ps = con.prepareStatement(INSERT_SNAPSHOT)) {
            ps.setInt(1, characterId);
            ps.setBytes(2, bytes);
            ps.executeUpdate();
        }
        final UserMonsterBook saved = lockSnapshot(con, characterId);
        if (saved == null || (saved.has_object_id() && saved.get_object_id() != characterId))
            throw new SQLException("Monster Book snapshot owner changed: " + characterId);
        final long storedVersion = saved.get_decks_version();
        final long incomingVersion = incoming.get_decks_version();
        if (incomingVersion >= storedVersion) {
            if (incomingVersion == storedVersion && preserveWeeklyClaims(saved, incoming))
                bytes = incoming.save();
            updateSnapshot(con, characterId, bytes);
        }
    }

    private static boolean preserveWeeklyClaims(UserMonsterBook saved, UserMonsterBook incoming) throws SQLException {
        if (!saved.has_decks()) return false;
        boolean changed = false;
        for (int index = 0; index < saved.get_decks().size(); index++) {
            final DeckT rewarded = saved.get_deck(index);
            if (rewarded == null || rewarded.get_state() != eMonsterBookV2DeckState.DS_REWARDED) continue;
            final DeckT deck = incoming.get_deck(index);
            if (deck == null) throw new SQLException("Monster Book snapshot loses a rewarded deck: " + index);
            if (deck.get_state() != eMonsterBookV2DeckState.DS_REWARDED) {
                deck.set_state(eMonsterBookV2DeckState.DS_REWARDED);
                changed = true;
            }
        }
        return changed;
    }

    public static void deleteCharactersBps(Collection<L1PcInstance> players) {
        if (!activePersistence.compareAndSet(0, RESETTING))
            throw new IllegalStateException("Monster book saves or rewards are pending; retry reset after settlement");
        boolean uncertain = false;
        try {
            for (L1PcInstance pc : players) {
                UserMonsterBook book = pc == null ? null : pc.GetMonsterBook();
                if (book != null && book.HasPendingReward())
                    throw new IllegalStateException("Monster book reward is pending; retry reset after settlement");
            }
            // No running write or receipt can cross the delete. The ordered
            // workers retire queued images from the old generation on success.
            CTransaction.persistEconomy(GameRandom.receiptId(), 0, 0, new CTransaction.Mutation[] {con -> {
                CTransaction.requireTransactionalTables(con, "mbook_characterinfo");
                try (var statement = con.prepareStatement("DELETE FROM mbook_characterinfo")) {
                    statement.executeUpdate();
                }
            }});
            ++generation;
            for (L1PcInstance pc : players) {
                UserMonsterBook book = pc == null ? null : pc.GetMonsterBook();
                if (book == null) continue;
                synchronized (book) {
                    if (pc.GetMonsterBook() == book && book.persistenceGeneration() != generation) {
                        book.dispose();
                        pc.SetMonsterBook(null);
                    }
                }
            }
        } catch (CTransaction.OutcomeUnknownException failure) {
            uncertain = true;
            resetOutcomeUnknown = true;
            throw new IllegalStateException("Monster book system reset outcome unknown", failure);
        } catch (SQLException failure) {
            throw new IllegalStateException("Monster book system reset failed", failure);
        } finally {
            // A failed acknowledgement may hide a committed DELETE. Do not
            // let old images, rewards or logins proceed before reconciliation.
            if (!uncertain) activePersistence.set(0);
        }
    }
}
