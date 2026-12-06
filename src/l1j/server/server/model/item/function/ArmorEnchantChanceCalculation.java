package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.item.enchant.CEnchantOptionDB.Kind;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class ArmorEnchantChanceCalculation {
    private static final String[] ACCESSORY_LEVELS = {
            "악세사리1", "악세사리2", "악세사리3", "악세사리4", "악세사리5",
            "악세사리6", "악세사리7", "악세사리8", "악세사리9", "악세사리10",
            "악세사리11", "악세사리12", "악세사리13", "악세사리14", "악세사리15"
    };

    private static final String[] ARMOR_LEVELS = {
            "방어구1", "방어구2", "방어구3", "방어구4", "방어구5",
            "방어구6", "방어구7", "방어구8", "방어구9"
    };

    private static final String[] ZERO_SAFE_ARMOR_LEVELS = {
            "안전방어구1", "안전방어구2", "안전방어구3", "안전방어구4", "안전방어구5",
            "안전방어구6", "안전방어구7", "안전방어구8", "안전방어구9", "안전방어구10",
            "안전방어구11", "안전방어구12", "안전방어구13", "안전방어구14", "안전방어구15"
    };

    private ArmorEnchantChanceCalculation() {}

    static Kind kindFor(int armorType) {
        return (armorType >= 8 && armorType <= 12) || armorType == 28 || armorType == 30
                ? Kind.ACCESSORY : Kind.ARMOR;
    }

    static int calculate(CEnchantOptionDB options, L1PcInstance pc, L1ItemInstance target,
                         int itemId, Kind kind, int level, int roll) {
        String[] stages;
        int stageIndex;
        String defaultBonus;
        if (kind == Kind.ACCESSORY) {
            stages = ACCESSORY_LEVELS;
            stageIndex = level;
            defaultBonus = "ENCHANT_CHANCE_ACCESSORY";
        } else {
            boolean zeroSafe = target.getItem().get_safeenchant() == 0;
            stages = zeroSafe ? ZERO_SAFE_ARMOR_LEVELS : ARMOR_LEVELS;
            stageIndex = zeroSafe ? level : level - 4;
            defaultBonus = "ENCHANT_CHANCE_ARMOR";
        }
        int bonus = options.bonus(kind, itemId, level, options.setting(defaultBonus));
        int chance = stageIndex >= 0 && stageIndex < stages.length
                ? options.setting(stages[stageIndex]) + bonus : 0;
        if (pc.isGm()) {
            SC_SystemMessage.send(pc, "\\aA확률 : [\\aG " + chance + "\\aA ]");
            SC_SystemMessage.send(pc, "\\aA찬스 : [\\aG " + roll + " \\aA]");
            SC_SystemMessage.send(pc, "\\aA추가확률 : [\\aG " + bonus + " \\aA]");
        }
        return chance;
    }
}
