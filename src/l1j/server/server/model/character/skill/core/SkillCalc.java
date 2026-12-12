package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CSkillFunc;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillEffect_i_heal;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.templates.CSkillData;

public enum SkillCalc {
    INSTANCE;

    // =========================================================
    // ATTACK / HEAL damage
    // =========================================================
    public int calcDamage(final CSkillUse su, final CCreature target) {
        if (su == null || target == null) return 0;

        final CSkillData skill = su.exSkill();
        if (skill == null) return 0;

        final CCreature user = su.hdUser();
        if (user == null) return 0;

        final int skillId = su.hdSkillId();
        final int skillType = skill.getType();

        // =====================================================
        // ATTACK
        // =====================================================
        if (skillType == CSkillData.TYPE_ATTACK && user.getId() != target.getId()) {
            final int damage = switch (skillId) {
                // Counter Detection calculates affected player damage after Erase Magic is cleared.
                case CSkillId.COUNTER_DETECTION -> 0;
                case CSkillId.HOWL -> user instanceof User
                        ? skill.getDamageValue() : CSkillFunc.calcMagicAttackDamage(su, target, skillId);
                default -> CSkillFunc.calcMagicAttackDamage(su, target, skillId);
            };

            if (SkillUseHelper.shouldRemoveEraseOnAttack(skillId)) {
                SkillUseHelper.removeEraseMagicIfPresent(target);
            }
            return damage;
        }

        if (skillType == CSkillData.TYPE_HEAL) {
            return CSkillEffect_i_heal.damageDelta(su.skillSnapshot(), user, target, skillId, su.getLeverage());
        }

        return 0;
    }


    // =========================================================
    // CURSE / PROBABILITY
    // =========================================================
    public boolean calcProbability(final CSkillUse su, final CCreature target) {
        if (su == null || target == null) return false;

        final CSkillData skill = su.exSkill();
        if (skill == null) return false;

        final int skillType = skill.getType();
        if (skillType != CSkillData.TYPE_CURSE && skillType != CSkillData.TYPE_PROBABILITY) {
            return false;
        }

        final int skillId = su.hdSkillId();
        final CCreature user = su.hdUser();
        final boolean success = CSkillFunc.calcProbabilityMagic(su, target, skillId);

        // =====================================================
        // PinkName
        // =====================================================
        if (target instanceof User && user instanceof User) {
            User.OnVioletAction((User) target, user);
        }

        // =====================================================
        // ERASE 제거
        // =====================================================
        if (skillId != CSkillId.ERASE_MAGIC && skillId != CSkillId.EARTH_BIND) {
            SkillUseHelper.removeEraseMagicIfPresent(target);
        }

        // =====================================================
        // 수면 / 팬텀 제거
        // =====================================================
        if (skillId != CSkillId.FOG_OF_SLEEPING) {
            target.removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
        }

        if (skillId != CSkillId.PHANTASM) {
            target.removeSkillEffect(CSkillId.PHANTASM);
        }

        // =====================================================
        // 실패
        // =====================================================
        if (!success) {
            if (skillId == CSkillId.FOG_OF_SLEEPING && target instanceof User) {
                SC_ServerMessage.send(((User) target), 297);
            }
            return false;
        }

        return true;
    }

    // =========================================================
    // Undead
    // =========================================================
    public int resolveUndeadType(final CCreature target) {
        if (target instanceof CMonster) {
            try {
                return ((CMonster) target).getNpcTemplate().get_undead();
            } catch (Throwable ignore) {}
        }
        return 0;
    }
}
