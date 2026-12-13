// 기억 장소의 이름과 위치 정보를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Bookmarks {

    private SC_Bookmarks() {}

    public static boolean send(CUserSocket client, String name, int map, int x, int y, int bookId) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(16 + (name == null ? 0 : (name.length() << 1)));
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_ADD_BOOKMARK);
            buffer.writeS(name == null ? "" : name);
            buffer.writeH(map);
            buffer.writeH(x);
            buffer.writeH(y);
            buffer.writeD(bookId);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, String name, int map, int x, int y, int bookId) {
        return pc != null && send(pc.getNetConnection(), name, map, x, y, bookId);
    }

}
