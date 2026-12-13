package l1j.server.server.model.character.TileOccupancy;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.agrona.collections.Long2LongHashMap;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;

/** Occupancy tables only. The sampled terrain supplies dimensions but owns no geodata. */
public final class TileCapacity {
    private static Instrumentation agent;
    public static void premain(String args, Instrumentation inst) { agent = inst; }
    private static final class Terrain extends CTileMap {
        private final int width, height;
        Terrain(int width, int height) { this.width=width; this.height=height; }
        public int getWidth(){ return width; }
        public int getHeight(){ return height; }
    }
    private static final Field entries, reserves;
    static {
        try {
            entries = Long2LongHashMap.class.getDeclaredField("entries");
            reserves = TileOccupancyContext.class.getDeclaredField("reserves");
            entries.setAccessible(true);
            reserves.setAccessible(true);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static TileOccupancyContext create(boolean npc, Terrain terrain) throws Exception {
        Class<?> outer = npc ? TileOccupancyNpc.class : TileOccupancy.class;
        Constructor<?> ctor = Class.forName(outer.getName()+"$MapContext").getDeclaredConstructor(CMap.class);
        ctor.setAccessible(true);
        return (TileOccupancyContext)ctor.newInstance(terrain);
    }
    private static long bytes(TileOccupancyContext ctx) throws Exception {
        Object res = reserves.get(ctx);
        return agent.getObjectSize(ctx) + agent.getObjectSize(ctx.lock)
            + agent.getObjectSize(ctx.cells) + agent.getObjectSize(entries.get(ctx.cells))
            + agent.getObjectSize(res) + agent.getObjectSize(entries.get(res));
    }
    private static long key(int i) {
        return ((32768L + (i & 127)) << 32) | (32768L + (i >>> 7));
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    private static void replay() throws Exception {
        Map<Integer,Terrain> maps = new HashMap<>();
        Map<Integer,Integer> counts = new TreeMap<>();
        try(var r = CDefinitionScript.open("mapids")){
            while(r.next()) maps.put(r.getInt("mapid"),new Terrain(
                r.getInt("endX")-r.getInt("startX")+1, r.getInt("endY")-r.getInt("startY")+1));
        }
        for(String table:new String[]{"spawnlist","spawnlist_npc"}){
            try(var r=CDefinitionScript.open(table)){
                while(r.next()) counts.merge(r.getInt("mapid"),r.getInt("count"),Integer::sum);
            }
        }
        long npcBytes=0, pcBytes=0;
        int usedMaps=0, actors=0, expansions=0, grownMaps=0;
        for(var e:counts.entrySet()) {
            int n=e.getValue();
            if(n<=0) continue;
            Terrain map=maps.get(e.getKey());
            check(map!=null);
            usedMaps++;
            actors+=n;
            TileOccupancyContext npc=create(true,map);
            int initial=npc.cells.capacity();
            // Unique legal local coordinates for each simulated entry. No group or density multipliers.
            check((long)map.width*map.height>=n);
            for(int i=0;i<n;i++) check(npc.tryOccupy(npc.getKey(i%map.width,i/map.width),i+1));
            for(int i=0;i<n;i++) check(npc.getOccupier(npc.getKey(i%map.width,i/map.width))==i+1);
            int end=npc.cells.capacity();
            if(end>initial) grownMaps++;
            for(int cap=initial;cap<end;cap*=2) expansions++;
            npcBytes+=bytes(npc);
            TileOccupancyContext pc=create(false,map);
            check(pc.tryOccupy(key(0),1));
            pcBytes+=bytes(pc);
        }
        System.out.printf("maps=%d actors=%d npcBytes=%d grownMaps=%d growths=%d onePlayerPerMapBytes=%d%n",
            usedMaps,actors,npcBytes,grownMaps,expansions,pcBytes);
    }
    private static long run(TileOccupancyContext c, int n, int loops) {
        long sum=0;
        for (int pass=0;pass<loops;pass++) {
            for(int i=0;i<n;i++) {
                int id=i+1;
                long k=key(i);
                check(c.tryOccupy(k,id));
                check(c.tryReserve(k,id,400,1000));
            }
            for(int i=0;i<n;i++) {
                long k=key(i);
                int id=i+1;
                check(c.getOccupier(k)==id);
                check(c.getReservedBy(k,1399)==id);
                check(c.getReservedBy(k,1400)==0);
                sum+=id;
                c.releaseReserve(k,id);
                c.release(k,id);
            }
            check(c.cells.size()==0);
        }
        return sum;
    }
    private static void scenario(boolean npc, int side, int n) throws Exception {
        TileOccupancyContext c=create(npc,new Terrain(side,side));
        int initial=c.cells.capacity();
        long empty=bytes(c);
        check(run(c,n,1)==n*(n+1L)/2L);
        long grown=bytes(c);
        for(int i=0;i<n;i++){
            check(c.getOccupier(key(i))==0 && c.getReservedBy(key(i),1001)==0);
        }
        int loops=Math.max(1,50000/n);
        long[] nanos=new long[7];
        for(int step=-4;step<nanos.length;step++){
            long start=System.nanoTime();
            long sum=run(c,n,loops);
            long delta=System.nanoTime()-start;
            check(sum==n*(n+1L)*loops/2L);
            if(step>=0)nanos[step]=delta;
        }
        Arrays.sort(nanos);
        System.out.printf(Locale.ROOT,"%s side=%d active=%d capacity=%d..%d bytes=%d..%d nsPerCycle=%.1f%n",
            npc?"NPC":"PC",side,n,initial,c.cells.capacity(),empty,grown,(double)nanos[3]/(loops*n));
    }
    public static void main(String[] args)throws Exception{
        replay();
        for(boolean npc:new boolean[]{false,true}){
            scenario(npc,128,8);
            scenario(npc,128,4096);
            scenario(npc,2048,8192);
        }
        System.out.println("PASS");
    }
}
