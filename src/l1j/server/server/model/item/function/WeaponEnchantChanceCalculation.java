// 무기 종류와 강화 단계에 따른 강화 성공 확률을 계산한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.item.enchant.CEnchantOptionDB.Kind;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class WeaponEnchantChanceCalculation {
    private static final String[] NORMAL_LEVEL_SETTINGS = {
            "무기1", "무기2", "무기3", "무기4", "무기5", "무기6", "무기7", "무기8", "무기9"
    };
    private static final String[] SAFE_ZERO_LEVEL_SETTINGS = {
            "안전무기1", "안전무기2", "안전무기3", "안전무기4", "안전무기5", "안전무기6", "안전무기7",
            "안전무기8", "안전무기9", "안전무기10", "안전무기11", "안전무기12", "안전무기13",
            "안전무기14", "안전무기15"
    };

    private WeaponEnchantChanceCalculation() {}

    static int calculate(CEnchantOptionDB options, User pc, int weaponId,
                         int safeEnchant, int level, int roll) {
        String[] settings = safeEnchant == 0 ? SAFE_ZERO_LEVEL_SETTINGS : NORMAL_LEVEL_SETTINGS;
        int index = safeEnchant == 0 ? level : level - 6;
        int bonus = options.bonus(Kind.WEAPON, weaponId, level, options.setting("ENCHANT_CHANCE_WEAPON"));
        int chance = index >= 0 && index < settings.length ? options.setting(settings[index]) + bonus : 0;

        if (pc.isGm()) {
            SC_SystemMessage.send(pc, "\\aA확률 : [\\aG " + chance + " \\aA ]");
            SC_SystemMessage.send(pc, "\\aA찬스 : [\\aG " + roll + " \\aA]");
            SC_SystemMessage.send(pc, "\\aA추가확률 : [\\aG " + bonus + " \\aA]");
        }
        return chance;
    }
}
