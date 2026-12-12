package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_SystemMessage {

    public static boolean send(L1PcInstance pc, String text) {
        return send(pc, text, false);
    }

    public static boolean send(L1PcInstance pc, String text, boolean nameId) {
        return send(pc, text, nameId, false);
    }

    /** Optional notice. A busy socket must not close just to deliver this text. */
    public static boolean SafeSend(L1PcInstance pc, String text) {
        return send(pc, text, false, true);
    }

    private static boolean send(L1PcInstance pc, String text, boolean nameId, boolean optional) {
        if (pc == null) return false;
        final CUserSocket socket = pc.getNetConnection();
        if (socket == null || !socket.isConnected()) return false;
        final CUserSocket connection = socket;
        if (connection == null || !connection.isClientConnected()) return false;
        final String value = text == null ? "" : text;
        final long needed = 16L + ((long) value.length() << 1);
        if (needed > Integer.MAX_VALUE || (optional && needed > CIOBufferPool.MAX_WIRE_BYTES)) return false;
        final CIOFrame frame = optional ? connection.beginSafeDirectFrame((int) needed, 0)
                : connection.beginDirectFrame((int) needed);
        if (frame == null) return false;
        boolean committed = false;
        try {
            writeContent(frame.buffer(), value, nameId);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static void broadcast(String message) {
        CSharedBroadcast.sendWrittenAll(b -> {
            b.put((byte)Opcodes.S_MESSAGE).put((byte)0x09);
            CSharedBroadcast.writeMS949(b,message);
            b.put((byte)0);
        });
    }


    /** Map/party recipients: serialize one frame and send to exactly the
     * specified players, with no per-client legacy serialization.
     */
    public static void broadcastRecipients(
            Iterable<? extends L1PcInstance> recipients,String message) {
        CSharedBroadcast.sendWrittenRecipientsBestEffort(recipients,b -> {
            b.put((byte)Opcodes.S_MESSAGE).put((byte)0x09);
            CSharedBroadcast.writeMS949(b,message);
            b.put((byte)0);
        });
    }

    private static void writeContent(Assemble buffer, String msg, boolean nameId) {
        if (!nameId) {
            buffer.writeC(Opcodes.S_MESSAGE);
            buffer.writeC(0x09);
            buffer.writeS(msg);
        } else {
            buffer.writeC(Opcodes.S_SAY_CODE);
            buffer.writeC(2);
            buffer.writeD(0);
            buffer.writeS(msg);
        }
    }

    


    public static CSharedBroadcast.NativeWireWriter nativeWriter(String message) {
        final String text=message==null?"":message;
        return b -> {
            b.put((byte)Opcodes.S_MESSAGE).put((byte)0x09);
            CSharedBroadcast.writeMS949(b,text);
            b.put((byte)0);
        };
    }


}
