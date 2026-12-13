// 캐릭터의 현재 체력과 최대 체력을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_HpUpdate {
    private static final int WIRE_SIZE = 2 + 5;

    private SC_HpUpdate() {
    }

    public static boolean send(CUserSocket client, int currentHp, int maxHp) {
        if (client == null || !client.isConnected()) {
            return false;
        }
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) {
            return false;
        }
        final CIOFrame frame = connection.beginDirectFrame(WIRE_SIZE);
        if (frame == null) {
            return false;
        }
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_HIT_POINT);
            buffer.writeH(clamp(currentHp));
            buffer.writeH(clamp(maxHp));
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) {
                connection.abortDirectFrame(frame);
            }
        }
    }

    public static boolean send(User pc, int currentHp, int maxHp) {
        return pc != null && send(pc.getNetConnection(), currentHp, maxHp);
    }

    private static int clamp(int value) {
        return value < 1 ? 1 : value > 32767 ? 32767 : value;
    }
}
