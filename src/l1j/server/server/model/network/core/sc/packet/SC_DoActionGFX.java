// 캐릭터의 동작 애니메이션 정보를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_DoActionGFX {

    private SC_DoActionGFX() {
    }

    public static boolean send(
            CUserSocket client,
            int objectId,
            int actionId) {

        if (client == null || !client.isConnected()) {
            return false;
        }

        final CUserSocket connection = client;
        return connection != null && connection.sendAction(objectId, actionId);
    }

    public static void broadcast(CCreature cha, int actionId) {
        if (cha == null) return;
        CSharedBroadcast.sendAction(
                cha, cha.getId(), actionId);
    }

    public static void broadcast(User cha, int actionId) {
        broadcast((CCreature) cha, actionId);
    }

    public static CSharedBroadcast.NativeWireWriter nativeWriter(int objectId,int actionId) {
        return b -> b.put((byte)Opcodes.S_ACTION)
            .putInt(objectId).put((byte)actionId);
    }

}
