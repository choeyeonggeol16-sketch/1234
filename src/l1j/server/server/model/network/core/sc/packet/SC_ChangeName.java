// 화면에 표시할 변경된 이름을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_ChangeName {
    private SC_ChangeName() {}

public static boolean send(CUserSocket client, int objectId, String name) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(8 + (name == null ? 0 : (name.length() << 1)));
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_CHANGE_DESC);
            buffer.writeD(objectId);
            buffer.writeS(name != null ? name : "");
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int objectId, String name) {
        return pc != null && send(pc.getNetConnection(), objectId, name);
    }

    public static void broadcast(CCreature anchor, int objectId, String name) {
        if (anchor == null) return;
        CSharedBroadcast.sendWritten(anchor, b -> { b.put((byte)Opcodes.S_CHANGE_DESC).putInt(objectId); CSharedBroadcast.writeMS949(b,name); b.put((byte)0); }, false, -1, null);
    }

    public static void broadcastFast(CCreature anchor, int objectId, String name) {
        if (anchor == null) return;
        CSharedBroadcast.sendWritten(anchor, b -> { b.put((byte)Opcodes.S_CHANGE_DESC).putInt(objectId); CSharedBroadcast.writeMS949(b,name); b.put((byte)0); }, true, -1, null);
    }

}
