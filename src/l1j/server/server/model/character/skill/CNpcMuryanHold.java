package l1j.server.server.model.character.skill;

import java.util.Iterator;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.skill.CSkillEffectActivation.HandlerResult;
import l1j.server.server.model.character.skill.CSkillEffectPumpEnd.StopResult;
import l1j.server.server.model.character.skill.core.DurationResolver;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.shared.GameRandom;

final class CNpcMuryanHold {
    private CNpcMuryanHold() {
    }

    static HandlerResult cast(L1SkillUse use, L1Character target, int undeadType,
            Iterator<?> targets) {
        if (!(use.hdUser() instanceof L1MonsterInstance) || !(target instanceof L1PcInstance pc)) {
            return HandlerResult.HANDLED_WITHOUT_TIMER;
        }
        final int maxDurationMs = DurationResolver.INSTANCE.resolveDurationMs(use);
        final var controller = pc.getCreatureController();
        return controller != null && controller.addExecutableCastBuff(pc, L1SkillId.NPC_MURYAN_HOLD,
                maxDurationMs, pc.teleportTimerEpoch(), use.exSkill().getCastGfx(), null)
                ? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
    }

    static void startFromOwner(L1PcInstance pc, int id, int maxDurationMs, int teleportEpoch,
            int gfx, boolean partyMember) {
        final int maxSeconds = maxDurationMs / 1000;
        if (maxSeconds < 1 || pc.isDead() || pc.getCurrentHp() <= 0 || pc.isGhost()
                || pc.isLogoutStarted() || pc.get_teleport() || teleportEpoch != pc.teleportTimerEpoch()
                || AreaBasedRule.isSafetyZone(pc)
                || pc.hasSkillEffect(id) || pc.hasSkillEffect(L1SkillId.STATUS_FREEZE)
                || pc.hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER)
                || pc.hasSkillEffect(L1SkillId.EARTH_BIND) || pc.hasSkillEffect(L1SkillId.ICE_LANCE)) {
            return;
        }
        pc.skillEffectSetFromOwner(id, GameRandom.next(1, maxSeconds) * 1000);
        SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, true);
        pc.send_effect(gfx);
    }

    static StopResult stop(L1Character target, int id) {
        if (target instanceof L1PcInstance pc && !pc.hasSkillEffect(L1SkillId.STATUS_FREEZE)) {
            SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, false);
        }
        return StopResult.HANDLED;
    }
}
