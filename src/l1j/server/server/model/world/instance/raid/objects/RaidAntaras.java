package l1j.server.server.model.world.instance.raid.objects;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.world.instance.raid.RaidObject;
import l1j.server.server.model.world.instance.raid.RaidType;

public class RaidAntaras extends RaidObject{
	private static final int[] s_startMessages = {1570, 1571, 1572, 1573, 1574};
	private static final String s_lastMessage = "시스템 메시지 : 안타라스를 공략할 수 있습니다.";
	public RaidAntaras(L1PcInstance owner, RaidType type){
		super(owner, type);
	}

	@Override
	protected void readyRaid() {
		prepareBossPhase(s_startMessages, s_lastMessage);
	}

}
