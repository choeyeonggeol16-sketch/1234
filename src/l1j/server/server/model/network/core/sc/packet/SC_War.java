// 혈맹 간 전쟁 상태를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.nio.ByteBuffer;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_War {
    private SC_War() {}
    public static boolean send(CUserSocket client, int type, String clan1, String clan2) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket conn = client;
        if (conn == null || !conn.isClientConnected()) return false;
        final CIOFrame frame = conn.beginDirectFrame(6 + ((clan1 == null ? 0 : clan1.length()) + (clan2 == null ? 0 : clan2.length())) * 2);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_WAR);
            buffer.writeC(type);
            buffer.writeS(clan1 == null ? "" : clan1);
            buffer.writeS(clan2 == null ? "" : clan2);
            committed = conn.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) conn.abortDirectFrame(frame);
        }
    }
    public static boolean send(User pc, int type, String clan1, String clan2) {
        return pc != null && send(pc.getNetConnection(), type, clan1, clan2);
    }
    public static void broadcastAll(int type, String clan1, String clan2) {
        CSharedBroadcast.sendWrittenAll(b -> writeNativeWar(b,type,clan1,clan2));
    }
    public static void broadcastClan(CPledge clan, int type, String clan1, String clan2) {
        if (clan == null) return;
        CSharedBroadcast.sendWrittenClanBestEffort(clan,b -> writeNativeWar(b,type,clan1,clan2));
    }

    private static void writeNativeWar(ByteBuffer b,int type,
            String clan1,String clan2) {
        b.put((byte)Opcodes.S_WAR).put((byte)type);
        CSharedBroadcast.writeMS949(b,clan1);
        b.put((byte)0);
        CSharedBroadcast.writeMS949(b,clan2);
        b.put((byte)0);
    }

}
