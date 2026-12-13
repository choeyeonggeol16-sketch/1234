package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CSkillFunc;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.CSkillEffectActivation;
import l1j.server.server.model.character.skill.CSkillEffect_i_heal;
import l1j.server.server.model.character.skill.helper.SkillGfxHelper;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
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

        // =====================================================
        // 실제 계산 가능 대상인가
        // calcOk와 다른 의미이므로 유지.
        // =====================================================
        if (!TargetRules.INSTANCE.isTargetCalc(su, target)) {
            return Outcome.CONTINUE;
        }

        // =====================================================
        // Handler override reset
        // =====================================================
        su.hdResetTargetCommit();

        // =====================================================
        // Buff icon duration
        // =====================================================
        if (targetIsPc && su.hdGetBuffIconDuration() == 0) {
            su.exSetBuffIconDurationSec(su.exBuffIconDurationSec());
        }

        // =====================================================
        // CURSE / PROBABILITY 대상 실패 판정
        // =====================================================
        if (isCurseOrProb && TargetRules.INSTANCE.isTargetFailure(su, target)) {
            return Outcome.REMOVE_AND_CONTINUE;
        }

        // =====================================================
        // 재시전 전 기존 효과 삭제
        // =====================================================
        SkillUseHelper.deleteRepeatedSkills(target, skillId);

        // =====================================================
        // ATTACK Counter Magic
        // =====================================================
        if (isAttack && userId != targetId) {
            final boolean stackingAttack = CSkillFunc.isMagicStackEligible(su, target, skillId)
                    && SkillUseHelper.isMagicStackableAttack(skillId, skillType);
            if (CounterMagicService.INSTANCE.consumeIfPresent(su.exIsCounterMagicEnabled(), target,
                    stackingAttack ? user : null)) {
                // Fireball needs its area target even when the shield prevents damage.
                return skillId == CSkillId.FIREBALL ? Outcome.CONTINUE : Outcome.REMOVE_AND_CONTINUE;
            }
        }

        // =====================================================
        // Undead
        // =====================================================
        final int undeadType = SkillCalc.INSTANCE.resolveUndeadType(target);

        // =====================================================
        // 기본 계산
        // =====================================================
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

        // =====================================================
        // Recast
        // =====================================================
        if (RecastPolicy.INSTANCE.refreshAndSkipFurther(su, target)) {
            return Outcome.CONTINUE;
        }

        // =====================================================
        // Skill Handler
        // =====================================================
        final int hd = CSkillEffectActivation.dispatch(su, target, undeadType, null);

        if (hd == CSkillEffectActivation.HD_RETURN) return Outcome.RETURN_ALL;
        if (hd == CSkillEffectActivation.HD_CONTINUE) return Outcome.CONTINUE;
        if (hd == CSkillEffectActivation.HD_NOT_HANDLED) su.hdClearOverrides();

        // =====================================================
        // HEAL undead 처리
        // =====================================================
        if (skillType == CSkillData.TYPE_HEAL && calcType == su.tfCalcTypePcNpc()) {
            if (undeadType == 1) {
                dmg *= -1;
            } else if (undeadType == 3) {
                dmg = 0;
            }
        }

        // =====================================================
        // Tower / Door 음수 damage 방지
        // =====================================================
        if ((target instanceof CControlTower || target instanceof CDoor) && dmg < 0) {
            dmg = 0;
        }

        // =====================================================
        // Handler override
        // =====================================================
        final int hdDamage = su.hdGetDamage();
        final int hdDrain = su.hdGetDrainMana();

        final boolean hasDamageOverride = hdDamage != Integer.MIN_VALUE;
        final int finalDmg = hasDamageOverride ? hdDamage : dmg;
        final int finalDrain = hdDrain != Integer.MIN_VALUE ? hdDrain : 0;
        final boolean appliesCalculatedAttack = hasDamageOverride ? su.hdHasCalculatedDamage()
                : isAttack && userId != targetId && (skillId != CSkillId.HOWL || !(user instanceof User));
        su.exSetCriticalDamage(appliesCalculatedAttack && su.exIsCriticalDamage());

        // =====================================================
        // 단일 공격 hit/miss GFX
        // =====================================================
        final boolean showDamageMotion = isAttack && userId != targetId;
        final boolean isSingleAttackCast = showDamageMotion && player != null
                && skill.getArea() == 0 && "attack".equals(skill.getTarget());

        if (isSingleAttackCast) {
            SkillGfxHelper.sendSingleAttackCast(su, target, finalDmg);
        }

        // =====================================================
        // Magic commit
        // =====================================================
        if ((finalDmg != 0 || finalDrain != 0) && !SkillUseHelper.isCommitSkipSkill(skillId)) {
            CSkillFunc.applyDamageToTarget(su, target, finalDmg, finalDrain, showDamageMotion, appliesCalculatedAttack,
                    CSkillEffect_i_heal.isHpDrainSkill(skillId));
        }

        // =====================================================
        // PC 후처리
        // =====================================================
        if (targetIsPc) {
            PcAfterEffect.INSTANCE.onAffected(su, (User) target);
        }

        // =====================================================
        // Magic effect
        // =====================================================
        if (hd != CSkillEffectActivation.HD_HANDLED_WITHOUT_TIMER) su.exAddMagicList(target, false);

        // =====================================================
        // Light refresh
        // =====================================================
        if (targetIsPc) target.refreshLight();

        return Outcome.CONTINUE;
    }
}
