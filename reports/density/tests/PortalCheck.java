import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import l1j.server.server.model.Dungeon;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.CDefinitionScript;

public final class PortalCheck {
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation in) { inst = in; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    // Only the index, its arrays and destinations. Exclude global enum constants.
    static final class Graph {
        final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        long bytes;
        int exits;
        void visit(Object obj) throws Exception {
            if (obj == null || obj instanceof Enum<?> || !seen.add(obj)) return;
            bytes += inst.getObjectSize(obj);
            if (obj.getClass().getEnclosingClass() == Dungeon.class) exits++;
            if (obj instanceof Object[] refs) {
                for (var ref : refs) visit(ref);
            } else if (!obj.getClass().isArray()) {
                for (var c = obj.getClass(); c != Object.class; c = c.getSuperclass()) {
                    for (var f : c.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                        f.setAccessible(true);
                        visit(f.get(obj));
                    }
                }
            }
        }
    }
    record Exit(int x, int y, int map, int heading) {}
    static final class Traveler extends User {
        Exit exit;
        int ticket;
        final CUserInventory tickets = new CUserInventory(this) {
            @Override public boolean HaveItemAmount(int id, int count) {
                check(count == 1);
                return id == ticket;
            }
        };
        @Override public CUserInventory getInventory() { return tickets; }
        @Override public void TeleportToLocation(int x, int y, int map, int dir, int effect, boolean fx, boolean skill) {
            check(exit == null && effect == 169 && !fx && !skill);
            exit = new Exit(x,y,map,dir);
        }
        boolean attempt(Dungeon portals, int x, int y, int map, Exit expected) {
            exit = null;
            boolean moved = portals.dg(x,y,map,this);
            check(moved == (exit != null) && (!moved || expected.equals(exit)));
            return moved;
        }
    }
    // Freeze one isolated JVM inside each sailing window by placing the monotonic anchor in the future.
    static void clock(int second) throws Exception {
        var ctor = CGameTime.class.getDeclaredConstructor(long.class, long.class);
        ctor.setAccessible(true);
        long wall = 1_057_233_600_000L + ((1L << 32) + second + 2) / 3 * 500;
        var field = CGameTime.class.getDeclaredField("instance");
        field.setAccessible(true);
        field.set(null,ctor.newInstance(wall,System.nanoTime()+3600_000_000_000L));
        check(CGameTime.getSecondOfDay() >= second && CGameTime.getSecondOfDay() <= second+2);
    }
    public static void main(String[] args) throws Exception {
        var portals = Dungeon.getInstance();
        var field = Dungeon.class.getDeclaredField("_dungeonMap");
        field.setAccessible(true);
        var graph = new Graph();
        graph.visit(field.get(portals));
        System.out.printf("SIZE portals bytes=%d exits=%d objects=%d%n",graph.bytes,graph.exits,graph.seen.size());
        var pc = new Traveler();
        var digest = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
        int rows = 0;
        for (int second : new int[]{60, 3600, 6000}) {
            clock(second);
            int allowed = 0;
            try (var rs = CDefinitionScript.open("dungeon")) {
                while (rs.next()) {
                    rows++;
                    int x = rs.getInt("src_x"), y = rs.getInt("src_y"), map = rs.getInt("src_mapid");
                    var dest = new Exit(rs.getInt("new_x"),rs.getInt("new_y"),(short)rs.getInt("new_mapid"),rs.getInt("new_heading"));
                    for (pc.ticket = 40297; pc.ticket <= 40303; pc.ticket++) {
                        boolean moved = pc.attempt(portals, x, y, map, dest);
                        out.writeBoolean(moved);
                        if (moved) allowed++;
                    }
                    check(!pc.attempt(portals,x,y,map ^ Integer.MIN_VALUE,null));
                }
            }
            System.out.printf("PASS clock=%d allowed=%d%n",second,allowed);
        }
        check(rows == 2884*3);
        System.out.printf("PASS rows=%d attempts=%d absent=%d SHA256=%s%n",rows/3,rows*7,rows,HexFormat.of().formatHex(digest.digest()));

        Path file = Path.of("test-portals.tsv");
        System.setProperty("rkern.definition.dungeon",file.toAbsolutePath().toString());
        String header = "@columns\tsrc_x\tsrc_y\tsrc_mapid\tnew_x\tnew_y\tnew_mapid\tnew_heading\n@keys\n";
        String same = "\t2\t3\t65535\t4\n";
        Files.writeString(file,header+"0\t0\t0\t0\t0\t0\t0\n65536\t0\t0"+same+
                "32296\t33087\t440"+same+"-1\t-1\t-2147483648"+same+"-1\t-1\t2147483647\t-2147483648\t2147483647\t0\t-1\n");
        Dungeon.reload();
        var custom = Dungeon.getInstance();
        var dest = new Exit(2,3,-1,4);
        pc.ticket=0;
        check(pc.attempt(custom,0,0,0,dest) && pc.attempt(custom,-1,-1,Integer.MIN_VALUE,dest));
        check(pc.attempt(custom,65535,65535,Integer.MAX_VALUE,new Exit(Integer.MIN_VALUE,Integer.MAX_VALUE,0,-1)));
        check(!pc.attempt(custom,32296,33087,440,dest));
        clock(60);
        pc.ticket=40303;
        check(pc.attempt(custom,32296,33087,440,dest));
        Files.writeString(file,header+"invalid\n");
        try { Dungeon.reload(); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(Dungeon.getInstance()==custom); }
        Files.writeString(file,header);
        Dungeon.reload();
        check(!pc.attempt(Dungeon.getInstance(),0,0,0,null) && pc.attempt(custom,0,0,0,dest));
        System.out.println("PASS zero key, 16-bit collision last wins, map bounds, ticket distinction, failed reload, empty reload, old snapshot");
    }
}
