
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.CSupport;
import l1j.server.server.model.Instance.CTower;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.CSkillUse.FailReason;
import l1j.server.server.templates.CNPCClassConst;

public enum TargetRules {
    INSTANCE;

    public boolean isTargetCalc(CSkillUse su, CCreature cha) {
        if (su == null || cha == null) return false;

        final int skillId = su.hdSkillId();
        final String tgt = (su.exSkill() != null ? su.exSkill().getTarget() : null);

        if ("attack".equals(tgt) && skillId != CSkillId.TURN_UNDEAD) {
            if (isPcSummonPet(su, cha)) {
                final User p = su.hdPlayer();
                if (p != null) {
                    if (AreaBasedRule.blocksHostileSkill(p, cha)) {
                        return false;
                    }
                }
            }
        }

        if (skillId == CSkillId.FOG_OF_SLEEPING) {
            final CCreature u = su.hdUser();
            if (u != null && u.getId() == cha.getId()) return false;
        }

        final int userId = (su.hdUser() != null ? su.hdUser().getId() : 0);

        if (cha instanceof CCompanion) {
            if (userId == ((CCompanion) cha).get_master_id()) return false;
        }

        if (skillId == CSkillId.MASS_TELEPORT) {
            return (su.hdUser() != null && userId == cha.getId());
        }

        return true;
    }

    public boolean isTargetFailure(CSkillUse su, CCreature cha) {
        if (su == null || cha == null) return true;

        final int sid = su.hdSkillId();

        // TU는 "언데드 몬스터"만 허용. 몬스터 아니면 전부 실패 처리.
        if (sid == CSkillId.TURN_UNDEAD) {
            if (!(cha instanceof CMonster)) {
            	su.fail(FailReason.INVALID_TARGET);
            	return true;
            }
        }

        if (cha instanceof CTower || cha instanceof CDoor) {
            return true;
        }

        if (cha instanceof User) {
            if (su.hdCalcType() == su.tfCalcTypePcPc() && su.hdPlayer() != null && su.hdPlayer().checkNonPvP(su.hdPlayer(), cha)) {
                final User pc = (User) cha;

                if (su.hdPlayer().getId() == pc.getId()) return false;
                if (pc.getClanid() != 0 && su.hdPlayer().getClanid() == pc.getClanid()) return false;

                return true;
            }
            return false;
        }

        if (!(cha instanceof CMonster)) {
            return false; 
        }

        final CMonster mon = (CMonster) cha;
        final CNPCClassConst tpl = mon.getNpcTemplate();
        if (tpl == null) return false;

        final boolean isTU = tpl.get_IsTU();
        final boolean isErase = tpl.get_IsErase();
        final int undeadType = tpl.get_undead();

        if (sid == CSkillId.TURN_UNDEAD) {
            if (undeadType == 0 || undeadType == 2) {
                su.fail(FailReason.INVALID_TARGET); 
                return true;
            }
            if (!isTU) {
                su.fail(FailReason.INVALID_TARGET);
                return true;
            }
            return false;
        }

        if (sid == CSkillId.ERASE_MAGIC || sid == CSkillId.SLOW || sid == CSkillId.MOB_SLOW_1
                || sid == CSkillId.MOB_SLOW_18 || sid == CSkillId.MANA_DRAIN || sid == CSkillId.WIND_SHACKLE) {
            return !isErase;
        }

        return false;
    }

    public boolean isPcSummonPet(CSkillUse su, CCreature cha) {
        if (su == null || cha == null) return false;

        if (su.hdCalcType() == su.tfCalcTypePcPc()) return true;
        if (su.hdCalcType() != su.tfCalcTypePcNpc()) return false;

        if (cha instanceof CSummon) {
            return ((CSummon) cha).isExsistMaster();
        }
        return (cha instanceof CCompanion) || (cha instanceof CSupport);
    }
}
