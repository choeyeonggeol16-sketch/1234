package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.lang.reflect.Field;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.*;
import l1j.server.Config;
import l1j.server.server.datatables.CraftProbability;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.*;
import l1j.server.server.packets.Protocol.MainServer.Proto.Stream.ProtoInputStream;

public final class RecipeCheck {
    private static final Path file = Path.of("data/craftinfo.dat");
    private static final String prefix = "rkern.definition.";
    private static final String owner = RecipeCheck.class.getPackageName() + ".CRecipeDB";
    private static final Path defs = Path.of(System.getProperty("test.src"),"script/definitions");
    private static boolean candidate;
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static List<byte[]> packets() throws Exception {
        if (candidate) {
            var method = Class.forName(owner).getDeclaredMethod("packets");
            return asList(method.invoke(null));
        }
        Field field = SC_CRAFT_LIST_ALL_ACK.class.getDeclaredField("_craftCaches");
        field.setAccessible(true);
        return asList(field.get(null));
    }
    @SuppressWarnings("unchecked")
    private static List<byte[]> asList(Object obj) {
        return (List<byte[]>)obj;
    }
    private static void load() {
        CraftLoader.load();
        if (!candidate) SC_CRAFT_LIST_ALL_ACK.buildCaches();
    }
    private static byte[] data(int size, int base, int version, int length) {
        try (ProtoWriter w = ProtoWriter.borrow()) {
            w.enumV(1, 1);
            w.int32(17, 11);
            for (int i = 0; i <= size && size > 0; i++) {
                w.msg(2);
                w.int32(1, base + ((i % size) * 31) % size);
                w.int32(3, i);
                w.msg(7); w.msg(1);
                w.int32(1, i+1); w.int32(2, 2); w.int32(3, 1); w.string(6, "물약" + "z".repeat(length));
                w.end(); w.end();
                w.int32(9, version);
                w.end();
            }
            return w.bodyBytes();
        }
    }
    private static String hash(List<byte[]> parts) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        for (byte[] part : parts) digest.update(part);
        return HexFormat.of().formatHex(digest.digest());
    }
    private static void verifyChunks(Map<Integer, Craft> map, List<byte[]> chunks) throws Exception {
        var rows = map.values().iterator();
        int pos = 0;
        for (byte[] chunk : chunks) {
            var in = ProtoInputStream.newInstance(chunk, 3, chunk.length-2);
            require(in.readTag()==8);
            int type = ++pos == chunks.size() ? 2 : pos==1 ? 0 : 1;
            require(in.readEnum()==type);
            while (!in.isAtEnd()) {
                require(type != 2 && in.readTag()==18);
                Craft decoded = Craft.parse(in.readSlice());
                Craft row = rows.next();
                require(decoded.get_id()==row.get_id() && decoded.get_batchDelaySec()==row.get_batchDelaySec());
                require(decoded.get_requiredClasses()==row.get_requiredClasses());
            }
        }
        require(pos>0 && !rows.hasNext());
    }
    private static void snapshot(int size, int limit, int length) throws Exception {
        Config.CRAFT_FLAGMENTATION_SIZE = limit;
        Files.write(file, data(size, 360, size, length));
        load();
        var map = Craft.all();
        require(map.size()==size && Craft.getCraft(-1)==null);
        if (size!=0) require(Craft.getCraft(360).get_requiredClasses()==size);
        try { map.put(7,new Craft()); throw new AssertionError(); }
        catch (UnsupportedOperationException ok) {}
        var chunks = packets();
        verifyChunks(map,chunks);
        String digest = hash(chunks);
        System.out.println("recipes="+size+" limit="+limit+" chunks="+chunks.size()+" sha256="+digest);
        SC_CRAFT_LIST_ALL_ACK.buildCaches();
        require(hash(packets()).equals(digest));
        Files.write(file, new byte[]{18, 4, 8});
        load();
        require(Craft.all()==map && hash(packets()).equals(digest));
    }
    private static void npc() throws Exception {
        require(SC_CRAFT_LIST_ALL_ACK.buildNpcCaches());
        var acks = new ArrayList<byte[]>();
        int count=0;
        for (String line : Files.readAllLines(defs.resolve("craftlist.tsv"))) {
            if (!line.matches("[0-9]+\\t.*")) continue;
            var fields=line.split("\\t",-1);
            int id=Integer.parseInt(fields[0]);
            acks.add(Objects.requireNonNull(SC_CRAFT_LIST_ALL_ACK.getCraftIdListFromNpcId(id)));
            require(!SC_CRAFT_LIST_ALL_ACK.offersRecipe(id,-1));
            for (String token : fields[2].split(",")) {
                if (!token.strip().matches("[1-9][0-9]*")) continue;
                require(SC_CRAFT_LIST_ALL_ACK.offersRecipe(id,Integer.parseInt(token.strip())));
                count++;
            }
        }
        require(acks.size()==116 && count>1000);
        System.out.println("npc="+acks.size()+" listed="+count+" ack sha256="+hash(acks));
    }
    private static void probability() throws Exception {
        var original = CraftProbability.getInstance();
        int count=0;
        for (String line : Files.readAllLines(defs.resolve("craft_probability.tsv"))) {
            if (!line.matches("[0-9]+\\t.*")) continue;
            var fields=line.split("\\t");
            require(original.get(Integer.valueOf(fields[0]))==Integer.parseInt(fields[2]));
            count++;
        }
        require(count==240 && original.get(null)==null && original.get(-1)==null);
        Path tsv=Path.of("override.tsv");
        Files.writeString(tsv,"@columns\tcraft_id\tprob_by_million\n@keys\tcraft_id\n6\t110000\n");
        System.setProperty(prefix+"craft_probability",tsv.toAbsolutePath().toString());
        CraftProbability.reload();
        var saved=CraftProbability.getInstance();
        require(saved.get(6)==110000 && original.get(6)==990000);
        Files.writeString(tsv,"broken");
        try { CraftProbability.reload(); throw new AssertionError(); }
        catch (IllegalStateException expected) {}
        require(CraftProbability.getInstance()==saved);
        System.clearProperty(prefix+"craft_probability");
        CraftProbability.release();
        if (candidate) {
            require(saved.get(6)==110000);
            var now=CraftProbability.getInstance();
            saved.dispose();
            require(now==CraftProbability.getInstance());
        }
        require(CraftProbability.getInstance().get(6)==990000);
        System.out.println("probabilities="+count+" override/invalid reload/release PASS");
    }
    private static void concurrency() throws Exception {
        Config.CRAFT_FLAGMENTATION_SIZE=11;
        byte[][] versions={data(73,100,1,0),data(137,300,2,10)};
        Files.write(file,versions[0]);
        load();
        var oldMap=Craft.all();
        var oldPackets=packets();
        var db=Class.forName(owner);
        var field=db.getDeclaredField("current"); field.setAccessible(true);
        var catalog=field.getType();
        var map=catalog.getDeclaredMethod("recipes"); map.setAccessible(true);
        var list=catalog.getDeclaredMethod("packets"); list.setAccessible(true);
        var start = new CyclicBarrier(3);
        try (var pool=Executors.newFixedThreadPool(3)) {
            var writer=pool.submit(()->{
                start.await();
                for(int i=1;i<=101;i++) {
                    Files.write(file,versions[i%2]);
                    load();
                    require(Craft.all().size()==(i%2==0?73:137));
                }
                return true;
            });
            Callable<Boolean> read=()->{
                start.await();
                for(int i=0;i<300;i++) {
                    var held=field.get(null);
                    @SuppressWarnings("unchecked") var rows=(Map<Integer,Craft>)map.invoke(held);
                    verifyChunks(rows,asList(list.invoke(held)));
                }
                return true;
            };
            var a=pool.submit(read); var b=pool.submit(read);
            require(a.get() && b.get() && writer.get());
        }
        require(oldMap.size()==73 && Craft.all().size()==137);
        verifyChunks(oldMap,oldPackets);
        System.err.println("PASS 101 reloads, 600 concurrent packet/recipe comparisons, held snapshots");
    }
    public static void main(String[] args) throws Exception {
        candidate = "after".equals(args[0]);
        Files.createDirectories(file.getParent());
        Logger.getLogger("").setLevel(Level.OFF);
        Files.write(file,new byte[]{0});
        load();
        verifyChunks(Craft.all(),packets());
        snapshot(0,20,0);
        snapshot(1,20,0);
        snapshot(173,20,0);
        snapshot(1024,2000,146);
        snapshot(40,1,5);
        npc();
        probability();
        if (candidate) {
            var saved = Craft.all();
            var old = packets();
            for (byte[] invalid : List.of(new byte[0], new byte[]{0}, new byte[]{8,1,18,2,8,1,0})) {
                Files.write(file,invalid);
                load();
                require(Craft.all()==saved && packets()==old);
            }
            System.err.println("PASS empty file, zero tag and invalid tail retained previous catalog");
            concurrency();
        }
    }
}
