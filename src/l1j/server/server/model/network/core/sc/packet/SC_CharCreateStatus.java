// 캐릭터 생성 요청의 처리 결과를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_CharCreateStatus {
    private SC_CharCreateStatus() {}

    public static boolean send(CUserSocket client, int reason) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(12);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_CREATE_CHARACTER_CHECK);
            buffer.writeC(reason);
            buffer.writeD(0);
            buffer.writeD(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int reason) {
        return pc != null && send(pc.getNetConnection(), reason);
    }
    public static final int REASON_OK = 0x02;
    public static final int REASON_ALREADY_EXSISTS = 0x06;
    public static final int REASON_INVALID_NAME = 0x09;
    public static final int REASON_WRONG_AMOUNT = 0x15;

}
