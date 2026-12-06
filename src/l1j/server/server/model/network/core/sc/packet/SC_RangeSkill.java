package l1j.server.server.model.network.core.sc.packet;

import java.util.concurrent.atomic.AtomicInteger;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_RangeSkill {
    public static final int TYPE_NODIR = 0;
    public static final int TYPE_DIR = 8;
    // Each target receives its damage action when its own damage is accepted.
    private static final byte NO_HIT = 0;
    // The native target marker keeps the impact while suppressing its embedded hit reaction.
    private static final byte VISUAL_IMPACT_ONLY = 0x20;
    private static final byte NO_TARGET_ACTION = 0;
    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final int[] EMPTY = new int[0];

    private SC_RangeSkill() {}

    public static void sendAndBroadcastFast(L1Character caster, L1Character[] targets,
                                            int count, int gfx, int action, int type) {
        sendAndBroadcastFast(caster, targets, count, gfx, action, type, false);
    }

    public static void sendAndBroadcastFast(L1Character caster, L1Character[] targets,
                                            int count, int gfx, int action, int type, boolean visualImpactOnly) {
        dispatch(caster, targets, count, gfx, action, type, true, visualImpactOnly);
    }

    public static void broadcastFast(L1Character caster, L1Character[] targets,
                                     int count, int gfx, int action, int type) {
        broadcastFast(caster, targets, count, gfx, action, type, false);
    }

    public static void broadcastFast(L1Character caster, L1Character[] targets,
                                     int count, int gfx, int action, int type, boolean visualImpactOnly) {
        dispatch(caster, targets, count, gfx, action, type, false, visualImpactOnly);
    }

    private static void dispatch(L1Character caster, L1Character[] targets, int count,
                                 int gfx, int action, int type, boolean toSelf, boolean visualImpactOnly) {
        if (caster == null) return;
        final int x = caster.getX(), y = caster.getY(), id = caster.getId();
        final int limit = targets == null || count <= 0 ? 0 : Math.min(count, targets.length);
        int heading = caster.getHeading();
        if (type == TYPE_DIR) {
            for (int i = 0; i < limit; i++) {
                final L1Character t = targets[i];
                if (t == null) continue;
                heading = calcHeading(x, y, t.getX(), t.getY());
                try { caster.setHeading(heading); } catch (Throwable ignored) {}
                break;
            }
        }
        final int[] ids = limit <= 0 ? EMPTY : new int[limit];
        int used = 0;
        for (int i = 0; i < limit; i++) {
            final L1Character t = targets[i];
            if (t != null) ids[used++] = t.getId();
        }
        final int seq = SEQUENCE.incrementAndGet();
        final byte targetFlags = visualImpactOnly ? VISUAL_IMPACT_ONLY : NO_HIT;
        if (toSelf && caster instanceof L1PcInstance) {
            send((L1PcInstance) caster, id, x, y, heading, seq, gfx, action, type, ids, used, targetFlags);
        }
        final int frozenHeading=heading, frozenCount=used;
        final long size=24L+6L*frozenCount;
        if(frozenCount>=0 && size<=0xFFFFL) {
            final CSharedBroadcast.NativeWireWriter writer=b -> {
                b.put((byte)Opcodes.S_ATTACK_MANY).put((byte)action)
                 .putInt(id).putShort((short)x).putShort((short)y)
                 .put((byte)frozenHeading).putInt(seq).putShort((short)gfx)
                 .put((byte)type).putShort((short)0).putShort((short)frozenCount);
                for(int i=0;i<frozenCount;i++)
                    b.putInt(ids[i]).put(targetFlags).put(NO_TARGET_ACTION);
            };
            if(size<=16384L)
                CSharedBroadcast.sendWritten(caster,writer,true,-1,null);
            else
                CSharedBroadcast.sendWrittenLarge(caster,(int)size,writer);
        }
}

    private static int calcHeading(int x, int y, int tx, int ty) {
        if (tx > x) return ty > y ? 3 : ty < y ? 1 : 2;
        if (tx < x) return ty > y ? 5 : ty < y ? 7 : 6;
        if (ty < y) return 0;
        if (ty > y) return 4;
        return 0;
    }

    private static boolean send(L1PcInstance pc, int id, int x, int y, int heading,
                                int seq, int gfx, int action, int type, int[] ids, int count, byte targetFlags) {
        if (pc == null) return false;
        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final long size = 24L + (long) count * 6L;
        if (size > Integer.MAX_VALUE) return false;
        final CIOFrame frame = connection.beginDirectFrame((int) size);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble b = frame.buffer();
            b.writeC(Opcodes.S_ATTACK_MANY);
            b.writeC(action);
            b.writeD(id);
            b.writeH(x);
            b.writeH(y);
            b.writeC(heading);
            b.writeD(seq);
            b.writeH(gfx);
            b.writeC(type);
            b.writeH(0);
            b.writeH(count);
            for (int i = 0; i < count; i++) {
                b.writeD(ids[i]);
                b.writeC(targetFlags);
                b.writeC(NO_TARGET_ACTION);
            }
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }


}
