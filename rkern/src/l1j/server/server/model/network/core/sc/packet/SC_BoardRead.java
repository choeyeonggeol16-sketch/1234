package l1j.server.server.model.network.core.sc.packet;

import java.nio.charset.Charset;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.world.community.CCommunity.Article;

/** Encodes an already-loaded L1 article and its original body padding. */
public final class SC_BoardRead {
    private static final int CONTENT_MIN_LENGTH = 100;
    private static final int FIXED_BYTES = CIOConfig.HEADER_SIZE + 1 + 4 + 3 + 3;
    private static final Charset MS949 = Charset.forName("MS949");

    private SC_BoardRead() { }

    public static boolean fits(String name, String title, String date, String content) {
        if (content.length() > CIOConfig.MAX_WIRE_PACKET_SIZE) return false;
        final long limit = FIXED_BYTES + 2L * (name.length() + title.length() + date.length())
                + Math.max(CONTENT_MIN_LENGTH, 2L * content.length());
        return limit <= CIOConfig.MAX_WIRE_PACKET_SIZE
                || frameSize(name, title, date, content.getBytes(MS949).length) <= CIOConfig.MAX_WIRE_PACKET_SIZE;
    }

    private static long frameSize(String name, String title, String date, int bodyBytes) {
        final long header = FIXED_BYTES + 2L * (name.length() + title.length() + date.length());
        final int body = Math.max(CONTENT_MIN_LENGTH, bodyBytes);
        if (header + body <= CIOConfig.MAX_WIRE_PACKET_SIZE) return header + body;
        return FIXED_BYTES + (long) name.getBytes(MS949).length + title.getBytes(MS949).length
                + date.getBytes(MS949).length + body;
    }

    public static boolean sendArticle(L1PcInstance pc, Article article) {
        final var socket = pc.getNetConnection();
        if (socket == null || !socket.isClientConnected()
                || article.content().length() > CIOConfig.MAX_WIRE_PACKET_SIZE) return false;
        final var header = article.header();
        final byte[] content = article.content().getBytes(MS949);
        final long capacity = frameSize(header.name(), header.title(), header.date(), content.length);
        if (capacity > CIOConfig.MAX_WIRE_PACKET_SIZE) return false;
        final var frame = socket.beginDirectFrame((int) capacity);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final var buffer = frame.buffer();
            buffer.writeC(Opcodes.S_BOARD_READ);
            buffer.writeD(header.id());
            buffer.writeS(header.name());
            buffer.writeS(header.title());
            buffer.writeS(header.date());
            buffer.writeByte(content);
            for (int i = content.length; i < CONTENT_MIN_LENGTH; i++) buffer.writeC(0x20);
            buffer.writeS(".");
            buffer.writeC(0);
            committed = socket.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) socket.abortDirectFrame(frame);
        }
    }
}
