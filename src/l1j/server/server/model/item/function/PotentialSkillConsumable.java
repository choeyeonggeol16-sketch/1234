package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_FREEZE;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Consumable active skill for item ID 70714. */
final class PotentialSkillConsumable {
    private PotentialSkillConsumable() {}

    static void use(User pc) {
            if (pc.getType() == 6 && pc.getLevel() >= 1) {
                if (pc.hasSkillEffect(CSkillId.포텐셜대기시간)) {
                    int n = pc.getSkillEffectTimeSec(CSkillId.포텐셜대기시간);
                    SC_SystemMessage.send(pc, "\\fY포텐셜 대기시간 : " + n + "초 후에 사용가능합니다.");
                    return;
                }
                if (!CCreatureSkillMod.CanUseItem(pc)) {
                    return;
                }
                if (!pc.getInventory().HaveItemByClassId(210038, 2)) {
                    pc.sendPackets("속성석이 부족합니다.");
                    return;
                }
                if (pc.getCurrentMp() < 30) {
                    pc.sendPackets("MP가 부족합니다.");
                    return;
                }
                DurableSkillReagentTransaction.useDurableSkillReagent(pc, 210038, 2, ()->{
                    if (pc.hasSkillEffect(CSkillId.포텐셜)) {
                        pc.removeSkillEffect(CSkillId.포텐셜);
                    }
                    pc.setSkillEffect(CSkillId.포텐셜, 128 * 1000);
                    pc.setSkillEffect(CSkillId.포텐셜대기시간, Config.포텐셜대기시간 * 1000);
                    pc.setCurrentMp(pc.getCurrentMp() - 30);
                    int addHp = (int)Math.round(pc.getMaxHp() * 0.2);
                    int addMp = (int)Math.round(pc.getMaxMp() * 0.2);
                    int addMR = (int)Math.round(pc.GetMDefend() * 0.2);
                    int addSP = (int)Math.round(pc.GetStatSp() * 0.2);
                    int addDG = (int)Math.round(pc.getDg() * 0.2);
                    int addER = (int)Math.round(pc.getTotalER() * 0.2);
                    pc.applyPotentialModifierFromOwner(addHp, addMp, addMR, addSP, addER, addDG);
                    SC_SkillSound.send(pc, pc.getId(), 16647);
                    SC_SkillSound.broadcast(pc, pc.getId(), 16647);
                    SC_InventoryIcon.icoNew(pc, CSkillId.포텐셜, 5386, 128, true);
                    CSkillUse.cast(pc, CSkillId.보조버프, pc.getId(), pc.getX(), pc.getY(), null, 0, CSkillUse.TYPE_SPELLSC);
                    SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
                    SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
                    SC_SPMR.send(pc);
                    SC_OwnCharAttrDef.send(pc);
                    SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
                    pc.sendPackets("포텐셜의 기운이 느껴집니다.");
                });
            } else {
                pc.sendPackets("현재 [포텐셜]을 사용할 수 없는 조건입니다");
            }
    }
}
