// 집사와의 대화와 플레이어가 선택한 관리 메뉴를 처리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.model.world.residence.CHouse;
import l1j.server.server.model.world.residence.HouseTable;
import l1j.server.server.templates.CNPCClassConst;

public class CHousekeeper extends CNPC {
	private static final long serialVersionUID = 1L;

	public CHousekeeper(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {
		CAttackAction.hitAndSwing(pc, this);
	}

	@Override
	public void onTalkAction(User pc) {
		int objid = getId();
		CNpcTalkData talking = NPCTalkDataTable.getInstance().getTemplate(getNpcTemplate().get_npcId());
		int npcid = getNpcTemplate().get_npcId();
		String htmlid = null;
		String[] htmldata = null;
		boolean isOwner = false;
		if (talking != null) {
			CWorld world = CWorld.getInstance();
			HouseTable houses = HouseTable.getInstance();
			CPledge clan = world.getClan(pc.getClanid());
			if (clan != null) {
				int houseId = clan.getHouseId();
				if (houseId != 0) {
					CHouse house = houses.getHouseTable(houseId);
					if(house == null){
						SC_ChatPacket.sendDirect(pc, pc, "현재 아지트는 사용되지않습니다");
						return;
					}

					if (npcid == house.getKeeperId()) {
						isOwner = true;
					}
				}
			}

			if (!isOwner) {
				CHouse targetHouse = houses.findByKeeperId(npcid);
				if (targetHouse == null) {
					SC_ChatPacket.sendDirect(pc, pc, "현재 아지트는 사용되지않습니다");
					return;
				}

				CPledge owner = world.findHouseOwner(targetHouse.getHouseId());
				if (owner != null) {
					htmlid = "agname";
					htmldata = new String[] { owner.getClanName(), owner.getLeaderName(), targetHouse.getHouseName() };
				} else {
					htmlid = "agnoname";
					htmldata = new String[] { targetHouse.getHouseName() };
				}
			}

			if (htmlid != null) {
				if (htmldata != null) {
					SC_NPCTalkReturn.send(pc, objid, htmlid, htmldata);
				} else {
					SC_NPCTalkReturn.send(pc, objid, htmlid);
				}
			} else {
				if (pc.getLawful() < -1000) {
					SC_NPCTalkReturn.send(pc, talking, objid, 2);
				} else {
					SC_NPCTalkReturn.send(pc, talking, objid, 1);
				}
			}
		}
	}

	@Override
	public void onFinalAction(User pc, String action) {
	}

	public void doFinalAction(User pc) {
	}

}
