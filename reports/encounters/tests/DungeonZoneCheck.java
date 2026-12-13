import java.lang.reflect.*;
import java.util.*;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.world.instance.dungeon.gludio.CGludioDungeon;
import l1j.server.server.model.world.instance.dungeon.gludio.CGludioDungeon.Room;

public final class DungeonZoneCheck {
    private static final boolean fixed = Boolean.getBoolean("rkern.encounters");
    private static final CGludioDungeon dungeon = CGludioDungeon.getInstance();

    private static final class Probe extends CNPC {
        int deletes;
        User player;
        Probe() { super(null); }
        @Override public void deleteMe() { deletes++; _destroyed = true; }
        @Override public User getMaster() { return player; }
    }
    private static void check(boolean result, String reason) {
        if (!result) throw new AssertionError(reason);
    }
    private static Field field(Class<?> owner, String name) throws Exception {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    private static void call(String name, Room room, CInstantZone<?>... zone) {
        try {
            Method m = zone.length == 0
                    ? CGludioDungeon.class.getDeclaredMethod(name, Room.class)
                    : CGludioDungeon.class.getDeclaredMethod(name, Room.class, CInstantZone.class);
            m.setAccessible(true);
            synchronized (dungeon) {
                if (zone.length == 0) m.invoke(dungeon, room);
                else m.invoke(dungeon, room, zone[0]);
            }
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    // Use real zone allocation, pinning, close and retirement with isolated terrain.
    @SuppressWarnings("unchecked")
    private static CInstantZoneManager<Room> manager() throws Exception {
        var maps = Class.forName(CInstantZoneManager.class.getName() + "$Maps");
        Object fake = Proxy.newProxyInstance(maps.getClassLoader(), new Class<?>[]{maps}, (p,m,args) ->
                switch (m.getName()) {
                    case "borrow" -> CMap.newNull();
                    case "occupied" -> false;
                    case "drainGround" -> true;
                    default -> throw new AssertionError("unexpected terrain access " + m);
                });
        var constructor = CInstantZoneManager.class.getDeclaredConstructor(int.class, maps);
        constructor.setAccessible(true);
        return (CInstantZoneManager<Room>)constructor.newInstance(1, fake);
    }
    @SuppressWarnings("unchecked")
    private static Room lobby(User owner) throws Exception {
        var ctor = Room.class.getDeclaredConstructor(int.class, int.class, User.class, int.class, boolean.class,
                boolean.class, String.class, String.class, int.class, int.class, int.class);
        ctor.setAccessible(true);
        Room room = ctor.newInstance(810, CGludioDungeon.MINOR, owner, 1, false, false, "test", "", 6, 0, 0);
        ((Map<Integer,Room>)field(CGludioDungeon.class,"rooms").get(dungeon)).put(room.id,room);
        ((Map<Integer,Room>)field(CGludioDungeon.class,"memberRooms").get(dungeon)).put(owner.getId(),room);
        return room;
    }
    private static Probe npc(Room r) {
        Probe npc = new Probe();
        r.npcs.add(npc);
        return npc;
    }
    private static CInstantZone<Room> prepare(CInstantZoneManager<Room> zones, Room r) throws Exception {
        var zone = zones.tryOpen(730,730,14301,14301);
        check(zone != null && zone.ownsMap(), "zone admission");
        field(Room.class,"zone").set(r,zone);
        r.mapId=zone.mapId();
        zone.onClose(() -> call("cleanupZone", r, zone));
        zone.bind(r);
        r.admitting=true;
        r.crystal=npc(r);
        Arrays.setAll(r.guards,i -> npc(r));
        return zone;
    }
    private static int references(Room r) {
        int n=0;
        for (CNPC x : r.guards) if (x!=null) n++;
        for (CNPC x : r.family) if (x!=null) n++;
        return n+(r.crystal==null?0:1)+(r.boss==null?0:1)+(r.exitCircle==null?0:1);
    }
    private static void run() throws Exception {
        User owner = new User();
        owner.setId(14500);
        Room r = lobby(owner);
        var zones = manager();
        var first = prepare(zones,r);
        List<CNPC> firstNpcs=List.copyOf(r.npcs);
        check(firstNpcs.size()==28 && references(r)==28, "crystal and walls before key debit");
        call("releaseFailedAdmission",r);
        check(!r.admitting && !r.started && !r.ended && r.mapId==0 && r.npcs.isEmpty(), "rollback state");
        check(dungeon.room(r.id)==r && dungeon.members(r)[0].pc==owner && zones.size()==0, "reusable lobby");
        int failedReferences=references(r);
        check(failedReferences==(fixed?0:28), "rollback links");
        call("releaseFailedAdmission",r);
        for (CNPC n : firstNpcs) check(((Probe)n).deletes==1, "one deletion after repeated release");

        var second=prepare(zones,r);
        check(first!=second && first.mapId()==second.mapId(), "map id reused by a new generation");
        // Populate every NPC role for a separate cleanup stress case.
        Arrays.setAll(r.family,i -> npc(r));
        r.boss=npc(r);
        r.exitCircle=npc(r);
        List<CNPC> roles=List.copyOf(r.npcs);
        Probe companion=npc(r); companion.player=owner;
        Probe alreadyGone=npc(r); alreadyGone._destroyed=true;
        call("cleanupZone",r,first);
        check(references(r)==34 && r.crystal==roles.getFirst() && r.npcs.size()==36, "stale cleanup ignored");
        check(second.enter(() -> {
            call("releaseFailedAdmission",r);
            check(references(r)==34 && r.npcs.size()==36 && zones.size()==1, "pin prevents early cleanup");
        }), "pin accepted");
        int allReferences=references(r);
        check(allReferences==(fixed?0:34) && r.npcs.isEmpty() && zones.size()==0, "full cleanup links");
        check(companion.deletes==0 && alreadyGone.deletes==0, "companion and deleted actor skipped");
        for (CNPC n : roles) check(((Probe)n).deletes==1, "one delete per NPC");
        check(dungeon.leave(owner,r.id) && dungeon.room(r.id)==null, "owner can close the lobby");
        System.out.println("OBSERVATION gludio failedAdmissionNpcSlots="+failedReferences+
                " allRoleSlots="+allReferences);
        System.out.println("PASS Gludio rollback, lobby reuse, generation isolation, pinning and NPC cleanup");
    }
    public static void main(String[] args) {
        try {run();} catch(Throwable e) {e.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
