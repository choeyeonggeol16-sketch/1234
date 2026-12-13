import java.io.DataOutputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.*;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CNPCClassConst;

public final class NpcTextCheck {
    static Instrumentation inst;
    public static void premain(String options, Instrumentation agent) { inst = agent; }
    static void check(boolean condition) { if (!condition) throw new AssertionError(); }

    public static void main(String[] args) throws Exception {
        Field storage = String.class.getDeclaredField("value");
        storage.setAccessible(true);
        var snapshot = CObjectDB.LoadNPC();
        var digest = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
        var objects = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        var names = new HashMap<String,CNPCClassConst>();
        var distinct = new HashSet<String>();
        int rows = 0, strings = 0, references = 0;
        long bytes = 0;
        CNPCClassConst repeated = null;
        String[] columns = {"name", "nameid", "impl", "size"};
        try (var rs = CDefinitionScript.open("npc")) {
            while (rs.next()) {
                rows++;
                int id = rs.getInt("npcid");
                var npc = snapshot.getTemplate(id);
                check(npc != null && id == npc.get_npcId());
                String[] values = {npc.get_name(),npc.get_nameid(),npc.getImpl(),npc.get_size()};
                out.writeInt(id);
                out.writeInt(npc.getCreationType());
                out.writeInt(npc.get_family());
                for (int i = 0; i < columns.length; i++) {
                    var value = values[i];
                    check(Objects.equals(value,rs.getString(columns[i])));
                    out.writeBoolean(value != null);
                    if (value == null) continue;
                    out.writeUTF(value);
                    references++;
                    distinct.add(value);
                    if (objects.add(value)) {
                        strings++;
                        bytes += inst.getObjectSize(value);
                        var array = storage.get(value);
                        if (objects.add(array)) bytes += inst.getObjectSize(array);
                    }
                }
                if (!npc.get_name().isBlank() && names.putIfAbsent(npc.get_name(), npc) != null)
                    repeated = npc;
            }
        }
        check(rows == 5000 && repeated != null);
        for (String key : new TreeSet<>(names.keySet())) {
            int id = snapshot.findNpcIdByName(key);
            check(snapshot.getTemplate(id).get_name().equals(key));
            out.writeInt(id);
        }
        var compact = new TreeSet<String>();
        names.keySet().forEach(name -> compact.add(name.replace(" ", "")));
        for (String key : compact) {
            int id = snapshot.findNpcIdByNameWithoutSpace(key);
            check(snapshot.getTemplate(id).get_name().replace(" ", "").equals(key));
            out.writeInt(id);
        }
        for (String key : new String[]{"", null, " ", "\t", "  abc", "a  b", "💠"}) {
            out.writeInt(snapshot.findNpcIdByNameWithoutSpace(key));
        }
        var meter = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] runs = new long[5];
        for (int n = -2; n < runs.length; n++) {
            long start = meter.getCurrentThreadAllocatedBytes();
            for (int i=0; i<100; i++) check(snapshot.findNpcIdByNameWithoutSpace("missing__Test__") == 0);
            if (n >= 0) runs[n] = meter.getCurrentThreadAllocatedBytes() - start;
        }
        Arrays.sort(runs);
        System.out.printf("ALLOC compactMiss bytes=%d samples=%s%n",runs[2], Arrays.toString(runs));
        System.out.printf("PASS compact lookups=%d%n",compact.size());
        System.out.printf("PASS prototypes=%d references=%d unique=%d nameLookups=%d SHA256=%s%n",
                rows,references,distinct.size(),names.size(),HexFormat.of().formatHex(digest.digest()));
        System.out.printf("SIZE npcText bytes=%d strings=%d objects=%d%n",bytes,strings,objects.size());

        var first = names.get(repeated.get_name());
        String original = first.get_name();
        var copy = first.clone();
        copy.set_name("changed");
        repeated.set_name("  💠 a  b \tＣ　d  ");
        check(snapshot.findNpcIdByNameWithoutSpace("💠ab\tＣ　d") == repeated.get_npcId());
        check(snapshot.findNpcIdByNameWithoutSpace("💠abＣd") == 0);
        check(snapshot.findNpcIdByNameWithoutSpace("💠a b\tＣ　d") == 0);
        repeated.set_name("another");
        check(first.get_name().equals(original) && !original.equals(copy.get_name()));
        CObjectDB.ReloadNPC();
        var next = CObjectDB.LoadNPC();
        check(next != snapshot && next.getTemplate(repeated.get_npcId()).get_name().equals(original));
        check(repeated.get_name().equals("another"));
        Path file = Path.of("broken.tsv").toAbsolutePath();
        Files.writeString(file,"@columns\tnpcid\n@keys\ninvalid\trow\n");
        System.setProperty("rkern.definition.npc",file.toString());
        try { CObjectDB.ReloadNPC(); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(next == CObjectDB.LoadNPC()); }
        System.out.println("PASS independent setters, clone, replacement, failed reload, previous snapshot");
    }
}
