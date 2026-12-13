import java.util.concurrent.TimeUnit;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.task.COwnedWork;

public final class PetDeadlineLiveCheck {
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static void run() throws Exception {
        var world=CWorld.getInstance();
        CPet pet=PetDeathClockCheck.register();
        long sid=world.smartIdOf(pet);
        var work=(COwnedWork)PetDeathClockCheck.field(CWorldWork.class,"WORK").get(null);
        var death=CPet.class.getDeclaredMethod("onDeath",CCreature.class);
        death.setAccessible(true);
        int held=0;
        long start;
        try {
            while(work.reserveTimer()) held++;
            check(held>0 && work.pendingTimers()==held+1);
            start=System.nanoTime();
            death.invoke(pet,new Object[]{null});
            check(pet.isDead() && !pet.isDestroyed());
            // Isolate the actual deadline, removal and release from the persistence step.
            synchronized(pet) {
                PetRetirementCheck.field("retiring").setBoolean(pet,true);
                PetRetirementCheck.field("retirementSaved").setBoolean(pet,true);
                PetRetirementCheck.field("retirementCleanupPending").setBoolean(pet,true);
            }
            Thread.sleep(10_000);
            check(world.findObjectBySmartId(sid)==pet && !CPetDB.beginSummon(580051));
        } finally {
            while(held>0) { work.releaseTimer(); held--; }
        }
        long until=start+TimeUnit.SECONDS.toNanos(80);
        while(world.findObjectBySmartId(sid)==pet && System.nanoTime()<until) Thread.sleep(20);
        long elapsed=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);
        System.out.println("OBSERVATION elapsedMs="+elapsed+" unavailableMs=10000");
        synchronized(pet) {
            check(elapsed>=59_950 && elapsed<70_000);
            check(world.findObjectBySmartId(sid)==null && pet.isDestroyed());
            check(CPetDB.beginSummon(580051));
            CPetDB.cancelSummon(580051,false);
        }
        System.out.println("PASS real 60-second deadline, no manual callbacks, world and collar released");
    }
    public static void main(String[] args) {
        try { CGameTime.start(); try { run(); } finally { CGameTime.stop(); } }
        catch (Throwable failure) {failure.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
