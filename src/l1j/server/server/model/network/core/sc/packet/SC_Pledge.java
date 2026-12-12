package l1j.server.server.model.network.core.sc.packet;

import java.nio.ByteBuffer;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Pledge {
    private static final int NOTE_BYTES = 62;

    private SC_Pledge() {}

    /** Fields copied from live actors and database rows before sending any page. */
    public static final class Members {
        private static final int BYTES_PER_MEMBER = 3;
        private final String[] names;
        private final String[] notes;
        private final byte[] rankLevelType;
        private int count;

        public Members(int capacity) {
            names = new String[capacity];
            notes = new String[capacity];
            rankLevelType = new byte[capacity * BYTES_PER_MEMBER];
        }

        public void add(String name, int rank, int level, String memo, int type) {
            final int offset = count * BYTES_PER_MEMBER;
            names[count] = name;
            notes[count] = memo;
            rankLevelType[offset] = (byte) rank;
            rankLevelType[offset + 1] = (byte) level;
            rankLevelType[offset + 2] = (byte) type;
            count++;
        }

        public int size() { return count; }
    }

    public static boolean sendAnnounce(L1PcInstance pc, L1Clan clan) {
        if (pc == null) return false;
        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final String clanName = clan == null || clan.getClanName() == null ? "" : clan.getClanName();
        final String leaderName = clan == null || clan.getLeaderName() == null ? "" : clan.getLeaderName();
        final int emblemId = clan == null ? 0 : clan.getEmblemId();
        final boolean hasHouse = clan != null && clan.getHouseId() != 0;
        final boolean hasCastle = clan != null && clan.getCastleId() != 0;
        final int birthDay = clan == null || clan.getClanBirthDay() == null ? 0
                : (int) (clan.getClanBirthDay().getTime() / 1000);
        final String announcement = clan == null || clan.getAnnouncement() == null
                ? "" : clan.getAnnouncement();
        final CIOFrame frame = connection.beginDirectFrame(24 + ((clanName.length() + leaderName.length() + announcement.length()) << 1));
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EVENT);
            buffer.writeC(167);
            buffer.writeS(clanName);
            buffer.writeS(leaderName);
            buffer.writeD(emblemId);
            buffer.writeC(hasHouse ? 1 : 0);
            buffer.writeC(hasCastle ? 1 : 0);
            buffer.writeC(0);
            buffer.writeD(birthDay);
            buffer.writeS(announcement);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean sendMembers(L1PcInstance pc, int pages, int page, Members members, int start, int end) {
        final CUserSocket client = pc == null ? null : pc.getNetConnection();
        if (client == null || !client.isClientConnected() || end - start > 255) return false;
        long capacity = 10L;
        for (int index = start; index < end; index++) {
            final String name = members.names[index];
            capacity += 78L + ((name == null ? 0L : name.length()) << 1);
        }

        if (capacity > Integer.MAX_VALUE) return false;
        final CIOFrame frame = client.beginDirectFrame((int) capacity);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EVENT);
            buffer.writeC(170);
            buffer.writeC(pages);
            buffer.writeC(page);
            buffer.writeC(end - start);
            for (int index = start; index < end; index++) {
                final String name = members.names[index];
                final int offset = index * Members.BYTES_PER_MEMBER;
                buffer.writeS(name == null ? "" : name);
                buffer.writeBytes(members.rankLevelType, offset, 2);
                buffer.writeFixedMs949(members.notes[index], NOTE_BYTES);
                buffer.writeD(0); // Legacy client member slot field.
                buffer.writeByte(members.rankLevelType[offset + 2]);
                buffer.writeD((int) (System.currentTimeMillis() / 1000L));
            }
            buffer.writeH(0);
            committed = client.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) client.abortDirectFrame(frame);
        }
    }

    public static boolean sendWriteNotes(L1PcInstance pc, String name, String notes) {
        if (pc == null) return false;
        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final String targetName = name == null ? "" : name;
        final CIOFrame frame = connection.beginDirectFrame(72 + (targetName.length() << 1));
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EVENT);
            buffer.writeC(169);
            buffer.writeS(targetName);
            buffer.writeFixedMs949(notes, NOTE_BYTES);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    /**
     * Clan notification is recipient-independent during a single locked clan
     * tick. Snapshot the source fields once; retain the individual sendBless
     * method for asynchronous, recipient-timed updates (e.g. CS_Craft).
     */
    public static CSharedBroadcast.NativeWireWriter
            nativeBlessWriter(L1Clan clan, int bless) {
        final long blessCount = clan == null ? 0L : clan.getBlessCount();
        final int[] times = clan == null ? new int[4] : clan.getBuffTime();
        return out -> {
            out.put((byte) Opcodes.S_EXTENDED_PROTOBUF).putShort((short) 0x8a);
            out.put((byte) 0x08);
            writeNativeVarint(out, (int) (blessCount / 10000));
            out.put((byte) 0x10);
            writeNativeVarint(out, 40000);
            out.put((byte) 0x18);
            writeNativeVarint(out, 30000);
            out.put((byte) 0x20);
            writeNativeVarint(out, 1000);
            for (int i = 0; i < 4; i++) {
                final int value = i < times.length ? times[i] : 0;
                final int time = value == 0 ? 172800 : value;
                final int size = nativeVarintSize(time);
                out.put((byte) 0x2a);
                writeNativeVarint(out, 27 + size);
                out.put((byte) 0x0a).put((byte) (size + 6));
                out.put((byte) 0x08);
                writeNativeVarint(out, 2724 + i);
                out.put((byte) 0x10);
                writeNativeVarint(out, time);
                out.put((byte) 0x18);
                out.put((byte) (value == 0 ? 1 : bless == i + 1 ? 2 : 3));
                out.put((byte) 0x12);
                CSharedBroadcast.writeMS949S2(out, "$" + (22503 + i));
                out.put((byte) 0x1a);
                CSharedBroadcast.writeMS949S2(out, "$" + (22508 + i));
                out.put((byte) 0x20);
                writeNativeVarint(out, 7233 + i * 2);
            }
            out.putShort((short) 0);
        };
    }

    private static int nativeVarintSize(int n) {
        if (n < 0) return 10;
        if (n < (1 << 7)) return 1;
        if (n < (1 << 14)) return 2;
        if (n < (1 << 21)) return 3;
        if (n < (1 << 28)) return 4;
        return 5;
    }

    private static void writeNativeVarint(ByteBuffer out, long n) {
        while ((n & ~0x7fL) != 0L) {
            out.put((byte) ((n & 0x7fL) | 0x80L));
            n >>>= 7;
        }
        out.put((byte) n);
    }

    public static boolean sendBless(L1PcInstance pc, L1Clan clan, int bless) {
        if (pc == null) return false;
        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final long blessCount = clan == null ? 0L : clan.getBlessCount();
        final int[] times = clan == null ? new int[4] : clan.getBuffTime();
        final CIOFrame frame = connection.beginDirectFrame(512);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
            buffer.writeH(0x8a);
            buffer.writeC(0x08);
            buffer.write7B((int) (blessCount / 10000));
            buffer.writeC(0x10);
            buffer.write7B(40000);
            buffer.writeC(0x18);
            buffer.write7B(30000);
            buffer.writeC(0x20);
            buffer.write7B(1000);
            for (int i = 0; i < 4; i++) {
                final int value = i < times.length ? times[i] : 0;
                final int time = value == 0 ? 172800 : value;
                buffer.writeC(0x2a);
                buffer.write7B(27 + buffer.bitlengh(time));
                buffer.writeC(0x0a);
                buffer.writeC(buffer.bitlengh(time) + 6);
                buffer.writeC(0x08);
                buffer.write7B(2724 + i);
                buffer.writeC(0x10);
                buffer.write7B(time);
                buffer.writeC(0x18);
                buffer.writeC(value == 0 ? 1 : bless == i + 1 ? 2 : 3);
                buffer.writeC(0x12);
                buffer.writeS2("$" + (22503 + i));
                buffer.writeC(0x1a);
                buffer.writeS2("$" + (22508 + i));
                buffer.writeC(0x20);
                buffer.write7B(7233 + (i * 2));
            }
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
