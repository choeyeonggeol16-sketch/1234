package l1j.server.server.model.character.skill.helper;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CSupport;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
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

        // ghost 제외
        if (cha instanceof User) {
            if (((User) cha).isGhost()) return false;
        }

        // 문 HP 0/1 제외
        if (cha instanceof CDoor) {
            final int mhp = cha.getMaxHp();
            if (mhp == 0 || mhp == 1) return false;
        }

        boolean ok = su.tfBaseTargetByTargetTo(cha);
        final boolean isAttackSkill = su.tfIsAttackSkill();

        // NPC가 PC를 공격할 때: 펫/소환/동료만 허용
        if (isAttackSkill && calcType == su.tfCalcTypeNpcPc()) {
            if (!su.tfIsPcOrControllable(cha)) return false;
        }

        // 몬스터 vs 몬스터 공격 금지
        if (isAttackSkill && calcType == su.tfCalcTypeNpcNpc()
                && (user instanceof CMonster) && (cha instanceof CMonster)) {
            return false;
        }

        // Doll projections are CWorldObject, not generic creature skill targets.

        // PC가 NPC에게 쓸 때(컨트롤 불가 NPC): PC/컨트롤 대상/서포트 제외
        if (calcType == su.tfCalcTypePcNpc()
                && firstTarget instanceof CNPC
                && !su.tfIsControllable(firstTarget)
                && (su.tfIsPcOrControllable(cha) || cha instanceof CSupport)) {
            return false;
        }

        // NPC가 PC를 공격할 때: 마스터/세이프존 예외
        if (isAttackSkill && calcType == su.tfCalcTypeNpcPc()) {
            final int userMasterId = su.tfGetMasterIdOrZero(user);
            if (userMasterId != 0 && cha.getId() == userMasterId) return false;
            if (cha instanceof User && AreaBasedRule.isSafetyZone(cha)) return false;
        }

        // 공격스킬 자기 자신 타겟 금지
        if (skill.getType() == CSkillData.TYPE_ATTACK && cha.getId() == user.getId()) return false;

        // HEAL_ALL 자기 자신 금지
        if (cha.getId() == user.getId() && skillId == CSkillId.HEAL_ALL) return false;

        // 자기 자신에게 버프류 허용(타겟To 플래그 기반)
        if (cha.getId() == user.getId() && skillId != CSkillId.HEAL_ALL) {
            final int to = skill.getTargetTo();
            if (((to & CSkillData.TARGET_TO_PC) == CSkillData.TARGET_TO_PC)
                    || ((to & CSkillData.TARGET_TO_CLAN) == CSkillData.TARGET_TO_CLAN)
                    || ((to & CSkillData.TARGET_TO_PARTY) == CSkillData.TARGET_TO_PARTY)) {
                return true;
            }
        }

        // PC 공격스킬인데 PK 아니면: 내 소환/펫/동료는 제외
        if (user instanceof User && isAttackSkill && !su.tfIsPK()) {
            final int myId = (player != null ? player.getId() : 0);
            if (myId != 0) {
                final int targetMasterId = su.tfGetMasterIdOrZero(cha);
                if (targetMasterId != 0 && targetMasterId == myId) return false;
            }
        }

        // 공격스킬인데 PK 아니고 대상이 PC이면: 기본적으로 불가(예외만 허용)
        if (isAttackSkill && !su.tfIsPK() && (cha instanceof User) && !(cha instanceof CMonster)) {
            final User enemy = (User) cha;

            // 카운터 디텍션 예외
            if (skillId == CSkillId.COUNTER_DETECTION
            		&& player.getId() != enemy.getId()
                    && !AreaBasedRule.isSafetyZone(enemy)
                    && (enemy.hasSkillEffect(CSkillId.INVISIBILITY) || enemy.hasSkillEffect(CSkillId.BLIND_HIDING))) {
                return true;
            }

            // 전쟁 중 같은 편 처리
            if (player != null) {
                if (War.isSameWar(player.getClan(), enemy.getClan())) {
                    return CCastleLocation.checkInAllWarArea(enemy.getX(), enemy.getY(), enemy.getMapId());
                }
            }

            // PC가 PC를 평시 공격하려는 케이스 차단(기존 조건 유지)
            if (npc == null && !(user instanceof CNPC)) return false;
        }

        // 관통 아니면 glanceCheck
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

        // 테이밍/좀비는 몬스터만
        if (!(cha instanceof CMonster)
                && (skillId == CSkillId.TAMING_MONSTER || skillId == CSkillId.CREATE_ZOMBIE)) return false;

        // 사망/부활류 조건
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

        // 절대방어
        if (cha instanceof User) {
            final User pc = (User) cha;
            if (pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)) {
                return SkillUseHelper.isAbsoluteBarrierAllowed(skillId);
            }
        }

        // NPC 숨김 상태
        if (cha instanceof CNPC) {
            final int hiddenStatus = ((CNPC) cha).getHiddenStatus();
            if (hiddenStatus == CNPC.HIDDEN_STATUS_SINK) {
                return SkillUseHelper.isNpcSinkAllowed(skillId);
            } else if (hiddenStatus == CNPC.HIDDEN_STATUS_FLY) {
                return false;
            }
        }

        // PC->PC 타겟To(클랜/파티) 예외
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
