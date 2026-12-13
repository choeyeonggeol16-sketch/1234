package l1j.server.server.model.character.animation;

import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.*;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;

/** Run with -javaagent in a fresh working directory. Never writes into src. */
public final class SpriteCheck {
    static Instrumentation agent;
    public static void premain(String ignored, Instrumentation inst) { agent = inst; }
    static final CSpriteTimingTable TABLE = CSpriteTimingTable.getInstance();
    static Field field(Class<?> type, String name) {
        try {
            Field f = type.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }
    static final Field actions = field(CSpriteTiming.class, "actions");
    static final Field frames = field(CActionTiming.class, "frameCount");
    static final Field levels = field(CActionTiming.class, "levelMillis");
    static final Field generation = field(CSpriteTimingTable.class, "spriteData");
    static void require(boolean value) { if (!value) throw new AssertionError(); }
    static CActionTiming[] table(CSpriteTiming sprite) throws Exception {
        return (CActionTiming[]) actions.get(sprite);
    }

    // Walk only instance references reachable from the published sprite generation.
    // Count each object once. Ignore class metadata, statics and temporary loader maps.
    static void measure() throws Exception {
        var todo = new ArrayDeque<Object>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        todo.add(generation.get(TABLE));
        long bytes = 0, matrices = 0, slots = 0, count = 0, index = 0;
        while (!todo.isEmpty()) {
            Object obj = todo.pop();
            if (!seen.add(obj)) continue;
            long size = agent.getObjectSize(obj);
            bytes += size;
            if (obj instanceof CActionTiming[] timing) {
                matrices += size;
                slots += timing.length;
                count++;
            }
            if (obj instanceof CSpriteTiming[] || obj.getClass()==Object[].class
                    || obj instanceof byte[] || obj instanceof int[] ids && ids.length > 128
                    || obj.getClass().getName().startsWith("gnu.trove.")) index += size;
            if (obj instanceof Object[] array) {
                for (Object item : array) if (item != null) todo.push(item);
                continue;
            }
            for (Class<?> cls=obj.getClass();cls!=null;cls=cls.getSuperclass()) {
                for (Field f:cls.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    Object child=f.get(obj);
                    if (child!=null) todo.push(child);
                }
            }
        }
        System.out.printf("SIZE generation=%d objects=%d index=%d actionArrays=%d slots=%d actionBytes=%d%n",
                bytes,seen.size(),index,count,slots,matrices);
    }

    static void writeAction(DataOutputStream out, CActionTiming a) throws Exception {
        out.writeInt(a.actionId());
        out.writeLong(Double.doubleToRawLongBits(frames.getDouble(a)));
        out.writeLong(Double.doubleToRawLongBits(a.baseMillis()));
        double[] rates=(double[])levels.get(a);
        out.writeInt(rates==null?-1:rates.length);
        if (rates!=null) for (double rate:rates) out.writeLong(Double.doubleToRawLongBits(rate));
    }

    static void digest(boolean xml) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        int n=0;
        try (var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest))) {
            for(int id=0;id<29095;id++) {
                CSpriteTiming sprite=TABLE.get(id);
                require(sprite.getSpriteId()==id && TABLE.refresh(sprite)==sprite);
                out.writeInt(id);
                out.writeInt(sprite.getWidth());
                out.writeInt(sprite.getHeight());
                out.writeInt(sprite.getNumOfAction());
                CActionTiming[] all=table(sprite);
                out.writeInt(all.length);
                for(int j=0;j<all.length;j++) {
                    out.writeBoolean(all[j]!=null);
                    if(all[j]!=null) {
                        require(all[j].actionId()==j);
                        writeAction(out,all[j]);
                        n++;
                    }
                }
            }
            if (!xml) require(n==79091);
            for(int id:new int[]{0,1,12015,5641,11685,14491}) {
                for(int level=-1;level<=130;level++) out.writeInt(TABLE.levelToIndex(level,id));
            }
            for(int id:new int[]{-1,Integer.MIN_VALUE,Integer.MAX_VALUE,29095,40000})
                require(TABLE.get(id)==TABLE.get(1120));
        }
        System.out.println("PASS sprites=29095 actions="+n+" xml="+xml+" sha256="+HexFormat.of().formatHex(digest.digest()));
    }

    static void copyOnWrite() throws Exception {
        CActionTiming action=CActionTiming.fromRate(0,22,40);
        var first=new CSpriteTiming(1,0,0,1,new int[1],List.of(action));
        var other=new CSpriteTiming(2,0,0,1,new int[1],List.of(CActionTiming.fromRate(0,22,40)));
        var pool=new CActionTiming.LoadInterner();
        first.shareLoadedTimings(pool);
        other.shareLoadedTimings(pool);
        var original=table(other);
        first.registerLevelRates(0,new Double[]{0.5, null,1.25});
        require(table(first)[0].baseMillis(0)==11 && table(first)[0].baseMillis(1)==action.baseMillis());
        require(table(other)==original && !original[0].usesLevelRates());
        var empty=new CSpriteTiming(3,0,0,0,new int[1],null);
        var executor=Executors.newFixedThreadPool(4);
        try {
            var jobs=new ArrayList<Future<?>>();
            for(int i=0;i<4;i++) {
                final int k=i;
                jobs.add(executor.submit(()->{
                    for(int j=0;j<500;j++){
                        if (k==0) first.registerLevelRates(0,new Double[]{(j&1)==0 ? 2.0 : 3.0});
                        require(other.getDollWalkInterval(0,0)==action.baseMillis());
                        require(first.getDollWalkInterval(0,0)==action.baseMillis());
                        require(empty.getDollWalkInterval(0,0)==CActionTiming.defaultFor(EActionCodes.walk).baseMillis());
                    }
                }));
            }
            for(var f:jobs)f.get();
        } finally { executor.shutdownNow(); }
        require(table(other)==original);
        System.out.println("PASS copy-on-write, concurrent override and walk fallback");
    }

    static void sparse(Path root) throws Exception {
        var held=TABLE.get(0);
        var fallback=TABLE.get(1120);
        String head="@columns\tspr_id\twidth\theight\taction_count\n@keys\tspr_id\n";
        var file=root.resolve("sparse.tsv");
        Files.writeString(file,head+"1120\t1\t1\t2\n-7\t2\t4\t0\n2147483647\t1\t1\t0\n");
        System.setProperty("rkern.definition.spr_info",file.toAbsolutePath().toString());
        require(TABLE.reloadSprites());
        require(TABLE.get(-7).getWidth()==2 && TABLE.get(Integer.MAX_VALUE).getSpriteId()==Integer.MAX_VALUE);
        require(TABLE.refresh(held)==held && TABLE.refresh(fallback)==TABLE.get(1120));
        var previous=TABLE.get(1120);
        require(TABLE.get(0)==previous);
        Files.writeString(file,head+"0\t1\t1\t1\n");
        Logger.getLogger(CSpriteTimingTable.class.getName()).setLevel(Level.OFF);
        require(!TABLE.reloadSprites() && TABLE.get(1120)==previous);
        System.out.println("PASS sparse, negative, maximum ID, refresh, failed reload");
    }

    public static void main(String[] args) throws Exception {
        var root=Path.of(".");
        var path=root.resolve("data/xml/PolyFrame/polyframerate.xml");
        require(!Files.exists(path));
        require(TABLE.get(0)==null);
        require(TABLE.reloadSprites());
        measure();
        digest(false);
        copyOnWrite();
        var held=TABLE.get(0);
        Files.createDirectories(path.getParent());
        Files.writeString(path,"""
                <Test><Level range="0,30,60"/><Target>0</Target><Target>1</Target>
                <PolyFrameRate><Frame rate="20,30,40" action="0,1"/></PolyFrameRate>
                <Sprite target="0"/><PolyFrameException><Frame rate="28,33,50" action="0"/></PolyFrameException>
                </Test>
                """, StandardOpenOption.CREATE_NEW);
        try {
            require(TABLE.reloadSprites());
            require(TABLE.refresh(held)==TABLE.get(0) && held!=TABLE.get(0));
            require(!table(held)[0].usesLevelRates() && table(TABLE.get(0))[0].usesLevelRates());
            digest(true);
        } finally { Files.delete(path); }
        sparse(root);
    }
}
