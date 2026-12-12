package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_FREEZE;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Consumable active skill for item ID 70710. */
final class HalphasSkillConsumable {
    private HalphasSkillConsumable() {}

    static void use(User pc) {
            if (pc.getType() == 5 && pc.getLevel() >= 1) {
                if (pc.hasSkillEffect(CSkillId.할파스대기시간)) {
                    int n = pc.getSkillEffectTimeSec(CSkillId.할파스대기시간);
                    SC_SystemMessage.send(pc, "\\fY할파스 대기시간 : " + n + "초 후에 사용가능합니다.");
                    return;
                }
                if (!CCreatureSkillMod.CanUseItem(pc)) {
                    return;
                }
                if (pc.getInventory().getTypeEquipped(1, 18) < 1) {
                    SC_SystemMessage.send(pc, "체인소드를 착용 후 스킬시전이 가능합니다.");
                    return;
                }
                if (!pc.getInventory().HaveItemByClassId(210035, 1)) {
                    pc.sendPackets("각인의 뼈조각이 부족합니다.");
                    return;
                }
                if (pc.getCurrentMp() < 18) {
                    pc.sendPackets("MP가 부족합니다.");
                    return;
                }
                DurableSkillReagentTransaction.useDurableSkillReagent(pc, 210035, 1, ()->{
                    if (pc.hasSkillEffect(CSkillId.할파스)) {
                        pc.removeSkillEffect(CSkillId.할파스);
                    }
                    pc.setSkillEffect(CSkillId.할파스, 128 * 1000);
                    pc.setSkillEffect(CSkillId.할파스대기시간, 20 * 1000);
                    pc.setCurrentMp(pc.getCurrentMp() - 18);
                    SC_SkillSound.send(pc, pc.getId(), 14455);
                    SC_SkillSound.broadcast(pc, pc.getId(), 14455);
                    SC_InventoryIcon.icoNew(pc, CSkillId.할파스, 5384, 128, true);
                    CSkillUse.cast(pc, CSkillId.보조버프, pc.getId(), pc.getX(), pc.getY(), null, 0, CSkillUse.TYPE_SPELLSC);
                    SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
                    pc.sendPackets("할파스: 일정 확률로 물리데미지를 피하며 반격합니다.");
                });
            } else {
                pc.sendPackets("현재 [할파스]를 사용할 수 없는 조건입니다");
            }
    }
}
