package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.TravelUseTables.*;

import l1j.server.server.model.CSetting;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.world.residence.L1HouseLocation;
import l1j.server.server.model.L1TownLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.inn.InnHelper;
import l1j.server.server.model.world.instance.inn.InnRoom;
import l1j.server.server.templates.CItemBookmark;

/** Dedicated item-use handler extracted from a mixed domain. */
final class ClanInnReturnScrollUse {
    private ClanInnReturnScrollUse() {}

    static void use(CUserSocket client, L1PcInstance pc, L1ItemInstance l1iteminstance, int itemId) {
        switch (itemId) {
		case 40124:
		case 30086:// 혈맹 귀환 스크롤
			int castle_id = 0;
			int house_id = 0;
			if (pc.getMapId() == 13005) {
				SC_SystemMessage.send(pc, "얌마 막았어 쓸생각하지마~ 메롱.");
				return;
			}	
			if (pc.getMapId() >= 1708 && pc.getMapId() <= 1712) {
				SC_ServerMessage.send(pc, 647);
				return;
			}
			if (pc.getMapId() == 2236) {
				SC_SystemMessage.send(pc, "이곳에서 사용할수 없습니다.");
				return;
			}
			if (pc.hasSkillEffect(L1SkillId.버닝샷)) {
				SC_SystemMessage.send(pc, "\\fY버닝샷중에는 이동 및 귀환이 불가합니다.");
				return;
			}
			if (CCreatureSkillMod.HasEternityOrShadowBinding(pc)) {
				SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
				return;
			}

			if (pc.getClanid() != 0) { // 크란 소속
				L1Clan clan = CWorld.getInstance().getClan(pc.getClanid());
				if (clan != null) {
					castle_id = clan.getCastleId();
					house_id = clan.getHouseId();
				}
			}
			final boolean clanOwnedReturn = castle_id != 0 || house_id != 0;
			final CSetting settings = CSetting.getInstance();
			final long point;
			if (castle_id != 0) { // 성주 크란원
				point = L1CastleLocation.getCastleRestartPoint(castle_id);
			} else if (house_id != 0) { // 아지트 소유 크란원
				point = L1HouseLocation.getHouseRestartPoint(house_id);
			} else if (pc.getHomeTownId() > 0) {
				point = L1TownLocation.getTownRestartPoint(pc.getHomeTownId());
			} else {
				point = settings.GetEscapePoint(pc);
			}
			final int returnX = settings.GetRestartX(point), returnY = settings.GetRestartY(point);
			final int returnMap = settings.GetRestartMap(point);
			TeleportItemPayment.use(pc, l1iteminstance, returnX, returnY, returnMap, pc.getAutoHunt(), () -> {
				if (!clanOwnedReturn) {
					SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
				}
				CreatureItemActions.cancelAbsoluteBarrier(pc); // 아브소르트바리아의 해제
			});
			break;

		case InnHelper.INN_KEYID:
			if (!InnRoom.isUsableKey(l1iteminstance)) {
				InnRoom.rejectKeyUse(pc);
				return;
			}
			if (CCreatureSkillMod.IsParalyzedOrAsleep(pc) || pc.isDead()) {
				return;
			}
			if (CCreatureSkillMod.HasInnTeleportRestriction(pc)) {
				return;
			}
			if (pc.getMapId() == 13005) {
				pc.setCurrentHp(pc.getMaxHp() / 5);
				pc.setCurrentMp(pc.getMaxMp() / 5);
				pc.TeleportToLocation(33431, 32798, 4, 5, 169, true, pc.getAutoHunt());
				if (pc.get_teleport()) break;
			}	
			InnRoom.input(l1iteminstance, pc);
			break;

		case 700023:
			CItemBookmark.UseBookmarkItem(pc, l1iteminstance);
			break;
        
        }
    }
}
