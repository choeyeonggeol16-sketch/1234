import java.lang.management.ManagementFactory;
import java.util.Arrays;
import l1j.server.Config;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.dungeon.orim.OrimController;

/** Test actual admission and membership decisions without starting the dungeon thread. */
public final class OrimZoneCheck {
    private static final boolean updated = Boolean.getBoolean("rkern.encounters");
    private static int id = 7001;
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static final class Member extends User {
        boolean retired, pending;
        short map = 9101;
        Member() {
            setId(id++);
            setName("Orim" + getId());
            setMap((short)0);
            setMaxHp(100);
            setCurrentHp(100);
        }
        @Override public boolean isLogoutStarted() { return retired; }
        @Override public short getMapId() { return map; }
        @Override public boolean IsTeleportingTo(int destination) { return pending && destination == 9101; }
    }
    private static final class Room extends OrimController {
        boolean failed;
        int starts;
        @Override public void start() {
            starts++;
            if (failed) throw new IllegalStateException("fixture start failure");
        }
        Room() throws Exception {
            var field = OrimController.class.getDeclaredField("_instance");
            field.setAccessible(true);
            field.set(null, this);
            check(reserveAdmission() == this && reserveAdmission() == null);
        }
        boolean closing() throws Exception {
            var field = OrimController.class.getDeclaredField("Close");
            field.setAccessible(true);
            return field.getBoolean(this);
        }
        int initialCount() throws Exception {
            if (!updated) return getPlayMembersCount();
            var method = OrimController.class.getDeclaredMethod("initialMemberCount");
            method.setAccessible(true);
            return (int)method.invoke(this);
        }
    }
    private static long allocations(Room room) {
        var bean = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        for (int i = 0; i < 30000; i++) check(!room.attackTrap());
        long[] samples = new long[5];
        for (int trial = 0; trial < samples.length; trial++) {
            long start = bean.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 50000; i++) check(!room.attackTrap());
            samples[trial] = bean.getCurrentThreadAllocatedBytes() - start;
        }
        Arrays.sort(samples);
        return samples[2];
    }
    private static void run() throws Exception {
        Config.MAX_PT = 8;
        Member a = new Member(), b = new Member(), c = new Member(), d = new Member();
        CParty p = CParty.acceptInvite(a, b, 0);
        check(p != null && p.tryAddMember(c) && p.tryAddMember(d));
        var fail = new Room();
        fail.failed = true;
        try { fail.startAdmission(p.getMembers()); throw new AssertionError(); }
        catch (IllegalStateException expected) { check(fail.starts == 1); }
        check(fail.getPlayMembersCount() == 0 && !fail.getInDunOpen());
        check(OrimController.reserveAdmission() == fail);
        fail.cancelAdmission();
        var normal = new Room();
        User[] input = p.getMembers();
        normal.startAdmission(input);
        input[0] = null;
        var copy = normal.getPlayMemberArray();
        copy[1] = null;
        check(normal.starts == 1 && normal.initialCount() == 4);
        check(Arrays.equals(normal.getPlayMemberArray(), p.getMembers()));
        check(!normal.closing() && normal.getInDunOpen());
        long bytes = allocations(normal);
        check(normal.getPlayMembersCount() == 4 && normal.isPlayMember(b));
        System.out.println("OBSERVATION orim membershipChecks=50000 medianAllocatedBytes=" + bytes);
        System.out.println("PASS Orim reservation, failed start rollback, normal admission and detached snapshots");

        var room = new Room();
        room.startAdmission(p.getMembers());
        b.retired = true;
        c.pending = true;
        c.map = 0;
        int initial = room.initialCount();
        check(initial == (updated ? 3 : 4));
        check(room.isPlayMember(c));
        room.attackTrap();
        check(room.isPlayMember(b) != updated && room.isPlayMember(c) == updated);
        check(!room.closing());
        System.out.printf("OBSERVATION orim initialCount=%d retainedLogout=%d pendingLost=%d%n",
                initial, room.isPlayMember(b) ? 1 : 0, room.isPlayMember(c) ? 0 : 1);
        c.map = 9101;
        c.pending = false;
        d.map = 0;
        room.attackTrap();
        check(!room.isPlayMember(d) && !room.closing());
        check(Arrays.equals(room.getPlayMemberArray(), new User[]{a, updated ? c : b}));
        if (updated) {
            c.retired = true;
            room.attackTrap();
            check(!room.isPlayMember(c));
            c.retired = false;
        }
        a.map = 0;
        room.attackTrap();
        check(room.closing() && !room.isPlayMember(a));
        check(p.getNumOfMembers() == 4);
        System.out.println("PASS Orim off-map member removal, leader closure and independent party membership");

        var bad = new Room();
        a.map = 9101;
        bad.startAdmission(new User[]{a, null, b});
        bad.attackTrap();
        check(bad.getPlayMembersCount() == (updated ? 1 : 3));
        check(bad.isPlayMember(null) != updated);
        System.out.printf("OBSERVATION orim retainedNull=%d remainingAfterPrune=%d%n",
                bad.isPlayMember(null) ? 1 : 0, bad.getPlayMembersCount());
        var trap = new Room();
        trap.startAdmission(new User[]{a, b});
        var positions = OrimController.class.getDeclaredField("dependLoc");
        positions.setAccessible(true);
        positions.set(trap, new CLocation[]{new CLocation(32767, 32768, 0)});
        b.setX(32767);
        b.setY(32768);
        boolean staleTrap = trap.dependTrap();
        check(staleTrap != updated);
        b.setX(32761);
        a.setX(32767);
        a.setY(32768);
        check(trap.dependTrap());
        System.out.println("OBSERVATION orim retiredDefenceTrigger=" + (staleTrap ? 1 : 0));
        var gone = new Room();
        gone.startAdmission(new User[]{b});
        check(gone.initialCount() == (updated ? 0 : 1));
        var partyless = new Room();
        var ungrouped = new Member();
        partyless.startAdmission(new User[]{ungrouped});
        partyless.attackTrap();
        check(partyless.closing() && partyless.isPlayMember(ungrouped));
        System.out.println("PASS Orim in-room party loss closes encounter and retains return-teleport candidate");
    }
    public static void main(String[] args) {
        try { run(); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
