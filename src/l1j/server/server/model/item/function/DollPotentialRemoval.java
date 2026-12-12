package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType;

/** Retires each potential through its skill lifetime while preserving the replacement notices. */
final class DollPotentialRemoval {
    private DollPotentialRemoval() { }

    static void remove(User pc) {
        // Numeric potential modifiers belong to the skill source and are removed by its stop handler.
        removeVitalDefense(pc);
        removeAttributes(pc);
        removeCombat(pc);
        removeResistances(pc);
    }

    /** Original END notification layout and bit mask; emitted after each stat change. */
    private static void sendEnd(User pc, int skillId) {
        SC_SPELL_BUFF_NOTI.sendFields(pc, eNotiType.END, skillId, 0, null, 0, 976,
                0, 0, 0, 0, true, 0, 0, 0, 1063);
    }

    private static void removeVitalDefense(User pc) {
        // The managed stop already removes its HP/MP bonus.
		if(pc.hasSkillEffect(CSkillId.hp300)) {
			pc.removeSkillEffect(CSkillId.hp300);
			SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
			SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
            sendEnd(pc, CSkillId.hp300);
			SC_OwnCharAttrDef.send(pc);

		}

		if(pc.hasSkillEffect(CSkillId.mp300)) {
			pc.removeSkillEffect(CSkillId.mp300);
			SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
			SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
            sendEnd(pc, CSkillId.mp300);
			SC_OwnCharAttrDef.send(pc);

		}

		if(pc.hasSkillEffect(CSkillId.대미지감소5)) {
			pc.removeSkillEffect(CSkillId.대미지감소5);
            sendEnd(pc, CSkillId.대미지감소5);
			SC_OwnCharAttrDef.send(pc);

		}

		if(pc.hasSkillEffect(CSkillId.ac5)) {
			pc.removeSkillEffect(CSkillId.ac5);
            sendEnd(pc, CSkillId.ac5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.mr15)) {
			pc.removeSkillEffect(CSkillId.mr15);
            sendEnd(pc, CSkillId.mr15);
			SC_OwnCharAttrDef.send(pc);
			SC_SPMR.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.경험치10)) {
			pc.removeSkillEffect(CSkillId.경험치10);
            sendEnd(pc, CSkillId.경험치10);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.모든속성저항20)) {
			pc.removeSkillEffect(CSkillId.모든속성저항20);
            sendEnd(pc, CSkillId.모든속성저항20);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }

    private static void removeAttributes(User pc) {
		if(pc.hasSkillEffect(CSkillId.힘3)) {
			pc.removeSkillEffect(CSkillId.힘3);
            sendEnd(pc, CSkillId.힘3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.덱3)) {
			pc.removeSkillEffect(CSkillId.덱3);
            sendEnd(pc, CSkillId.덱3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.콘3)) {
			pc.removeSkillEffect(CSkillId.콘3);
            sendEnd(pc, CSkillId.콘3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.위즈3)) {
			pc.removeSkillEffect(CSkillId.위즈3);
            sendEnd(pc, CSkillId.위즈3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.인트3)) {
			pc.removeSkillEffect(CSkillId.인트3);
            sendEnd(pc, CSkillId.인트3);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }

    private static void removeCombat(User pc) {
		if(pc.hasSkillEffect(CSkillId.pvp대미지7)) {
			pc.removeSkillEffect(CSkillId.pvp대미지7);
            sendEnd(pc, CSkillId.pvp대미지7);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.pvp감소7)) {
			pc.removeSkillEffect(CSkillId.pvp감소7);
            sendEnd(pc, CSkillId.pvp감소7);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.근거리대미지5)) {
			pc.removeSkillEffect(CSkillId.근거리대미지5);
            sendEnd(pc, CSkillId.근거리대미지5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.원거리대미지5)) {
			pc.removeSkillEffect(CSkillId.원거리대미지5);
            sendEnd(pc, CSkillId.원거리대미지5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.근거리명중5)) {
			pc.removeSkillEffect(CSkillId.근거리명중5);
            sendEnd(pc, CSkillId.근거리명중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.원거리명중5)) {
			pc.removeSkillEffect(CSkillId.원거리명중5);
            sendEnd(pc, CSkillId.원거리명중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.sp5)) {
			pc.removeSkillEffect(CSkillId.sp5);
            sendEnd(pc, CSkillId.sp5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.마법적중5)) {
			pc.removeSkillEffect(CSkillId.마법적중5);
            sendEnd(pc, CSkillId.마법적중5);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }

    private static void removeResistances(User pc) {
		if(pc.hasSkillEffect(CSkillId.기술내성8)) {
			pc.removeSkillEffect(CSkillId.기술내성8);
            sendEnd(pc, CSkillId.기술내성8);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.정령내성8)) {
			pc.removeSkillEffect(CSkillId.정령내성8);
            sendEnd(pc, CSkillId.정령내성8);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.용언내성3)) {
			pc.removeSkillEffect(CSkillId.용언내성3);
            sendEnd(pc, CSkillId.용언내성3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.공포내성3)) {
			pc.removeSkillEffect(CSkillId.공포내성3);
            sendEnd(pc, CSkillId.공포내성3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.모든내성3)) {
			pc.removeSkillEffect(CSkillId.모든내성3);
            sendEnd(pc, CSkillId.모든내성3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.정령적중5)) {
			pc.removeSkillEffect(CSkillId.정령적중5);
            sendEnd(pc, CSkillId.정령적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.용언적중5)) {
			pc.removeSkillEffect(CSkillId.용언적중5);
            sendEnd(pc, CSkillId.용언적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.공포적중5)) {
			pc.removeSkillEffect(CSkillId.공포적중5);
            sendEnd(pc, CSkillId.공포적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.기술적중5)) {
			pc.removeSkillEffect(CSkillId.기술적중5);
            sendEnd(pc, CSkillId.기술적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.모든적중3)) {
			pc.removeSkillEffect(CSkillId.모든적중3);
            sendEnd(pc, CSkillId.모든적중3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(CSkillId.경험치보너스20)) {
			pc.removeSkillEffect(CSkillId.경험치보너스20);
            sendEnd(pc, CSkillId.경험치보너스20);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }
}
