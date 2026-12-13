import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import l1j.server.server.model.CHauntedHouse;
import l1j.server.server.model.Instance.User;

/** Isolate the event roster and User's actual logout claim. No persistence or entry charges. */
public final class SocialDbCheck {
    private static final boolean fixed = Boolean.getBoolean("rkern.dbwork");
    private static final CHauntedHouse house = CHauntedHouse.getInstance();
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    private static User user(int id) {
        var user = new User();
        user.setId(id);
        user.setName("Event" + id);
        return user;
    }
    private static void logoutMembership(User user) throws Exception {
        Method claim = User.class.getDeclaredMethod("claimLogout");
        claim.setAccessible(true);
        check((Boolean)claim.invoke(user) && user.isLogoutStarted());
        if (house.isMember(user)) house.removeMember(user);
        check(!house.isMember(user));
    }
    private static void lateAdmission() throws Exception {
        User departed = user(4101);
        house.addMember(departed);
        check(house.isMember(departed));
        // The queued operation resumes after logout's membership removal.
        var waiting = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var late = new FutureTask<Void>(() -> {
            waiting.countDown();
            check(resume.await(10, TimeUnit.SECONDS));
            CHauntedHouse.getInstance().addMember(departed);
            return null;
        });
        Thread.startVirtualThread(late);
        check(waiting.await(10, TimeUnit.SECONDS));
        logoutMembership(departed);
        check(house.getMembersCount() == 0);
        resume.countDown();
        late.get(10, TimeUnit.SECONDS);
        User[] retained = house.getMembersArray();
        check(retained.length == (fixed ? 0 : 1));
        check(house.isMember(departed) == !fixed);
        if (!fixed) check(retained[0] == departed);
        check(house.getHauntedHouseStatus() == CHauntedHouse.STATUS_NONE);
        User replacement = user(departed.getId());
        house.addMember(replacement);
        check(house.isMember(replacement));
        int falseReady = house.getHauntedHouseStatus() == CHauntedHouse.STATUS_READY ? 1 : 0;
        check(falseReady == (fixed ? 0 : 1));
        house.removeMember(departed);
        check(house.getMembersCount() == 1 && house.getMembersArray()[0] == replacement);
        house.clearMembers();
        System.out.printf("OBSERVATION eventGroup retiredUsersRetained=%d prematureReady=%d%n",
                retained.length, falseReady);
        System.out.println("PASS logout removes membership and late cleanup preserves same-ID replacement");
    }
    private static void normal() {
        var group = new CHauntedHouse();
        var a = user(4111);
        var b = user(4112);
        var c = user(4113);
        group.addMember(a);
        group.addMember(a);
        check(group.getMembersCount() == 1 && group.getHauntedHouseStatus() == CHauntedHouse.STATUS_NONE);
        group.addMember(b);
        check(group.getHauntedHouseStatus() == CHauntedHouse.STATUS_READY);
        var snapshot = group.getMembersArray();
        check(Arrays.equals(snapshot, new User[]{a, b}));
        group.addMember(c);
        group.removeMember(b);
        check(Arrays.equals(snapshot, new User[]{a, b}));
        snapshot[0] = null;
        check(Arrays.equals(group.getMembersArray(), new User[]{a, c}));
        group.clearMembers();
        check(group.getMembersCount() == 0 && group.getMembersArray().length == 0);
        System.out.println("PASS duplicate suppression, two-player READY, ordered snapshots and removal");
    }
    public static void main(String[] args) {
        try {
            check(house == CHauntedHouse.getInstance());
            lateAdmission();
            normal();
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
