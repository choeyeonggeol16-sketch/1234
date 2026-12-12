package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_FREEZE;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Consumable active skill for item ID 70706. */
final class BerserkSkillConsumable {
    private BerserkSkillConsumable() {}

    static void use(User pc) {
            if (pc.getType() == 7 && pc.getLevel() >= 1) {
                if (pc.getCurrentHp() <= 100) {
                    pc.sendPackets("HP가 부족합니다.");
                    return;
                }
                if (!pc.getInventory().HaveItemByClassId(41246, 100)) {
                    pc.sendPackets("결정체가 부족합니다.");
                    return;
                }
                if (!CCreatureSkillMod.CanUseItem(pc)) {
                    return;
                }
                if (pc.hasSkillEffect(CSkillId.버서크대기)) {
                    int n = pc.getSkillEffectTimeSec(CSkillId.버서크대기);
                    SC_SystemMessage.send(pc, "\\fY버서크 대기시간 : " + n + "초 후에 사용가능합니다.");
                    return;
                }
                DurableSkillReagentTransaction.useDurableSkillReagent(pc, 41246, 100, ()->{
                    if (pc.hasSkillEffect(CSkillId.버서크)) {
                        pc.removeSkillEffect(CSkillId.버서크);
                    }
                    pc.setSkillEffect(CSkillId.버서크대기, Config.버서크대기시간 * 1000);
                    pc.setSkillEffect(CSkillId.버서크, Config.버서크시간 * 1000);
                    SC_InventoryIcon.icoNew(pc, CSkillId.버서크, 3155, Config.버서크시간, true);
                    SC_SkillSound.send(pc, pc.getId(), 8531);
                    SC_SkillSound.broadcast(pc, pc.getId(), 8531);
                    CSkillUse.cast(pc, CSkillId.보조버프, pc.getId(), pc.getX(), pc.getY(), null, 0, CSkillUse.TYPE_SPELLSC);
                    pc.applySkillModifierFromOwner(CSkillId.버서크, 0);
                    pc.setCurrentHp(pc.getCurrentHp() - 100);
                    pc.sendPackets("버서크 효과: 모든 내성 +20, 근거리대미지 +20 증가");
                });
            } else {
                pc.sendPackets("현재 버서크를 사용할 수 없는 조건입니다.");
                return;
            }
    }
}
