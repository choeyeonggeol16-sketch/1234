/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.model.Instance;

import l1j.server.server.model.character.action.CAttackAction;

import l1j.server.server.model.world.residence.HouseTable;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.world.residence.CHouse;
import l1j.server.server.templates.CNPCClassConst;

public class CHousekeeper extends CNPC {
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	/**
	 * @param template
	 */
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
