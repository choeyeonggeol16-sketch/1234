package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CClanJoin;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.map.CMap;
import l1j.server.server.templates.CSkillData;

public enum SkillUseInitializer {
    INSTANCE;

    public boolean init(
            CSkillUse su,
            User player,
            int skillId,
            int targetId,
            int x,
            int y,
            String message,
            int time,
            int type,
            CCreature attacker) {

    	if (su == null || (player == null && attacker == null)) {
    	    return false;
    	}

        su.resetStateForCheck();
        su.setCheckedUseSkill(true);

        // 스킬 세팅
        if (!su.initSkill(skillId, x, y, time, type, attacker instanceof CNPC)) {
            return false;
        }

        // 스킬 정보
        final CSkillData skill = su.exSkill();
        if (skill == null) {
            return false;
        }

        final String skillTarget = skill.getTarget();
        if (skillTarget == null) {
            return false;
        }

        // 사용자 세팅
        if (!su.setupUser(player, attacker)) {
            return false;
        }

        // 기본 타겟 정보
        su.setupTargetBasics(skillTarget, targetId);

        final boolean groundSkill = su.isGroundSkill(skillId);
        if (groundSkill && attacker == null
                && (type == CSkillUse.TYPE_NORMAL || type == CSkillUse.TYPE_SPELLSC)
                && !canPlaceGroundSkill(player, skillId, skill, su.exTargetX(), su.exTargetY())) {
            return false;
        }

        // 타입별 사용 가능 체크
        if (!SkillUsabilityPolicy.INSTANCE.checkUsabilityByType(su, type)) {
            return false;
        }

        /*
         * 지면 스킬
         *
         * FIRE_WALL / LIFE_STREAM 은
         * 월드 오브젝트 target resolve가 필요 없음.
         */
        if (groundSkill) {
            su.exSetCalcTypeForGround();
            return true;
        }

        // 실제 타겟 오브젝트 resolve
        if (!resolveTargetObject(su)) {
            return false;
        }

        if (skillId == CSkillId.ARMOR_BRAKE && attacker == null
                && (!(su.hdTarget() instanceof User victim) || victim == player
                    || victim.isDead() || victim.isInvisble() || victim.getMap() != player.getMap()
                    || player.getTileLineDistance(victim) > 1)) {
            return false;
        }

        // calcType 결정
        su.determineCalcTypeAndTargetNpc(skillTarget);

        // 컴패니언 buff 금지
        if (!checkCompanionBuffForbidden(su, skillTarget)) {
            return false;
        }

        // 북마크 / 아이템 대상 정보
        su.applyBookmarksAndItemTarget(
                targetId,
                x,
                y);

        // PK 플래그
        setPkFlagIfNeeded(
                su,
                skillTarget);

        su.makeTargetList();

        if (su.exTargetsEmpty()
                && (su.hdUser() instanceof CNPC || skillId == CSkillId.ARMOR_BRAKE)) {

            return false;
        }

        return true;
    }

    public static boolean canPlaceGroundSkill(User player, int skillId, CSkillData skill, int x, int y) {
        final CMap map = player.getMap();
        if (map == null || !map.isInMap(x, y)) return false;
        // Fire Wall derives its direction from the selected tile and limits the path itself.
        if (skillId == CSkillId.FIRE_WALL) return true;
        final double range = skill.getRanged() < 0 ? 15D : skill.getRanged();
        return player.getLineDistance(x, y) <= range + 4.5D;
    }

    /**
     * targetId -> 실제 CCreature resolve
     */
    private boolean resolveTargetObject(CSkillUse su) {
        final int targetId = su.hdTargetId();

        if (targetId == 0) {
            return false;
        }

        final CWorldObject obj =
                CWorld.getInstance().findObject(targetId);

        if (obj == null) {
            return false;
        }

        // 아이템은 스킬 캐릭터 타겟이 아님
        if (obj instanceof CItem) {
            return false;
        }

        // 혈맹 가입 관련 객체 제외
        if (obj instanceof CClanJoin) {
            return false;
        }

        if (!(obj instanceof CCreature)) {
            return false;
        }

        su.exSetResolvedTarget(
                (CCreature) obj);

        return true;
    }

    /**
     * 컴패니언에는 일반 buff 타겟 금지.
     */
    private boolean checkCompanionBuffForbidden(
            CSkillUse su,
            String skillTarget) {

        final CNPC targetNpc =
                su.exTargetNpc();

        if (targetNpc instanceof CCompanion) {
            return !"buff".equals(skillTarget);
        }

        return true;
    }

    /**
     * 공격 대상이 일반 몬스터가 아닌 경우
     * PvP 성격의 스킬로 표시.
     */
    private void setPkFlagIfNeeded(
            CSkillUse su,
            String skillTarget) {

        final CCreature user =
                su.hdUser();

        final CCreature target =
                su.hdTarget();

        if (user == null || target == null) {
            return;
        }

        if (!(target instanceof CMonster)
                && "attack".equals(skillTarget)
                && user.getId() != su.hdTargetId()) {

            su.exSetPK(true);
        }
    }
}
