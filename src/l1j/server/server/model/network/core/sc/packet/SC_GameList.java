package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.L1Racing;

public final class SC_GameList {

    private SC_GameList() {}

    public static boolean send(CUserSocket client, int rank) {
        return send(client, rank, L1Racing.getInstance().toArray(0));
    }

    public static boolean send(CUserSocket client, int rank, L1PcInstance[] racers) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final int size = racers.length;
        final String[] names = new String[size];
        for (int i = 0; i < size; i++) {
            final String name = racers[i] == null ? null : racers[i].getName();
            names[i] = name == null ? "" : name;
        }
        int nameBytes = 0;
        for (int i = 0; i < size; i++) nameBytes += (names[i].length() << 1) + 1;
        final CIOFrame frame = connection.beginDirectFrame(8 + nameBytes);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EVENT);
            buffer.writeC(0x42);
            buffer.writeH(size);
            buffer.writeH(rank);
            for (int i = 0; i < size; i++) buffer.writeS(names[i]);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(L1PcInstance pc, int rank) {
        return pc != null && send(pc.getNetConnection(), rank);
    }

}
