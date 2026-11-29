package l1j.server.server.model.character.fishing;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.GameServerSetting;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.Exp.ExpGainCalculator;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.mysql.MySqlCharacterStorage.CharacterSnapshot;

import static l1j.server.server.model.character.fishing.CFishingDB.*;

record FishingExperienceReward(int level, int before, int credit, List<Runnable> effects) {
    private static final Logger LOG = Logger.getLogger(FishingExperienceReward.class.getName());
    static final FishingExperienceReward NONE = new FishingExperienceReward(0, 0, 0, List.of());

    static FishingExperienceReward prepare(L1PcInstance pc, RodSpec rod, int drop) {
        final boolean growth = rod.mode() == 0;
        final byte kind = rod.expType();
        if (!growth && (drop <= 0 || (kind != EXP_ANCIENT_SILVER && kind != EXP_ANCIENT_GOLD))) return NONE;

        pc.lockUserState();
        try {
            final int level = pc.getLevel();
            final int before = pc.getExp();
            final int configured = rod.directExp();
            final var effects = new ArrayList<Runnable>(3);
            final int calculated;
            if (growth) {
                if (configured > 0 && (level < Config.LIMITLEVEL
                        || before < ExpTable.getExpByLevel(Config.LIMITLEVEL + 1))) {
                    calculated = ExpGainCalculator.calcAddExpWithEffects(pc, configured, effects::add);
                    if (calculated > 0) {
                        final var companion = pc.get_companion();
                        if (companion != null) effects.add(() -> {
                            if (pc.get_companion() == companion)
                                companion.update_exp((int) (calculated * CompanionSettings.EXP_BY_MASTER_EXP));
                        });
                        effects.add(() -> pc.addMonsterKill(1));
                    }
                } else calculated = 0;
                if (drop > 0 && getExperience(kind, Math.max(level, 2)) != null) {
                    if (Config.STANDBY_SERVER) effects.add(() -> standbyNotice(pc));
                    else if (level >= Config.LIMITLEVEL)
                        effects.add(() -> SC_SystemMessage.send(pc, "더 이상 경험치를 획득 할 수 없습니다."));
                }
            } else {
                calculated = prepareAncient(pc, kind, before, Math.max(level, 2), effects);
            }
            final int credit = (int) Math.max(0, Math.min((long) calculated, (long) ExpTable.MAX_EXP - before));
            if (credit == 0 && effects.isEmpty()) return NONE;
            // The existing CacheD owner lane writes this preimage ahead of the
            // receipt, including changes since the previous character save.
            if (credit > 0 && !CacheD.getInstance().saveCharacter(new CharacterSnapshot(pc)))
                throw new IllegalStateException("Fishing EXP snapshot deferred for " + pc.getId());
            return new FishingExperienceReward(level, before, credit, effects);
        } finally {
            pc.unlockUserState();
        }
    }

    private static int prepareAncient(L1PcInstance pc, byte kind, int before, int level, List<Runnable> effects) {
        final var data = getExperience(kind, level);
        if (data == null) return 0;
        if (Config.STANDBY_SERVER) {
            effects.add(() -> standbyNotice(pc));
            return 0;
        }

        double exp = ExpTable.getNeedExpNextLevel(52) * data.baseExp();
        final var account = pc.getAccount();
        final int blessing = account == null ? 0 : account.getBlessOfAin();
        if (blessing >= 10000) {
            double bonus = 1D;
            if (blessing > 20000) bonus += 0.3D;
            if (blessing >= 20000 && pc.hasSkillEffect(L1SkillId.DRAGON_TOPAZ)) bonus += 0.8D;
            exp += exp * bonus;
            final int debit = (int) SC_REST_EXP_INFO_NOTI.calcDecreaseCharacterEinhasad(
                    pc, exp * data.ainRatio(), blessing);
            effects.add(() -> account.addBlessOfAin(-debit, pc));
        }

        if (pc.PC방_버프) exp *= 1.1D;
        exp = Math.max(1D, exp * data.multiplier());
        final int maxLevel = GameServerSetting.getInstance().get_maxLevel();
        if (pc.getLevel() >= maxLevel && before + exp >= ExpTable.getExpByLevel(maxLevel + 1)) return 0;
        return (int) Math.min(exp, (long) ExpTable.getExpByLevel(level + 1) - before);
    }

    private static void standbyNotice(L1PcInstance pc) {
        SC_SystemMessage.send(pc, "오픈대기중에는 경험치를 획득할 수 없으며 물품은 낚입니다");
    }

    void stage(L1InventoryTransaction tx, int characterId) {
        if (credit == 0) return;
        tx.requireTables("characters");
        tx.sql(con -> {
            try (PreparedStatement update = con.prepareStatement(
                    "UPDATE characters SET Exp=? WHERE objid=? AND level=? AND Exp=?")) {
                update.setInt(1, before + credit);
                update.setInt(2, characterId);
                update.setInt(3, level);
                update.setInt(4, before);
                if (update.executeUpdate() != 1)
                    throw new SQLException("Fishing EXP preimage changed for " + characterId);
            }
        });
    }

    void finish(L1PcInstance pc) {
        try {
            if (credit > 0) pc.onChangeExp();
        } finally {
            if (credit > 0 && !pc.isLogoutStarted()) saveProgression(pc);
        }
        for (Runnable effect : effects) {
            try { effect.run(); }
            catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Fishing experience effect failed for " + pc.getId(), failure);
            }
        }
    }

    private static void saveProgression(L1PcInstance pc) {
        try { pc.save(); }
        catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Fishing progression save admission failed for " + pc.getId(), failure);
        }
    }
}
