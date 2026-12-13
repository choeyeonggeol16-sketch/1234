// 캐릭터의 성향 수치를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Lawful {
    private static final int WIRE_SIZE = 13;

    private SC_Lawful() {}

public static boolean send(CUserSocket client, int objectId, int lawful) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(WIRE_SIZE);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_CHANGE_ALIGNMENT);
            buffer.writeD(objectId);
            buffer.writeH(lawful);
            buffer.writeD(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(CCreature target, int objectId, int lawful) {
        return target instanceof User && send(((User) target).getNetConnection(), objectId, lawful);
    }

    public static void broadcast(CCreature anchor, int objectId, int lawful) {
        if (anchor == null) return;
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_LAWFUL, Opcodes.S_CHANGE_ALIGNMENT, objectId, lawful, 0, 0, false, -1, null);
    }

    public static void broadcastFast(CCreature anchor, int objectId, int lawful) {
        if (anchor == null) return;
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_LAWFUL, Opcodes.S_CHANGE_ALIGNMENT, objectId, lawful, 0, 0, true, -1, null);
    }
}
