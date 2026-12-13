import com.sun.management.ThreadMXBean;
import java.io.DataOutputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftOutputItem;
import l1j.server.server.templates.CItemConstInfo;
public final class ItemIndexCheck {
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation in) { inst = in; }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    static final class Graph {
        final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        long bytes;
        void add(Object obj) throws Exception {
            if (obj == null || obj instanceof String || obj instanceof CItemConstInfo || !seen.add(obj)) return;
            bytes += inst.getObjectSize(obj);
            if (obj instanceof Object[] refs) {
                for (Object ref : refs) add(ref);
            } else if (!obj.getClass().isArray()) {
                for (Class<?> type = obj.getClass(); type != Object.class; type = type.getSuperclass()) {
                    for (Field f : type.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                        f.setAccessible(true);
                        add(f.get(obj));
                    }
                }
            }
        }
        long count(Class<?> type) {return seen.stream().filter(type::isInstance).count();}
    }

    static final MessageDigest digest;
    static {
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    static final DataOutputStream out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest));

    static void names() throws Exception {
        var data = CObjectDB.LoadItem();
        var graph = new Graph();
        int maps = 0;
        for (Field f : data.getClass().getDeclaredFields()) {
            if (Map.class.isAssignableFrom(f.getType()) && f.getName().toLowerCase(Locale.ROOT).contains("name")) {
                f.setAccessible(true);
                graph.add(f.get(data));
                maps++;
            }
        }
        check(maps == 2 || maps == 3);
        var expected = new TreeMap<String,List<CItemConstInfo>>();
        var compact = new HashMap<String,CItemConstInfo>();
        var items = data.getAllTemplates();
        for (int id : items.keys()) {
            var item = items.get(id);
            String name = item.getName();
            if (name == null) continue;
            expected.computeIfAbsent(name, n -> new ArrayList<>()).add(item);
            compact.putIfAbsent(name.replace(" ", "").toLowerCase(), item);
        }
        int duplicate = 0;
        for (var e : expected.entrySet()) {
            String name = e.getKey();
            var all = data.findItemByName(name);
            check(all.equals(e.getValue()));
            if (all.size() > 1) duplicate++;
            int id = all.getFirst().getItemId();
            check(data.findItemIdByName(name) == id);
            out.writeUTF(name);
            out.writeInt(all.size());
            for (var row : all) out.writeInt(row.getItemId());
            int first = compact.get(name.replace(" ", "").toLowerCase()).getItemId();
            check(data.findItemIdByNameWithoutSpace(" " + name + " ") == first);
            out.writeInt(first);
            all.clear();
            check(data.findItemByName(name).equals(e.getValue()));
        }
        for (String absent : new String[]{null, "No item.__test__"}) {
            check(data.findItemByName(absent).isEmpty());
            check(data.findItemIdByName(absent) == 0 && data.findItemIdByNameWithoutSpace(absent) == 0);
        }
        check(items.size() == 6185 && duplicate > 0);
        System.out.printf("PASS items=%d names=%d duplicateNames=%d compactNames=%d independent copies%n",
                items.size(),expected.size(),duplicate,compact.size());
        System.out.printf("SIZE names bytes=%d objects=%d lists=%d%n",graph.bytes,graph.seen.size(),graph.count(List.class));
    }

    static void descriptions() throws Exception {
        var data = CObjectDB.LoadItem();
        var expected = new TreeMap<Integer,List<CItemConstInfo>>();
        var all = data.getAllTemplates();
        for (int id : all.keys()) {
            var item = all.get(id);
            expected.computeIfAbsent(item.getItemDescId(), d -> new ArrayList<>()).add(item);
        }
        var request = new CraftOutputItem();
        int crafted = 0;
        int duplicate = 0;
        int one = 0;
        int two = 0;
        for (var e : expected.entrySet()) {
            var actual = data.findDescCachedItems(e.getKey());
            check(actual.equals(e.getValue()));
            try { actual.remove(0); throw new AssertionError(); }
            catch (UnsupportedOperationException expectedFailure) {}
            if (actual.size() == 1) one++;
            if (actual.size() == 2) two++;
            out.writeInt(e.getKey());
            out.writeInt(actual.size());
            request.set_nameId(e.getKey());
            for (var item : actual) {
                request.set_iconId(item.getGfxId());
                request.set_bless(item.getBless());
                CItemConstInfo first = null;
                for (var candidate : e.getValue()) {
                    if (candidate.getGfxId() == item.getGfxId() && candidate.getBless() == item.getBless()) {
                        first = candidate;
                        break;
                    }
                }
                check(first != null && data.findCraftCachedItem(request) == first);
                if (first != item) duplicate++;
                out.writeInt(item.getItemId());
                out.writeInt(first.getItemId());
                crafted++;
            }
            request.set_iconId(Integer.MIN_VALUE);
            check(data.findCraftCachedItem(request) == null);
        }
        request.set_nameId(Integer.MIN_VALUE);
        check(data.findDescCachedItems(Integer.MIN_VALUE) == null && data.findCraftCachedItem(request) == null);
        var graph = new Graph();
        var field = data.getClass().getDeclaredField("descriptionItems");
        field.setAccessible(true);
        graph.add(field.get(data));
        System.out.printf("PASS descriptions=%d singleton=%d pairs=%d crafted=%d nonfirst=%d immutable%n",
                expected.size(),one,two,crafted,duplicate);
        System.out.printf("SIZE descriptions bytes=%d objects=%d lists=%d%n",graph.bytes,graph.seen.size(),graph.count(List.class));
    }

    static void reload() throws Exception {
        var original = CObjectDB.LoadItem();
        int first = original.getAllTemplates().keys()[0];
        var item = original.getAllTemplates().get(first);
        var names = original.findItemByName(item.getName());
        var desc = original.findDescCachedItems(item.getItemDescId());
        Path broken = Files.writeString(Path.of("broken.tsv"), "@columns\titem_id\n@keys\ninvalid\trow\n");
        System.setProperty("rkern.definition.etcitem",broken.toAbsolutePath().toString());
        try { CObjectDB.ReloadItem(); throw new AssertionError("unexpected success"); }
        catch (IllegalStateException expected) { System.out.println("PASS failed reload " + expected.getMessage()); }
        finally { System.clearProperty("rkern.definition.etcitem"); }
        check(CObjectDB.LoadItem() == original);
        check(CObjectDB.LoadItem().findItemByName(item.getName()).equals(names));
        check(CObjectDB.LoadItem().findDescCachedItems(item.getItemDescId()) == desc);
        CObjectDB.ReloadItem();
        check(CObjectDB.LoadItem() != original);
        check(original.findItemByName(item.getName()).equals(names));
        check(original.findDescCachedItems(item.getItemDescId()) == desc);
        check(CObjectDB.LoadItem().getAllTemplates().get(first) != item);
        System.out.println("PASS generation rollback and independence");
    }

    static String verify() throws Exception {
        names();
        descriptions();
        return HexFormat.of().formatHex(digest.digest());
    }

    public static void main(String[] args) throws Exception {
        String hash = verify();
        reload();
        check(hash.equals(verify()));
        System.out.println("PASS SHA-256 " + hash);
        var bean = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        long[] allocated = new long[5];
        for (int i = -2; i < allocated.length; i++) {
            long before = bean.getCurrentThreadAllocatedBytes();
            CObjectDB.ReloadItem();
            long delta = bean.getCurrentThreadAllocatedBytes() - before;
            if (i >= 0) allocated[i] = delta;
        }
        Arrays.sort(allocated);
        System.out.printf("ALLOC median=%d samples=%s%n",allocated[2],Arrays.toString(allocated));
        System.exit(0);
    }
}
