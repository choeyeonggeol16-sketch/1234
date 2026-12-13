// 무리안의 속박 스킬 시전과 해제를 처리한다.
package l1j.server.server.model.character.skill;

import java.util.Iterator;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillEffectActivation.HandlerResult;
import l1j.server.server.model.character.skill.CSkillEffectPumpEnd.StopResult;
import l1j.server.server.model.character.skill.core.DurationResolver;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.shared.GameRandom;

final class CNpcMuryanHold {
    private CNpcMuryanHold() {
    }

    static HandlerResult cast(CSkillUse use, CCreature target, int undeadType,
            Iterator<?> targets) {
        if (!(use.hdUser() instanceof CMonster) || !(target instanceof User pc)) {
            return HandlerResult.HANDLED_WITHOUT_TIMER;
        }
        final int maxDurationMs = DurationResolver.INSTANCE.resolveDurationMs(use);
        final var controller = pc.getCreatureController();
        return controller != null && controller.addExecutableCastBuff(pc, CSkillId.NPC_MURYAN_HOLD,
                maxDurationMs, pc.teleportTimerEpoch(), use.exSkill().getCastGfx(), null)
                ? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
    }

    static void startFromOwner(User pc, int id, int maxDurationMs, int teleportEpoch,
            int gfx, boolean partyMember) {
        final int maxSeconds = maxDurationMs / 1000;
        if (maxSeconds < 1 || pc.isDead() || pc.getCurrentHp() <= 0 || pc.isGhost()
                || pc.isLogoutStarted() || pc.get_teleport() || teleportEpoch != pc.teleportTimerEpoch()
                || AreaBasedRule.isSafetyZone(pc)
                || pc.hasSkillEffect(id) || pc.hasSkillEffect(CSkillId.STATUS_FREEZE)
                || pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)
                || pc.hasSkillEffect(CSkillId.EARTH_BIND) || pc.hasSkillEffect(CSkillId.ICE_LANCE)) {
            return;
        }
        pc.skillEffectSetFromOwner(id, GameRandom.next(1, maxSeconds) * 1000);
        SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, true);
        pc.send_effect(gfx);
    }

    static StopResult stop(CCreature target, int id) {
        if (target instanceof User pc && !pc.hasSkillEffect(CSkillId.STATUS_FREEZE)) {
            SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, false);
        }
        return StopResult.HANDLED;
    }
}
