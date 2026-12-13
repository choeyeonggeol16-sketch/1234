// 플레이어의 성향에 맞는 대화문을 보여 주고 선택한 요청을 처리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import java.util.logging.Logger;

import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.templates.CNPCClassConst;

public class CRequest extends CNPC {
	private static final long serialVersionUID = 1L;
	private static Logger _log = Logger.getLogger(CRequest.class
			.getName());

	public CRequest(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User player) {
		int objid = getId();

		CNpcTalkData talking = NPCTalkDataTable.getInstance().getTemplate(
				getNpcTemplate().get_npcId());

		if (talking != null) {
			if (player.getLawful() < -1000) {
				SC_NPCTalkReturn.send(player, talking, objid, 2);
			} else {
				SC_NPCTalkReturn.send(player, talking, objid, 1);
			}
		} else {
			_log.finest("No actions for npc id : " + objid);
		}
	}

	@Override
	public void onFinalAction(User player, String action) {

	}

	public void doFinalAction(User player) {

	}
}
