// 함정을 밟은 캐릭터를 지정된 지도와 좌표로 이동시킨다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.world.trap;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;

public class CTeleportTrap extends CTrap {
	private final int x, y, mapId;

	public CTeleportTrap(CWorldTrapInfo info) {
		super(info);

		x = info.teleportX();
		y = info.teleportY();
		mapId = info.teleportMapId();
	}

	@Override
	public void Activate(User trodFrom, CWorldObject trapObj) {
		sendEffect(trapObj);

		trodFrom.TeleportToLocation(x, y, mapId, 5, 169, true, false);
	}

}
