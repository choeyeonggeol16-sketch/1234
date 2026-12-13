import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;

/** Real roster and world indexes, with no persistent membership or socket changes. */
public final class PledgeLiveCheck {
    static final CWorld world = CWorld.getInstance();
    static final int clanId = 450301;
    static final int first = 752000;
    static final boolean updated = Boolean.getBoolean("rkern.community");
    static volatile User[] sink;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static final class Actor extends User {
        boolean quitting;
        Runnable duringScan;
        @Override public boolean isLogoutStarted() { return quitting; }
        @Override public int getOnlineStatus() {
            Runnable action = duringScan;
            if (action != null) {
                duringScan = null;
                action.run();
            }
            return super.getOnlineStatus();
        }
    }
    static Actor login(int n, boolean online) {
        var pc = new Actor();
        pc.setId(first + n);
        pc.setName("Actor" + n);
        pc.setMap((short)0);
        pc.setX(32768);
        pc.setY(32768);
        pc.setClanid(clanId);
        pc.setOnlineStatus(online ? 1 : 0);
        world.storeObject(pc);
        return pc;
    }
    static void expect(CPledge clan, User... users) {
        User[] members = clan.getOnlineClanMember();
        check(members.length == users.length);
        for (int i = 0; i < users.length; i++) check(members[i] == users[i]);
        check(clan.getOnlineMemberCount() == users.length);
        check(clan.getCurrentOnlineMemebers() == users.length);
        check(clan.hasAtLeastOnlineMembers(users.length));
        check(!clan.hasAtLeastOnlineMembers(users.length + 1));
        var recipients = new ArrayList<User>();
        clan.ServeForAllMember((p, pc, from, channel, buffer) -> {
            check(p == clan && channel == 4);
            recipients.add(pc);
        }, null, 4, null);
        check(recipients.size() == users.length);
        for (int i=0; i<users.length; i++) check(recipients.get(i) == users[i]);
    }
    static long allocated(CPledge clan) {
        var bean = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long[] samples = new long[5];
        for (int run=-4; run<samples.length; run++) {
            long before=bean.getCurrentThreadAllocatedBytes();
            for (int i=0; i<4096; i++) sink=clan.getOnlineClanMember();
            long bytes=bean.getCurrentThreadAllocatedBytes()-before;
            if (run>=0) samples[run]=bytes;
        }
        Arrays.sort(samples);
        return samples[2];
    }
    static void exercise() throws Exception {
        var clan = new CPledge();
        clan.setClanId(clanId);
        clan.setClanName("Pledge");
        world.storeClan(clan);
        expect(clan);
        for (int i=0; i<128; ++i) clan.addLoadedClanMember("Actor"+i, CPledge.일반, first+i);
        expect(clan);
        var last = login(127,true);
        var a = login(1,true);
        var b = login(9,false);
        expect(clan,a,last);
        var saved = clan.getOnlineClanMember();
        var mutated = clan.getOnlineClanMember();
        check(saved != mutated);
        Arrays.fill(mutated, null);
        expect(clan,a,last);
        long bytes = allocated(clan);
        System.out.printf("OBSERVATION pledge members=128 online=2 scans=4096 allocatedBytes=%d%n",bytes);
        check(updated ? bytes < 4096L * 128 : bytes >= 4096L * 512);
        sink = null;
        System.out.println("PASS roster order, immutable audience history, independent arrays and sparse online snapshots");
        // Deterministically let a second candidate join between successive roster visits.
        last.setOnlineStatus(0);
        check(world.getOnlineClanCandidateCount(clanId) == 1);
        b.duringScan = () -> b.setOnlineStatus(1);
        var raced = clan.getOnlineClanMember();
        check(raced.length == 2 && raced[0] == a && raced[1] == b);
        expect(clan,a,b);
        var outsider = login(200,true);
        check(world.getOnlineClanCandidateCount(clanId) == 3);
        expect(clan,a,b);
        b.setClanid(clanId+1);
        expect(clan,a);
        b.setClanid(clanId);
        last.setOnlineStatus(1);
        expect(clan,a,b,last);
        check(saved[0] == a && saved[1] == last);
        System.out.println("PASS growing online count mid-scan, extra candidates, clan switch and offline transitions");
        // Do not refresh an audience mid-callback or deliver to a departed session.
        var delivered = new ArrayList<User>();
        clan.ServeForAllMember((p, pc, from, channel, buffer) -> {
            delivered.add(pc);
            if (pc == a) {
                b.quitting = true;
                CWorld.playerDirectoryStateChanged(b);
            }
        }, a, 4, null);
        check(delivered.size() == 2 && delivered.get(0) == a && delivered.get(1) == last);
        expect(clan,a,last);
        world.removeObject(b);
        var rejoined = login(9,true);
        expect(clan,a,rejoined,last);
        check(!clan.isOnlineMember(b));
        Method detach = CPledge.class.getDeclaredMethod("RemoveDbMember", int.class);
        detach.setAccessible(true);
        check(detach.invoke(clan,a.getId()) != null);
        expect(clan,rejoined,last);
        clan.addLoadedClanMember(a.getName(), CPledge.수호, a.getId());
        expect(clan,rejoined,last,a);
        for (var actor : new User[]{a,rejoined,last,outsider}) world.removeObject(actor);
        expect(clan);
        world.removeClan(clan);
        System.out.println("PASS logout during chat service, replacement session, member removal and roster re-add");
    }
    public static void main(String[] args) {
        try {
            check(java.nio.file.Files.isDirectory(Path.of(args[0])));
            exercise();
        } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
