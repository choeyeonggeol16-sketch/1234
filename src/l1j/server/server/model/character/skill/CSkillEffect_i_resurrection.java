package l1j.server.server.model.character.skill;

import java.util.Iterator;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1TowerInstance;
import l1j.server.server.model.character.skill.CSkillEffectActivation.HandlerResult;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.door.CDoor;

/** Single-target resurrection. A PC receives a request, an NPC is revived immediately. */
final class CSkillEffect_i_resurrection {
    private CSkillEffect_i_resurrection() {}

    static boolean IsResurrection(int skillId) {
        return skillId == L1SkillId.RESURRECTION || skillId == L1SkillId.GREATER_RESURRECTION
                || skillId == L1SkillId.CALL_OF_NATURE;
    }

    /** Reject filtered targets before reserving a reuse delay. Check again at the effect. */
    static boolean CheckTarget(L1SkillUse cast) {
        final L1Character target = cast.hdTarget();
        final L1PcInstance caster = cast.hdPlayer();
        if (caster == null || caster != cast.hdUser() || target == null || target == caster
                || cast.exTargetCount() != 1 || cast.exTargetAt(0) != target || !cast.exTargetCalcAt(0)
                || !target.isDead() || target.getCurrentHp() != 0 || target.getMap() != caster.getMap()
                || CWorld.getInstance().findObject(target.getId()) != target) return false;

        if (target instanceof L1PcInstance pc) {
            if (pc.isLogoutStarted() || pc.isGhost()) return false;
            // Preserve the existing separate PC rules for Call of Nature.
            if (cast.hdSkillId() != L1SkillId.CALL_OF_NATURE) {
                if (L1CastleLocation.getCastleIdByArea(pc) != 0) {
                    SC_SystemMessage.send(pc, "사용할 수 없는 지역입니다.");
                    return false;
                }
                if (!pc.getMap().isUseResurrection()) return false;
            }
        } else if (target instanceof L1NpcInstance npc) {
            if (npc instanceof L1TowerInstance || npc instanceof CDoor || npc.isDestroyed()
                    || npc.isDeathProcessing() || npc.getNpcTemplate() == null || npc.getNpcId() == 0
                    || (!(npc instanceof L1CompanionInstance) && npc.getNpcTemplate().isCantResurrect())) {
                caster.sendPackets("부활 할 수 없습니다.");
                return false;
            }
            if (!(npc instanceof L1CompanionInstance)) return true;
        } else {
            return false;
        }

        if (CWorld.getInstance().hasOtherLivingPlayerAt(target)) {
            SC_ServerMessage.send(caster, 592);
            return false;
        }
        return true;
    }

    static HandlerResult Instant(L1SkillUse cast, L1Character target, int undeadType, Iterator<?> targets) {
        if (target != cast.hdTarget() || !CheckTarget(cast)) return HandlerResult.RETURN;
        if (target instanceof L1PcInstance pc) {
            if (!BeResurrectAsked(cast, pc)) return HandlerResult.RETURN;
        } else if (!ResurrectBy(cast, (L1NpcInstance) target)) {
            return HandlerResult.RETURN;
        }
        cast.OnResurrectionAccepted();
        return HandlerResult.HANDLED_WITHOUT_TIMER;
    }

    private static boolean BeResurrectAsked(L1SkillUse cast, L1PcInstance pc) {
        final int previousId = pc.getTempID();
        final boolean previousGres = pc.isGres();
        final int casterId = cast.hdPlayer().getId();
        pc.setGres(cast.hdSkillId() == L1SkillId.GREATER_RESURRECTION);
        pc.setTempID(casterId);
        if (SC_MessageYN.send(pc, 322, "")) return true;
        if (pc.getTempID() == casterId) {
            pc.setTempID(previousId);
            pc.setGres(previousGres);
        }
        return false;
    }

    private static boolean ResurrectBy(L1SkillUse cast, L1NpcInstance npc) {
        // Use the same monitor as death settlement and corpse deletion. Only the
        // winning caster can mark the life, restore occupancy and spend reagents.
        synchronized (npc) {
            if (!npc.isDead() || npc.getCurrentHp() != 0 || npc.getMap() != cast.hdPlayer().getMap()
                    || CWorld.getInstance().findObject(npc.getId()) != npc) return false;
            final int hp = cast.hdSkillId() == L1SkillId.CALL_OF_NATURE ? npc.getMaxHp() : npc.getMaxHp() / 4;
            npc.resurrect(hp);
            if (npc.isDead() || npc.isDestroyed() || npc.getCurrentHp() <= 0) return false;
            npc.setResurrect(true);
            npc.occupyNpcTileNow();
            return true;
        }
    }
}
