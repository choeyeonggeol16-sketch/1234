package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.TravelUseTables.*;

import l1j.server.server.model.CSetting;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.world.residence.CHouseLocation;
import l1j.server.server.model.CTownLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CSkillId;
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

    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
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
			if (pc.hasSkillEffect(CSkillId.버닝샷)) {
				SC_SystemMessage.send(pc, "\\fY버닝샷중에는 이동 및 귀환이 불가합니다.");
				return;
			}
			if (CCreatureSkillMod.HasShadowBinding(pc)) {
				SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
				return;
			}

			if (pc.getClanid() != 0) { // 크란 소속
				CPledge clan = CWorld.getInstance().getClan(pc.getClanid());
				if (clan != null) {
					castle_id = clan.getCastleId();
					house_id = clan.getHouseId();
				}
			}
			final boolean clanOwnedReturn = castle_id != 0 || house_id != 0;
			final CSetting settings = CSetting.getInstance();
			final long point;
			if (castle_id != 0) { // 성주 크란원
				point = CCastleLocation.getCastleRestartPoint(castle_id);
			} else if (house_id != 0) { // 아지트 소유 크란원
				point = CHouseLocation.getHouseRestartPoint(house_id);
			} else if (pc.getHomeTownId() > 0) {
				point = CTownLocation.getTownRestartPoint(pc.getHomeTownId());
			} else {
				point = settings.GetEscapePoint(pc);
			}
			final int returnX = settings.GetRestartX(point), returnY = settings.GetRestartY(point);
			final int returnMap = settings.GetRestartMap(point);
			TeleportItemPayment.use(pc, itemInstance, returnX, returnY, returnMap, pc.getAutoHunt(), () -> {
				if (!clanOwnedReturn) {
					SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
				}
				CreatureItemActions.cancelAbsoluteBarrier(pc); // 아브소르트바리아의 해제
			});
			break;

		case InnHelper.INN_KEYID:
			if (!InnRoom.isUsableKey(itemInstance)) {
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
			InnRoom.input(itemInstance, pc);
			break;

		case 700023:
			CItemBookmark.UseBookmarkItem(pc, itemInstance);
			break;
        
        }
    }
}
