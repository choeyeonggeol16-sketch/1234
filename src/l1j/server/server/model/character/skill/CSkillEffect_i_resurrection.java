package l1j.server.server.model.character.skill;

import java.util.Iterator;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CTower;
import l1j.server.server.model.character.skill.CSkillEffectActivation.HandlerResult;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.door.CDoor;

/** Single-target resurrection. A PC receives a request, an NPC is revived immediately. */
final class CSkillEffect_i_resurrection {
    private CSkillEffect_i_resurrection() {}

    static boolean IsResurrection(int skillId) {
        return skillId == CSkillId.RESURRECTION || skillId == CSkillId.GREATER_RESURRECTION
                || skillId == CSkillId.CALL_OF_NATURE;
    }

    /** Reject filtered targets before reserving a reuse delay. Check again at the effect. */
    static boolean CheckTarget(CSkillUse cast) {
        final CCreature target = cast.hdTarget();
        final User caster = cast.hdPlayer();
        if (caster == null || caster != cast.hdUser() || target == null || target == caster
                || cast.exTargetCount() != 1 || cast.exTargetAt(0) != target || !cast.exTargetCalcAt(0)
                || !target.isDead() || target.getCurrentHp() != 0 || target.getMap() != caster.getMap()
                || CWorld.getInstance().findObject(target.getId()) != target) return false;

        if (target instanceof User pc) {
            if (pc.isLogoutStarted() || pc.isGhost()) return false;
            // Preserve the existing separate PC rules for Call of Nature.
            if (cast.hdSkillId() != CSkillId.CALL_OF_NATURE) {
                if (CCastleLocation.getCastleIdByArea(pc) != 0) {
                    SC_SystemMessage.send(pc, "사용할 수 없는 지역입니다.");
                    return false;
                }
                if (!pc.getMap().isUseResurrection()) return false;
            }
        } else if (target instanceof CNPC npc) {
            if (npc instanceof CTower || npc instanceof CDoor || npc.isDestroyed()
                    || npc.isDeathProcessing() || npc.getNpcTemplate() == null || npc.getNpcId() == 0
                    || (!(npc instanceof CCompanion) && npc.getNpcTemplate().isCantResurrect())) {
                caster.sendPackets("부활 할 수 없습니다.");
                return false;
            }
            if (!(npc instanceof CCompanion)) return true;
        } else {
            return false;
        }

        if (CWorld.getInstance().hasOtherLivingPlayerAt(target)) {
            SC_ServerMessage.send(caster, 592);
            return false;
        }
        return true;
    }

    static HandlerResult Instant(CSkillUse cast, CCreature target, int undeadType, Iterator<?> targets) {
        if (target != cast.hdTarget() || !CheckTarget(cast)) return HandlerResult.RETURN;
        if (target instanceof User pc) {
            if (!BeResurrectAsked(cast, pc)) return HandlerResult.RETURN;
        } else if (!ResurrectBy(cast, (CNPC) target)) {
            return HandlerResult.RETURN;
        }
        cast.OnResurrectionAccepted();
        return HandlerResult.HANDLED_WITHOUT_TIMER;
    }

    private static boolean BeResurrectAsked(CSkillUse cast, User pc) {
        final int previousId = pc.getTempID();
        final boolean previousGres = pc.isGres();
        final int casterId = cast.hdPlayer().getId();
        pc.setGres(cast.hdSkillId() == CSkillId.GREATER_RESURRECTION);
        pc.setTempID(casterId);
        if (SC_MessageYN.send(pc, 322, "")) return true;
        if (pc.getTempID() == casterId) {
            pc.setTempID(previousId);
            pc.setGres(previousGres);
        }
        return false;
    }

    private static boolean ResurrectBy(CSkillUse cast, CNPC npc) {
        // Use the same monitor as death settlement and corpse deletion. Only the
        // winning caster can mark the life, restore occupancy and spend reagents.
        synchronized (npc) {
            if (!npc.isDead() || npc.getCurrentHp() != 0 || npc.getMap() != cast.hdPlayer().getMap()
                    || CWorld.getInstance().findObject(npc.getId()) != npc) return false;
            final int hp = cast.hdSkillId() == CSkillId.CALL_OF_NATURE ? npc.getMaxHp() : npc.getMaxHp() / 4;
            npc.resurrect(hp);
            if (npc.isDead() || npc.isDestroyed() || npc.getCurrentHp() <= 0) return false;
            npc.setResurrect(true);
            npc.occupyNpcTileNow();
            return true;
        }
    }
}
