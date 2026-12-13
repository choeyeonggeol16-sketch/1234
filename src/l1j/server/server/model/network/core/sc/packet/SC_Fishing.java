// 낚시 동작과 낚싯줄 위치를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Fishing {

    private SC_Fishing() {}

public static boolean send(CUserSocket client, int objectId, int motionNum, int x, int y) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(18);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_ACTION);
            buffer.writeD(objectId);
            buffer.writeC(motionNum);
            buffer.writeH(x);
            buffer.writeH(y);
            buffer.writeD(0);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int objectId, int motionNum, int x, int y) {
        return pc != null && send(pc.getNetConnection(), objectId, motionNum, x, y);
    }
    public static void broadcast(CCreature anchor, int objectId, int motionNum, int x, int y) {
        if (anchor == null) return;
        CSharedBroadcast.sendFormatted(
                anchor, CSharedBroadcast.FORMAT_FISHING,
                Opcodes.S_ACTION, objectId, motionNum, x, y, false, -1, null);
    }
}
