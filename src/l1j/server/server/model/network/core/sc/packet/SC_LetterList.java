package l1j.server.server.model.network.core.sc.packet;

import java.util.List;
import java.util.function.Consumer;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.post.CPost.Header;
import l1j.server.server.model.network.buffer.Assemble;

/** Encodes the existing L1 mail operations from already-authorized data. */
public final class SC_LetterList {
    public static final int TYPE_RECEIVE = 0;

    private SC_LetterList() {}

    public static boolean sendList(L1PcInstance pc, int type, List<Header> headers) {
        long bytes = 36L;
        long capacity = bytes;
        for (Header item : headers) {
            bytes += 10L + encodedLimit(item.sender(), false);
            capacity = Math.max(capacity, bytes + wideWriteCapacity(item.subject()));
            bytes += encodedLimit(item.subject(), true);
        }
        return send(pc, capacity, buffer -> {
            buffer.writeC(type);
            buffer.writeH(headers.size());
            for (Header item : headers) {
                buffer.writeD(item.id());
                buffer.writeC(item.isCheck());
                buffer.writeD(item.time());
                buffer.writeC(0);
                buffer.writeS(item.sender());
                buffer.writeSS(item.subject());
            }
        });
    }

    public static boolean sendWritten(L1PcInstance pc, int writeType, int id, int type, String name, String title) {
        final String sender = name == null ? "" : name;
        final String subject = title == null ? "" : title;
        return send(pc, 38L + encodedLimit(sender, false) + wideWriteCapacity(subject), buffer -> {
            buffer.writeC(writeType);
            buffer.writeD(id);
            buffer.writeC(type);
            buffer.writeS(sender);
            buffer.writeSS(subject);
        });
    }

    public static boolean sendRead(L1PcInstance pc, int type, int id, String content) {
        final String body = content == null ? "" : content;
        return send(pc, 37L + wideWriteCapacity(body), buffer -> {
            buffer.writeC(type);
            buffer.writeD(id);
            buffer.writeSS(body);
        });
    }

    public static boolean sendState(L1PcInstance pc, int type, int id, boolean value) {
        return send(pc, 39L, buffer -> {
            buffer.writeC(type);
            buffer.writeD(id);
            buffer.writeC(value ? 1 : 0);
        });
    }

    private static long encodedLimit(String text, boolean doubled) {
        return 2L * text.length() + (doubled ? 2L : 1L);
    }

    // Assemble.writeSS reserves twice the MS949 byte count before writing compact pairs.
    private static long wideWriteCapacity(String text) { return 4L * text.length() + 2L; }

    private static boolean send(L1PcInstance pc, long capacity, Consumer<Assemble> write) {
        final var client = pc == null ? null : pc.getNetConnection();
        if (client == null || !client.isConnected() || !client.isClientConnected()) return false;
        if (capacity > Integer.MAX_VALUE) throw new IllegalStateException("Mail packet too large: " + capacity);
        final var frame = client.beginDirectFrame((int) capacity);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_MAIL_INFO);
            write.accept(buffer);
            committed = client.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) client.abortDirectFrame(frame);
        }
    }
}
