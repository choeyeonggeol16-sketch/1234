package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.shared.GameRandom;

/**
 * 무기 재질/축복/홀리 옵션에 의한 추가 데미지 계산 헬퍼.
 * 
 * 1) 재질(은/미스릴/오리) + 언데드(1 or 3)면 주야간 1~20 추가
 * 2) 축복(bless==0) + 언데드(1 or 2 or 3)면 1~4 추가
 * 3) 홀리 웨폰 + 언데드(1 or 3)면 1 추가
 */
public final class L1UndeadBonusHelper {

    private L1UndeadBonusHelper() {}

    public static final int MATERIAL_SILVER     = 14;
    public static final int MATERIAL_MITHRIL    = 17;
    public static final int MATERIAL_ORIHARUKON = 22;

    public static int calcBonus(L1PcInstance pc, int weaponMaterial, int weaponBless, int undeadType) {
        int damage = 0;

        final boolean isUndead13 = (undeadType == 1 || undeadType == 3);
        final boolean isUndead123 = (undeadType == 1 || undeadType == 2 || undeadType == 3);

        // 1) 재질 보너스 (은/미스릴/오리) AND (언데드 1/3)
        final boolean isMaterialBonusWeapon =
                (weaponMaterial == MATERIAL_SILVER
              || weaponMaterial == MATERIAL_MITHRIL
              || weaponMaterial == MATERIAL_ORIHARUKON);

        if (isMaterialBonusWeapon && isUndead13) {
            damage += GameRandom.nextInt(1, 21);
        }

        // 2) 축복 보너스 (bless==0) AND (언데드 1/2/3) -> 1~4
        if (weaponBless == 0 && isUndead123) {
            damage += GameRandom.nextInt(1, 5);
        }

        // 3) 홀리 고정추가 (언데드 1/3)
        if (pc.hasSkillEffect(L1SkillId.HOLY_WEAPON) && isUndead13) {
            damage += 1;
        }
        return damage;
    }
}
