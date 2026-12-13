// 혈맹 문장 이미지를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.datatables.CPledgeCrestDB;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Emblem {
    private static final int SEND_MARGIN_BYTES = 512 * 1024;
    private SC_Emblem() {}
    public static boolean send(CUserSocket client, int emblemId) {
        if (client == null || !client.isConnected()) return false;
        final CPledgeCrestDB.Crest data = CPledgeCrestDB.Get(emblemId);
        final int length = data == null ? 0 : data.size();
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginSafeDirectFrame(9 + length, SEND_MARGIN_BYTES);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EMBLEM);
            buffer.writeD(emblemId);
            buffer.writeH(length);
            if (data != null) data.writeTo(buffer);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
    public static boolean send(User pc, int emblemId) {
        return pc != null && send(pc.getNetConnection(), emblemId);
    }

}
