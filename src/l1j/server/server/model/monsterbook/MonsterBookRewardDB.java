package l1j.server.server.model.monsterbook;

import l1j.server.server.model.item.CDefinitionScript;

import java.util.ArrayList;
import java.sql.SQLException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.cooking.L1Cooking;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_COMPLETED_ACHIEVEMENT_REWARD_ACK;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_COMPLETED_ACHIEVEMENT_REWARD_ACK.eResultCode;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CUser.CharacterSnapshot;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1PcInstance;

public class MonsterBookRewardDB {
	private static volatile MonsterBookRewardDB _instance;
	public static synchronized MonsterBookRewardDB getInstance(){
		if(_instance == null)
			_instance = new MonsterBookRewardDB();
		return _instance;
	}
	
    public static synchronized void reload(){
        _instance = new MonsterBookRewardDB();
    }

    public static synchronized void release(){
        // A reader may still own the old generation. Do not clear its data.
        _instance = null;
    }

    private final RewardData rewards;

    private MonsterBookRewardDB() {
        try {
            rewards = RewardData.load();
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(MonsterBookRewardDB.class, "loadRewards", failure);
            throw new IllegalStateException("Monster book definition load failed; previous generation retained", failure);
        }
    }

    /** Ordinary rewards apply to every card. Script grades start at one, card levels at zero. */
    private record RewardData(List<List<MonsterBookReward>> levels) {
        static RewardData load() throws SQLException {
            final var byLevel = new ArrayList<List<MonsterBookReward>>(TrophyTable.LEVEL_COUNT);
            for (int level = 0; level < TrophyTable.LEVEL_COUNT; level++) byLevel.add(new ArrayList<>());
            try (var rows = CDefinitionScript.open("mbook_reward_info")) {
                while (rows.next()) {
                    final int grade = readGrade(rows);
                    byLevel.get(grade - 1).add(MonsterBookExpReward.newInstance(grade, rows.getInt("reward_exp")));
                }
            }
            try (var rows = CDefinitionScript.open("mbook_reward_items")) {
                while (rows.next()) {
                    final int grade = readGrade(rows);
                    byLevel.get(grade - 1).add(MonsterBookItemReward.newInstance(grade,
                            rows.getInt("reward_item_id"), rows.getInt("reward_amount")));
                }
            }
            return new RewardData(byLevel.stream().map(List::copyOf).toList());
        }

        private static int readGrade(CDefinitionScript.Rows rows) throws SQLException {
            final int grade = rows.getInt("reward_grade");
            if (!TrophyTable.hasLevel(grade - 1))
                throw new SQLException("Invalid monster book reward_grade: " + grade);
            return grade;
        }

        List<MonsterBookReward> forLevel(int level) {
            return levels.get(level);
        }
    }

    private static final Logger LOG = Logger.getLogger(MonsterBookRewardDB.class.getName());
    private record ExperienceCredit(int level, int before, int after) {
        int amount() { return after - before; }
    }

    /** All ordinary reward effects share the existing inventory receipt. */
    public static void ClaimReward(L1PcInstance pc, int achievementId) {
        if (pc == null) return;
        if (!MonsterBookManager.BQS_IS_ONUPDATE_BOOKS) {
            reply(pc, achievementId, eResultCode.REQUEST_REWARD_FAIL_ALREADY_GET_REWARD);
            pc.sendPackets("현재 도감 시스템이 일시 중지 상태입니다.");
            return;
        }
        final UserMonsterBook book = pc.GetMonsterBook();
        if (book == null) return;
        if (!UserMonsterBookDB.beginPersistence(book.persistenceGeneration())) {
            reply(pc, achievementId, eResultCode.REQUEST_REWARD_FAIL);
            return;
        }
        boolean reserved = false, submitted = false;
        try {
            if (pc.isItemTransferBusy()) {
                reply(pc, achievementId, eResultCode.REQUEST_REWARD_FAIL);
                return;
            }
            final int criteriaId = MonsterBookManager.achievementIdToCriteriaId(achievementId);
            final MonsterBookCard card = MonsterBookScript.getInstance().GetCard(criteriaId);
            final eResultCode failure = book.BeginReward(pc, card, achievementId);
            if (failure != null) {
                reply(pc, achievementId, failure);
                return;
            }
            reserved = true;
            final int level = achievementId - card.getAchievementId();
            final int grade = level + 1;
            final int characterId = pc.getId();
            final List<MonsterBookReward> rewards = getInstance().rewards.forLevel(level);
            final ExperienceCredit experience = captureExperience(pc, rewards);
            try (var tx = L1InventoryTransaction.begin(pc, CacheD.accountOrderKey("monster-book:", characterId))) {
                for (MonsterBookReward definition : rewards) {
                    if (definition instanceof MonsterBookItemReward item) {
                        if (tx.grant(item.getItemId(), item.getAmount()) == null) {
                            reply(pc, achievementId, eResultCode.REQUEST_REWARD_FAIL);
                            return;
                        }
                    }
                }
                if (experience != null) stageExperience(tx, characterId, experience);
                UserMonsterBookDB.stageOrdinaryReward(tx, book, characterId, criteriaId, achievementId, level);
                tx.onConfirmedRollback(() -> {
                    try { book.CancelReward(achievementId); }
                    finally { UserMonsterBookDB.endPersistence(); }
                });
                tx.onFailure(() -> reply(pc, achievementId, eResultCode.REQUEST_REWARD_FAIL));
                tx.commitAfterInventoryRelease(() -> {
                    book.CompleteReward(pc, criteriaId, achievementId, level);
                    // Install durable EXP before the owner FIFO is released.
                    if (experience != null) pc.publishCommittedExperience(experience.amount());
                    UserMonsterBookDB.endPersistence();
                }, () -> {
                    applyMonsterBookBuff(pc, grade);
                    if (experience != null) {
                        pc.lockUserState();
                        try {
                            pc.onChangeExp();
                            CacheD.getInstance().saveCharacter(new CharacterSnapshot(pc));
                        } finally {
                            pc.unlockUserState();
                        }
                    }
                    reply(pc, achievementId, eResultCode.REQUEST_REWARD_SUCCESS);
                });
                submitted = true;
            }
        } catch (RuntimeException failure) {
            LOG.log(Level.FINE, "Monster book reward admission failed: " + pc.getId(), failure);
            reply(pc, achievementId, eResultCode.REQUEST_REWARD_FAIL);
        } finally {
            if (!submitted) {
                try { if (reserved) book.CancelReward(achievementId); }
                finally { UserMonsterBookDB.endPersistence(); }
            }
        }
    }

    private static ExperienceCredit captureExperience(L1PcInstance pc, List<MonsterBookReward> rewards) {
        if (Config.STANDBY_SERVER) return null;
        pc.lockUserState();
        try {
            final int level = pc.getLevel();
            final int before = pc.getExp();
            int after = before, currentLevel = level;
            for (MonsterBookReward definition : rewards) {
                if (!(definition instanceof MonsterBookExpReward exp)) continue;
                if (exp.getExp() < 0) throw new IllegalArgumentException("Negative monster book EXP");
                final int credit = (int)(exp.getExp() * ExpTable.getPenaltyRate(currentLevel));
                final int next = (int)Math.min(ExpTable.MAX_EXP, (long)after + credit);
                if (next != after) {
                    after = next;
                    currentLevel = ExpTable.getLevelByExp(after);
                }
            }
            if (after <= before) return null;
            CacheD.getInstance().saveCharacter(new CharacterSnapshot(pc));
            return new ExperienceCredit(level, before, after);
        } finally {
            pc.unlockUserState();
        }
    }

    private static void stageExperience(L1InventoryTransaction tx, int characterId, ExperienceCredit credit) {
        tx.requireTables("characters");
        tx.sql(con -> ApplyExperience(con, characterId, credit.level(), credit.before(), credit.after()));
    }

    static void ApplyExperience(java.sql.Connection con, int characterId, int level, int before, int after)
            throws SQLException {
        try (var update = con.prepareStatement("UPDATE characters SET Exp=? WHERE objid=? AND level=? AND Exp=?")) {
            update.setInt(1, after);
            update.setInt(2, characterId);
            update.setInt(3, level);
            update.setInt(4, before);
            if (update.executeUpdate() != 1)
                throw new SQLException("Monster book experience preimage changed: " + characterId);
        }
    }

    private static void applyMonsterBookBuff(L1PcInstance pc, int grade) {
        if (grade != 1) return;
        try {
            final int buffId = L1SkillId.천하장사버프;
            if (pc.hasSkillEffect(buffId)) pc.removeSkillEffect(buffId);
            SC_ServerMessage.send(pc, 1426);
            L1Cooking.eatCooking(pc, buffId, 21600);
            pc.setDessertId(buffId);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Committed monster book buff failed: " + pc.getId(), failure);
        }
    }

    private static void reply(L1PcInstance pc, int achievementId, eResultCode result) {
        SC_COMPLETED_ACHIEVEMENT_REWARD_ACK.send(pc, achievementId, result);
    }

    public void dispose() {
        // In-flight claims may still be reading this generation.
        synchronized (MonsterBookRewardDB.class) {
            if (_instance == this) _instance = null;
        }
    }
}
