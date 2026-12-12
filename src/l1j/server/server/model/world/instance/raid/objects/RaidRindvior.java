package l1j.server.server.model.world.instance.raid.objects;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.world.instance.raid.RaidObject;
import l1j.server.server.model.world.instance.raid.RaidType;

public class RaidRindvior extends RaidObject{
	private static final int[] s_startMessages = {1755, 1756, 1757, 1758};
	private static final String s_lastMessage = "시스템 메시지 : 린드비오르를 공략할 수 있습니다.";
	public RaidRindvior(L1PcInstance owner, RaidType type){
		super(owner, type);
	}
	
	@Override
	protected void readyRaid() {
		prepareBossPhase(s_startMessages, s_lastMessage);
	}
}
