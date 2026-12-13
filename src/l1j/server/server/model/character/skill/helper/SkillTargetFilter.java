// 스킬 적용 조건에 맞지 않는 대상을 걸러낸다.
package l1j.server.server.model.character.skill.helper;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CSupport;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.templates.CSkillData;

public enum SkillTargetFilter {
    INSTANCE;

    public boolean isTarget(CSkillUse su, CCreature cha) {
        if (su == null || cha == null) return false;

        final CSkillData skill = su.tfSkill();
        if (skill == null) return false;

        final int skillId = su.tfSkillId();
        final int calcType = su.tfCalcType();

        final CCreature user = su.tfUser();
        if (user == null) return false;

        final User player = su.tfPlayer();
        final CNPC npc = su.tfNpc();
        final CCreature firstTarget = su.tfTarget();

        if (cha instanceof User) {
            if (((User) cha).isGhost()) return false;
        }

        if (cha instanceof CDoor) {
            final int mhp = cha.getMaxHp();
            if (mhp == 0 || mhp == 1) return false;
        }

        boolean ok = su.tfBaseTargetByTargetTo(cha);
        final boolean isAttackSkill = su.tfIsAttackSkill();

        if (isAttackSkill && calcType == su.tfCalcTypeNpcPc()) {
            if (!su.tfIsPcOrControllable(cha)) return false;
        }

        if (isAttackSkill && calcType == su.tfCalcTypeNpcNpc()
                && (user instanceof CMonster) && (cha instanceof CMonster)) {
            return false;
        }

        if (calcType == su.tfCalcTypePcNpc()
                && firstTarget instanceof CNPC
                && !su.tfIsControllable(firstTarget)
                && (su.tfIsPcOrControllable(cha) || cha instanceof CSupport)) {
            return false;
        }

        if (isAttackSkill && calcType == su.tfCalcTypeNpcPc()) {
            final int userMasterId = su.tfGetMasterIdOrZero(user);
            if (userMasterId != 0 && cha.getId() == userMasterId) return false;
            if (cha instanceof User && AreaBasedRule.isSafetyZone(cha)) return false;
        }

        if (skill.getType() == CSkillData.TYPE_ATTACK && cha.getId() == user.getId()) return false;

        if (cha.getId() == user.getId() && skillId == CSkillId.HEAL_ALL) return false;

        if (cha.getId() == user.getId() && skillId != CSkillId.HEAL_ALL) {
            final int to = skill.getTargetTo();
            if (((to & CSkillData.TARGET_TO_PC) == CSkillData.TARGET_TO_PC)
                    || ((to & CSkillData.TARGET_TO_CLAN) == CSkillData.TARGET_TO_CLAN)
                    || ((to & CSkillData.TARGET_TO_PARTY) == CSkillData.TARGET_TO_PARTY)) {
                return true;
            }
        }

        if (user instanceof User && isAttackSkill && !su.tfIsPK()) {
            final int myId = (player != null ? player.getId() : 0);
            if (myId != 0) {
                final int targetMasterId = su.tfGetMasterIdOrZero(cha);
                if (targetMasterId != 0 && targetMasterId == myId) return false;
            }
        }

        if (isAttackSkill && !su.tfIsPK() && (cha instanceof User) && !(cha instanceof CMonster)) {
            final User enemy = (User) cha;

            if (skillId == CSkillId.COUNTER_DETECTION
            		&& player.getId() != enemy.getId()
                    && !AreaBasedRule.isSafetyZone(enemy)
                    && (enemy.hasSkillEffect(CSkillId.INVISIBILITY) || enemy.hasSkillEffect(CSkillId.BLIND_HIDING))) {
                return true;
            }

            if (player != null) {
                if (War.isSameWar(player.getClan(), enemy.getClan())) {
                    return CCastleLocation.checkInAllWarArea(enemy.getX(), enemy.getY(), enemy.getMapId());
                }
            }

            if (npc == null && !(user instanceof CNPC)) return false;
        }

        if (!skill.getIsThrough() && !user.glanceCheck(cha.getX(), cha.getY())) {
            if (skill.getType() != CSkillData.TYPE_CHANGE && skill.getType() != CSkillData.TYPE_RESTORE) {
                su.tfSetGlanceCheckFail(true);
                return false;
            }
        }

        if (cha.hasSkillEffect(CSkillId.ICE_LANCE) && SkillUseHelper.isIceLanceBlockedDebuff(skillId)) return false;
        if (cha.hasSkillEffect(CSkillId.EARTH_BIND) && skillId != CSkillId.CANCELLATION
                && !(skillId == CSkillId.IMMUNE_TO_HARM && cha instanceof User)) return false;

        if (cha.hasSkillEffect(CSkillId.MOB_BASILL) && skillId == CSkillId.MOB_BASILL) return false;
        if (cha.hasSkillEffect(CSkillId.MOB_COCA) && skillId == CSkillId.MOB_COCA) return false;

        if (!(cha instanceof CMonster)
                && (skillId == CSkillId.TAMING_MONSTER || skillId == CSkillId.CREATE_ZOMBIE)) return false;

        if (cha.isDead()) {
            if (skillId != CSkillId.CREATE_ZOMBIE && skillId != CSkillId.RESURRECTION
                    && skillId != CSkillId.GREATER_RESURRECTION && skillId != CSkillId.CALL_OF_NATURE) {
                return false;
            }
            if ((cha instanceof CControlTower || cha instanceof CDoor)) return false;
        } else {
            if (skillId == CSkillId.CREATE_ZOMBIE || skillId == CSkillId.RESURRECTION
                    || skillId == CSkillId.GREATER_RESURRECTION || skillId == CSkillId.CALL_OF_NATURE) {
                return false;
            }
        }

        if (cha instanceof User) {
            final User pc = (User) cha;
            if (pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)) {
                return SkillUseHelper.isAbsoluteBarrierAllowed(skillId);
            }
        }

        if (cha instanceof CNPC) {
            final int hiddenStatus = ((CNPC) cha).getHiddenStatus();
            if (hiddenStatus == CNPC.HIDDEN_STATUS_SINK) {
                return SkillUseHelper.isNpcSinkAllowed(skillId);
            } else if (hiddenStatus == CNPC.HIDDEN_STATUS_FLY) {
                return false;
            }
        }

        if (calcType == su.tfCalcTypePcPc() && (cha instanceof User)) {
            try {
                final int to = skill.getTargetTo();
                final User tpc = (User) cha;

                if ((to & CSkillData.TARGET_TO_CLAN) == CSkillData.TARGET_TO_CLAN) {
                    if (player != null && player.getClanid() != 0 && player.getClanid() == tpc.getClanid()) return true;
                }
                if ((to & CSkillData.TARGET_TO_PARTY) == CSkillData.TARGET_TO_PARTY) {
                    if (player != null && player.getParty() != null && player.getParty().isMember(tpc)) return true;
                }
            } catch (Throwable ignore) {
                return false;
            }
        }

        return ok;
    }
}
