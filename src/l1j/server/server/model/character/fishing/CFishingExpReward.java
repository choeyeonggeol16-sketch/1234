package l1j.server.server.model.character.fishing;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.Exp.ExpGainCalculator;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CUser.CharacterSnapshot;

import static l1j.server.server.model.character.fishing.CFishingDB.*;

record CFishingExpReward(int level, int before, int credit, List<Runnable> effects) {
    private static final Logger LOG = Logger.getLogger(CFishingExpReward.class.getName());
    static final CFishingExpReward NONE = new CFishingExpReward(0, 0, 0, List.of());

    static CFishingExpReward Prepare(L1PcInstance pc, RodSpec rod, int drop) {
        final boolean growth = rod.mode() == 0;
        final byte kind = rod.expType();
        if (!growth && (drop <= 0 || (kind != EXP_ANCIENT_SILVER && kind != EXP_ANCIENT_GOLD))) return NONE;

        pc.lockUserState();
        try {
            final int level = pc.getLevel();
            final int before = pc.getExp();
            final int configured = rod.directExp();
            final int maxLevel = Config.LIMITLEVEL;
            final var effects = new ArrayList<Runnable>(3);
            final int calculated;
            if (growth) {
                if (configured > 0 && (level < maxLevel
                        || before < ExpTable.getExpByLevel(maxLevel + 1))) {
                    // A growth rod can grant EXP even without a catch. It never records a monster kill.
                    calculated = ExpGainCalculator.calcAddExpWithEffects(pc, configured, effects::add);
                    if (calculated > 0) {
                        final var companion = pc.get_companion();
                        if (companion != null) effects.add(() -> {
                            if (pc.get_companion() == companion)
                                companion.update_exp((int) (calculated * CompanionSettings.EXP_BY_MASTER_EXP));
                        });
                    }
                } else calculated = 0;
                if (drop > 0 && getExperience(kind, Math.max(level, 2)) != null) {
                    if (Config.STANDBY_SERVER) effects.add(() -> StandbyNotice(pc));
                    else if (level >= maxLevel)
                        effects.add(() -> SC_SystemMessage.send(pc, "더 이상 경험치를 획득 할 수 없습니다."));
                }
            } else {
                calculated = PrepareAncient(pc, kind, before, Math.max(level, 2), maxLevel, effects);
            }
            final int credit = LimitExp(before, calculated);
            if (credit == 0 && effects.isEmpty()) return NONE;
            // The existing CacheD owner lane writes this preimage ahead of the
            // receipt, including changes since the previous character save.
            if (credit > 0 && !CacheD.getInstance().saveCharacter(new CharacterSnapshot(pc)))
                throw new IllegalStateException("Fishing EXP snapshot deferred for " + pc.getId());
            return new CFishingExpReward(level, before, credit, effects);
        } finally {
            pc.unlockUserState();
        }
    }

    private static int LimitExp(int before, int calculated) {
        return (int) Math.max(0, Math.min((long) calculated, (long) ExpTable.MAX_EXP - before));
    }

    private static int PrepareAncient(L1PcInstance pc, byte kind, int before, int level, int maxLevel, List<Runnable> effects) {
        final var data = getExperience(kind, level);
        if (data == null) return 0;
        if (Config.STANDBY_SERVER) {
            effects.add(() -> StandbyNotice(pc));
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
        }

        // Keep the original debit basis (before PC room and rod multipliers).
        // Register it only for EXP that this receipt can actually credit.
        final double basis = exp;
        if (pc.PC방_버프) exp *= 1.1D;
        exp = Math.max(1D, exp * data.multiplier());
        if (pc.getLevel() >= maxLevel && before + exp >= ExpTable.getExpByLevel(maxLevel + 1)) return 0;
        final int calculated = (int) Math.min(exp, (long) ExpTable.getExpByLevel(level + 1) - before);
        if (blessing >= 10000 && LimitExp(before, calculated) > 0) {
            final int debit = (int) SC_REST_EXP_INFO_NOTI.calcDecreaseCharacterEinhasad(
                    pc, basis * data.ainRatio(), blessing);
            effects.add(() -> account.addBlessOfAin(-debit, pc));
        }
        return calculated;
    }

    private static void StandbyNotice(L1PcInstance pc) {
        SC_SystemMessage.send(pc, "오픈대기중에는 경험치를 획득할 수 없으며 물품은 낚입니다");
    }

    void Stage(L1InventoryTransaction tx, int characterId) {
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

    void Finish(L1PcInstance pc) {
        try {
            if (credit > 0) pc.onChangeExp();
        } finally {
            if (credit > 0 && !pc.isLogoutStarted()) SaveProgression(pc);
        }
        for (Runnable effect : effects) {
            try { effect.run(); }
            catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Fishing experience effect failed for " + pc.getId(), failure);
            }
        }
    }

    private static void SaveProgression(L1PcInstance pc) {
        try { pc.save(); }
        catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Fishing progression save admission failed for " + pc.getId(), failure);
        }
    }
}
