// 폭발 효과 발생 알림을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.nio.ByteBuffer;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_ExplosionNoti {
    private SC_ExplosionNoti() {}
    public static boolean send(CUserSocket client, int objectId, long mills) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(29);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
            buffer.writeH(0x0332);
            buffer.writeC(0x08);
            buffer.writeBit(objectId);
            buffer.writeC(0x10);
            buffer.writeBit(mills);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
    public static boolean send(User pc, int objectId, long mills) {
        return pc != null && send(pc.getNetConnection(), objectId, mills);
    }
    public static void broadcast(CCreature anchor, int objectId, long mills) {
        if(anchor==null)return;
        CSharedBroadcast.sendWrittenBestEffort(anchor, b -> { b.put((byte)Opcodes.S_EXTENDED_PROTOBUF).putShort((short)0x0332); b.put((byte)0x08); writeVar(b,objectId); b.put((byte)0x10); writeVar(b,mills); b.putShort((short)0); }, false, -1, null);
    }

    private static void writeVar(ByteBuffer b,long value) {
        if(value<0L) value&=0xFFFFFFFFL;
        while((value & ~0x7fL)!=0L) {
            b.put((byte)((value&0x7fL)|0x80L));value>>>=7;
        }
        b.put((byte)(value&0x7fL));
    }
}
