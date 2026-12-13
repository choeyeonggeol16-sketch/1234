// 민첩 강화 효과와 지속 시간을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Dexup {
    private static final int WIRE_SIZE = 11;

    private SC_Dexup() {}

    public static boolean send(CUserSocket client, User actor, int type, int time) {
        if (actor == null) return false;
        final int totalDex = actor.GetTotalStatDex();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(WIRE_SIZE);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_MAGE_DEXTERITY);
            buffer.writeH(time);
            buffer.writeC(totalDex);
            buffer.writeC(type);
            buffer.writeD(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(CCreature target, User actor, int type, int time) {
        return target instanceof User && send(((User) target).getNetConnection(), actor, type, time);
    }

    public static void broadcast(CCreature anchor, User actor, int type, int time) {
        if(anchor==null)return;
        if(actor == null)return;
        final int dex=actor.GetTotalStatDex();
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_DEXUP, Opcodes.S_MAGE_DEXTERITY, time, dex, type, 0, false, -1, null);
    }

    public static void broadcastFast(CCreature anchor, User actor, int type, int time) {
        if(anchor==null)return;
        if(actor == null)return;
        final int dex=actor.GetTotalStatDex();
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_DEXUP, Opcodes.S_MAGE_DEXTERITY, time, dex, type, 0, true, -1, null);
    }

}
