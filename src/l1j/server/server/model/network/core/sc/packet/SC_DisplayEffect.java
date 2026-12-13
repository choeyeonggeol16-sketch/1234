// 화면에 표시할 특수 효과를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_DisplayEffect {

    private SC_DisplayEffect() {}

	public static final int PUPLE_BORDER_DISPLAY        = 0x01;
	public static final int QUAKE_DISPLAY             = 0x02;
	public static final int FIREWORK_DISPLAY          = 0x03;
	public static final int RINDVIOR_LIGHT_DISPLAY    = 0x04;
	public static final int LIFECRY_DISPLAY           = 0x05;
	public static final int BLUE_BORDER_DISPLAY       = 0x06;
	public static final int VALAKAS_BORDER_DISPLAY    = 0x07;
	public static final int RINDVIOR_BORDER_DISPLAY   = 0x08;
	public static final int BLACK_DISPLAY             = 0x0A;

    public static CSharedBroadcast.NativeWireWriter nativeWriter(int value) {
        return b -> b.put((byte)Opcodes.S_EVENT).put((byte)0x53)
                     .putInt(value).putShort((short)0);
    }

    public static boolean send(User pc, int value) {
        if (pc == null) return false;
        final CUserSocket socket = pc.getNetConnection();
        if (socket == null || !socket.isConnected()) return false;
        final CUserSocket connection = socket;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(16);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EVENT);
            buffer.writeC(0x53);
            buffer.writeD(value);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
