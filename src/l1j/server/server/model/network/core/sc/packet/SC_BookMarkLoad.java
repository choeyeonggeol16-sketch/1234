package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.bookmark.CUserBookmark;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import java.util.Arrays;
import java.util.Comparator;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.templates.BookmarkSlot;

public final class SC_BookMarkLoad {
    private static final Logger LOG = Logger.getLogger(SC_BookMarkLoad.class.getName());
    private static final Comparator<Entry> DISPLAY_ORDER =
            Comparator.comparingInt((Entry e) -> e.order).thenComparingInt(e -> e.id);
    private SC_BookMarkLoad() {}

    private static final class Entry {
        final int id, order, map, x, y;
        final String name;
        Entry(BookmarkSlot mark) {
            id = mark.getNumId();
            order = mark.getTemp_id();
            name = mark.getName();
            map = mark.getMapId();
            x = mark.getLocX();
            y = mark.getLocY();
        }
    }

    public static boolean send(User pc) {
        if (pc == null) return false;
        final int booksize, markCount;
        final byte[] speed = new byte[CUserBookmark.SHORTCUTS];
        final Entry[] marks;
        final int wireSize;
        try {
            markCount = Math.clamp(pc.getMark_count(), 0, CUserBookmark.MAX_SLOT);
            booksize = markCount + 1 + CUserBookmark.SHORTCUTS;
            final BookmarkSlot[] slots = pc.getBookMarkArray();
            if (slots.length > markCount) return false;
            marks = new Entry[slots.length];
            // Freeze the row fields before frame admission. Display order may
            // have changed while session IDs stay stable until a full reload.
            boolean ordered = true;
            long payload = 0;
            for (int i = 0; i < slots.length; ++i) {
                final Entry entry = marks[i] = new Entry(slots[i]);
                if (i > 0 && DISPLAY_ORDER.compare(marks[i-1], entry) > 0) ordered = false;
                payload += 10L + Assemble.GetStringSize(entry.name);
            }
            if (!ordered) Arrays.sort(marks, DISPLAY_ORDER);
            // The five shortcut bytes and unused list positions share 0xff
            // padding, so sparse shortcuts need no search for the last one.
            Arrays.fill(speed, (byte) 0xFF);
            for (BookmarkSlot mark : pc.getSpeedBookMarkArray()) {
                final int index = mark.getSpeed_id();
                if (index >= 0 && index < speed.length) speed[index] = (byte) mark.getNumId();
            }
            wireSize = Math.toIntExact(2 + 5 + markCount + speed.length + 2 + 2 + payload);
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "SC_BookMarkLoad snapshot failed", ex);
            return false;
        }

        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(wireSize);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble b = frame.buffer();
            b.writeC(Opcodes.S_VOICE_CHAT);
            b.writeC(42);
            b.writeC(booksize);
            b.writeC(0);
            b.writeC(2);
            for (Entry mark : marks) b.writeC(mark.id);
            b.writeByte(speed);
            for (int i = marks.length; i < markCount; ++i) b.writeC(0xFF);
            b.writeH(markCount);
            b.writeH(marks.length);
            for (Entry mark : marks) {
                b.writeD(mark.id);
                b.writeS(mark.name);
                b.writeH(mark.map);
                b.writeH(mark.x);
                b.writeH(mark.y);
            }
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
