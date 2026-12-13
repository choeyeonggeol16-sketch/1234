import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.npc.ai.CSuperPoint;
import l1j.server.server.model.npc.ai.CSuperPoint.SuperPointNode;
import l1j.server.server.model.npc.ai.CSuperPointManager;
import l1j.server.server.model.npc.ai.action.dMoveFormation;

public final class RouteAiCheck {
    static Instrumentation agent;
    public static void premain(String args, Instrumentation i) { agent = i; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static final boolean AFTER = Boolean.getBoolean("rkern.npcai");
    static final int B = 32768, COUNT = 128, LENGTH = 32, NPC = 60501;
    static final String HEADER = "name\tspawn\tnpc\tmap\torder\tx\ty\tdelay_ms\taction\tmessage\n";
    static final String COLUMNS = "@columns\tid\tnpc_templateid\tmapid\tcount\tgroup_id\trest\tmovement_distance\tlocx\tlocy\n@keys\tid\n";
    static final Path routes = Path.of("routes.tsv"), mobs = Path.of("mobs.tsv"), guards = Path.of("guards.tsv");
    static final int[] DX = {0,1,1,1,0,-1,-1,-1}, DY = {-1,-1,0,1,1,1,0,-1};

    static byte[][] openTiles() {
        byte[][] tiles = new byte[128][128];
        for (byte[] column : tiles) Arrays.fill(column, (byte)3);
        return tiles;
    }
    static final class Terrain extends CTileMap {
        int mask = 255, probes;
        Terrain() { super(1,openTiles(),B-64,B-64,false,true,true,true,true,true,true,true,true,true,true,false); }
        @Override public boolean isPassable(int x, int y) {
            for (int i=0; i<8; i++) if (x==B+DX[i] && y==B+DY[i]) {
                probes++;
                return (mask & (1<<i))!=0;
            }
            return false;
        }
    }

    static int spawn(int s) { return s == 1 ? Integer.MAX_VALUE : s; }
    static SuperPointNode expected(int s, int i) {
        // Four variants each change one field. One reverses the path.
        if (s == COUNT) i = LENGTH - 1 - i;
        int x = B + i, y = B + (i == 7 && s == COUNT-1 ? 1 : 0);
        return new SuperPointNode(x, y, i==7 && s==COUNT-2 ? 60000 : 2500,
                i==7 && s==COUNT-3 ? 255 : -1, i==7 && s==COUNT-4 ? "이상 없음!" : "");
    }
    static String binding(int s, int radius) {
        return spawn(s)+"\t"+NPC+"\t1\t1\t0\t0\t"+radius+"\t"+B+"\t"+B+"\n";
    }
    static void definitions() throws Exception {
        check(CSuperPointManager.Load()==0 && !CSuperPointManager.Active());
        System.setProperty("rkern.superpoint", routes.toString());
        System.setProperty("rkern.definition.spawnlist", mobs.toString());
        System.setProperty("rkern.definition.spawnlist_npc", guards.toString());
        var script = new StringBuilder(HEADER);
        var spawns = new StringBuilder(COLUMNS);
        for (int s=1; s<=COUNT; s++) {
            if (s>1) spawns.append(binding(s,31));
            for (int i=0; i<LENGTH; i++) {
                var p = expected(s,i);
                script.append("p"+s+"\t"+spawn(s)+"\t"+NPC+"\t1\t"+(i+1)+"\t"+p.x()+"\t"+p.y()
                    +"\t"+p.delay()+"\t"+p.socialNumber()+"\t"+(p.message().isEmpty() ? "-" : p.message())+"\n");
            }
        }
        Files.writeString(routes, script);
        Files.writeString(mobs, COLUMNS + binding(1,31));
        Files.writeString(guards, spawns);
        check(CSuperPointManager.Reload()==COUNT && CSuperPointManager.Active());
        var generations = new HashSet<Long>();
        Set<Object> arrays = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Object> nodes = Collections.newSetFromMap(new IdentityHashMap<>());
        var points = CSuperPoint.class.getDeclaredField("points");
        points.setAccessible(true);
        long bytes = 0;
        for (int s=1; s<=COUNT; s++) {
            var path = CSuperPointManager.Find("p"+s);
            check(path.Size()==LENGTH && generations.add(path.Generation()));
            bytes += agent.getObjectSize(path);
            if (arrays.add(points.get(path))) bytes += agent.getObjectSize(points.get(path));
            for (int i=0; i<LENGTH; i++) {
                var p = path.GetPath(i);
                check(p.equals(expected(s,i)));
                if (nodes.add(p)) bytes += agent.getObjectSize(p);
            }
        }
        if (AFTER) check(arrays.size()==6 && nodes.size()==36);
        System.out.printf("OBSERVATION synthetic-patrol wrappers=%d arrays=%d nodes=%d bytes=%d (excludes maps and text)%n",
            COUNT,arrays.size(),nodes.size(),bytes);
        System.out.println("PASS 128 patrols, 4096 ordered nodes, per-spawn generations and distinct position/delay/action/message");
    }

    static CGuard guard(int s, Terrain terrain) throws Exception {
        var template = CObjectDB.GetNPC(NPC);
        var g = new CGuard(template);
        var maker = new CNpcMaker(template);
        maker.setId(spawn(s));
        maker.setMapId((short)1);
        maker.setAmount(1);
        g.setId(900000+s);
        g.setSpawn(maker);
        g.SetPos(B,B,terrain);
        CWorld.getInstance().storeObject(g);
        check(CSuperPointManager.Find(g)==CSuperPointManager.Find("p"+s));
        return g;
    }
    static void patrol(CGuard a, CGuard b) throws Exception {
        var world = CWorld.getInstance();
        var user = new User();
        user.setId(900009);
        user.SetPos(B+2,B+2,a.getMap());
        world.getClusterGrid().enter(user);
        check(world.hasRecognizePlayerFast(a));
        var step = Class.forName("l1j.server.server.model.npc.ai.action.dMoveSuperPoint")
            .getDeclaredMethod("onTick",CNPC.class,long.class);
        step.setAccessible(true);
        step.invoke(null,a,10000L);
        var cursor = a._moveSuperPointContext;
        check(cursor.index==1 && cursor.resumeAt==12500 && a.getSleepTime()==1000);
        check(b._moveSuperPointContext==null);
        step.invoke(null,b,10100L);
        check(b._moveSuperPointContext!=cursor && b._moveSuperPointContext.resumeAt==12600);
        step.invoke(null,a,12499L);
        check(cursor.index==1 && a.getSleepTime()==1);
        a.setMovementDistance(1);
        a.setHomeX(B+10);
        a.setHomeY(B);
        for (int i=0; i<5; i++) step.invoke(null,a,12500L+1000*i);
        check(cursor.index==2 && cursor.blocked==0 && b._moveSuperPointContext.index==1);
        var original = CSuperPointManager.Find(a);
        for (String row : List.of("",binding(1,30), binding(1,31)+binding(2,31))) {
            Files.writeString(mobs,COLUMNS+row);
            try { CSuperPointManager.Reload(); throw new AssertionError(); }
            catch (IllegalArgumentException expected) { check(CSuperPointManager.Find(a)==original); }
        }
        Files.writeString(mobs,COLUMNS+binding(1,31));
        check(CSuperPointManager.Reload()==COUNT);
        var next = CSuperPointManager.Find(a);
        check(next!=original && next.Generation()!=original.Generation());
        if (AFTER) check(next.GetPath(0)!=original.GetPath(0));
        step.invoke(null,a,18000L);
        check(cursor.generation==next.Generation() && cursor.index==1 && cursor.resumeAt==20500);
        world.getClusterGrid().leave(user);
        Files.writeString(routes,HEADER);
        check(CSuperPointManager.Reload()==0 && !CSuperPointManager.Active() && CSuperPointManager.Find(a)==null);
        System.out.println("PASS live guards, independent pauses, five blocked ticks, radius/duplicate/missing rollback, reload and disable");
    }

    static long pack(int x, int y) { return ((long)x << 32) | Integer.toUnsignedLong(y); }
    static long pos(int dir) { return pack(B+DX[dir],B+DY[dir]); }
    static void formation(CGuard a, CGuard leader, Terrain terrain) throws Exception {
        var fallback = dMoveFormation.class.getDeclaredMethod("fallback",CNPC.class,CNPC.class,long.class,long.class);
        fallback.setAccessible(true);
        leader.SetPos(B+9,B+9);
        int n=0;
        long signature=23;
        for (int slot=0; slot<8; slot++) {
            a.setFormationIndex(slot);
            for (int origin : new int[]{0,1,3,-4}) {
                a.SetPos(B+origin,B);
                for (long rejected : new long[]{Long.MIN_VALUE,pos(2)}) {
                    for (int mask=0; mask<256; mask++) {
                        terrain.mask = mask;
                        long want = Long.MIN_VALUE;
                        int best = Integer.MAX_VALUE;
                        for (int j=0; j<8; j++) {
                            int d=(j+slot)&7;
                            if ((mask&(1<<d))==0 || pos(d)==rejected) continue;
                            int cost=(DX[d]-origin)*(DX[d]-origin)+DY[d]*DY[d];
                            if (cost<best) { best=cost; want=pos(d); }
                        }
                        long got = (long)fallback.invoke(null,a,leader,pack(B,B),rejected);
                        check(got==want);
                        signature=signature*31+got;
                        n++;
                    }
                }
            }
        }
        if (AFTER) check(terrain.probes < n*7);
        System.out.printf("OBSERVATION formation cases=%d terrainProbes=%d%n",n,terrain.probes);
        terrain.mask=255;
        leader.SetPos(B+1,B);
        a.setFormationIndex(0);
        a.SetPos(B+3,B);
        check((long)fallback.invoke(null,a,leader,pack(B,B),Long.MIN_VALUE)==pos(1));
        var collision=WorldCollisionHash.getInstance();
        var blocker = new CGuard(CObjectDB.GetNPC(NPC));
        blocker.setId(900010);
        blocker.SetPos(B+1,B-1,terrain);
        CWorld.getInstance().storeObject(blocker);
        collision.occupyNpcNow((short)1,B+1,B-1,blocker.getId());
        check(collision.getNpcOccupier((short)1,B+1,B-1)==blocker.getId());
        check((long)fallback.invoke(null,a,leader,pack(B,B),Long.MIN_VALUE)==pos(3));
        collision.releaseNpcNow((short)1,B+1,B-1,blocker.getId());
        System.out.println("PASS formation 256 masks, eight slot orders, rejected and occupied tiles, leader exclusion, signature="+signature);
    }

    public static void main(String[] args) {
        try {
            var terrain = new Terrain();
            CWorldMap.getInstance().addMap(terrain);
            definitions();
            var a=guard(1,terrain);
            var b=guard(2,terrain);
            patrol(a,b);
            formation(a,b,terrain);
        } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
