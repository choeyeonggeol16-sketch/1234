// 창고지기와 대화할 때 이용할 수 있는 창고 메뉴를 안내한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import java.util.logging.Logger;

import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.templates.CNPCClassConst;

public class CDwarf extends CNPC {
	private static final long serialVersionUID = 1L;

	private static Logger _log = Logger.getLogger(CDwarf.class
			.getName());

	public CDwarf(CNPCClassConst template) {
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
		int npcId = getNpcTemplate().get_npcId();
		String htmlid = null;

		if (talking != null) {
			if (npcId == 60028) {
				if (!pc.isElf()) {
					htmlid = "elCE1";
				}
			}

			if (pc.is시간제()) {
				SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\aA시간제 아이템\\f3을 착용해제 후 창고 이용이 가능합니다.");
				htmlid = "";
			}

			if (htmlid != null) {
				SC_NPCTalkReturn.send(pc, objid, htmlid);
			} else {
				if (pc.getLevel() < 5) {
					SC_NPCTalkReturn.send(pc, talking, objid, 2);
				} else {
					SC_NPCTalkReturn.send(pc, talking, objid, 1);
				}
			}

		}
	}

	@Override
	public void onFinalAction(User pc, String Action) {

		if (Action.equalsIgnoreCase("retrieve")) {
			_log.finest("Retrive items in storage");
		} else if (Action.equalsIgnoreCase("retrieve-pledge")) {
			_log.finest("Retrive items in pledge storage");

			if (pc.getClanname().equalsIgnoreCase(" ")) {
				_log.finest("pc isnt in a pledge");
				SC_ServerMessage.send(pc,
						(SC_ServerMessage.NO_PLEDGE), Action);
			} else {
				_log.finest("pc is in a pledge");
			}
		}
	}
}
