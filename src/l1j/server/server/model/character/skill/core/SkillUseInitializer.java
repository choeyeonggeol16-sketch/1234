// 시전 대상과 지면 설치 가능 여부 등 스킬 실행에 필요한 정보를 준비한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CClanJoin;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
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

        if (!su.initSkill(skillId, x, y, time, type, attacker instanceof CNPC)) {
            return false;
        }

        final CSkillData skill = su.exSkill();
        if (skill == null) {
            return false;
        }

        final String skillTarget = skill.getTarget();
        if (skillTarget == null) {
            return false;
        }

        if (!su.setupUser(player, attacker)) {
            return false;
        }

        su.setupTargetBasics(skillTarget, targetId);

        final boolean groundSkill = su.isGroundSkill(skillId);
        if (groundSkill && attacker == null
                && (type == CSkillUse.TYPE_NORMAL || type == CSkillUse.TYPE_SPELLSC)
                && !canPlaceGroundSkill(player, skillId, skill, su.exTargetX(), su.exTargetY())) {
            return false;
        }

        if (!SkillUsabilityPolicy.INSTANCE.checkUsabilityByType(su, type)) {
            return false;
        }

        if (groundSkill) {
            su.exSetCalcTypeForGround();
            return true;
        }

        if (!resolveTargetObject(su)) {
            return false;
        }

        if (skillId == CSkillId.ARMOR_BRAKE && attacker == null
                && (!(su.hdTarget() instanceof User victim) || victim == player
                    || victim.isDead() || victim.isInvisble() || victim.getMap() != player.getMap()
                    || player.getTileLineDistance(victim) > 1)) {
            return false;
        }

        su.determineCalcTypeAndTargetNpc(skillTarget);

        if (!checkCompanionBuffForbidden(su, skillTarget)) {
            return false;
        }

        su.applyBookmarksAndItemTarget(
                targetId,
                x,
                y);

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
        if (skillId == CSkillId.FIRE_WALL) return true;
        final double range = skill.getRanged() < 0 ? 15D : skill.getRanged();
        return player.getLineDistance(x, y) <= range + 4.5D;
    }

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

        if (obj instanceof CItem) {
            return false;
        }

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

    private boolean checkCompanionBuffForbidden(
            CSkillUse su,
            String skillTarget) {

        final CNPC targetNpc =
                su.exTargetNpc();

        if (targetNpc instanceof CPet) {
            return !"buff".equals(skillTarget);
        }

        return true;
    }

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
