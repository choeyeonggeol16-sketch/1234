package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

public final class SC_DeleteInventoryItem {
    private SC_DeleteInventoryItem() {}

    public static boolean send(CUserSocket client, int objectId) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(7);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_REMOVE_INVENTORY);
            buffer.writeD(objectId);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int objectId) {
        return pc != null && send(pc.getNetConnection(), objectId);
    }

    public static boolean send(User pc, CItem item) {
        if (item == null || (item.getBless() >= 128 && !Config.봉인템삭제)) return false;
        return send(pc, item.getId());
    }

}
