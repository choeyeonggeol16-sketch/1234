// 캐릭터 삭제 완료 응답을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_DeleteCharOK {
    public static final int DELETE_CHAR_NOW = 0x05;
    public static final int DELETE_CHAR_AFTER_7DAYS = 0x51;
    private SC_DeleteCharOK() {}

    public static boolean send(CUserSocket client, int type) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(4);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_DELETE_CHARACTER_CHECK);
            buffer.writeC(type);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int type) {
        return pc != null && send(pc.getNetConnection(), type);
    }
}
