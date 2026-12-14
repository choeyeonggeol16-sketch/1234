// 현상수배에 따른 캐릭터 능력치 보정을 적용한다.
package l1j.server.server.model.character.effect;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_CharTitle;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class PcWantedEffects {

    private static final String WANTED_STAGE_TWO = "\\f3[현상수배 2단계] ";

    private PcWantedEffects() {
    }

    public enum Kind {
        doWanted1,
        doWanted
    }

    public static void apply(User pc, Kind kind, boolean isOn) {
        final int skillId = kind == Kind.doWanted1
                ? CSkillId.USER_WANTED1 : CSkillId.USER_WANTED;
        final int otherSkill = kind == Kind.doWanted1
                ? CSkillId.USER_WANTED : CSkillId.USER_WANTED1;

        if (!isOn) {
            pc.removeSkillModifierFromOwner(skillId);
            if (pc.hasSkillEffect(skillId)) pc.killSkillEffectTimer(skillId);
            SC_InventoryIcon.icoEnd(pc, kind == Kind.doWanted1 ? CSkillId.수배1 : CSkillId.수배);
        } else {
            pc.removeSkillModifierFromOwner(otherSkill);
            if (pc.hasSkillEffect(otherSkill)) pc.killSkillEffectTimer(otherSkill);
            pc.applySkillModifierFromOwner(skillId, 0L);

            if (kind == Kind.doWanted1) {
                SC_InventoryIcon.icoEnd(pc, CSkillId.수배);
                SC_InventoryIcon.iconNewUnLimit(pc, CSkillId.수배1, 3945, true);
                SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, WANTED_STAGE_TWO + "악명이 높아졌습니다.");
                SC_SystemMessage.send(pc, WANTED_STAGE_TWO + "수배 효과가 강화되었습니다.");
            } else {
                SC_InventoryIcon.icoEnd(pc, CSkillId.수배1);
                SC_InventoryIcon.iconNewUnLimit(pc, CSkillId.수배, 3938, true);
            }
            if (Config.수배온오프) {
                final String title = kind == Kind.doWanted1
                        ? User.WANTED_TITLE1 : User.WANTED_TITLE;
                SC_CharTitle.send(pc, pc.getId(), title);
                SC_CharTitle.broadcast(pc, pc.getId(), title);
            }
        }
        SC_SPMR.send(pc);
        SC_OwnCharAttrDef.send(pc);
        SC_OwnCharStatus2.send(pc);
        SC_OwnCharStatus.send(pc);
    }
}
