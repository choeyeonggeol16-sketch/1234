// 근접 피격 시 인페르노의 발동 여부와 피해 배율을 추첨한다.
package l1j.server.server.model.character.combat.inferno;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.shared.GameRandom;

public final class InfernoProcEngine {
    private InfernoProcEngine() {}

    public static int rollStep(User defender, boolean eligibleMelee, int chance) {
        if (!eligibleMelee || defender == null || defender.isDead()
                || !defender.hasSkillEffect(CSkillId.INFERNO)
                || !CCreatureSkillMod.CanReactBySkill(defender)) return 0;
        final CItem weapon = defender.getWeapon();
        if (weapon == null || weapon.getItem().getType() != 1) return 0;
        if (chance <= 0 || (chance < 100
                && GameRandom.nextInt(100) >= chance)) return 0;
        return GameRandom.nextInt(4) + 1;
    }
}
