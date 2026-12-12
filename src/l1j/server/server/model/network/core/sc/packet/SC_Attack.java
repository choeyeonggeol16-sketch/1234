package l1j.server.server.model.network.core.sc.packet;

import java.util.concurrent.atomic.AtomicInteger;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

/** Dedicated keylink S_ATTACK layout, including the captured projectile geometry. */
public final class SC_Attack {
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final int WIRE_SIZE = CIOConfig.HEADER_SIZE + 37;

    private SC_Attack() {}

    public static void sendAndBroadcastFast(L1PcInstance pc, int targetId, int effect,
                                            boolean isHit, int heading, int x, int y, int endX, int endY) {
        if (pc == null) return;
        final int attackerId = pc.getId();
        final int seq = SEQ.incrementAndGet();
        send0(pc.getNetConnection(), attackerId, targetId, isHit, heading, seq, effect,
                x, y, endX, endY);
        CSharedBroadcast.sendExtended(pc, CSharedBroadcast.FORMAT_KEYLINK_TARGET, Opcodes.S_ATTACK,
                attackerId, targetId, heading, seq, effect, x, y, endX, endY,
                isHit ? 1 : 0, 0, true);
    }

    public static boolean send(L1PcInstance pc, int attackerId, int targetId,
                               int damage, int heading, int seq, int effect,
                               int x, int y, int endX, int endY) {
        return pc != null && send(pc.getNetConnection(), attackerId, targetId, damage, heading,
                                  seq, effect, x, y, endX, endY);
    }

    public static boolean send(CUserSocket client, int attackerId, int targetId,
                               int damage, int heading, int seq, int effect,
                               int x, int y, int endX, int endY) {
        return send0(client, attackerId, targetId, damage > 0, heading, seq, effect,
                x, y, endX, endY);
    }

    private static boolean send0(CUserSocket client, int attackerId, int targetId,
                                 boolean isHit, int heading, int seq, int effect,
                                 int x, int y, int endX, int endY) {
        if (client == null || !client.isConnected() || !client.isClientConnected()) return false;
        final CIOFrame frame = client.beginDirectFrame(WIRE_SIZE);
        if (frame == null) return false;
        final Assemble buffer = frame.buffer();
        boolean committed = false;
        try {
            buffer.writeC(Opcodes.S_ATTACK);
            buffer.writeC(0x3B);
            buffer.writeD(attackerId);
            buffer.writeD(targetId);
            buffer.writeC(isHit ? 0x84 : 0x00);
            buffer.writeC(0);
            buffer.writeC(heading);
            buffer.writeD(seq);
            buffer.writeH(effect);
            buffer.writeC(0);
            buffer.writeH(x);
            buffer.writeH(y);
            buffer.writeH(endX);
            buffer.writeH(endY);
            buffer.writeH(0);
            buffer.writeH(0);
            buffer.writeH(0);
            buffer.writeC(0);
            buffer.writeH(0);
            committed = client.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) client.abortDirectFrame(frame);
        }
    }
}
