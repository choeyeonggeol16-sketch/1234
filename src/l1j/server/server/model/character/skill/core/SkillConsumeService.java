// 시전에 필요한 체력과 마나, 재료를 확인하고 차감한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.npc.CIceMan;
import l1j.server.server.templates.CSkillData;
import l1j.server.server.utils.CPCParamDB;

public enum SkillConsumeService {
	INSTANCE;

	public boolean checkHpMpConsume(CSkillUse su) {
		if (su == null) return false;

		final CSkillData skill = su.exSkill();
		if (skill == null) return false;

		int mpConsume = skill.getMpConsume();
		int hpConsume = skill.getHpConsume();

		int currentMp;
		int currentHp;

		if (su.hdUser() instanceof CNPC) {
			final CNPC npc = su.tfNpc();
			if (npc == null) return false;

			currentMp = npc.getCurrentMp();
			currentHp = npc.getCurrentHp();

			if (su.hdSkillId() == CSkillId.CONE_OF_COLD_mob && npc.getNpcTemplate() != null
					&& CIceMan.supports(npc.getNpcId())) {
				mpConsume = 0;
			}

			su.exSetMpConsume(Math.max(0, mpConsume));
			su.exSetHpConsume(Math.max(0, hpConsume));

		} else {
			final User pc = su.hdPlayer();
			if (pc == null) return false;

			currentMp = pc.getCurrentMp();
			currentHp = pc.getCurrentHp();

			if (mpConsume > 0) {
				final int discount = CPCParamDB.엠소모감소(pc.GetTotalStatInt());
				mpConsume -= (int) ((long) mpConsume * discount / 100L);
			}

			if (su.hdSkillId() == CSkillId.ARMOR_BRAKE && pc.isPassive(PassiveID.ARMOR_BREAK_DESTINY.toInt())) {
				mpConsume = 20;
				hpConsume = 35;
			}

			final CUserInventory inv = pc.getInventory();
			if (inv != null) {
				if ((su.hdSkillId() == CSkillId.PHYSICAL_ENCHANT_DEX || su.hdSkillId() == CSkillId.HASTE) && inv.IsEquippedByClassIDCached(20013)) {
					mpConsume >>= 1;
				}
				if ((su.hdSkillId() == CSkillId.HEAL || su.hdSkillId() == CSkillId.EXTRA_HEAL) && inv.IsEquippedByClassIDCached(20014)) {
					mpConsume >>= 1;
				}
				if ((su.hdSkillId() == CSkillId.ENCHANT_WEAPON || su.hdSkillId() == CSkillId.DETECTION
						|| su.hdSkillId() == CSkillId.PHYSICAL_ENCHANT_STR) && inv.IsEquippedByClassIDCached(20015)) {
					mpConsume >>= 1;
				}
				if (su.hdSkillId() == CSkillId.HASTE && inv.IsEquippedByClassIDCached(20008)) {
					mpConsume >>= 1;
				}
				if (su.hdSkillId() == CSkillId.GREATER_HASTE && inv.IsEquippedByClassIDCached(20023)) {
					mpConsume >>= 1;
				}
			}

			if (skill.getMpConsume() > 0) {
				mpConsume = Math.max(mpConsume, 1);
			}

			su.exSetMpConsume(Math.max(0, mpConsume));
			su.exSetHpConsume(Math.max(0, hpConsume));
		}

		if (currentHp < su.exGetHpConsume() + 1) {
			if (su.hdUser() instanceof User && su.hdPlayer() != null) {
				SC_ServerMessage.send(su.hdPlayer(), 279);
			}
			return false;
		}

		if (currentMp < su.exGetMpConsume()) {
			if (su.hdUser() instanceof User && su.hdPlayer() != null) {
				SC_ServerMessage.send(su.hdPlayer(), 278);
			}
			return false;
		}

		return true;
	}

	public boolean checkItemConsume(CSkillUse su) {
		if (su == null) return false;

		final User pc = su.hdPlayer();
		if (pc == null) return false;

		final CSkillData skill = su.exSkill();
		if (skill == null) return false;

		final int itemConsume = skill.getItemConsumeId();
		final int itemConsumeCount = skill.getItemConsumeCount();

		if (itemConsume == 0) return true;

		final CUserInventory inv = pc.getInventory();
		if (inv == null) return false;

		final int actualItemId = getActualConsumeItemId(pc, inv, itemConsume, itemConsumeCount);

		return inv.HaveItemByClassId(actualItemId, itemConsumeCount);
	}

	public void commitConsume(CSkillUse su) {
		if (su == null) return;

		final CSkillData skill = su.exSkill();
		if (skill == null) return;

		if (su.hdUser() instanceof CNPC) {
			final CNPC npc = su.tfNpc();
			if (npc == null) return;

			npc.applyNpcHpDelta(-su.exGetHpConsume());
			npc.setCurrentMp(npc.getCurrentMp() - su.exGetMpConsume());
			return;
		}

		final User pc = su.hdPlayer();
		if (pc == null) return;

		pc.setCurrentHp(pc.getCurrentHp() - su.exGetHpConsume());
		pc.setCurrentMp(pc.getCurrentMp() - su.exGetMpConsume());

		int lawful = pc.getLawful() + skill.getLawful();
		if (lawful > 32767) lawful = 32767;
		else if (lawful < -32767) lawful = -32767;
		pc.setLawful(lawful);

		final int itemConsume = skill.getItemConsumeId();
		final int itemConsumeCount = skill.getItemConsumeCount();

		if (itemConsume == 0) return;

		final CUserInventory inv = pc.getInventory();
		if (inv == null) return;

		final int actualItemId = getActualConsumeItemId(pc, inv, itemConsume, itemConsumeCount);

		inv.DeleteItemInInventory(actualItemId, itemConsumeCount);
	}

	private int getActualConsumeItemId(User pc, CUserInventory inv, int originalItemId, int count) {
		if (pc.getLevel() >= 82) {
			return originalItemId;
		}

		int substituteId = 0;
		switch (originalItemId) {
		case 40318:  substituteId = 30079; break;
		case 40321:  substituteId = 30080; break;
		case 210035: substituteId = 30081; break;
		case 210038: substituteId = 30082; break;
		case 40319:  substituteId = 30078; break;
		default: return originalItemId;
		}

		if (inv.HaveItemByClassId(substituteId, count)) {
			return substituteId;
		}

		return originalItemId;
	}
}
