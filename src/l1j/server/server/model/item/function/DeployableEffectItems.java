// 설치형 아이템을 사용한 위치에 효과를 생성한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.world.effect.CEffectSpawn;

final class DeployableEffectItems {
    private DeployableEffectItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        int[] loc = null;
        switch (itemId) {
		case 41260:
			for (CWorldObject object : CWorld.getInstance().getVisibleObjects(pc, 3)) {
				if (object instanceof CEffect) {
					if (((CNPC) object).getNpcTemplate().get_npcId() == 81170) {
						SC_ServerMessage.send(pc, 1162);
						return;
					}
				}
			}
            ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
                final int[] front = pc.getFrontLoc();
                CEffectSpawn.getInstance().spawnEffect(81170, 300000,
                        front[0], front[1], pc.getMapId());
            });
			break;

        }
    }
}
