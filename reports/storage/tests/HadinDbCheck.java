import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import l1j.server.Config;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.world.instance.dungeon.hadin.Hadin;

/** Isolated party admission. Unbound zone refuses teleports; no dungeon spawn or persistence. */
public final class HadinDbCheck {
    private static final boolean updated = Boolean.getBoolean("rkern.dbwork");
    private static final RuntimeException interruptedAdmission = new IllegalStateException("test admission");
    private static final class Player extends User {
        boolean retired, fail;
        Player(int id) {
            setId(id);
            setName("Hadin" + id);
            setMap((short)0);
            setMaxHp(100);
            setCurrentHp(100);
        }
        @Override public boolean isLogoutStarted() {
            if (fail) throw interruptedAdmission;
            return retired;
        }
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    private static Hadin create(CParty party, CMap entrance) throws Exception {
        var zoneCtor = CInstantZone.class.getDeclaredConstructor(CInstantZoneManager.class, int.class, boolean.class);
        zoneCtor.setAccessible(true);
        var zone = zoneCtor.newInstance(null, 9099, false);
        var ctor = Hadin.class.getDeclaredConstructor(CInstantZone.class, CParty.class, CMap.class);
        ctor.setAccessible(true);
        return ctor.newInstance(zone, party, entrance);
    }
    private static Object read(Hadin hadin, String field) throws Exception {
        var member = Hadin.class.getDeclaredField(field);
        member.setAccessible(true);
        return member.get(hadin);
    }
    private static Method method(String name) throws Exception {
        var method = Hadin.class.getDeclaredMethod(name);
        method.setAccessible(true);
        return method;
    }
    private static void run() throws Exception {
        Config.MAX_PT = 8;
        var first = new Player(6511);
        var second = new Player(6512);
        var third = new Player(6513);
        var party = CParty.acceptInvite(first, second, 0);
        check(party != null && party.tryAddMember(third));
        User[] members = { first, second, third };
        var world = CWorld.getInstance();
        for (var pc : members) world.storeObject(pc);
        var enter = method("enterParticipants");
        var cleanup = method("cleanup");
        try {
            for (String path : List.of("entered", "interrupted", "exception", "neverStarted")) {
                var hadin = create(party, first.getMap());
                User[] copied = (User[])read(hadin, "participants");
                check(Arrays.equals(copied, members));
                switch (path) {
                    case "entered" -> {
                        second.retired = true;
                        try { enter.invoke(hadin); }
                        finally { second.retired = false; }
                        check(read(hadin, "list2").equals(List.of(first, third)));
                    }
                    case "interrupted" -> {
                        Thread.currentThread().interrupt();
                        try { enter.invoke(hadin); }
                        finally { check(Thread.interrupted()); }
                        check(((List<?>)read(hadin, "list2")).isEmpty());
                    }
                    case "exception" -> {
                        second.fail = true;
                        try {
                            enter.invoke(hadin);
                            throw new AssertionError("expected admission failure");
                        } catch (InvocationTargetException caught) {
                            check(caught.getCause() == interruptedAdmission);
                        } finally { second.fail = false; }
                        check(read(hadin, "list2").equals(List.of(first)));
                    }
                    case "neverStarted" -> {
                        check(Boolean.FALSE.equals(read(hadin, "began")));
                        cleanup.invoke(hadin);
                        cleanup.invoke(hadin);
                    }
                }
                int retained = 0;
                for (int i = 0; i < copied.length; i++) {
                    if (copied[i] != null) retained++;
                    check(copied[i] == (updated ? null : members[i]));
                }
                check(read(hadin, "participants") == copied && Arrays.equals(party.getMembers(), members));
                System.out.printf("OBSERVATION hadin path=%s retainedParticipantSlots=%d%n", path, retained);
            }
        } finally {
            for (var pc : members) world.removeObject(pc);
        }
        System.out.println("PASS Hadin admission filters retired players and preserves active order and party roster");
        System.out.println("PASS Hadin interrupted entry, partial failure and repeated pre-start cleanup");
    }
    public static void main(String[] args) {
        try { run(); }
        catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
