// 힘 강화 효과와 지속 시간을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Strup {
    private static final int WIRE_SIZE = 12;

    private SC_Strup() {}

    public static boolean send(CUserSocket client, User actor, int type, int time) {
        if (actor == null || actor.getInventory() == null) return false;
        final int totalStr = actor.GetTotalStatStr();
        final int weight100 = actor.getInventory().getWeight100();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(WIRE_SIZE);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_MAGE_STRENGTH);
            buffer.writeH(time);
            buffer.writeC(totalStr);
            buffer.writeC(weight100);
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
        if(actor == null || actor.getInventory()==null)return;
        final int totalStr=actor.GetTotalStatStr();
        final int weight100=actor.getInventory().getWeight100();
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_STRUP, Opcodes.S_MAGE_STRENGTH, time, totalStr, weight100, type, false, -1, null);
    }

    public static void broadcastFast(CCreature anchor, User actor, int type, int time) {
        if(anchor==null)return;
        if(actor == null || actor.getInventory()==null)return;
        final int totalStr=actor.GetTotalStatStr();
        final int weight100=actor.getInventory().getWeight100();
        CSharedBroadcast.sendFormatted(anchor, CSharedBroadcast.FORMAT_STRUP, Opcodes.S_MAGE_STRENGTH, time, totalStr, weight100, type, true, -1, null);
    }

}
