// 카운터 배리어의 반격 발동 여부를 판정한다.
package l1j.server.server.model.character.combat.counterbarrier;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.shared.GameRandom;

public final class CounterBarrierProcEngine {
    private CounterBarrierProcEngine() {}

    public static boolean tryProc(User defender, boolean eligibleMelee, int configuredChance) {
        if (!eligibleMelee || defender == null || defender.isDead()
                || !defender.hasSkillEffect(CSkillId.COUNTER_BARRIER)
                || !CCreatureSkillMod.CanReactBySkill(defender)) return false;
        if (defender.getWeapon() == null || defender.getWeapon().getItem().getType() != 3)
            return false;
        final int veteran = defender.isPassive(PassiveID.COUNTER_BARRIER_VETERAN.toInt())
                && defender.getLevel() >= 85 ? defender.getLevel() - 85 : 0;
        final int chance = configuredChance + veteran;
        return chance >= 100 || (chance > 0
                && GameRandom.nextInt(100) < chance);
    }
}
