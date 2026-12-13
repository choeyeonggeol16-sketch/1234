// 표지판이 시야에 들어온 플레이어에게 표지판 정보를 전송한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import l1j.server.server.model.network.core.sc.packet.SC_SignboardPack;
import l1j.server.server.templates.CNPCClassConst;

public class CSignBoard extends CNPC {
	private static final long serialVersionUID = 1L;

	public CSignBoard(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {
	}

	@Override
	public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null || this == null)
			return;
		if (SC_SignboardPack.send(perceivedFrom, this)) {
			perceivedFrom.addKnownObject(this);
		}
	}
}
