package l1j.server.server.model.world.trap;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Racing;

public final class RaceQuit {
    static final class StopAfterRace extends Error {}
    static final class LeavingPc extends L1PcInstance {
        boolean faultInjected;
        @Override public short getMapId() { return 5143; }
        @Override public void sendShape(int poly) {
            faultInjected = true;
            throw new IllegalStateException("Injected shape-send failure");
        }
        @Override public int getTradeID() { throw new StopAfterRace(); }
    }

    public static void main(String[] args) throws Exception {
        var race = L1Racing.getInstance();
        LeavingPc pc = new LeavingPc();
        pc.setId(51);
        pc.setName("Leaver");
        pc.setNoPlayerCK(true);
        race.add(race.일반,pc);
        RaceRetention.trap(59).Activate(pc,null);
        RaceRetention.check(race.getMembersCount()==2, "race registration");
        try {
            pc.quitGame();
            throw new AssertionError("did not reach trade stage");
        } catch (StopAfterRace done) {
            System.out.printf("race quit %s injected=%s entries=%d%n", args[0],
                    pc.faultInjected, race.getMembersCount());
        }
        RaceRetention.check(pc.faultInjected, "expected a shape-send failure");
        RaceRetention.check(race.getMembersCount()==(args[0].equals("after")?0:2), "cleanup");
    }
}
