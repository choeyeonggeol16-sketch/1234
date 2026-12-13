// 공유 패킷 참조 수와 한글 인코딩의 동작 및 할당량을 검사한다.
package l1j.server.server.model.network.core.connection;

import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.nio.BufferOverflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.management.ThreadMXBean;

import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer.Source;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;

public final class NetworkCheck {
    private static final Charset CODEC = Charset.forName("MS949");
    private static final CIOBufferPool POOL = new CIOBufferPool(1, 8, 1, 2);
    private static final String TEXT = "캐릭터 이름 / 화면 공지 $1102";
    private static final String UNMAPPED = "한글😀\uD800A\uDC00\uFFFF";
    private static volatile Source published;
    private static MessageDigest digest;
    private static int cases;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("case " + cases);
    }

    private static Source source() {
        var lease = POOL.acquireSharedSource(32);
        check(lease != null);
        Source s = new Source(POOL, lease);
        s.mutableWire.order(ByteOrder.BIG_ENDIAN).put(2, (byte) 127);
        s.sealJava(3);
        return s;
    }

    private static void rejected(Runnable r) {
        try { r.run(); }
        catch (IllegalStateException ok) { return; }
        throw new AssertionError("invalid lifetime operation allowed");
    }

    private static void lifecycle() throws Exception {
        Source s = source();
        check(s.wire.isReadOnly() && s.wire.getShort(0) == 3 && s.mutableWire == null);
        check(s.retain() == s);
        s.release();
        check(POOL.usedSharedSourceSlots() == 1);
        var refs = Source.class.getDeclaredField("references");
        refs.setAccessible(true);
        if (refs.getType() == int.class) refs.setInt(s, Integer.MAX_VALUE);
        else ((AtomicInteger) refs.get(s)).set(Integer.MAX_VALUE);
        rejected(s::retain);
        if (refs.getType() == int.class) refs.setInt(s, 1);
        else ((AtomicInteger) refs.get(s)).set(1);
        s.release();
        check(POOL.usedSharedSourceSlots() == 0);
        Source live = source();
        rejected(s::retain);
        rejected(s::release);
        check(POOL.usedSharedSourceSlots() == 1);
        live.release();
        check(POOL.usedSharedSourceSlots() == 0);
        System.out.println("PASS retain limit, double release, no resurrection after lease reuse");
    }

    private static void parallel() throws Exception {
        int threads = 8, rounds = 25000;
        try (var workers = Executors.newFixedThreadPool(threads)) {
            var start = new CountDownLatch(1);
            var ready = new CountDownLatch(threads);
            Source s = source();
            var results = new ArrayList<Future<?>>();
            for (int t = 0; t < threads; t++) {
                String str = (t % 2 == 0 ? UNMAPPED : TEXT) + t;
                byte[] expected = str.getBytes(CODEC);
                s.retain();
                results.add(workers.submit(() -> {
                    ByteBuffer b = ByteBuffer.allocateDirect(256);
                    ready.countDown();
                    try {
                        check(start.await(30, TimeUnit.SECONDS));
                        for (int k = 0; k < rounds; ++k) {
                            s.retain();
                            try {
                                check(s.wire.get(2) == 127 && POOL.usedSharedSourceSlots() == 1);
                                b.clear();
                                CSharedBroadcast.writeMS949(b, str);
                                check(b.position() == expected.length);
                                for (int i = 0; i < expected.length; ++i) check(b.get(i) == expected[i]);
                            } finally { s.release(); }
                        }
                    } finally { s.release(); }
                    return null;
                }));
            }
            check(ready.await(30, TimeUnit.SECONDS));
            s.release();
            start.countDown();
            for (var task : results) task.get(45, TimeUnit.SECONDS);
            rejected(s::retain);
            check(POOL.usedSharedSourceSlots() == 0);
        }
        System.out.println("PASS 8 threads, 200000 concurrent retain/release and isolated encoders");
    }

    private static void number(int n) {
        for (int i = 0; i < 32; i += 8) digest.update((byte) (n >>> i));
    }

    private static void exercise(String str) {
        var expected = (str == null ? "" : str).getBytes(CODEC);
        for (boolean direct : new boolean[]{false, true}) {
            for (int prefix = 0; prefix <= 1; prefix++) {
                int needed = expected.length + prefix;
                for (int space : new int[]{0, 1, 2, 3, needed / 2, Math.max(0, needed-1), needed, needed+2}) {
                    var target = direct ? ByteBuffer.allocateDirect(space+12) : ByteBuffer.allocate(space+12);
                    target.position(2);
                    ByteBuffer b = target.slice().order(ByteOrder.LITTLE_ENDIAN);
                    b.position(3).limit(space+3);
                    int outcome = 0;
                    try {
                        if (prefix != 0) CSharedBroadcast.writeMS949S2(b, str);
                        else CSharedBroadcast.writeMS949(b, str);
                    } catch (BufferOverflowException overflow) { outcome = 1; }
                    catch (IllegalArgumentException oversized) { outcome = 2; }
                    check(outcome == (space < needed ? 1 : prefix == 1 && expected.length > 255 ? 2 : 0));
                    check(b.limit() == space+3 && b.order() == ByteOrder.LITTLE_ENDIAN);
                    if (outcome == 0) {
                        check(b.position() == needed+3);
                        if (prefix == 1) check(Byte.toUnsignedInt(b.get(3)) == expected.length);
                        for (int i = 0; i < expected.length; ++i) check(b.get(i + 3 + prefix) == expected[i]);
                    }
                    number(outcome);
                    number(b.position());
                    digest.update(target.clear());
                    ++cases;
                }
            }
        }
    }

    private static void encodings() throws Exception {
        digest = MessageDigest.getInstance("SHA-256");
        for (String s : new String[]{null, "", "world", TEXT, UNMAPPED, "x\0한", "A".repeat(255),
                "A".repeat(256), "김".repeat(127), "김".repeat(128), "김".repeat(8192)}) exercise(s);
        for (int start = 0; start < 65536; start += 256) {
            var row = new StringBuilder();
            for (int c = start; c < start+256; c++) row.append((char) c).append(' ');
            exercise(row.toString());
        }
        System.out.println("PASS MS949+S2 cases=" + cases + " digest=" + HexFormat.of().formatHex(digest.digest()));
    }

    private static WeakReference<?>[] probe() {
        String text = new String("참조 해제 " + UNMAPPED);
        ByteBuffer out = ByteBuffer.allocateDirect(4);
        try {
            CSharedBroadcast.writeMS949(out, text);
            throw new AssertionError("expected overflow");
        } catch (BufferOverflowException expected) {
            return new WeakReference<?>[]{new WeakReference<>(text), new WeakReference<>(out)};
        }
    }

    private static void noRetention() throws Exception {
        var refs = probe();
        for (int i = 0; i < 12 && !(refs[0].refersTo(null) && refs[1].refersTo(null)); ++i) {
            System.gc();
            Thread.sleep(20);
        }
        check(refs[0].refersTo(null) && refs[1].refersTo(null));
        System.out.println("PASS failed encoding releases source string and destination buffer");
    }

    private static long repeat(ByteBuffer b, String text, int rounds) {
        long hash = 0;
        for (int i = 0; i < rounds; ++i) {
            if (b == null) {
                Source s = source();
                published = s;
                s.retain();
                s.release();
                hash += s.wire.get(2);
                s.release();
            } else {
                b.clear();
                CSharedBroadcast.writeMS949(b, text);
                hash += b.position() * 257L + b.get(0);
            }
        }
        return hash;
    }

    private static void measure(ThreadMXBean bean, String mode, ByteBuffer buffer, String text) {
        long warm = repeat(buffer, text, 25000);
        long start = bean.getCurrentThreadAllocatedBytes();
        long sum = repeat(buffer, text, 100000);
        long bytes = bean.getCurrentThreadAllocatedBytes() - start;
        published = null;
        check(bytes >= 0 && sum == 4*warm && POOL.usedSharedSourceSlots() == 0);
        System.out.printf(Locale.ROOT, "ALLOC mode=%s rounds=100000 B/op=%.3f checksum=%d%n",
                mode, bytes / 100000.0, sum);
    }

    public static void main(String[] args) throws Exception {
        lifecycle();
        parallel();
        encodings();
        noRetention();
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        check(bean.isThreadAllocatedMemorySupported());
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        measure(bean, "source", null, null);
        measure(bean, "direct-ascii", ByteBuffer.allocateDirect(256), "simple message");
        measure(bean, "direct-korean", ByteBuffer.allocateDirect(256), TEXT);
        measure(bean, "direct-replace", ByteBuffer.allocateDirect(256), UNMAPPED);
        measure(bean, "heap-korean", ByteBuffer.allocate(256), TEXT);
        System.out.println("PASS network");
    }
}
