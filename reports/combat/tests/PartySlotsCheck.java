import java.lang.management.ManagementFactory;
import java.util.Arrays;
import l1j.server.Config;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class PartySlotsCheck {
    private static final class Member extends User {
        int stamp = 1;
        int deliveries;
        boolean logout, ghost;
        Runnable duringSight;
        Member(int id) {
            setId(id);
            setName("Party" + id);
            setMap((short) 0);
            setMaxHp(100);
            setCurrentHp(90);
        }
        @Override public int getSessionStamp() { return stamp; }
        @Override public boolean isLogoutStarted() { return logout; }
        @Override public boolean isGhost() { return ghost; }
        @Override public CUserSocket getNetConnection() {
            deliveries++;
            return super.getNetConnection();
        }
        @Override public boolean knownsObject(CWorldObject object) {
            if (duringSight != null) {
                final Runnable change = duringSight;
                duringSight = null;
                change.run();
            }
            return super.knownsObject(object);
        }
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }

    private static void expect(CParty party, CParty.Roster roster, Member viewer, Member... members) {
        User[] out = new User[roster.GetMemberCount() + 1];
        int count = party.GetAllMemberWhoCanGetExpSp(roster, viewer, out);
        check(count == members.length, "expected " + members.length + " eligible members, got " + count);
        for (int i = 0; i < count; i++) check(out[i] == members[i], "incorrect position " + i);
        check(out[count] == null, "wrote beyond eligible prefix");
    }

    private static void exercise() {
        Member a = new Member(1101), b = new Member(1102), c = new Member(1103), d = new Member(1104);
        CParty party = CParty.acceptInvite(a, b, 1);
        check(party != null && party.tryAddMember(c) && party.tryAddMember(d), "admission");
        a.addKnownObject(b);
        a.addKnownObject(c);
        a.addKnownObject(d);
        CParty.Roster first = party.GetAllMember();
        expect(party, first, a, a, b, c, d);
        party.setPartyMark(a, d, 7);
        Object originalSlot = party.GetAuraMembership(b);
        check(first.applyAsInt(3) == 7 && originalSlot != null, "mark and slot");
        party.HandOverMaster(a, d);
        check(party.getLeader() == d && first.GetLeader() == a, "handover snapshot");
        expect(party, first, a, a, b, c, d);

        party.leaveMember(b);
        expect(party, first, a, a, c, d);
        check(party.GetAllMember().applyAsInt(2) == 7, "mark moved with slot");
        check(party.tryAddMember(b) && party.GetAuraMembership(b) != originalSlot, "new slot");
        expect(party, first, a, a, c, d);
        expect(party, first, b);
        check(!party.CanGetExpSp(first, a, b) && party.CanGetExpSp(first, a, d), "stale and shifted");
        CParty.Roster live = party.GetAllMember();
        expect(party, live, a, a, c, d, b);
        c.stamp++;
        b.logout = true;
        expect(party, live, a, a, d);
        a.deliveries = b.deliveries = c.deliveries = d.deliveries = 0;
        party.broadcastRaw(new byte[] {1, 2, 3});
        check(a.deliveries == 1 && b.deliveries == 0 && c.deliveries == 0 && d.deliveries == 1,
                "broadcast recipient selection");
        a.stamp++;
        expect(party, live, a);
        a.stamp--; c.stamp--; b.logout = false;
        c.setDead(true);
        d.ghost = true;
        b.setCurrentHp(0);
        expect(party, live, a, a);
        c.setDead(false);
        d.ghost = false;
        b.setCurrentHp(90);
        c.setMap(CMap.newNull());
        a.removeKnownObject(d);
        expect(party, live, a, a, b);
        c.setMap(a.getMap());
        a.addKnownObject(d);

        // Force a leave/rejoin while the original roster is being consumed.
        a.duringSight = () -> {
            party.leaveMember(b);
            check(party.tryAddMember(b), "rejoin during award");
        };
        expect(party, live, a, a, c, d);
        expect(party, party.GetAllMember(), a, a, c, d, b);
        party.leaveMember(d);
        expect(party, live, a);
        check(party.getNumOfMembers() == 0 && b.getParty() == null, "disband");
        CParty custom = new CParty() {
            @Override public boolean CanGetExpSp(Roster roster, User viewer, User member) {
                return member == c && super.CanGetExpSp(roster, viewer, member);
            }
        };
        check(custom.tryAddMember(a) && custom.tryAddMember(c), "subclass admission");
        expect(custom, custom.GetAllMember(), a, c);
        custom.leaveMember(a);
    }

    private static void measure(int size) {
        CParty party = new CParty();
        Member viewer = new Member(2100);
        check(party.tryAddMember(viewer), "leader");
        for (int i = 1; i < size; ++i) {
            Member pc = new Member(2100 + i);
            viewer.addKnownObject(pc);
            check(party.tryAddMember(pc), "member " + i);
        }
        User[] out = new User[size];
        CParty.Roster roster = party.GetAllMember();
        int iterations = 640000 / size;
        var bean = ManagementFactory.getThreadMXBean();
        if (!bean.isCurrentThreadCpuTimeSupported() || !bean.isThreadCpuTimeEnabled()) return;
        long[] elapsed = new long[5];
        for (int pass = -5; pass < elapsed.length; pass++) {
            long start = bean.getCurrentThreadCpuTime();
            long recipients = 0;
            for (int i = 0; i < iterations; i++)
                recipients += party.GetAllMemberWhoCanGetExpSp(roster, viewer, out);
            long cpu = bean.getCurrentThreadCpuTime() - start;
            check(recipients == (long) size * iterations && out[size-1] == party.getList().get(size-1), "measurement");
            if (pass >= 0) elapsed[pass] = cpu;
        }
        Arrays.sort(elapsed);
        System.out.println("OBSERVATION party members=" + size + " scans=" + iterations
                + " medianThreadCpuNs=" + elapsed[2] + " nsPerMember=" + elapsed[2] / (size * iterations));
    }

    public static void main(String[] args) {
        try {
            Config.MAX_PT = 128;
            exercise();
            for (int size : new int[] {8, 32, 128}) measure(size);
            System.out.println("PASS party slots, marks, handover, shifts, rejoin, session, logout, eligibility, mid-scan change and override");
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
