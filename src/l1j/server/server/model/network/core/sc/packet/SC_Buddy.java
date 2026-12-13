package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.CFriends;

public final class SC_Buddy {
    private SC_Buddy() {}

    public static boolean send(CUserSocket client, CFriends buddy) {
        return sendSnapshot(client, buddy == null ? null : buddy.Snapshot());
    }

    public static boolean sendSnapshot(CUserSocket client, CFriends.FriendSnapshot friends) {
        if (client == null || !client.isConnected()) return false;
        final int count = friends == null ? 0 : friends.ids().length;
        // Keep the exact byte widths for frame admission. Assemble reuses
        // its MS949 scratch storage instead of retaining one array per name.
        final int[] lengths = new int[count];
        int size = 9;
        for (int i = 0; i < count; i++) {
            lengths[i] = Assemble.GetStringSize(java.util.Objects.requireNonNull(friends.names()[i])) - 1;
            size += 8 + lengths[i];
        }
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(size);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
            buffer.writeD(0x01080151);
            for (int i = 0; i < count; ++i) {
                final int len = lengths[i];
                buffer.writeC(0x12);
                buffer.writeC(len + 6);
                buffer.writeC(0x0a);
                buffer.writeC(len);
                buffer.writeFixedMs949(friends.names()[i], len);
                buffer.writeC(0x10);
                buffer.writeC(CFriends.FindOnlineFriend(friends.ids()[i]) != null ? 1 : 0);
                buffer.writeH(0x001a);
            }
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
    public static boolean send(User pc, CFriends buddy) {
        return pc != null && send(pc.getNetConnection(), buddy);
    }

}
