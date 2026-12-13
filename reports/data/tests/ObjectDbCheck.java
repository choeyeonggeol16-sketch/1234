import java.io.DataOutputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.item.drop.ItemDropStruct;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CNPCClassConst.DropDefinition;

public final class ObjectDbCheck {
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation in) { inst = in; }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    // Account for index/list storage only. Keys, templates and their own data are not counted.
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

    static void rows(Map<Integer,List<ItemDropStruct>> groups, Map<Integer,ItemDropStruct> money,
                     boolean isMoney) throws Exception {
        try(var rs = CDefinitionScript.open(isMoney ? "droplist_adena" : "droplist")) {
            while (rs.next()) {
                var row = new ItemDropStruct(rs.getInt("itemId"),rs.getInt("min"),rs.getInt("max"),rs.getInt("chance"));
                int id = rs.getInt("mobId");
                var group = groups.computeIfAbsent(id, k -> new ArrayList<>());
                if (isMoney) money.put(id, row);
                else group.add(row);
            }
        }
    }

    static void save(ItemDropStruct row) throws Exception {
        out.writeBoolean(row != null);
        if (row != null) {
            out.writeInt(row.itemClassId());
            out.writeInt(row.dropMin());
            out.writeInt(row.dropMax());
            out.writeInt(row.dropProb());
        }
    }

    static void drops() throws Exception {
        var normal = new TreeMap<Integer,List<ItemDropStruct>>();
        var money = new TreeMap<Integer,ItemDropStruct>();
        rows(normal,money,false);
        rows(normal,money,true);
        CObjectDB.LoadNPCDropData();
        Graph graph = new Graph();
        int count = 0;
        for (var group : normal.entrySet()) {
            int id = group.getKey();
            var d = CObjectDB.BindNPCDropData(id).GetLoadedSnapshot();
            var items = group.getValue();
            check(d.GetItemDropCount() == items.size() && Objects.equals(d.GetAdenaDrop(),money.get(id)));
            graph.add(d);
            out.writeInt(id);
            out.writeBoolean(d.RequiresLiveInventory());
            out.writeInt(items.size());
            for (int i=0; i<items.size(); i++) {
                check(d.GetItemDrop(i).equals(items.get(i)));
                save(d.GetItemDrop(i));
                count++;
            }
            save(d.GetAdenaDrop());
            int[] display = items.stream().mapToInt(ItemDropStruct::itemClassId).sorted().toArray();
            check(d.GetDisplayItemCount() == Math.min(15,display.length));
            for(int i=0; i<d.GetDisplayItemCount(); i++){
                check(display[display.length-1-i] == d.GetDisplayItemClassId(i));
                out.writeInt(d.GetDisplayItemClassId(i));
            }
        }
        check(count == 25851 && money.size() == 1934);
        System.out.printf("PASS mobs=%d normal=%d adena=%d in source order, display IDs, live inventory%n",
                normal.size(),count,money.size());
        System.out.printf("SIZE drops bytes=%d objects=%d rows=%d groups=%d%n",graph.bytes,graph.seen.size(),
                graph.count(ItemDropStruct.class),graph.count(DropDefinition.class));
    }

    static void reload() throws Exception {
        String header = "@columns\tmobId\titemId\tmin\tmax\tchance\n@keys\n";
        Path normal = Path.of("custom.tsv").toAbsolutePath(), adena = Path.of("money.tsv").toAbsolutePath();
        System.setProperty("rkern.definition.droplist",normal.toString());
        System.setProperty("rkern.definition.droplist_adena",adena.toString());
        String a="\t20122\t1\t1\t1000\n", b="\t40074\t1\t2\t2500\n";
        String repeated=header+"1"+a+"1"+b+"1"+a+"2"+a+"2"+b+"2"+a+"3"+b+"3"+a+"3"+a;
        Files.writeString(normal,repeated);
        Files.writeString(adena,header+"4\t40308\t2\t5\t1000000\n");
        CObjectDB.ReloadNPCDropData();
        var one=CObjectDB.BindNPCDropData(1);
        var two=CObjectDB.BindNPCDropData(2);
        var old=one.GetSnapshot();
        check(old.GetItemDropCount()==3 && old.GetItemDrop(0).equals(old.GetItemDrop(2)));
        check(two.GetSnapshot().GetItemDrop(1).itemClassId()==40074);
        check(CObjectDB.BindNPCDropData(3).GetSnapshot().GetItemDrop(0).itemClassId()==40074);
        var onlyMoney=CObjectDB.BindNPCDropData(4).GetSnapshot();
        check(onlyMoney.GetAdenaDrop().dropMin()==2 && onlyMoney.GetItemDropCount()==0);
        Files.writeString(normal,header+"1"+b+"2"+a+"2"+b+"2"+a);
        Files.writeString(adena,header+"invalid\n");
        try { CObjectDB.ReloadNPCDropData(); throw new AssertionError("invalid definition accepted"); }
        catch (IllegalStateException expected) {check(expected.getMessage().contains("previous definitions retained"));}
        check(one.GetSnapshot()==old && CObjectDB.BindNPCDropData(4).GetSnapshot()==onlyMoney);
        Files.writeString(adena,header);
        CObjectDB.ReloadNPCDropData();
        check(old.GetItemDropCount()==3 && one.GetSnapshot().GetItemDropCount()==1);
        check(two.GetSnapshot().GetItemDropCount()==3 && CObjectDB.BindNPCDropData(4).GetSnapshot()==DropDefinition.EMPTY);
        System.out.println("PASS duplicate and reordered entries, adena only, failed reload, split and removal, old snapshot");
    }

    public static void main(String[] args) throws Exception {
        names();
        drops();
        reload();
        System.out.println("PASS SHA256="+HexFormat.of().formatHex(digest.digest()));
    }
}
