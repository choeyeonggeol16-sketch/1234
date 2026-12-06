package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.ClientAutomationSession;

/** 2026-11-06 ACK4 settings marker, adapted to the current pooled game SEND. */
public final class SC_PssNativeWindow {
    public static final int TYPE = 2102;
    public static final int RESULT = 4;
    public static final int TARGET_AVAILABLE = 0, TARGET_BLOCKED = 1, TARGET_RETRY = 2;
    private static final byte[] MARKER = { 'R','K','E','R','N','P','S','S',
            'O','P','E','N','2','0','2','6' };
    private static final byte[] REJECT_TARGET = { 'R','K','E','R','N','P','S','S',
            'T','A','R','G','E','T','2','6' };

    private SC_PssNativeWindow() { }

    private static boolean owns(CUserSocket client, L1PcInstance expected, int stamp) {
        return client.ownsReadyGameSession() && client.isClientConnected()
                && client.getActiveChar() == expected && expected.getNetConnection() == client
                && expected.getSessionStamp() == stamp;
    }

    public static boolean send(CUserSocket client, L1PcInstance expected) {
        return send(client, expected, null, 0, 0, 0);
    }

    public static boolean huntTargetState(CUserSocket client, L1PcInstance expected,
            ClientAutomationSession session, int targetId, int mapId, int state) {
        if (session == null || !session.clientDriven() || targetId <= 0 || (mapId & ~0xffff) != 0
                || state < TARGET_AVAILABLE || state > TARGET_RETRY) return false;
        return send(client, expected, session, targetId, mapId, state);
    }

    private static boolean send(CUserSocket client, L1PcInstance expected,
            ClientAutomationSession session, int targetId, int mapId, int state) {
        if (client == null || expected == null) return false;
        final int stamp = expected.getSessionStamp();
        if (!owns(client, expected, stamp) || (session != null && client.getAutomationSession() != session)) return false;
        final CIOFrame frame = client.beginDirectFrame(session == null ? 32 : 40);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
            buffer.writeH(TYPE);
            buffer.writeC(0x08);
            buffer.writeC(RESULT); // UI command, never VALID start ACK
            buffer.writeC(0x7a);
            if (session == null) {
                buffer.writeC(MARKER.length);
                buffer.writeBytes(MARKER);
            } else {
                buffer.writeC(REJECT_TARGET.length + Integer.BYTES + Short.BYTES + 1);
                buffer.writeBytes(REJECT_TARGET);
                buffer.writeD(targetId);
                buffer.writeH(mapId);
                buffer.writeC(state);
            }
            buffer.writeH(0);
            if (!owns(client, expected, stamp) || (session != null && (client.getAutomationSession() != session
                    || session.playerStamp() != stamp || expected.getMapId() != mapId))) return false;
            committed = client.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) client.abortDirectFrame(frame);
        }
    }
}
