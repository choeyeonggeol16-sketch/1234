// 캐릭터가 바라보는 방향을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_ChangeHeading {
    private static final int WIRE_SIZE = 2 + 6;

    private SC_ChangeHeading() {}

    public static boolean send(CUserSocket client, int objectId, int heading) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(WIRE_SIZE);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_CHANGE_DIRECTION);
            buffer.writeD(objectId);
            buffer.writeC(heading);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(CCreature target, int objectId, int heading) {
        return target instanceof User && send(((User) target).getNetConnection(), objectId, heading);
    }

    private static void broadcast0(CCreature anchor, int objectId, int heading, boolean fast) {
        if (anchor == null) return;
        CSharedBroadcast.sendFormatted(
                anchor, CSharedBroadcast.FORMAT_HEADING,
                Opcodes.S_CHANGE_DIRECTION, objectId, heading, 0, 0, fast, -1, null);
    }
    public static void broadcast(CCreature anchor, int objectId, int heading) { broadcast0(anchor, objectId, heading, false); }
    public static void broadcastFast(CCreature anchor, int objectId, int heading) { broadcast0(anchor, objectId, heading, true); }

    public static void broadcast(CCreature object) {
        if (object != null) broadcast(object, object.getId(), object.getHeading());
    }

    public static void broadcastFast(CCreature object) {
        if (object != null) broadcastFast(object, object.getId(), object.getHeading());
    }

}
