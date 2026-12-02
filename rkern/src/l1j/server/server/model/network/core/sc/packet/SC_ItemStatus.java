package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.assembly.CItemAssemblerSendToCLNT;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.utils.ItemPresentOutStream;

public final class SC_ItemStatus {
    public static boolean send(L1PcInstance pc, L1ItemInstance item) {
        return pc != null && send(pc.getNetConnection(), item);
    }

    private SC_ItemStatus() {}

    public static boolean send(CUserSocket client, L1ItemInstance item) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final int objectId = item == null ? 0 : item.getId();
        final String rawName = item == null ? null : item.getViewName();
        final String name = rawName == null ? "" : rawName;
        final long count = item == null ? 0 : item.getCount();
        try (ItemPresentOutStream status = CItemAssemblerSendToCLNT.BorrowLegacyStatus(item, connection.getActiveChar())) {
            final int statusLength = status == null ? 0 : status.size();
            final CIOFrame frame = connection.beginDirectFrame(13 + (name.length() << 1) + statusLength);
            if (frame == null) return false;
            boolean committed = false;
            try {
                final Assemble buffer = frame.buffer();
                buffer.writeC(Opcodes.S_CHANGE_ITEM_DESC_EX);
                buffer.writeD(objectId);
                buffer.writeS(name);
                buffer.writeD((int) count);
                buffer.writeC(statusLength);
                if (statusLength != 0) buffer.writeBytes(status.buffer(), 0, statusLength);
                committed = connection.commitDirectFrame(frame);
                return committed;
            } finally {
                if (!committed) connection.abortDirectFrame(frame);
            }
        }
    }


}
