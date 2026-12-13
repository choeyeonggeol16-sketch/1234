import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import l1j.server.server.model.Instance.User;

/** Hold towers alive on purpose and only observe the objects reachable through them. */
public final class TowerReachabilityCheck {
    static final int COUNT = 100;
    final List<Object> towers = new ArrayList<>();
    final List<WeakReference<?>> attackers = new ArrayList<>();
    final List<WeakReference<?>> removed = new ArrayList<>();
    final List<WeakReference<?>> failed = new ArrayList<>();

    void prepare() {
        for (int n=0; n<COUNT; n++) {
            User user=new User();
            user.setId(TowerCheck.ids.incrementAndGet());
            var tower=new TowerCheck.SubTower();
            tower.finish(user);
            attackers.add(new WeakReference<>(user));
            towers.add(tower);

            var live=TowerCheck.battle();
            var watcher=new TowerCheck.Watch(live, null, "removed");
            live.deleteMe();
            removed.add(new WeakReference<>(watcher));
            towers.add(live);

            var interrupted=TowerCheck.battle();
            var other=new User();
            other.setId(TowerCheck.ids.incrementAndGet());
            var observer=new TowerCheck.Watch(interrupted, other, "failed");
            observer.fail=true;
            try {
                interrupted.receiveDamage(other,100);
                throw new AssertionError("missing callback error");
            } catch (TowerCheck.Failure expected) {}
            failed.add(new WeakReference<>(observer));
            towers.add(interrupted);
        }
    }

    int remaining(List<WeakReference<?>> items) {
        return (int)items.stream().filter(r -> !r.refersTo(null)).count();
    }
    void run() throws Exception {
        prepare();
        for (int i=0; i<10; i++) {
            System.gc();
            Thread.sleep(40);
            if (remaining(attackers)+remaining(removed)+remaining(failed)==0) break;
        }
        int a=remaining(attackers), r=remaining(removed), f=remaining(failed);
        System.out.printf("OBSERVATION heldTowers=%d liveAttackers=%d liveDeletedListeners=%d liveFailedListeners=%d eachOutOf=%d%n",
                towers.size(),a,r,f,COUNT);
        Reference.reachabilityFence(towers);
        int expected=TowerCheck.OLD ? COUNT : 0;
        if (a!=expected || r!=expected || f!=expected) throw new AssertionError("unexpected retention");
        System.out.println("PASS expected weak reference counts for this build");
    }
    public static void main(String[] args) {
        try { new TowerReachabilityCheck().run(); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
