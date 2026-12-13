// 음주 효과의 적용 상태를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Liquor {
    private static final int WIRE_SIZE = 8;

    private SC_Liquor() {}

public static boolean send(CUserSocket client, int objectId, int type) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(WIRE_SIZE);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_DRUNKEN);
            buffer.writeD(objectId);
            buffer.writeC(type);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(CCreature target, int objectId, int type) {
        return target instanceof User && send(((User) target).getNetConnection(), objectId, type);
    }

    public static void broadcast(CCreature anchor, int objectId, int type) {
        if (anchor == null) return;
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_LIQUOR, Opcodes.S_DRUNKEN, objectId, type, 0, 0, false, -1, null);
    }

    public static void broadcastFast(CCreature anchor, int objectId, int type) {
        if (anchor == null) return;
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_LIQUOR, Opcodes.S_DRUNKEN, objectId, type, 0, 0, true, -1, null);
    }
}
