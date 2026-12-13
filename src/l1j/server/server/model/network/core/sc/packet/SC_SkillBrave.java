// 용기 효과에 따른 동작 속도 변화를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_SkillBrave {
    private static final int WIRE_SIZE = 2 + 8;

    private SC_SkillBrave() {}

public static boolean send(CUserSocket client, int objectId, int mode, int time) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(WIRE_SIZE);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EMOTION);
            buffer.writeD(objectId);
            buffer.writeC(mode);
            buffer.writeH(time);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(CCreature target, int objectId, int mode, int time) {
        return target instanceof User && send(((User) target).getNetConnection(), objectId, mode, time);
    }

    public static void broadcast(CCreature anchor, int objectId, int mode, int time) {
        CSharedBroadcast.sendMovementSpeed(anchor, CSharedBroadcast.FORMAT_SKILLBRAVE, Opcodes.S_EMOTION, objectId, mode, time, false);
    }

    public static void broadcastFast(CCreature anchor, int objectId, int mode, int time) {
        CSharedBroadcast.sendMovementSpeed(anchor, CSharedBroadcast.FORMAT_SKILLBRAVE, Opcodes.S_EMOTION, objectId, mode, time, true);
    }

}
