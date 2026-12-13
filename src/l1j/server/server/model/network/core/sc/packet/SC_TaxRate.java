// 성에 적용된 세율을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.Config;
import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_TaxRate {

    private SC_TaxRate() {}

    public static boolean send(CUserSocket client, int objectId, int taxrate) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(10);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_TAX);
            buffer.writeD(objectId);
            buffer.writeC(Config.Tax_RateMin);
            buffer.writeC(Config.Tax_RateMax);
            buffer.writeC(taxrate);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int objectId, int taxrate) {
        return pc != null && send(pc.getNetConnection(), objectId, taxrate);
    }
}
