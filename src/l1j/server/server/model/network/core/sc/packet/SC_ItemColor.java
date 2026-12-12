package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

public final class SC_ItemColor {
    private SC_ItemColor() {}

    public static boolean send(CUserSocket client, int objectId, int bless) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(8);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_CHANGE_ITEM_BLESS);
            buffer.writeD(objectId);
            buffer.writeC(bless);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int objectId, int bless) {
        return pc != null && send(pc.getNetConnection(), objectId, bless);
    }

    public static boolean send(User pc, CItem item) {
        return send(pc, item != null ? item.getId() : 0, item != null ? item.getBless() : 1);
    }

}
