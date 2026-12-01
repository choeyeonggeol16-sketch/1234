package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

/** 2026-11-06 ACK4 settings marker, adapted to the current pooled game SEND. */
public final class SC_PssNativeWindow {
    public static final int TYPE = 2102;
    public static final int RESULT = 4;
    private static final byte[] MARKER = { 'R','K','E','R','N','P','S','S',
            'O','P','E','N','2','0','2','6' };

    private SC_PssNativeWindow() { }

    private static boolean owns(CUserSocket client, L1PcInstance expected, int stamp) {
        return client.ownsReadyGameSession() && client.isClientConnected()
                && client.getActiveChar() == expected && expected.getNetConnection() == client
                && expected.getSessionStamp() == stamp;
    }

    public static boolean send(CUserSocket client, L1PcInstance expected) {
        if (client == null || expected == null) return false;
        final int stamp = expected.getSessionStamp();
        if (!owns(client, expected, stamp)) return false;
        final CIOFrame frame = client.beginDirectFrame(32);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
            buffer.writeH(TYPE);
            buffer.writeC(0x08);
            buffer.writeC(RESULT); // UI command, never VALID start ACK
            buffer.writeC(0x7a);
            buffer.writeC(MARKER.length);
            buffer.writeBytes(MARKER);
            buffer.writeH(0);
            if (!owns(client, expected, stamp)) return false;
            committed = client.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) client.abortDirectFrame(frame);
        }
    }
}
