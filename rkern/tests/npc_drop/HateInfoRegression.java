package l1j.server.server.model;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.Instance.L1NpcInstance;
import sun.misc.Unsafe;
public final class HateInfoRegression {
    private static final class Actor extends L1Character {
        int hash;
        volatile boolean dead;
        @Override public int hashCode(){ return hash; }
        @Override public boolean isDead(){ return dead; }
        @Override public int getCurrentHp(){ return dead ? 0 : 100; }
    }
    static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}

    private static void expectInvalidSnapshotIndex(Runnable read) {
        try {
            read.run();
            throw new AssertionError("snapshot accepted an invalid index");
        } catch (ArrayIndexOutOfBoundsException expected) {
        }
    }

    private static void verifySnapshots(Actor first, Actor second) {
        HateInfoList list = new HateInfoList();
        HateInfoList.Snapshot empty = list.CopySnapshot();
        list.AddHateInfo(first, -17, Integer.MIN_VALUE, false);
        HateInfoList.Snapshot solo = list.CopySnapshot();
        list.AddHateInfo(second, Integer.MAX_VALUE, -9, false);
        HateInfoList.Snapshot group = list.CopySnapshot();
        ArrayList<L1Character> order = new ArrayList<>();
        list.CopyCreaturesTo(order);
        list.RemoveByCreature(first);
        HateInfoList.Snapshot remaining = list.CopySnapshot();
        list.RemoveAllHateInfo();

        check(empty == list.CopySnapshot() && empty.GetCount() == 0, "shared empty snapshot");
        check(solo.GetCount() == 1 && solo.GetCreature(0) == first && solo.GetHateValue(0) == -17
                && solo.GetTemp(0) == Integer.MIN_VALUE, "immutable signed singleton snapshot");
        check(group.GetCount() == 2 && group.GetCreature(0) == order.get(0)
                && group.GetCreature(1) == order.get(1), "group snapshot preserves table order");
        for (int i = 0; i < group.GetCount(); i++) {
            boolean isFirst = group.GetCreature(i) == first;
            check(group.GetHateValue(i) == (isFirst ? -17 : Integer.MAX_VALUE)
                    && group.GetTemp(i) == (isFirst ? Integer.MIN_VALUE : -9), "immutable signed group pair");
        }
        check(remaining.GetCount() == 1 && remaining.GetCreature(0) == second
                && remaining.GetHateValue(0) == Integer.MAX_VALUE && remaining.GetTemp(0) == -9,
                "snapshot after shrinking from a group to one attacker");
        HateInfoList.Snapshot absent = HateInfoList.Snapshot.Single(null, -1, 2);
        check(absent.GetCount() == 1 && absent.GetCreature(0) == null && absent.GetHateValue(0) == -1
                && absent.GetTemp(0) == 2, "explicit singleton with null actor");
        for (int index : new int[]{-1, 1}) {
            expectInvalidSnapshotIndex(() -> solo.GetCreature(index));
            expectInvalidSnapshotIndex(() -> solo.GetHateValue(index));
            expectInvalidSnapshotIndex(() -> solo.GetTemp(index));
        }
        expectInvalidSnapshotIndex(() -> empty.GetCreature(0));
        expectInvalidSnapshotIndex(() -> empty.GetHateValue(0));
        expectInvalidSnapshotIndex(() -> empty.GetTemp(0));
        System.out.println("PASS empty, singleton and group snapshot immutability, order, signed values and indexes");
    }

    private static void verifyNpcLists(Actor[] actors) throws Exception {
        Field hate = L1NpcInstance.class.getDeclaredField("hateList");
        Field drop = L1NpcInstance.class.getDeclaredField("dropHateList");
        hate.setAccessible(true);
        drop.setAccessible(true);
        L1NpcInstance idle = new L1NpcInstance(null);
        idle.checkTarget();
        idle.targetRemove(actors[0]);
        idle.allTargetClear();
        check(idle.GetHateInfoListOrEmpty().CopySnapshot().GetCount() == 0
                && hate.get(idle) == null && drop.get(idle) == null, "idle queries and clears leave both lists absent");
        try {
            idle.GetHateInfoListOrEmpty().EnsureHateInfo(actors[0]);
            throw new AssertionError("shared empty list accepted a write");
        } catch (UnsupportedOperationException expected) {
            // A caller must acquire the NPC's writable list before adding an entry.
        }
        idle.GetHateInfoList().EnsureHateInfo(actors[0]);
        check(idle.GetHateInfoListOrEmpty().ContainsNonPositiveHate(actors[0])
                && drop.get(idle) == null, "zero hate allocates only the targeting list");

        L1NpcInstance racing = new L1NpcInstance(null);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var jobs = new ArrayList<Future<?>>();
            for (int i = 0; i < 8; i++) {
                Actor target = actors[i];
                jobs.add(pool.submit(() -> {
                    start.await();
                    racing.GetHateInfoList().AddHateInfo(target, 1);
                    racing.GetDropHateInfoList().AddDropContribution(target, 2, 3);
                    return null;
                }));
            }
            start.countDown();
            for (var job : jobs) job.get(10, TimeUnit.SECONDS);
        }
        HateInfoList targeting = racing.GetHateInfoListOrEmpty();
        HateInfoList contribution = racing.GetDropHateInfoList();
        check(targeting.GetCount() == 8 && contribution.GetCount() == 8, "concurrent first writes retain all entries");
        for (int i = 0; i < 8; i++) {
            check(targeting.GetHateValue(actors[i]) == 1
                    && contribution.GetHateValue(actors[i]) == 2
                    && contribution.GetHateValue(actors[i], 1) == 3, "targeting and drop counters stay separate");
        }
        racing.allTargetClear();
        check(hate.get(racing) == targeting && drop.get(racing) == contribution
                && targeting.IsEmpty() && contribution.IsEmpty(), "clear keeps published list identities");
        System.out.println("PASS lazy NPC hate and drop lists, empty reads, concurrent first writers and clearing");
    }

    public static void main(String[] args)throws Exception{
        Field f=Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);Unsafe u=(Unsafe)f.get(null);
        Actor[] a=new Actor[80];
        for(int i=0;i<a.length;i++){a[i]=(Actor)u.allocateInstance(Actor.class);a[i].hash=3+(i%4)*4;a[i].setId(i+1);}
        verifySnapshots(a[0], a[1]);
        verifyNpcLists(a);
        HateInfoList h=new HateInfoList();Field lk=HateInfoList.class.getDeclaredField("lock");lk.setAccessible(true);
        check(h.IsEmpty()&&lk.get(h)==null&&!h.ContainsNonPositiveHate(a[0]),"idle");
        Random rnd=new Random(20261202);IdentityHashMap<Actor,Integer> model=new IdentityHashMap<>();
        for(int i=0;i<50000;i++){
            Actor x=a[rnd.nextInt(a.length)];int v=rnd.nextInt(201)-100;
            switch(rnd.nextInt(5)){
                case 0->{h.AddHateInfo(x,v);model.merge(x,v,Integer::sum);}
                case 1->{h.EnsureHateInfo(x);model.putIfAbsent(x,0);}
                case 2->{h.RemoveByCreature(x);model.remove(x);}
                case 3->{h.AddHateInfo(x,v,-v,false);model.put(x,v);}
                default->check(h.ContainsCreature(x)==model.containsKey(x),"member");
            }
            check(h.GetCount()==model.size()&&h.GetHateValue(x)==model.getOrDefault(x,0),"value/count");
            check(h.ContainsNonPositiveHate(x)==(model.containsKey(x)&&model.get(x)<=0),"zero");
            if((i&127)==0&&!model.isEmpty()){
                var snap=h.CopySnapshot();check(snap.GetCount()==model.size(),"snapshot");
                for(int j=0;j<snap.GetCount();j++)check(model.get(snap.GetCreature(j))==snap.GetHateValue(j),"pair");
                int max=model.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
                int min=model.values().stream().mapToInt(Integer::intValue).min().orElseThrow();
                check(model.get(h.GetMaxElement())==max&&model.get(h.GetMinElement(0))==min,"extreme");
                check(model.get(h.GetNthElement(0,0,true))==min&&model.get(h.GetNthElement(0,0,false))==max,"rank");
            }
        }
        h.RemoveAllHateInfo();for(Actor x:a)h.AddHateInfo(x,7);
        a[0].dead=true;check(h.GetMaxElement()!=a[0]&&!h.ContainsCreature(a[0]),"death prune");a[0].dead=false;
        h.RemoveAllHateInfo();h.AddDropContribution(a[0],7,Integer.MAX_VALUE);h.AddDropContribution(a[0],3,1);
        var snap=h.CopySnapshot();h.RemoveAllHateInfo();check(snap.GetHateValue(0)==10&&snap.GetTemp(0)==Integer.MAX_VALUE,"saturation and clear");
        var p=Executors.newFixedThreadPool(8);
        try{
            var jobs=new ArrayList<Future<?>>();
            for(int t=0;t<8;t++)jobs.add(p.submit(()->{for(int i=0;i<20000;i++){
                h.AddDropContribution(a[0],1,1);h.EnsureHateInfo(a[1]);
                if((i&255)==0){var z=h.CopySnapshot();for(int j=0;j<z.GetCount();j++)if(z.GetCreature(j)==a[0])check(z.GetHateValue(j)==z.GetTemp(j),"atomic pair");}
            }}));
            for(var job:jobs)job.get(60,TimeUnit.SECONDS);
            check(h.GetHateValue(a[0])==160000&&h.GetHateValue(a[0],1)==160000,"exact updates");
        }finally{p.shutdownNow();}
        ArrayList<L1Character> buf=new ArrayList<>();h.CopyCreaturesTo(buf);check(buf.size()==2,"buffer");
        h.RemoveAllHateInfo();h.CopyCreaturesTo(buf);check(buf.isEmpty(),"clear");
        System.out.println("PASS 50000 randomized operations and 160000 concurrent updates");
    }
}
