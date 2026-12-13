// 변신 후 캐릭터의 외형을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_ChangeShape {
    private SC_ChangeShape() {}
    public static boolean send(CUserSocket client, int objectId, int polyId, int weaponState) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket conn = client;
        if (conn == null || !conn.isClientConnected()) return false;
        final CIOFrame frame = conn.beginDirectFrame(18);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_POLYMORPH);
            buffer.writeD(objectId);
            buffer.writeH(polyId);
            buffer.writeC(weaponState);
            buffer.writeC(0xFF);
            buffer.writeC(0xFF);
            buffer.writeC(0);
            buffer.writeS("abcd");
            committed = conn.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) conn.abortDirectFrame(frame);
        }
    }
    public static boolean send(CCreature target, int objectId, int polyId, int weaponState) {
        return target instanceof User && send(((User) target).getNetConnection(), objectId, polyId, weaponState);
    }
    public static void broadcast(CCreature anchor, int objectId, int polyId, int weaponState) {
        CSharedBroadcast.sendExtended(anchor, CSharedBroadcast.FORMAT_CHANGESHAPE, Opcodes.S_POLYMORPH, objectId, polyId, weaponState, 0, 0, 0, 0, 0, 0, 0, 0, false);
    }
    public static void broadcastFast(CCreature anchor, int objectId, int polyId, int weaponState) {
        CSharedBroadcast.sendExtended(anchor, CSharedBroadcast.FORMAT_CHANGESHAPE, Opcodes.S_POLYMORPH, objectId, polyId, weaponState, 0, 0, 0, 0, 0, 0, 0, 0, true);
    }

}
