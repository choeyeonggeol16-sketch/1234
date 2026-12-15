// 스킬 대상 한 명에 대해 성공 여부와 효과를 처리한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CSkillFunc;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillEffectActivation;
import l1j.server.server.model.character.skill.CSkillEffect_i_heal;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.helper.SkillGfxHelper;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.templates.CSkillData;

public enum TargetSkillProcessor {

    INSTANCE;

    public enum Outcome {
        CONTINUE,
        REMOVE_AND_CONTINUE,
        RETURN_ALL
    }

    public Outcome processOne(final CSkillUse su, final CCreature target, final boolean calcOk) {

        if (su == null) return Outcome.CONTINUE;
        if (target == null) return Outcome.REMOVE_AND_CONTINUE;

        if (!calcOk) return Outcome.CONTINUE;

        final CSkillData skill = su.exSkill();
        if (skill == null) return Outcome.CONTINUE;

        final CCreature user = su.hdUser();
        if (user == null) return Outcome.CONTINUE;

        final User player = su.hdPlayer();
        final int skillId = su.hdSkillId();
        final int skillType = skill.getType();
        final int targetId = target.getId();
        final int userId = user.getId();
        final int calcType = su.hdCalcType();

        final boolean isAttack = skillType == CSkillData.TYPE_ATTACK;
        final boolean isCurseOrProb = skillType == CSkillData.TYPE_CURSE || skillType == CSkillData.TYPE_PROBABILITY;
        final boolean targetIsPc = target instanceof User;

        if (!TargetRules.INSTANCE.isTargetCalc(su, target)) {
            return Outcome.CONTINUE;
        }

        su.hdResetTargetCommit();

        if (targetIsPc && su.hdGetBuffIconDuration() == 0) {
            su.exSetBuffIconDurationSec(su.exBuffIconDurationSec());
        }

        if (isCurseOrProb && TargetRules.INSTANCE.isTargetFailure(su, target)) {
            return Outcome.REMOVE_AND_CONTINUE;
        }

        SkillUseHelper.deleteRepeatedSkills(target, skillId);

        if (isAttack && userId != targetId) {
            final boolean stackingAttack = CSkillFunc.isMagicStackEligible(su, target, skillId)
                    && SkillUseHelper.isMagicStackableAttack(skillId, skillType);
            if (CounterMagicService.INSTANCE.consumeIfPresent(su.exIsCounterMagicEnabled(), target,
                    stackingAttack ? user : null)) {
                return (skillId == CSkillId.FIREBALL || skillId == CSkillId.NPC_ASITAGIO_FIREBALL)
                        ? Outcome.CONTINUE : Outcome.REMOVE_AND_CONTINUE;
            }
        }

        final int undeadType = SkillCalc.INSTANCE.resolveUndeadType(target);

        int dmg = 0;

        if (isCurseOrProb) {
            final boolean success = SkillCalc.INSTANCE.calcProbability(su, target);
            if (!success) {
                return Outcome.REMOVE_AND_CONTINUE;
            }
            if (CounterMagicService.INSTANCE.consumeIfPresent(su.exIsCounterMagicEnabled(), target)) {
                return Outcome.REMOVE_AND_CONTINUE;
            }
        } else {
            dmg = SkillCalc.INSTANCE.calcDamage(su, target);
        }

        if (RecastPolicy.INSTANCE.refreshAndSkipFurther(su, target)) {
            return Outcome.CONTINUE;
        }

        final int hd = CSkillEffectActivation.dispatch(su, target, undeadType, null);

        if (hd == CSkillEffectActivation.HD_RETURN) return Outcome.RETURN_ALL;
        if (hd == CSkillEffectActivation.HD_CONTINUE) return Outcome.CONTINUE;
        if (hd == CSkillEffectActivation.HD_NOT_HANDLED) su.hdClearOverrides();

        if (skillType == CSkillData.TYPE_HEAL && calcType == su.tfCalcTypePcNpc()) {
            if (undeadType == 1) {
                dmg *= -1;
            } else if (undeadType == 3) {
                dmg = 0;
            }
        }

        if ((target instanceof CControlTower || target instanceof CDoor) && dmg < 0) {
            dmg = 0;
        }

        final int hdDamage = su.hdGetDamage();
        final int hdDrain = su.hdGetDrainMana();

        final boolean hasDamageOverride = hdDamage != Integer.MIN_VALUE;
        final int finalDmg = hasDamageOverride ? hdDamage : dmg;
        final int finalDrain = hdDrain != Integer.MIN_VALUE ? hdDrain : 0;
        final boolean appliesCalculatedAttack = hasDamageOverride ? su.hdHasCalculatedDamage()
                : isAttack && userId != targetId && (skillId != CSkillId.HOWL || !(user instanceof User));
        su.exSetCriticalDamage(appliesCalculatedAttack && su.exIsCriticalDamage());

        final boolean showDamageMotion = isAttack && userId != targetId;
        final boolean isSingleAttackCast = showDamageMotion && player != null
                && skill.getArea() == 0 && "attack".equals(skill.getTarget());

        if (isSingleAttackCast) {
            SkillGfxHelper.sendSingleAttackCast(su, target, finalDmg);
        }

        if ((finalDmg != 0 || finalDrain != 0) && !SkillUseHelper.isCommitSkipSkill(skillId)) {
            CSkillFunc.applyDamageToTarget(su, target, finalDmg, finalDrain, showDamageMotion, appliesCalculatedAttack,
                    CSkillEffect_i_heal.isHpDrainSkill(skillId));
        }

        if (targetIsPc) {
            PcAfterEffect.INSTANCE.onAffected(su, (User) target);
        }

        if (hd != CSkillEffectActivation.HD_HANDLED_WITHOUT_TIMER) su.exAddMagicList(target, false);

        if (targetIsPc) target.refreshLight();

        return Outcome.CONTINUE;
    }
}
