// 스킬 시전 절차를 실행하고 대상별 효과 처리를 조율한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.world.effect.CEffectSpawn;
import l1j.server.server.templates.CSkillData;

public enum SkillExecutor {
    INSTANCE;

    public void execute(CSkillUse su) {
        if (su == null) {
            return;
        }

        final CSkillData skill = su.exSkill();
        final CCreature user = su.hdUser();

        if (skill == null || user == null) {
            return;
        }

        final int skillId = su.hdSkillId();
        final User player = su.hdPlayer();

        final boolean detectionSkill = (skillId == CSkillId.DETECTION
                || skillId == CSkillId.IZE_BREAK
                || skillId == CSkillId.EYE_OF_DRAGON
                || skillId == CSkillId.COUNTER_DETECTION);

        if (!detectionSkill
                && player != null
                && player.isInvisble()) {

            final int t = skill.getType();

            if (t == CSkillData.TYPE_ATTACK
                    || t == CSkillData.TYPE_CURSE
                    || t == CSkillData.TYPE_PROBABILITY) {
                player.delInvis();
            }
        }

        if (skillId == CSkillId.LIFE_STREAM) {
            CEffectSpawn.getInstance().spawnEffect(
                    81169,
                    skill.getBuffDuration() * 1000,
                    su.exTargetX(),
                    su.exTargetY(),
                    user.getMapId());
            return;
        }

        if (skillId == CSkillId.FIRE_WALL) {
            CEffectSpawn.getInstance().doSpawnFireWall(user, su.exTargetX(), su.exTargetY());
            return;
        }

        su.exSetCounterMagicEnabled(!SkillUseHelper.isExceptCounterMagic(skillId));

        final CCreature primary = su.hdTarget();
        if ((skillId == CSkillId.SHOCK_STUN
                || skillId == CSkillId.BONE_BREAK
                || skillId == CSkillId.EMPIRE
                || skillId == CSkillId.DESPERADO)
                && user instanceof User) {
            if (su.hdSkillUseType() == CSkillUse.TYPE_NORMAL && player != null
                    && primary instanceof User target
                    && AreaBasedRule.eitherInSafetyZone(player, target)) {
                su.exResolveSafeZoneMeleeSkill(target);
                return;
            }
            if (primary != null) {
                primary.onAction(player);
            }
        }

        if (!TargetRules.INSTANCE.isTargetCalc(su, su.hdTarget())) {
            return;
        }

        final int targetCount = su.exTargetCount();
        for (int i = 0; i < targetCount; i++) {
            final CCreature target = su.exTargetAt(i);
            if (target == null) {
                continue;
            }

            final TargetSkillProcessor.Outcome out =
                    TargetSkillProcessor.INSTANCE.processOne(
                            su,
                            target,
                            su.exTargetCalcAt(i));

            if (out == TargetSkillProcessor.Outcome.RETURN_ALL) {
                su.exCompactTargets();
                return;
            }

            if (out == TargetSkillProcessor.Outcome.REMOVE_AND_CONTINUE) {
                su.exMarkTargetRemoved(i);
            }
        }

        su.exCompactTargets();

        if (detectionSkill) {
            su.hdDetection(player, true);
        }
    }
}
