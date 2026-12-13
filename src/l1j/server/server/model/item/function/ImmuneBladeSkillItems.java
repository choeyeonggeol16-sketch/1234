package l1j.server.server.model.item.function;


import static l1j.server.server.model.item.function.CreatureItemActions.*;

import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class ImmuneBladeSkillItems {
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;
    private ImmuneBladeSkillItems() {}

    private static final byte[] SWORD_ONLY = {2, 4, 5, 6, 7, 8, 10, 11, 12, 13, 14, 17, 15, 18, 16};
    private static final byte[][] BLOCKED_WEAPONS = {
        SWORD_ONLY, SWORD_ONLY,
        {2, 5, 6, 7, 8, 10, 11, 12, 14, 17, 15, 18, 16},
        {2, 4, 5, 6, 8, 10, 11, 12, 13, 14, 17, 15, 18},
        {1, 3, 2, 4, 5, 6, 7, 8, 10, 13, 14, 17, 15, 18, 16},
        {2, 4, 5, 6, 7, 8, 10, 11, 12, 13, 14, 17, 15, 16},
        {1, 3, 18, 2, 4, 5, 6, 7, 8, 10, 11, 12, 13, 14, 15, 16},
        {1, 3, 18, 2, 4, 5, 7, 8, 10, 11, 12, 13, 14, 16},
    };
    private static final String[] WEAPON_MESSAGES = {
        "사용조건(군주): 한손검 및 양손검 착용",
        "사용조건(기사): 한손검 및 양손검 착용",
        "사용조건(요정): 활, 한손검, 양손검 중 착용",
        "사용조건(마법사): 지팡이, 한손검 중 착용",
        "사용조건(다크엘프): 이도류, 크로우 중 착용",
        "사용조건(용기사): 체인소드, 한손검, 양손검 중 착용",
        "사용조건(환술사): 키링크 착용",
        "사용조건(전사): 도끼 착용",
    };

    private static int GetHpCost(int type) {
        return switch (type) {
            case 0 -> Config.이뮨투함블레이드군주피;
            case 1 -> Config.이뮨투함블레이드기사피;
            case 2 -> Config.이뮨투함블레이드요정피;
            case 3 -> Config.이뮨투함블레이드법사피;
            case 4 -> Config.이뮨투함블레이드다엘피;
            case 5 -> Config.이뮨투함블레이드용기사피;
            case 6 -> Config.이뮨투함블레이드환술피;
            case 7 -> Config.이뮨투함블레이드전사피;
            default -> 0;
        };
    }

    public static void UseImmuneBlade(User pc) {
        if (pc.getLevel() < Config.이뮨투함블레이드레벨) {
            pc.sendPackets("현재 [이뮨 투 함 블레이드]를 사용할 수 없는 조건입니다.");
            return;
        }
        if (!CCreatureSkillMod.CanUseItem(pc)) return;
        if (pc.getWeapon() == null) {
            pc.sendPackets("무기를 착용하고 사용 가능 합니다.");
            return;
        }

        final int type = pc.getType();
        final boolean knownType = type >= 0 && type < BLOCKED_WEAPONS.length;
        final int cost = GetHpCost(type);
        if (knownType) {
            if (pc.getCurrentHp() < cost) {
                pc.sendPackets("HP가 부족합니다.");
                return;
            }
            for (byte weapon : BLOCKED_WEAPONS[type]) {
                if (pc.getInventory().getTypeEquipped(1, weapon) >= 1) {
                    SC_SystemMessage.send(pc, WEAPON_MESSAGES[type]);
                    return;
                }
            }
        }
        if (pc.hasSkillEffect(CSkillId.이뮨투함블레이드대기)) {
            int n = pc.getSkillEffectTimeSec(CSkillId.이뮨투함블레이드대기);
            SC_SystemMessage.send(pc, "\\fY이뮨 투 함 블레이드 : " + n + "초 후에 사용가능합니다.");
            return;
        }
        if (knownType) pc.setCurrentHp(pc.getCurrentHp() - cost);

        if (pc.hasSkillEffect(CSkillId.이뮨투함블레이드)) {
            pc.removeSkillEffect(CSkillId.이뮨투함블레이드);
        }

        CSkillUse.cast(pc, CSkillId.보조버프, pc.getId(), pc.getX(),
                pc.getY(), null, 0, CSkillUse.TYPE_SPELLSC);

        SC_SkillSound.send(pc, pc.getId(), 16518);
        SC_SkillSound.broadcast(pc, pc.getId(), 16518);
        pc.setSkillEffect(CSkillId.이뮨투함블레이드, Config.이뮨투함블레이드지속 * 1000);
        pc.setSkillEffect(CSkillId.이뮨투함블레이드대기, Config.이뮨투함블레이드대기 * 1000);
        SC_InventoryIcon.icoNew(pc, CSkillId.이뮨투함블레이드, 5125, Config.이뮨투함블레이드지속, true);
        pc.sendPackets("HP를 소모하며 이뮨 투 함 블레이드가 효과가 적용됩니다.");
    }
}
