import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.task.COwnedWork;
import l1j.server.server.templates.CNPCClassConst;

public final class PetTrainingCheck {
    static final boolean fixed=Boolean.getBoolean("rkern.repaired");
    static void check(boolean ok) { if(!ok)throw new AssertionError(); }
    static final class Source extends CInventory {
        final CItem token;
        final CInventory bag;
        int attempts;
        Source(CItem item,CInventory target) {
            token=item; bag=target; _items.Push(item);
        }
        @Override public CItem tradeItem(CItem item,int count,CInventory dest) {
            check(item==token && count==token.getCount() && dest==bag);
            if(++attempts==1)throw new IllegalStateException("injected training settlement interruption");
            check(attempts==2 && _items.Pop(item));
            return item;
        }
    }
    static void run() throws Exception {
        PetRetirementCheck.initGuards();
        var trial=new PetLootCheck.Trial(32750,true,19);
        CPet pet=trial.pet;
        var template=new CNPCClassConst();
        template.set_hp(100); template.set_level(3);
        template.set_name("Probe"); template.set_nameid("$100"); template.setImpl("CNPC");
        var copy=CNPC.class.getDeclaredMethod("CopyFrom",CNPCClassConst.class);
        copy.setAccessible(true);
        copy.invoke(pet,template);
        pet.setId(570059); pet.set_control_object_id(580059);
        trial.owner.set_companion(pet);
        var item=trial.source.GetByServerID(19);
        trial.source.Pop(item);
        var source=new Source(item,trial.owner.bag);
        pet.setInventory(source);
        var world=CWorld.getInstance();
        world.storeAndEnterWorld(pet);
        long sid=world.smartIdOf(pet);
        var f=CWorldWork.class.getDeclaredField("WORK");
        f.setAccessible(true);
        var work=(COwnedWork)f.get(null);
        var finish=CPet.class.getDeclaredMethod("retireAfterTraining",boolean.class);
        finish.setAccessible(true);
        int held=0;
        boolean rejected=false;
        try {
            while(work.reserveTimer()) held++;
            check(held>0 && work.pendingTimers()==held+1);
            synchronized(pet) {
                // Only run the cleanup stage. No training transaction or save.
                try { finish.invoke(pet,false); }
                catch(InvocationTargetException failure) {
                    if(!(failure.getCause() instanceof RejectedExecutionException)) throw failure;
                    rejected=true;
                }
                check(rejected!=fixed && source.attempts==1 && source.GetByServerID(19)==item);
                check(world.findObjectBySmartId(sid)==pet);
            }
        } finally {
            while(held>0) { work.releaseTimer(); held--; }
        }
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(fixed?12:4);
        while(!pet.isDestroyed() && System.nanoTime()<end) Thread.sleep(20);
        synchronized(pet) {
            check(pet.isDestroyed()==fixed && (world.findObjectBySmartId(sid)==pet)!=fixed);
            check(source.attempts==(fixed?2:1) && source.getItems().isEmpty()==fixed);
            check((trial.owner.get_companion()==pet)!=fixed);
            System.out.println("OBSERVATION trainingTimerRejected="+rejected+" delivered="+(source.attempts-1)
                    +" retained="+source.getItems().size());
        }
        System.out.println("PASS training cleanup, failed transfer and exhausted timer permits");
    }
    public static void main(String[] args) {
        try { CGameTime.start(); try {run();} finally {CGameTime.stop();} }
        catch(Throwable e){e.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
