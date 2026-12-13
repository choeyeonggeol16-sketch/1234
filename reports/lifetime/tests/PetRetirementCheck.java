import java.lang.reflect.Field;
import java.util.List;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.templates.CNPCClassConst;

public final class PetRetirementCheck {
    static void check(boolean ok) { if(!ok)throw new AssertionError(); }
    static Field field(String name) throws Exception {
        Field f=CPet.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static void run(boolean full,boolean shutdown) throws Exception {
        String prefix=shutdown?"shutdown":full?"ground":"owner";
        var trial=new PetLootCheck.Trial(full ? 32756 : 32757,false,11,12);
        CPet pet=trial.pet;
        var template=new CNPCClassConst();
        template.set_hp(100); template.set_level(3);
        template.set_name("펫"); template.set_nameid("$100");
        template.setImpl("CNPC");
        var init=CNPC.class.getDeclaredMethod("CopyFrom", CNPCClassConst.class);
        init.setAccessible(true);
        init.invoke(pet,template);
        pet.setId(shutdown?570003:full?570001:570002);
        pet.set_control_object_id(shutdown?580003:full?580001:580002);
        field("retiring").setBoolean(pet,true);
        field("retirementSaved").setBoolean(pet,true);
        CWorld world=CWorld.getInstance();
        world.storeAndEnterWorld(pet);
        long smart=world.smartIdOf(pet);
        check(smart!=0 && world.findObjectBySmartId(smart)==pet);
        if(full) {
            trial.owner.bag.status=CInventory.SIZE_OVER;
            trial.source.groundRefused=true;
        } else trial.source.refused=11;
        var finish=CPet.class.getDeclaredMethod("finishRetirement");
        finish.setAccessible(true);
        if (shutdown) l1j.server.server.model.world.CWorldWork.stopAccepting();
        boolean queued=false, held, lost;
        synchronized(pet) {
            finish.invoke(pet);
            boolean pending=field("retirementCleanupPending").getBoolean(pet);
            held=pending && !pet.isDestroyed() && world.findObjectBySmartId(smart)==pet;
            lost=trial.source.getItems().isEmpty() && trial.source.delivered.size()<2;
            if (held) {
                trial.remaining(11,12);
                queued=field("lootRetryQueued").getBoolean(pet);
                check(queued!=shutdown && field("lootRetryStep").getByte(pet)==1);
                if (!shutdown) {
                    pet.deleteMe();
                    check(field("lootRetryQueued").getBoolean(pet) && field("lootRetryStep").getByte(pet)==1);
                }
                trial.remaining(11,12);
                trial.source.refused=-1;
                trial.source.groundRefused=false;
                if(shutdown) pet.deleteMe();
            }
        }
        boolean old=Boolean.getBoolean("rkern.baseline");
        check(lost==old && held!=old && queued==(!old && !shutdown));
        System.out.printf("OBSERVATION %sUnsafeClear=%d%n",prefix,lost?1:0);
        System.out.printf("OBSERVATION %sRetryQueued=%d%n",prefix,queued?1:0);
        long deadline=System.nanoTime()+8_000_000_000L;
        while (world.findObjectBySmartId(smart)==pet && System.nanoTime()<deadline) Thread.sleep(10);
        synchronized(pet) {
            check(pet.isDestroyed() && world.findObjectBySmartId(smart)==null);
            if(held) {
                check(!field("retirementCleanupPending").getBoolean(pet));
                check(!field("lootRetryQueued").getBoolean(pet));
                check((full ? trial.source.groundItems : trial.source.ownerItems).equals(List.of(11,12)));
                check(trial.source.delivered.size()==2);
            }
            check(trial.source.delivered.size()==(old?(full?0:1):2));
            System.out.printf("OBSERVATION %sDelivered=%d%n",prefix,trial.source.delivered.size());
        }
        System.out.println("PASS "+prefix+" retirement finished, old world identity released");
    }
    // Bootstrap an empty per-pet transfer guard without opening a database.
    static void initGuards() throws Exception {
        var stripes=l1j.server.server.model.character.companion.instance.CPetDB.class.getDeclaredField("stripes");
        stripes.setAccessible(true);
        var stripe=stripes.getType().getComponentType();
        var ctor=stripe.getDeclaredConstructor();
        ctor.setAccessible(true);
        var table=(Object[])java.lang.reflect.Array.newInstance(stripe,32);
        for (int i=0;i<table.length;i++) table[i]=ctor.newInstance();
        stripes.set(null,table);
    }
    public static void main(String[] args) {
        try { initGuards(); run(false,false); run(true,false); run(false,true); } catch(Throwable e){e.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
