import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.shared.CBattleTower;
import l1j.server.server.shared.listener.DamageListener;

/** Post-change cases. An observer can delete the tower while processing the event. */
public final class TowerRetirementCheck {
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    static final class Tower extends CBattleTower {
        Tower() {
            super(TowerCheck.template(81190));
            setId(TowerCheck.ids.incrementAndGet());
        }
        void finish(User who) { set_death(who); }
    }
    static final class Listener implements DamageListener<CBattleTower> {
        final AtomicInteger deaths = new AtomicInteger();
        boolean delete;
        public boolean is_filter(CCreature source, CBattleTower tower, int amount) { return true; }
        public Object on_damage(CCreature source, CBattleTower tower, int amount) { throw new AssertionError(); }
        public Object on_daed(CCreature source, CBattleTower tower) {
            check(tower.isDead() && !Thread.holdsLock(tower));
            deaths.incrementAndGet();
            if (delete) tower.deleteMe();
            return null;
        }
    }
    public static void main(String[] args) {
        try { run(); }
        catch (Throwable problem) { problem.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
    static void run() throws Exception {
        var who=new User();
        who.setId(TowerCheck.ids.incrementAndGet());
        Field observers=CBattleTower.class.getDeclaredField("_damage_listeners");
        observers.setAccessible(true);
        try (var threads=Executors.newFixedThreadPool(4)) {
            for (int i=0;i<100;i++) {
                var tower=new Tower();
                var a=new Listener();
                var b=new Listener();
                a.delete=true;
                tower.add_damage_listeners(a);
                tower.add_damage_listeners(b);
                var gate=new CountDownLatch(1);
                Future<?>[] calls=new Future<?>[4];
                for(int n=0;n<calls.length;n++) {
                    calls[n]=threads.submit(()->{ gate.await(); tower.finish(who); return null; });
                }
                gate.countDown();
                for (var call:calls) call.get(10, TimeUnit.SECONDS);
                check(a.deaths.get()==1 && b.deaths.get()==1 && tower.isDestroyed());
                tower.add_damage_listeners(new Listener());
                tower.receiveDamage(who, 30);
                check(((List<?>)observers.get(tower)).isEmpty());

                var retired=new Tower();
                var start=new CountDownLatch(1);
                var registration=threads.submit(()->{ start.await(); retired.add_damage_listeners(new Listener()); return null; });
                var deletion=threads.submit(()->{ start.await(); retired.deleteMe(); return null; });
                start.countDown();
                registration.get(10,TimeUnit.SECONDS);
                deletion.get(10,TimeUnit.SECONDS);
                check(retired.isDestroyed() && ((List<?>)observers.get(retired)).isEmpty());
            }
        }
        System.out.println("PASS 100 four-way death races with reentrant removal, 100 registration/removal races, no listeners retained");
    }
}
