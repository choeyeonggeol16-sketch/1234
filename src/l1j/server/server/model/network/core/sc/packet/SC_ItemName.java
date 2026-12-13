// 변경된 아이템 이름과 수량을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_ItemName {
    private SC_ItemName() {}

    public static boolean send(CUserSocket client, int itemId, String name) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(8 + (name == null ? 0 : (name.length() << 1)));
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_CHANGE_ITEM_DESC);
            buffer.writeD(itemId);
            buffer.writeS(name == null ? "" : name);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int itemId, String name) {
        return pc != null && send(pc.getNetConnection(), itemId, name);
    }

    public static boolean send(User pc, CItem item) {
        if (pc == null) return false;
        return send(pc.getNetConnection(), item == null ? 0 : item.getId(),
                item == null ? null : item.getViewName());
    }
}
