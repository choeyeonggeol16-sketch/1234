package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType;

/** Retires each potential through its skill lifetime while preserving the replacement notices. */
final class DollPotentialRemoval {
    private DollPotentialRemoval() { }

    static void remove(L1PcInstance pc) {
        // Numeric potential modifiers belong to the skill source and are removed by its stop handler.
        removeVitalDefense(pc);
        removeAttributes(pc);
        removeCombat(pc);
        removeResistances(pc);
    }

    /** Original END notification layout and bit mask; emitted after each stat change. */
    private static void sendEnd(L1PcInstance pc, int skillId) {
        SC_SPELL_BUFF_NOTI.sendFields(pc, eNotiType.END, skillId, 0, null, 0, 976,
                0, 0, 0, 0, true, 0, 0, 0, 1063);
    }

    private static void removeVitalDefense(L1PcInstance pc) {
        // The managed stop already removes its HP/MP bonus.
		if(pc.hasSkillEffect(L1SkillId.hp300)) {
			pc.removeSkillEffect(L1SkillId.hp300);
			SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
			SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
            sendEnd(pc, L1SkillId.hp300);
			SC_OwnCharAttrDef.send(pc);

		}

		if(pc.hasSkillEffect(L1SkillId.mp300)) {
			pc.removeSkillEffect(L1SkillId.mp300);
			SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
			SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
            sendEnd(pc, L1SkillId.mp300);
			SC_OwnCharAttrDef.send(pc);

		}

		if(pc.hasSkillEffect(L1SkillId.대미지감소5)) {
			pc.removeSkillEffect(L1SkillId.대미지감소5);
            sendEnd(pc, L1SkillId.대미지감소5);
			SC_OwnCharAttrDef.send(pc);

		}

		if(pc.hasSkillEffect(L1SkillId.ac5)) {
			pc.removeSkillEffect(L1SkillId.ac5);
            sendEnd(pc, L1SkillId.ac5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.mr15)) {
			pc.removeSkillEffect(L1SkillId.mr15);
            sendEnd(pc, L1SkillId.mr15);
			SC_OwnCharAttrDef.send(pc);
			SC_SPMR.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.경험치10)) {
			pc.removeSkillEffect(L1SkillId.경험치10);
            sendEnd(pc, L1SkillId.경험치10);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.모든속성저항20)) {
			pc.removeSkillEffect(L1SkillId.모든속성저항20);
            sendEnd(pc, L1SkillId.모든속성저항20);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }

    private static void removeAttributes(L1PcInstance pc) {
		if(pc.hasSkillEffect(L1SkillId.힘3)) {
			pc.removeSkillEffect(L1SkillId.힘3);
            sendEnd(pc, L1SkillId.힘3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.덱3)) {
			pc.removeSkillEffect(L1SkillId.덱3);
            sendEnd(pc, L1SkillId.덱3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.콘3)) {
			pc.removeSkillEffect(L1SkillId.콘3);
            sendEnd(pc, L1SkillId.콘3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.위즈3)) {
			pc.removeSkillEffect(L1SkillId.위즈3);
            sendEnd(pc, L1SkillId.위즈3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.인트3)) {
			pc.removeSkillEffect(L1SkillId.인트3);
            sendEnd(pc, L1SkillId.인트3);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }

    private static void removeCombat(L1PcInstance pc) {
		if(pc.hasSkillEffect(L1SkillId.pvp대미지7)) {
			pc.removeSkillEffect(L1SkillId.pvp대미지7);
            sendEnd(pc, L1SkillId.pvp대미지7);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.pvp감소7)) {
			pc.removeSkillEffect(L1SkillId.pvp감소7);
            sendEnd(pc, L1SkillId.pvp감소7);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.근거리대미지5)) {
			pc.removeSkillEffect(L1SkillId.근거리대미지5);
            sendEnd(pc, L1SkillId.근거리대미지5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.원거리대미지5)) {
			pc.removeSkillEffect(L1SkillId.원거리대미지5);
            sendEnd(pc, L1SkillId.원거리대미지5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.근거리명중5)) {
			pc.removeSkillEffect(L1SkillId.근거리명중5);
            sendEnd(pc, L1SkillId.근거리명중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.원거리명중5)) {
			pc.removeSkillEffect(L1SkillId.원거리명중5);
            sendEnd(pc, L1SkillId.원거리명중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.sp5)) {
			pc.removeSkillEffect(L1SkillId.sp5);
            sendEnd(pc, L1SkillId.sp5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.마법적중5)) {
			pc.removeSkillEffect(L1SkillId.마법적중5);
            sendEnd(pc, L1SkillId.마법적중5);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }

    private static void removeResistances(L1PcInstance pc) {
		if(pc.hasSkillEffect(L1SkillId.기술내성8)) {
			pc.removeSkillEffect(L1SkillId.기술내성8);
            sendEnd(pc, L1SkillId.기술내성8);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.정령내성8)) {
			pc.removeSkillEffect(L1SkillId.정령내성8);
            sendEnd(pc, L1SkillId.정령내성8);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.용언내성3)) {
			pc.removeSkillEffect(L1SkillId.용언내성3);
            sendEnd(pc, L1SkillId.용언내성3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.공포내성3)) {
			pc.removeSkillEffect(L1SkillId.공포내성3);
            sendEnd(pc, L1SkillId.공포내성3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.모든내성3)) {
			pc.removeSkillEffect(L1SkillId.모든내성3);
            sendEnd(pc, L1SkillId.모든내성3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.정령적중5)) {
			pc.removeSkillEffect(L1SkillId.정령적중5);
            sendEnd(pc, L1SkillId.정령적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.용언적중5)) {
			pc.removeSkillEffect(L1SkillId.용언적중5);
            sendEnd(pc, L1SkillId.용언적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.공포적중5)) {
			pc.removeSkillEffect(L1SkillId.공포적중5);
            sendEnd(pc, L1SkillId.공포적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.기술적중5)) {
			pc.removeSkillEffect(L1SkillId.기술적중5);
            sendEnd(pc, L1SkillId.기술적중5);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.모든적중3)) {
			pc.removeSkillEffect(L1SkillId.모든적중3);
            sendEnd(pc, L1SkillId.모든적중3);
			SC_OwnCharAttrDef.send(pc);
		}

		if(pc.hasSkillEffect(L1SkillId.경험치보너스20)) {
			pc.removeSkillEffect(L1SkillId.경험치보너스20);
            sendEnd(pc, L1SkillId.경험치보너스20);
			SC_OwnCharAttrDef.send(pc);
		}
    
    }
}
