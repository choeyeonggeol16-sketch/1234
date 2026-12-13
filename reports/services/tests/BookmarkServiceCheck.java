import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.*;
import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.bookmark.CUserBookmark;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_BookMarkLoad;
import l1j.server.server.templates.BookmarkSlot;

/** Compare the actual frame with an independent encoder using the old byte layout. */
public final class BookmarkServiceCheck {
    static final boolean after = Boolean.getBoolean("rkern.services");
    static final Charset MS949 = Charset.forName("MS949");
    static final class Player extends User {
        CUserSocket client;
        Runnable onReady;
        @Override public CUserSocket getNetConnection() {
            if (onReady != null) { var callback = onReady; onReady = null; callback.run(); }
            return client;
        }
    }
    static final class Row extends BookmarkSlot {
        static int reads;
        @Override public int getSpeed_id() { reads++; return super.getSpeed_id(); }
    }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static Row row(int n, int shortcut) {
        Row r = new Row();
        r.setId(70000 + n); r.setTemp_id(n / 2); r.setSpeed_id(shortcut);
        r.setName("기억 위치" + n);
        r.setMapId((short)(32767 - n)); r.setLocX(33001+n); r.setLocY(33302-n);
        return r;
    }
    static void connect(Player p) throws Exception {
        p.client = CUserSocket.class.getDeclaredConstructor().newInstance();
    }
    static Object field(Player p, String name) throws Exception {
        return CUserSocket.class.getField(name).get(p.client);
    }
    static byte[] packet(Player p) {
        int max = Math.clamp(p.getMark_count(), 0, 100);
        BookmarkSlot[] marks = p.getBookMarkArray();
        Arrays.sort(marks, Comparator.comparingInt(BookmarkSlot::getTemp_id)
                .thenComparingInt(BookmarkSlot::getNumId));
        ByteBuffer b = ByteBuffer.allocate(20000).order(ByteOrder.LITTLE_ENDIAN);
        b.position(2);
        b.put((byte)Opcodes.S_VOICE_CHAT).put((byte)42).put((byte)(max+6)).put((byte)0).put((byte)2);
        for (var m : marks) b.put((byte)m.getNumId());
        byte[] tail = new byte[5 + max - marks.length];
        Arrays.fill(tail,(byte)255);
        for (var m : p.getSpeedBookMarkArray()) tail[m.getSpeed_id()] = (byte)m.getNumId();
        b.put(tail).putShort((short)max).putShort((short)marks.length);
        for (var m : marks) {
            b.putInt(m.getNumId());
            if (m.getName() != null) b.put(m.getName().getBytes(MS949));
            b.put((byte)0).putShort(m.getMapId()).putShort((short)m.getLocX()).putShort((short)m.getLocY());
        }
        return Arrays.copyOf(b.array(),b.position());
    }
    static void verify(Player p, MessageDigest digest) throws Exception {
        byte[] expected = packet(p);
        check(SC_BookMarkLoad.send(p));
        byte[] wire = (byte[])field(p,"wire");
        check(Arrays.equals(wire,expected));
        digest.update(wire);
    }
    static void run() throws Exception {
        Player p = new Player();
        connect(p);
        CUserBookmark book = p.getUserBookmark();
        Random random = new Random(19001);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        String[] samples = {null,"","A","한글","山","😀","\ud800","\udc00","a\0b","a".repeat(45)};
        for (int size=0; size<=100; size++) {
            p.setMark_count(size%2==0 ? size : size+1);
            var list = new ArrayList<BookmarkSlot>();
            var expected = new TreeMap<Integer,BookmarkSlot>();
            for (int i=0; i<size; i++) {
                int shortcut = i < 4 ? new int[]{4,0,4,8}[i] : random.nextInt(12)-4;
                Row r = row(i,shortcut);
                if (shortcut>=0 && shortcut<5) expected.putIfAbsent(shortcut,r);
                if (i<samples.length) r.setName(samples[i]);
                list.add(r);
            }
            Collections.shuffle(list,random);
            book.OnLoadList(list);
            list.clear();
            check(book.size()==size && Arrays.asList(book.snapshotShortcuts()).equals(new ArrayList<>(expected.values())));
            for (int i=0; i<size; i++) {
                BookmarkSlot b = book.FindWireSlot(i);
                check(b==book.FindById(70000+i) && (expected.get(b.getSpeed_id())==b || b.getSpeed_id()==-1));
            }
            check(book.FindWireSlot(-1)==null && book.FindWireSlot(size)==null);
            verify(p,digest);
            for (var m : book.snapshotSlots()) m.setTemp_id(-m.getTemp_id());
            verify(p,digest);
        }
        System.out.println("PASS bookmark 202 frames, sparse and duplicate shortcuts, stable wire IDs, SHA256="
                + HexFormat.of().formatHex(digest.digest()));
        var first = book.FindWireSlot(0);
        var copy = book.snapshotShortcuts();
        copy[0] = null;
        check(book.snapshotShortcuts()[0]!=null);
        book.RemoveCommittedSlot(first);
        check(book.FindById(70000)==null && book.FindWireSlot(0).getId()==70001);
        book.AppendCommittedSlot(first);
        check(book.FindWireSlot(99)==first);
        p.onReady = () -> { first.setName("modified"); first.setMapId((short)11); first.setLocX(33); };
        verify(p,digest);
        p.setMark_count(99);
        check(!SC_BookMarkLoad.send(p));
        p.setMark_count(120);
        verify(p,digest);
        for (String flag : List.of("connected","live","reserve","accept","throwCommit")) {
            connect(p);
            boolean fail = "throwCommit".equals(flag);
            CUserSocket.class.getField(flag).setBoolean(p.client,fail);
            try { check(!SC_BookMarkLoad.send(p) && !fail); }
            catch (IllegalStateException ex) { check(fail); }
            check((int)field(p,"aborts")==((fail||"accept".equals(flag))?1:0));
        }
        System.out.println("PASS bookmark reindex, detached arrays, delayed mutation, capacity and frame failures");
        connect(p);
        var rows = new ArrayList<BookmarkSlot>();
        for (int i=0; i<100; i++) rows.add(row(i, i<5 ? 4-i : -1));
        Row.reads=0;
        book.OnLoadList(rows);
        check(Row.reads==(after?100:700));
        System.out.println("OBSERVATION bookmark rows=100 shortcutGetterCalls="+Row.reads);
        var messages = (List<?>)field(p,"messages");
        var bean = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long start=0;
        for (int i=0; i<1500; i++) {
            if (i==500) start=bean.getCurrentThreadAllocatedBytes();
            check(SC_BookMarkLoad.send(p)); messages.clear();
        }
        long bytes = (bean.getCurrentThreadAllocatedBytes()-start)/1000;
        check(bytes>0);
        System.out.println("OBSERVATION bookmark rows=100 bytesPerSend="+bytes+" includes fake socket");
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
