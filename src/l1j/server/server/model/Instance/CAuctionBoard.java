// 경매 게시판을 선택한 플레이어에게 경매 정보를 전송한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import l1j.server.server.model.network.core.sc.packet.SC_AuctionBoard;
import l1j.server.server.templates.CNPCClassConst;

public class CAuctionBoard extends CNPC {
	private static final long serialVersionUID = 1L;

	public CAuctionBoard(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {
		if(pc != null && this != null)
			SC_AuctionBoard.sendAsync(pc, this);
	}

}
