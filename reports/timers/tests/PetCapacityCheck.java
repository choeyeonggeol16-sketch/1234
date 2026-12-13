import java.util.List;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.task.COwnedWork;
import l1j.server.server.templates.CNPCClassConst;

/** Isolated JVM. Hold every timer permit, with the worker pool still open.
 * Use the actual pet registry and retirement path. Database save is already complete. */
public final class PetCapacityCheck {
    static final boolean REPAIRED = Boolean.getBoolean("rkern.repaired");
    static final int COLLAR=580041;
    static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
    static boolean flag(CPet p,String name) throws Exception {
        return PetRetirementCheck.field(name).getBoolean(p);
    }
    static void run() throws Exception {
        PetRetirementCheck.initGuards();
        var trial=new PetLootCheck.Trial(32759,false,41,42,43);
        CPet pet=trial.pet;
        var template=new CNPCClassConst();
        template.set_hp(100); template.set_level(3);
        template.set_name("펫"); template.set_nameid("$100"); template.setImpl("CNPC");
        var init=CNPC.class.getDeclaredMethod("CopyFrom",CNPCClassConst.class);
        init.setAccessible(true);
        init.invoke(pet,template);
        pet.setId(570041); pet.set_control_object_id(COLLAR);
        check(CPetDB.beginSummon(COLLAR),"collar admission");
        CPetDB.confirmBound(COLLAR); CPetDB.activate(pet);
        trial.owner.set_companion(pet);
        CWorld world=CWorld.getInstance();
        world.storeAndEnterWorld(pet);
        long identity=world.smartIdOf(pet);
        check(identity!=0L && world.findObjectBySmartId(identity)==pet,"initial registration");
        PetRetirementCheck.field("retiring").setBoolean(pet,true);
        PetRetirementCheck.field("retirementSaved").setBoolean(pet,true);
        var finish=CPet.class.getDeclaredMethod("finishRetirement");
        finish.setAccessible(true);
        var service=CWorldWork.class.getDeclaredField("WORK");
        service.setAccessible(true);
        var work=(COwnedWork)service.get(null);
        check(!work.isClosed() && work.pendingTimers()==1,"expected an isolated timer service");
        int held=0, attempts;
        boolean queued;
        int step;
        try {
            while (work.reserveTimer()) held++;
            check(held>0 && !work.isClosed(),"capacity must be exhausted without shutdown");
            check(CWorldWork.schedule(()->{},1)==null,"timer admitted while full");
            synchronized(pet) {
                trial.source.refused=42;
                finish.invoke(pet);
                for (int i=0;i<6;i++) pet.deleteMe();
                queued=flag(pet,"lootRetryQueued");
                step=PetRetirementCheck.field("lootRetryStep").getByte(pet);
                check(queued==REPAIRED,"unexpected retry state");
                check(REPAIRED ? step==1 : step>1,"duplicate retirement requests changed retry step");
                trial.remaining(42,43);
                check(trial.source.ownerItems.equals(List.of(41)),"first stack settlement");
                attempts=trial.source.ownerAttempts;
            }
            // Do not hold the pet monitor. A premature retry could actually run.
            Thread.sleep(2250);
            synchronized(pet) {
                check(flag(pet,"retirementCleanupPending") && !pet.isDestroyed(),"premature deletion");
                check(world.findObjectBySmartId(identity)==pet && !CPetDB.beginSummon(COLLAR),"early guard release");
                check(trial.source.ownerAttempts==attempts,"retried a transfer while timer permits were unavailable");
                trial.remaining(42,43);
                trial.source.refused=-1;
                // From here on there are no deletion requests or manual callbacks.
                while (held>0) { work.releaseTimer(); held--; }
            }
        } finally {
            while (held>0) { work.releaseTimer(); held--; }
        }
        long deadline=System.nanoTime()+12_000_000_000L;
        while (world.findObjectBySmartId(identity)==pet && System.nanoTime()<deadline)
            Thread.sleep(20);
        synchronized(pet) {
            boolean detached=world.findObjectBySmartId(identity)==null && pet.isDestroyed();
            check(detached==REPAIRED,"automatic retirement after capacity restored");
            check(CPetDB.beginSummon(COLLAR)==REPAIRED,"collar release");
            if (REPAIRED) CPetDB.cancelSummon(COLLAR,false);
            check(!flag(pet,"lootRetryQueued"),"retry still queued");
            check(flag(pet,"retirementCleanupPending")!=REPAIRED,"pending flag");
            check((trial.owner.get_companion()==null)==REPAIRED,"owner link");
            check(trial.source.ownerAttempts==attempts+(REPAIRED?2:0),"unexpected extra attempts");
            check(trial.source.ownerItems.equals(REPAIRED?List.of(41,42,43):List.of(41)),"delivery order");
            check(trial.source.delivered.size()==trial.source.ownerItems.size(),"duplicate credit");
            check(trial.source.groundAttempts==0,"redirected owner loot to ground");
            if (REPAIRED) trial.remaining(); else trial.remaining(42,43);
            System.out.println("OBSERVATION petCapacityRetryQueued="+(queued?1:0));
            System.out.println("OBSERVATION petCapacityRetryStep="+step);
            System.out.println("OBSERVATION petCapacityDelivered="+trial.source.delivered.size());
            System.out.println("OBSERVATION petCapacityStuck="+(detached?0:1));
            System.out.println("PASS timer exhaustion, repeated retirement requests, ordered delivery and collar guard checked");
        }
    }
    public static void main(String[] args) {
        try { CGameTime.start(); try { run(); } finally { CGameTime.stop(); } } catch(Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
