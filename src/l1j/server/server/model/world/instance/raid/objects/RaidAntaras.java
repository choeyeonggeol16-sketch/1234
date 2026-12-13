// 안타라스 레이드의 시작 안내를 보내고 보스전을 준비한다.
package l1j.server.server.model.world.instance.raid.objects;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.raid.RaidObject;
import l1j.server.server.model.world.instance.raid.RaidType;

public class RaidAntaras extends RaidObject{
	private static final int[] s_startMessages = {1570, 1571, 1572, 1573, 1574};
	private static final String s_lastMessage = "시스템 메시지 : 안타라스를 공략할 수 있습니다.";
	public RaidAntaras(User owner, RaidType type){
		super(owner, type);
	}

	@Override
	protected void readyRaid() {
		prepareBossPhase(s_startMessages, s_lastMessage);
	}

}
