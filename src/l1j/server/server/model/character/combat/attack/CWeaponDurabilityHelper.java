// 타격 조건에 따라 무기 손상 여부를 판정하고 내구도를 차감한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.shared.GameRandom;

public final class CWeaponDurabilityHelper {

    private CWeaponDurabilityHelper() {}

    private static final int NORMAL_CHANCE = 5;
    private static final int BLESSED_CHANCE = 2;
    private static final int DAMAGE_SOUND_GFX = 10712;
    private static final int MSG_DURABILITY_DAMAGED = 268;

    public static void tryDamageWeaponDurability(
            final int calcType,
            final User pc,
            final CNPC targetNpc,
            final int weaponType,
            final int weaponBless,
            final CItem weapon
    ) {
        if (!isEligible(calcType, pc, targetNpc, weaponType, weapon)) return;

        final int chance = (weaponBless == 0) ? BLESSED_CHANCE : NORMAL_CHANCE;
        if (!rollPercent(chance)) return;

        applyDamage(pc, weapon);
    }

    private static boolean isEligible(
            final int calcType,
            final User pc,
            final CNPC targetNpc,
            final int weaponType,
            final CItem weapon
    ) {
        if (calcType != 2) return false;
        if (pc == null || targetNpc == null || weapon == null) return false;

        if (targetNpc.getNpcTemplate() == null || !targetNpc.getNpcTemplate().is_hard()) return false;

        if (weaponType == 0) return false;

        if (weapon.getItem() == null || weapon.getItem().get_canbedmg() == 0) return false;

        if (pc.hasSkillEffect(CSkillId.SOUL_OF_FLAME)) return false;

        return true;
    }

    private static boolean rollPercent(final int percent) {
        if (percent <= 0) return false;
        if (percent >= 100) return true;
        return GameRandom.nextInt(100) < percent;
    }

    private static void applyDamage(final User pc, final CItem weapon) {
        if (pc.getInventory().receiveDamage(weapon) == null) return;
        SC_ServerMessage.send(pc, MSG_DURABILITY_DAMAGED, weapon.getLogName());
        SC_SkillSound.send(pc, pc.getId(), DAMAGE_SOUND_GFX);
    }
}
