package l1j.server.server.model.world.trap;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Racing;
import l1j.server.server.model.item.CDefinitionScript;

public final class RaceRetention {
    private static final L1Racing race = L1Racing.getInstance();

    static L1PetRaceTrap trap(int id) throws Exception {
        try (var rows = CDefinitionScript.open("trap")) {
            while (rows.next()) {
                if (rows.getInt(1) == id) return new L1PetRaceTrap(CWorldTrapInfo.read(rows,id));
            }
        }
        throw new AssertionError("missing checkpoint " + id);
    }

    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    static List<WeakReference<L1PcInstance>> play() throws Exception {
        var checkpointA = trap(59);
        var checkpointB = trap(58);
        var checkpointC = trap(60);
        var refs = new ArrayList<WeakReference<L1PcInstance>>();
        for (int i=0; i<2; i++) {
            L1PcInstance pc = new L1PcInstance();
            pc.setId(2000+i);
            pc.setName("PetRace"+i);
            race.add(race.일반,pc);
            checkpointA.Activate(pc, null);
            checkpointA.Activate(pc, null);
            checkpointB.Activate(pc, null);
            checkpointC.Activate(pc, null);
            check(race.contains(race.일반,pc) && race.contains(race.순위01,pc)
                    && race.contains(race.순위02,pc) && race.contains(race.순위03,pc), "missing lap result");
            check(race.size(race.순위01)==i+1,"duplicate checkpoint");
            refs.add(new WeakReference<>(pc));
        }
        L1PcInstance other = refs.get(1).get();
        race.removeMember(refs.get(0).get());
        check(race.contains(race.일반,other) && race.contains(race.순위01,other)
                && race.contains(race.순위02,other) && race.contains(race.순위03,other), "other racer removed");
        race.removeMember(other);
        return refs;
    }

    static long held(List<WeakReference<L1PcInstance>> refs) throws Exception {
        for (int i=0; i<4; i++) {
            System.gc();
            Thread.sleep(40);
        }
        return refs.stream().filter(r -> r.get()!=null).count();
    }

    public static void main(String[] args) throws Exception {
        boolean fixed = args[0].equals("after");
        var refs = play();
        long retained = held(refs);
        System.out.printf("race %s roster=%d checkpointEntries=%d weakHeld=%d/2%n",
                args[0],race.size(0),race.getMembersCount()-race.size(0),retained);
        check(race.size(0)==0,"roster");
        check(retained==(fixed?0:2),"unexpected retention");
        check(race.getMembersCount()==(fixed?0:6),"checkpoint count");
        race.clear();
        check(held(refs)==0,"control");
        System.out.println("clear control weakHeld=0/2");
    }
}
