// 언데드 대상에게 무기가 주는 추가 피해를 계산한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.shared.GameRandom;

public final class CUndeadBonusHelper {

    private CUndeadBonusHelper() {}

    public static final int MATERIAL_SILVER     = 14;
    public static final int MATERIAL_MITHRIL    = 17;
    public static final int MATERIAL_ORIHARUKON = 22;

    public static int calcBonus(User pc, int weaponMaterial, int weaponBless, int undeadType) {
        int damage = 0;

        final boolean isUndead13 = (undeadType == 1 || undeadType == 3);
        final boolean isUndead123 = (undeadType == 1 || undeadType == 2 || undeadType == 3);

        final boolean isMaterialBonusWeapon =
                (weaponMaterial == MATERIAL_SILVER
              || weaponMaterial == MATERIAL_MITHRIL
              || weaponMaterial == MATERIAL_ORIHARUKON);

        if (isMaterialBonusWeapon && isUndead13) {
            damage += GameRandom.nextInt(1, 21);
        }

        if (weaponBless == 0 && isUndead123) {
            damage += GameRandom.nextInt(1, 5);
        }

        if (pc.hasSkillEffect(CSkillId.HOLY_WEAPON) && isUndead13) {
            damage += 1;
        }
        return damage;
    }
}
