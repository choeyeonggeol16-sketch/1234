import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.world.instance.shared.CEffectTrigger;

public final class PetTriggerCheck {
    static Instrumentation inst;
    static CWorld world;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void premain(String option, Instrumentation agent) { inst=agent; }
    static CPet pet() throws Exception {
        var ctor=CPet.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }
    static CEffectTrigger create(int id) {
        var trigger=CEffectTrigger.newInstance(id,17421,0,32760,32760,(short)0);
        check(world.findObject(trigger.getId())==trigger);
        return trigger;
    }
    static boolean present(CEffectTrigger trigger) {
        return world.findObject(trigger.getId())==trigger;
    }
    static void tracker(CPet pet,String stage) throws Exception {
        long bytes=0;
        for (Field f: CPet.class.getDeclaredFields()) {
            if (!f.getName().toLowerCase(Locale.ROOT).contains("trigger") || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            Object object=f.get(pet);
            if(object!=null) bytes+=inst.getObjectSize(object);
        }
        System.out.println("SIZE "+stage+" bytes="+bytes+" petShallowBytes="+inst.getObjectSize(pet));
    }
    static void run() throws Exception {
        world=CWorld.getInstance();
        boolean old=Boolean.getBoolean("rkern.baseline");
        CPet p=pet();
        check(p.get_triggers()==null);
        tracker(p,"emptyTriggerFields");
        var first=create(4001);
        var second=create(4001);
        p.add_trigger(first);
        p.add_trigger(first);
        check(p.get_triggers().equals(List.of(first)) && present(first));
        var snapshot=p.get_triggers();
        snapshot.clear();
        check(p.get_triggers().size()==1);
        p.add_trigger(second);
        check(p.get_triggers().equals(List.of(second)) && present(second));
        p.remove_trigger(4001);
        check(!present(second) && p.get_triggers()==null);
        p.remove_triggers();
        System.out.println("OBSERVATION replacementOrphan="+(present(first)?1:0));
        check(present(first)==old);
        if (present(first)) first.dispose();
        tracker(p,"clearedTriggerFields");
        var all=new ArrayList<CEffectTrigger>();
        for(int i=0;i<8;i++) {
            var t=create(5020+i);
            p.add_trigger(t);
            all.add(t);
        }
        var copy=p.get_triggers();
        check(copy.size()==8 && copy.containsAll(all));
        p.remove_trigger(5021);
        check(!present(all.get(1)) && copy.size()==8);
        p.remove_triggers();
        check(p.get_triggers()==null);
        for(var t:all) check(!present(t));
        System.out.println("PASS pet duplicate identity, snapshot, individual removal and bulk retirement");
        try(var workers=Executors.newFixedThreadPool(4)) {
            int orphan=0;
            for(int j=0;j<10;j++) {
                var values=new ArrayList<CEffectTrigger>();
                var tasks=new ArrayList<Future<?>>();
                var start=new CountDownLatch(1);
                for(int n=0;n<4;n++) {
                    var t=create(4001);
                    values.add(t);
                    tasks.add(workers.submit(()->{ start.await(); p.add_trigger(t); return null; }));
                }
                start.countDown();
                for(var f:tasks) f.get();
                check(p.get_triggers().size()==1);
                p.remove_triggers();
                for(var t:values) if(present(t)) {
                    orphan++;
                    t.dispose();
                }
            }
            check(orphan==(old?30:0));
            System.out.println("OBSERVATION concurrentOrphans="+orphan);
            var flag=CPet.class.getDeclaredField("retiring");
            flag.setAccessible(true);
            flag.setBoolean(p,true);
            var late=create(6001);
            p.add_trigger(late);
            check(present(late)==old && (p.get_triggers()!=null)==old);
            System.out.println("OBSERVATION lateAccepted="+(present(late)?1:0));
            p.remove_triggers();
            check(!present(late));
            System.out.println("PASS pet 10 rounds x 4 publishers, one active identity per round");
        }
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable e){ e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
