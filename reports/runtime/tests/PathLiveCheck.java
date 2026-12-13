import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.ai.core.PathFinder;
import l1j.server.server.model.ai.core.PathNodeWorld;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.npc.ai.AstarProvider;

public final class PathLiveCheck {
    static Instrumentation inst;
    public static void premain(String args, Instrumentation i) { inst=i; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    static final int B = 32768, MAP=1;
    static CWorldObject actor(int id, CMap terrain) {
        CWorldObject a = new CWorldObject();
        a.setId(id);
        a.SetPos(B-10,B,terrain);
        return a;
    }
    static CMap terrain() {
        byte[][] tiles=new byte[128][128];
        for (byte[] column : tiles) Arrays.fill(column,(byte)3);
        for (int x=63; x<66; x++) Arrays.fill(tiles[x],55,76,(byte)0);
        CMap map = new CTileMap(MAP,tiles,B-64,B-64,false,true,true,true,true,true,true,true,true,true,true,false);
        CWorldMap.getInstance().addMap(map);
        PathNodeWorld.getInstance().rebuild(MAP);
        return map;
    }

    static long retained(Object o, Set<Object> seen) throws Exception {
        if (o==null || !seen.add(o)) return 0;
        long bytes=inst.getObjectSize(o);
        if (o.getClass().isArray()) {
            check(o.getClass().getComponentType().isPrimitive());
        } else {
            check(o.getClass().getName().startsWith(PathFinder.class.getName()));
            for (Field f : o.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                bytes+=retained(f.get(o),seen);
            }
        }
        return bytes;
    }
    static long size(PathFinder finder, String mode) throws Exception {
        Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        long bytes=retained(finder,seen);
        if (mode!=null) System.out.printf("SIZE path-%s bytes=%d objects=%d%n",mode,bytes,seen.size());
        return bytes;
    }
    static Method method(String name, Class<?>... types) throws Exception {
        var method=PathFinder.class.getDeclaredMethod(name,types);
        method.setAccessible(true);
        return method;
    }
    static void keys(CMap map) throws Exception {
        var writeNative=method("cacheNativeWaypoint",CWorldObject.class,int.class,long.class);
        var readNative=method("getNativeWaypoint",CWorldObject.class,int.class,int.class,int.class);
        var writeFollow=method("cacheWaypoint",CWorldObject.class,int.class,int.class,int.class,int.class,int.class,long.class);
        var readFollow=method("getCachedWaypoint",CWorldObject.class,int.class,int.class,int.class,int.class,int.class);
        long miss=PathNodeWorld.NO_PATH;
        long destination=PathNodeWorld.pack(Integer.MIN_VALUE,Integer.MAX_VALUE);
        long other=PathNodeWorld.pack(8,-7);
        PathFinder f=new PathFinder();
        for (int id : new int[]{0,1,4096,-1,Integer.MIN_VALUE,Integer.MAX_VALUE}) {
            var a=actor(id,map);
            var alias=actor(id^4096,map);
            for (int zone : new int[]{-1,0,Integer.MIN_VALUE,Integer.MAX_VALUE}) {
                f.invalidate(a,zone);
                check((long)readNative.invoke(f,a,zone,0,0)==miss);
                check((long)readFollow.invoke(f,a,zone,0,0,5,5)==miss);
                writeNative.invoke(f,a,zone,destination);
                writeFollow.invoke(f,a,zone,0,0,5,5,other);
                check((long)readNative.invoke(f,a,zone,0,0)==(id==0?miss:destination));
                check((long)readFollow.invoke(f,a,zone,0,0,5,5)==(id==0?miss:other));
                if(id==0) continue;
                check((long)readNative.invoke(f,a,zone^1,0,0)==miss);
                check((long)readFollow.invoke(f,a,zone^1,0,0,5,5)==miss);
                f.invalidate(alias,zone);
                f.invalidate(a,zone^1);
                check((long)readNative.invoke(f,a,zone,Integer.MIN_VALUE,Integer.MAX_VALUE)==miss);
                check((long)readNative.invoke(f,a,zone,0,0)==miss);
                check((long)readFollow.invoke(f,a,zone,4,4,9,1)==other);
                check((long)readFollow.invoke(f,a,zone,4,4,10,1)==miss);
                check((long)readFollow.invoke(f,a,zone,4,4,5,5)==miss);
                writeFollow.invoke(f,a,zone,0,0,5,5,other);
                check((long)readFollow.invoke(f,a,zone,5,0,5,5)==miss);
                writeFollow.invoke(f,a,zone,8,-7,5,5,other);
                check((long)readFollow.invoke(f,a,zone,8,-7,5,5)==miss);
                writeNative.invoke(f,a,zone,destination);
                writeFollow.invoke(f,a,zone,0,0,5,5,other);
                if (alias.getId()!=0) {
                    writeNative.invoke(f,alias,zone,other);
                    check((long)readNative.invoke(f,a,zone,0,0)==miss);
                    check((long)readFollow.invoke(f,a,zone,0,0,5,5)==other);
                    writeFollow.invoke(f,alias,zone,0,0,5,5,destination);
                    check((long)readFollow.invoke(f,a,zone,0,0,5,5)==miss);
                    check((long)readFollow.invoke(f,alias,zone,0,0,5,5)==destination);
                }
            }
        }
        System.out.println("PASS key boundaries, independent modes, slot collisions, invalidation, drift, arrival");
    }

    public static void main(String[] args) throws Exception {
        CMap map=terrain();
        var a=actor(1,map);
        var f=AstarProvider.get();
        check(f==AstarProvider.get());
        var task=new java.util.concurrent.FutureTask<PathFinder>(AstarProvider::get);
        new Thread(task).start();
        check(f!=task.get());
        long initial=size(f,"fresh");
        f.invalidate(a,MAP);
        f.armInitialChaseAstarTransition(a);
        check(!f.consumeInitialChaseAstarTransition(a));
        for (boolean follow:new boolean[]{false,true}) {
            check(f.searchTail(null,B,B,MAP,follow)==null);
            check(f.searchTail(a,B,B,5,follow)==null);
            check(f.searchTail(a,B-10,B,MAP,follow)==null);
            check(f.searchTail(a,B-8,B,MAP,follow)!=null);
        }
        check(size(f,"direct")==initial);
        PathFinder independent=new PathFinder();
        check(independent.searchTail(a,B+5,B,MAP,true)!=null);
        size(independent,"follow");
        var dest=f.searchTail(a,B+5,B,MAP,false);
        check(dest!=null && (dest.x!=B+5 || dest.y!=B));
        int wx=dest.x,wy=dest.y;
        f.armInitialChaseAstarTransition(a);
        check(f.consumeInitialChaseAstarTransition(a));
        check(!f.consumeInitialChaseAstarTransition(a));
        dest=f.searchTail(a,B+40,B,MAP,false);
        check(dest!=null && dest.x==wx && dest.y==wy);
        f.invalidate(a,MAP);
        check(f.searchTail(a,B+5,B,MAP,false)!=null);
        f.armInitialChaseAstarTransition(a);
        check(!f.consumeInitialChaseAstarTransition(a));
        var alias=actor(4097,map);
        check(f.searchTail(alias,B+5,B,MAP,false)!=null);
        f.armInitialChaseAstarTransition(alias);
        check(f.consumeInitialChaseAstarTransition(alias));
        check(!f.consumeInitialChaseAstarTransition(a));
        size(f,"chase");
        check(f.searchTail(a,B+5,B,MAP,true)!=null);
        long both=size(f,"both");
        var digest=MessageDigest.getInstance("SHA-256");
        var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest));
        var random=new Random(7823);
        for(int i=0;i<1000;i++) {
            a.setId(1+(i%4)*4096);
            int x=B+random.nextInt(91)-45,y=B+random.nextInt(91)-45;
            var n=f.searchTail(a,x,y,MAP,random.nextBoolean());
            out.writeByte(f.getLastResult());
            out.writeInt(f.getLastBlockType());
            out.writeBoolean(n!=null);
            if (n!=null) {
                out.writeInt(n.x);out.writeInt(n.y);out.writeInt(n.g);
            }
            f.armInitialChaseAstarTransition(a);
            out.writeBoolean(f.consumeInitialChaseAstarTransition(a));
            if(i%13==0) f.invalidate(a,MAP);
        }
        a.SetPos(B-32,B);
        f.scanBodyRoute(a,a.getX(),B,false);
        check(f.bodyRouteDistanceTo(B-12,B+20)==20);
        check(f.bodyRouteDistanceTo(B-52,B-20)==20);
        check(f.bodyRouteDistanceTo(B-53,B)==-1);
        for(int i=0;i<48;i++) {
            int gx=a.getX()+random.nextInt(61)-30, gy=B+random.nextInt(61)-30;
            if(i%3==0) f.scanBodyRouteToMeleeRing(a,gx,gy,random.nextInt(256));
            else f.scanBodyRoute(a,gx,gy,i%3==1);
            for(int x=gx-20;x<=gx+20;x++) for(int y=gy-20;y<=gy+20;y++) {
                out.writeInt(f.bodyRouteDistanceTo(x,y));
                out.writeInt(f.bodyRouteFirstHeadingTo(x,y));
            }
        }
        f.scanBodyRoute(null,0,0,true);
        check(f.bodyRouteDistanceTo(0,0)==-1);
        check(size(f,null)==both);
        System.out.printf("PASS direct, obstacle, first chase, 1000 route requests, 80688 BFS samples SHA256=%s%n",
                HexFormat.of().formatHex(digest.digest()));
        keys(map);
    }
}
