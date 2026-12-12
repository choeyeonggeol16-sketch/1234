package l1j.server.server.model.network.core.sc.packet;

import java.util.ArrayList;
import java.util.List;
import l1j.server.server.Opcodes;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

public final class SC_MarkSee {
    private SC_MarkSee() {}

    /** The client replaces the watch list in one frame before the mode changes. */
    public static boolean OnPledgeCrest(L1PcInstance pc, boolean on) {
        final CUserSocket conn = pc == null ? null : pc.getNetConnection();
        return SendPledgeInfo(pc, conn, 2, on) && SendPledgeInfo(pc, conn, on ? 0 : 1, on);
    }

    public static boolean send(L1PcInstance pc, int type, boolean on) {
        return SendPledgeInfo(pc, pc == null ? null : pc.getNetConnection(), type, on);
    }

    private static boolean SendPledgeInfo(L1PcInstance pc, CUserSocket conn, int type, boolean on) {
        if (conn == null || conn.getActiveChar() != pc || !conn.isClientConnected()) return false;
        List<String> names = List.of();
        int length = CIOBufferPool.HEADER_BYTES + 1 + 2 + 2;
        if (type == 2) length += 4;
        if (type == 2 && on) {
            final var clans = CWorld.getInstance().getAllClans();
            names = new ArrayList<>(Math.min(clans.size(), CIOBufferPool.MAX_WIRE_BYTES - length));
            for (L1Clan clan : clans) {
                final String name = clan == null ? null : clan.getClanName();
                if (name == null) continue;
                final int size = Assemble.GetStringSize(name);
                if (size > CIOBufferPool.MAX_WIRE_BYTES - length) {
                    if (conn == pc.getNetConnection() && conn.getActiveChar() == pc) {
                        SC_SystemMessage.SafeSend(pc, "혈마크 목록이 전송 한도를 초과하여 표시할 수 없습니다.");
                    }
                    return false;
                }
                length += size;
                names.add(name);
            }
        }
        if (conn != pc.getNetConnection() || conn.getActiveChar() != pc) return false;
        final CIOFrame frame = conn.beginSafeDirectFrame(length, 0);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_PLEDGE_WATCH);
            buffer.writeH(type);
            if (type == 2) {
                buffer.writeD(names.size());
                for (String name : names) buffer.writeS(name);
            }
            buffer.writeH(0);
            committed = conn.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) conn.abortDirectFrame(frame);
        }
    }
}
