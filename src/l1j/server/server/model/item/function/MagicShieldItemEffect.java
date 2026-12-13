// 재사용 가능 여부를 확인하고 매직 실드 효과를 적용한다.
package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class MagicShieldItemEffect {
    private MagicShieldItemEffect() {}
	public static boolean 매직실드(User pc) {

		if (pc.getType() == 2 && pc.getLevel() >= 85) {
		if (pc.hasSkillEffect(CSkillId.매직실드대기)) {

			int n = pc.getSkillEffectTimeSec(CSkillId.매직실드대기);
			SC_SystemMessage.send(pc, "\\fY매직실드대기 대기시간 : " + n + "초 후에 사용가능합니다.");
			return false;
		}

		if (!CCreatureSkillMod.CanUseItem(pc)) {
			return false;
		}

		if (pc.isInvisble()) {
			SC_SystemMessage.send(pc, "매직실드는 투명상태로 시전이 불가능합니다.");
			return false;
		}

		if (!pc.getInventory().HaveItemByClassId(40319, 5)) {
			SC_SystemMessage.send(pc, "마법재료가 부족합니다.");
			return false;
		}
		if (pc.getCurrentMp() < 20) {
			SC_ServerMessage.send(pc, 278);
			return false;
		}

		if (!pc.getInventory().tryConsumeCombatReagent(40319, 5)) return false;
		if (pc.hasSkillEffect(CSkillId.매직실드1)) {
			pc.removeSkillEffect(CSkillId.매직실드1);
		}
		if (pc.hasSkillEffect(CSkillId.매직실드2)) {
			pc.removeSkillEffect(CSkillId.매직실드2);
		}

		pc.setSkillEffect(CSkillId.매직실드대기, Config.매직실드대기 * 1000);
		pc.setSkillEffect(CSkillId.매직실드1, Config.매직실드지속 * 1000);
		pc.setSkillEffect(CSkillId.매직실드2, Config.매직실드지속 * 1000);
		SC_InventoryIcon.icoNew(pc, CSkillId.매직실드2, 3156, Config.매직실드지속, true);
		pc.setCurrentMp(pc.getCurrentMp() - 20);
		SC_SkillSound.send(pc, pc.getId(), 14102);
		SC_SkillSound.broadcast(pc, pc.getId(), 14102);

		CSkillUse.cast(pc, CSkillId.보조버프, pc.getId(), pc.getX(),
				pc.getY(), null, 0, CSkillUse.TYPE_SPELLSC);
        return true;

	} else {
		SC_SystemMessage.send(pc, "사용할 수 없는 클래스이거나 적정레벨이 아닙니다.");
        return false;
	}
	}
}
