import java.io.DataOutputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.utils.SpecialStats;
import l1j.server.server.utils.eKind;

/** Counts only SpecialStats objects, their owned arrays and the optional static iteration array. */
public class ItemStatsCheck {
    private static Instrumentation instrumentation;
    public static void premain(String ignored, Instrumentation inst) { instrumentation = inst; }

    private static final IdentityHashMap<Object,Boolean> seen = new IdentityHashMap<>();
    private static long bytes;
    private static int arrays;

    static void count(Object value) {
        if (value == null || seen.put(value, Boolean.TRUE) != null) return;
        bytes += instrumentation.getObjectSize(value);
        if (value.getClass().isArray()) arrays++;
    }

    static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    static void expect(Class<? extends Throwable> type, Runnable operation) {
        try { operation.run(); }
        catch (RuntimeException ex) {
            check(ex.getClass() == type, ex.toString());
            return;
        }
        throw new AssertionError("Missing " + type.getName());
    }

    static void boundaries() throws Exception {
        var stats = new SpecialStats();
        check(stats.isEmpty(), "new item");
        stats.equipTo(null, 1);
        stats.appendResistText(null);
        expect(NullPointerException.class, () -> stats.getResist(null));
        expect(NullPointerException.class, () -> stats.getPierce(null));
        for (int id : new int[]{Integer.MIN_VALUE,-1,6,Integer.MAX_VALUE}) {
            stats.putResist(id, 0);
            stats.putPierce(id, -1);
            expect(ArrayIndexOutOfBoundsException.class, () -> stats.putResist(id, 1));
            expect(ArrayIndexOutOfBoundsException.class, () -> stats.putPierce(id, 1));
        }
        check(stats.isEmpty(), "invalid options");
        stats.putPierce(0, 1);
        check(!stats.isEmpty(), "reserved zero slot counts for emptiness");
        stats.equipTo(null, 1);
        stats.putResist(5, 1);
        stats.putResist(5, Integer.MAX_VALUE);
        stats.putResist(5, -1);
        stats.putPierce(1, 2);
        stats.putPierce(1, 0);
        check(stats.getResist(eKind.ALL) == Integer.MAX_VALUE && stats.getPierce(eKind.ABILITY) == 2, "overwrite");
        var text = new StringBuilder("prefix");
        stats.appendResistText(text);
        check(text.toString().equals("prefix전체+2147483647"), "display");
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int n = 0; n < 100; n++) {
                var pair = new SpecialStats();
                var start = new CyclicBarrier(2);
                var a = pool.submit(() -> { start.await(); pair.putResist(4, 9); return 0; });
                var b = pool.submit(() -> { start.await(); pair.putPierce(4, 7); return 0; });
                a.get();
                b.get();
                check(pair.getResist(eKind.FEAR) == 9 && pair.getPierce(eKind.FEAR) == 7, "concurrent writes");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        CompanionClassInfo.do_load();
        var items = CObjectDB.LoadItem().getAllTemplates();
        int[] ids = items.keys();
        Arrays.sort(ids);
        var pc = new User();
        var hash = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),hash));
        var fields = SpecialStats.class.getDeclaredFields();
        for (Field f : fields) {
            f.setAccessible(true);
            if (Modifier.isStatic(f.getModifiers()) && f.getType().isArray()) count(f.get(null));
        }
        int active = 0;
        var kinds = eKind.values();
        for (int id : ids) {
            var template = items.get(id);
            var stats = template.getSpecialStats();
            check(stats == template.getSpecialStats() && !seen.containsKey(stats), "template identity");
            count(stats);
            for (Field f : fields)
                if (!Modifier.isStatic(f.getModifiers()) && f.getType().isArray()) count(f.get(stats));
            if (!stats.isEmpty()) active++;
            var sb = new StringBuilder();
            stats.appendResistText(sb);
            out.writeInt(id);
            out.writeBoolean(stats.isEmpty());
            out.writeUTF(sb.toString());
            for (eKind kind : kinds) {
                out.writeInt(stats.getResist(kind));
                out.writeInt(stats.getPierce(kind));
            }
            template.equipmentItem(pc, true);
            for (eKind kind : kinds) {
                out.writeInt(pc.GetSpecialResistance(kind));
                out.writeInt(pc.GetSpecialPierce(kind));
            }
            template.equipmentItem(pc, false);
            for (eKind kind : kinds) {
                check(pc.GetSpecialResistance(kind) == 0 && pc.GetSpecialPierce(kind) == 0, "unequip " + id);
            }
        }
        check(active > 0 && ids.length > active, "incomplete fixture");
        boundaries();
        out.flush();
        System.out.printf("PASS definitions=%d active=%d empty=%d concurrency=100 SHA256=%s%n",
                ids.length,active,ids.length-active,HexFormat.of().formatHex(hash.digest()));
        System.out.printf("SIZE containers=%d arrays=%d objects=%d bytes=%d%n",
                ids.length,arrays,seen.size(),bytes);
    }
}
