package l1j.server.server.model.quest;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

public class CQuestSystem {

	public static final int QUEST_LEVEL15 = 1;
	public static final int QUEST_LEVEL30 = 2;
	public static final int QUEST_LEVEL45 = 3;
	public static final int QUEST_LEVEL50 = 4;
	public static final int QUEST_LEVEL5 = 5;
	public static final int QUEST_수련자물품 = 6;
	public static final int QUEST_LEVEL55 = 7;

	public static final int QUEST_FIRSTQUEST = 40; // ## A70 말하는 두루마리 퀘스트 추가

	public static final int QUEST_LYRA = 10;
	public static final int QUEST_OILSKINMANT = 11;

	public static final int QUEST_DOROMOND = 20;
	public static final int QUEST_RUBA = 21;
	public static final int QUEST_AREX = 22;

	public static final int QUEST_LUKEIN1 = 23;
	public static final int QUEST_TBOX1 = 24;
	public static final int QUEST_TBOX2 = 25;
	public static final int QUEST_TBOX3 = 26;
	public static final int QUEST_SIMIZZ = 27;
	public static final int QUEST_DOIL = 28;
	public static final int QUEST_RUDIAN = 29;
	public static final int QUEST_RESTA = 30;
	public static final int QUEST_CADMUS = 31;
	public static final int QUEST_KAMYLA = 32;
	public static final int QUEST_CRYSTAL = 33;
	public static final int QUEST_LIZARD = 34;
	public static final int QUEST_KEPLISHA = 35;
	public static final int QUEST_DESIRE = 36;
	public static final int QUEST_SHADOWS = 37;
	public static final int QUEST_ROI = 38;
	public static final int QUEST_MOONBOW = 39;
	public static final int QUEST_ICEQUEENRING = 41;
	public static final int QUEST_END = 255;

	// 스냅퍼 방지/귀걸이
	public static final int QUEST_SLOT76 = 60;
	public static final int QUEST_SLOT81 = 61;
	public static final int QUEST_SLOT59 = 62;
	public static final int QUEST_SAI_RUNE70 = 63;
	public static final int QUEST_SLOT_SHOULD = 64;	// 견갑
	public static final int QUEST_SLOT_BADGE = 65;	// 휘장
	public static final int QUEST_HAMO = 80;

    private static final char[] EMPTY_QUESTS = new char[0];
    private final User _owner;
    // Sorted player progress only. One unsigned char per standard (ID, step)
    // pair, or long[] for full signed int pairs. Keep one backing array and
    // promote the entire index on the first wider write. null = not loaded.
    private Object questRows;
    private int questCount;

    public CQuestSystem(User owner) {
        _owner = owner;
    }

    public final User get_owner() {
        return _owner;
    }

    public static int[] readSnapshot(int characterId) {
        int[] pairs = new int[16];
        int count = 0;
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT quest_id, quest_step FROM character_quests WHERE char_id=?")) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (count == pairs.length) {
                        int[] bigger = new int[pairs.length << 1];
                        System.arraycopy(pairs, 0, bigger, 0, count);
                        pairs = bigger;
                    }
                    final int questId = rs.getInt(1);
                    if (rs.wasNull())
                        throw new SQLException("NULL quest ID in login snapshot: " + characterId);
                    final int step = rs.getInt(2);
                    if (rs.wasNull())
                        throw new SQLException("NULL quest step in login snapshot: "
                                + characterId + "/" + questId);
                    pairs[count++] = questId;
                    pairs[count++] = step;
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Quest DB read failed: " + characterId, e);
        }
        if (count == pairs.length) return pairs;
        int[] result = new int[count];
        System.arraycopy(pairs, 0, result, 0, count);
        return result;
    }

    public final synchronized void applySnapshot(int[] pairs) {
        if (pairs == null || (pairs.length & 1) != 0)
            throw new IllegalArgumentException("Invalid quest snapshot");
        final int count = pairs.length >>> 1;
        // Login can contain custom quest IDs and signed states. Pick the
        // representation before allocating, so wide snapshots need one array too.
        boolean compact = true;
        for (int i = 0; i < pairs.length; i += 2) {
            if (!fitsSmall(pairs[i], pairs[i + 1])) {
                compact = false;
                break;
            }
        }
        final Object loaded = count == 0 ? EMPTY_QUESTS : compact ? new char[count] : new long[count];
        for (int i = 0; i < count; i++) {
            final int questId = pairs[i << 1];
            if (questId <= 0)
                throw new IllegalArgumentException("Invalid quest ID: " + questId);
            final int step = pairs[(i << 1) + 1];
            putRow(loaded, i, questId, step);
        }
        if (loaded instanceof char[] small) Arrays.sort(small);
        else Arrays.sort((long[]) loaded);
        for (int i = 1; i < count; i++) {
            final int id = idAt(loaded, i);
            if (idAt(loaded, i - 1) == id)
                throw new IllegalArgumentException("Duplicate quest ID: " + id);
        }
        // Publish only after every row has been validated.
        questRows = loaded;
        questCount = count;
    }

    private static boolean fitsSmall(int questId, int step) {
        return ((questId | step) & ~0xff) == 0;
    }

    private static int idAt(Object rows, int i) {
        return rows instanceof char[] small ? small[i] >>> 8 : (int) (((long[]) rows)[i] >>> 32);
    }

    private static void putRow(Object rows, int i, int questId, int step) {
        if (rows instanceof char[] small) small[i] = (char) ((questId << 8) | step);
        else ((long[]) rows)[i] = ((long) questId << 32) | (step & 0xffffffffL);
    }

    private static long[] widen(char[] small, int count, int capacity) {
        long[] wide = new long[capacity];
        for (int i = 0; i < count; i++)
            putRow(wide, i, small[i] >>> 8, small[i] & 0xff);
        return wide;
    }

    private int FindQuest(int questId) {
        int lo = 0, hi = questCount - 1;
        while (lo <= hi) {
            final int mid = (lo + hi) >>> 1;
            final int id = idAt(questRows, mid);
            if (id < questId) lo = mid + 1;
            else if (id > questId) hi = mid - 1;
            else return mid;
        }
        return ~lo;
    }

    // Cache-only mutation; callers publish after the existing durable write.
    private void SetSelectedQuest(int questId, int step) {
        final int index = FindQuest(questId);
        final int capacity = Math.max(4, questCount + (questCount >>> 1) + 1);
        if (questRows instanceof char[] small) {
            if (!fitsSmall(questId, step))
                questRows = widen(small, questCount, index < 0 ? capacity : questCount);
            else if (index < 0 && questCount == small.length)
                questRows = Arrays.copyOf(small, capacity);
        } else if (index < 0 && questCount == ((long[]) questRows).length) {
            questRows = Arrays.copyOf((long[]) questRows, capacity);
        }
        if (index >= 0) {
            putRow(questRows, index, questId, step);
            return;
        }
        final int at = ~index;
        System.arraycopy(questRows, at, questRows, at + 1, questCount - at);
        putRow(questRows, at, questId, step);
        questCount++;
    }

    private int loadedStep(int questId) {
        final int index = FindQuest(questId);
        if (index < 0) return 0;
        return questRows instanceof char[] small ? small[index] & 0xff : (int) ((long[]) questRows)[index];
    }

    public final synchronized int get_step(int quest_id) {
        if (questRows == null) applySnapshot(readSnapshot(_owner.getId()));
        return loadedStep(quest_id);
    }

    /** Shared SQL staging for quest-only and quest/item receipts. No I/O on the CIO owner. */
    public static void StageQuestStep(CInventoryTransaction tx, int characterId,
            int questId, int expectedStep, int nextStep, int resetQuestId) {
        if (questId <= 0 || resetQuestId < 0 || resetQuestId == questId)
            throw new IllegalArgumentException("Invalid quest transition");
        tx.requireTables("character_quests");
        tx.sql(con -> {
            try (PreparedStatement query = con.prepareStatement(LOCK_QUEST_STEP)) {
                RequireLockedStep(query, characterId, questId, expectedStep);
            }
            try (PreparedStatement update = con.prepareStatement(WRITE_QUEST_STEP)) {
                WriteQuestStep(update, characterId, questId, nextStep);
                if (resetQuestId != 0) WriteQuestStep(update, characterId, resetQuestId, 0);
            }
        });
    }

    private static final String LOCK_QUEST_STEP =
            "SELECT quest_step FROM character_quests WHERE char_id=? AND quest_id=? FOR UPDATE";
    private static final String WRITE_QUEST_STEP =
            "INSERT INTO character_quests (char_id,quest_id,quest_step) VALUES (?,?,?) "
            + "ON DUPLICATE KEY UPDATE quest_step=VALUES(quest_step)";

    private static void RequireLockedStep(PreparedStatement query, int characterId,
            int questId, int expectedStep) throws SQLException {
        query.setInt(1, characterId);
        query.setInt(2, questId);
        int durableStep = 0;
        try (ResultSet rows = query.executeQuery()) {
            if (rows.next()) {
                durableStep = rows.getInt(1);
                if (rows.wasNull()) throw new SQLException("NULL quest step: " + questId);
            }
        }
        if (durableStep != expectedStep)
            throw new SQLException("Quest step changed while preparing receipt: " + questId);
    }

    private static void WriteQuestStep(PreparedStatement update, int characterId,
            int questId, int step) throws SQLException {
        update.setInt(1, characterId);
        update.setInt(2, questId);
        update.setInt(3, step);
        update.executeUpdate();
    }

    /** nextStep -1 means a read-only prerequisite. */
    public record ScriptStep(int questId, int expectedStep, int nextStep) {}

    /** Locks the primary row and scripted prerequisites in quest ID order. */
    public static void StageScriptSteps(CInventoryTransaction tx, int characterId,
            int questId, int expectedStep, int nextStep, ScriptStep[] prerequisites) {
        if (prerequisites.length == 0) {
            StageQuestStep(tx, characterId, questId, expectedStep, nextStep, 0);
            return;
        }
        if (questId <= 0) throw new IllegalArgumentException("Invalid scripted quest ID");
        int previousId = 0;
        for (ScriptStep prerequisite : prerequisites) {
            if (prerequisite.questId() <= previousId || prerequisite.questId() == questId)
                throw new IllegalArgumentException("Scripted quest prerequisites must be distinct and sorted");
            previousId = prerequisite.questId();
        }
        tx.requireTables("character_quests");
        tx.sql(con -> {
            try (PreparedStatement query = con.prepareStatement(LOCK_QUEST_STEP)) {
                boolean mainLocked = false;
                for (ScriptStep prerequisite : prerequisites) {
                    if (!mainLocked && questId < prerequisite.questId()) {
                        RequireLockedStep(query, characterId, questId, expectedStep);
                        mainLocked = true;
                    }
                    RequireLockedStep(query, characterId, prerequisite.questId(), prerequisite.expectedStep());
                }
                if (!mainLocked) RequireLockedStep(query, characterId, questId, expectedStep);
            }
            try (PreparedStatement update = con.prepareStatement(WRITE_QUEST_STEP)) {
                WriteQuestStep(update, characterId, questId, nextStep);
                for (ScriptStep prerequisite : prerequisites) {
                    if (prerequisite.nextStep() >= 0)
                        WriteQuestStep(update, characterId, prerequisite.questId(), prerequisite.nextStep());
                }
            }
        });
    }

    public final synchronized void applyCommittedScriptSteps(int questId, int step, ScriptStep[] prerequisites) {
        if (questRows == null) return;
        SetSelectedQuest(questId, step);
        for (ScriptStep prerequisite : prerequisites) {
            if (prerequisite.nextStep() >= 0) SetSelectedQuest(prerequisite.questId(), prerequisite.nextStep());
        }
    }

    private synchronized boolean MatchesLoadedStep(int questId, int expectedStep) {
        return questRows != null && loadedStep(questId) == expectedStep;
    }

    /** Standalone quest transition; the callback may send a reply, not start another receipt.
     * The existing inventory transaction gate protects admission and cache publication.
     * Never wait for the DB worker while holding this quest monitor. */
    public final boolean RequestSetSelectedQuest(int questId, int expectedStep, int nextStep,
            Runnable afterCommitted) {
        return RequestSetSelectedQuest(questId, expectedStep, nextStep, afterCommitted, null, false, null);
    }

    public final boolean RequestSetSelectedQuest(int questId, int expectedStep, int nextStep,
            ScriptStep[] prerequisites, Runnable afterCommitted) {
        return RequestSetSelectedQuest(questId, expectedStep, nextStep, afterCommitted, null, false, prerequisites);
    }

    /** XML continuation must run after owner replay and receipt retirement,
     * since its next action may itself submit an inventory/quest receipt. */
    public final boolean RequestSetSelectedQuestDeferred(int questId, int expectedStep, int nextStep,
            Runnable resume, Runnable rejected) {
        return RequestSetSelectedQuest(questId, expectedStep, nextStep, resume, rejected, true, null);
    }

    private boolean RequestSetSelectedQuest(int questId, int expectedStep, int nextStep,
            Runnable afterCommitted, Runnable rejected, boolean resumeAfterRelease, ScriptStep[] prerequisites) {
        if (questId <= 0 || !MatchesLoadedStep(questId, expectedStep)) return false;
        final int characterId = _owner.getId();
        final int resourceKey = CacheD.accountOrderKey("quest:", characterId);
        try (CInventoryTransaction tx = CInventoryTransaction.begin(_owner, resourceKey)) {
            if (!MatchesLoadedStep(questId, expectedStep)) return false;
            if (prerequisites == null || prerequisites.length == 0) {
                StageQuestStep(tx, characterId, questId, expectedStep, nextStep, 0);
            } else {
                StageScriptSteps(tx, characterId, questId, expectedStep, nextStep, prerequisites);
            }
            tx.onFailure(() -> {
                SC_SystemMessage.send(_owner, "퀘스트 진행 상태를 저장하지 못했습니다.");
                if (rejected != null) rejected.run();
            });
            // Publish under the receipt owner gate BEFORE releasing it.
            if (resumeAfterRelease) {
                tx.commitAfterInventoryRelease(
                        () -> applyCommittedStepIfLoaded(questId, nextStep), afterCommitted);
            } else {
                tx.commit(() -> {
                    applyCommittedStepIfLoaded(questId, nextStep);
                    if (afterCommitted != null) afterCommitted.run();
                });
            }
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    public final synchronized void set_step(int quest_id, int step) {
        // Remaining synchronous XML/legacy callers must not overtake a
        // submitted quest receipt between SQL COMMIT and owner replay.
        if (_owner.isItemTransferBusy())
            throw new IllegalStateException("Quest write while an owner receipt is pending");
        // Preserve the existing synchronous durability contract. Call sites
        // which need an item + quest receipt keep their CacheD transaction.
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement pstm = con.prepareStatement(
                     "insert into character_quests set char_id=?, quest_id=?, quest_step=? "
                     + "on duplicate key update quest_step=?")) {
            pstm.setInt(1, _owner.getId());
            pstm.setInt(2, quest_id);
            pstm.setInt(3, step);
            pstm.setInt(4, step);
            pstm.executeUpdate();
        } catch (SQLException failure) {
            throw new IllegalStateException("Quest step persistence failed: "
                    + _owner.getId() + "/" + quest_id, failure);
        }
        if (questRows == null) applySnapshot(readSnapshot(_owner.getId()));
        else SetSelectedQuest(quest_id, step);
    }

    /** Cache-only replay of an already committed quest row. */
    public final synchronized void applyCommittedStepIfLoaded(int questId, int step) {
        if (questRows != null) SetSelectedQuest(questId, step);
    }

    public final synchronized void add_step(int quest_id, int add) {
        set_step(quest_id, get_step(quest_id) + add);
    }

    public final void set_end(int quest_id) {
        set_step(quest_id, QUEST_END);
    }

    public final boolean isEnd(int quest_id) {
        return get_step(quest_id) == QUEST_END;
    }
}
