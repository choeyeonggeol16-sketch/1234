package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

public final class SC_SellHouse {
    private SC_SellHouse() {}

    public static boolean send(CUserSocket client, int objectId, String houseNumber) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(55 + (houseNumber == null ? 0 : (houseNumber.length() << 1)));
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_HYPERTEXT_INPUT);
            buffer.writeD(objectId);
            buffer.writeD(0);
            buffer.writeD(100000);
            buffer.writeD(100000);
            buffer.writeD(CInventory.MAX_AMOUNT - 1); // Leave room for a first bid.
            buffer.writeH(0);
            buffer.writeS("agsell");
            buffer.writeS("agsell " + (houseNumber == null ? "" : houseNumber));
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(L1PcInstance pc, int objectId, String houseNumber) {
        return pc != null && send(pc.getNetConnection(), objectId, houseNumber);
    }
}
