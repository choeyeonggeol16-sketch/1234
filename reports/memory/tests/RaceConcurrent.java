package l1j.server.server.model.world.trap;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Racing;

public final class RaceConcurrent {
    static final L1Racing race = L1Racing.getInstance();

    public static void main(String[] args) throws Exception {
        var first = new L1PcInstance();
        var second = new L1PcInstance();
        first.setId(150);
        second.setId(151);
        first.setName("First");
        second.setName("Second");
        race.add(0, first);
        race.add(0, second);
        for (int checkpoint=2;checkpoint<=17;checkpoint++) {
            int prev = checkpoint == 2 ? 0 : checkpoint - 1;
            RaceRetention.check(race.advanceCheckpoint(second,prev,checkpoint),"first place");
            RaceRetention.check(!race.advanceCheckpoint(second,prev,checkpoint),"duplicate");
            RaceRetention.check(race.advanceCheckpoint(first,prev,checkpoint),"second place");
            RaceRetention.check(race.toArray(0,0)==second && race.toArray(0,1)==first,"rank order");
        }
        race.remove(0, first);
        RaceRetention.check(!race.isMember(first) && race.size(17)==1 && race.toArray(17,0)==second,"other racer");
        race.removeMember(second);
        RaceRetention.check(race.getMembersCount()==0, "no remaining finishers");
        System.out.println("16 stages: rank, duplicate, withdrawal and other player preserved");
        var checkpoint = RaceRetention.trap(59);
        var barrier = new CyclicBarrier(2);
        try(var workers = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i<1000; i++) {
                race.add(0, first);
                var cross = workers.submit(() -> {
                    barrier.await();
                    checkpoint.Activate(first,null);
                    return null;
                });
                var leave = workers.submit(() -> {
                    barrier.await();
                    race.removeMember(first);
                    return null;
                });
                cross.get();
                leave.get();
                RaceRetention.check(race.getMembersCount()==0, "race retained on pass " + i);
            }
        }
        System.out.println("concurrent checkpoint and withdrawal 1000/1000 no stale registrations");
    }
}
