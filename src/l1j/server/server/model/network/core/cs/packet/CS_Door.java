// 문 열기와 닫기 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.item.treasure.CTreasureChest;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.door.CDoor;

public final class CS_Door {
    private CS_Door() {}

    public static void handle(CUserSocket client, int x, int y, int objectId) {
        if (client == null || !client.ownsReadyGameSession()) return;
        final var player = client.getActiveChar();
        if (player == null || player.isDead() || player.isGhost() || player.get_teleport()) return;
        final var target = CWorld.getInstance().findObject(objectId);
        if (target instanceof CDoor door) {
            door.DoDoorAction(player, x, y);
        } else if (target instanceof CTreasureChest chest && chest.getMap() == player.getMap()
                && Math.abs((long) chest.getX() - player.getX()) <= 1
                && Math.abs((long) chest.getY() - player.getY()) <= 1 && player.canSeeObject(chest)) {
            chest.open(player);
        }
    }
}
