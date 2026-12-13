import java.lang.reflect.InvocationTargetException;
import java.util.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.templates.CEtcItem;

/** Isolated transfer decisions. No character/session, inventory SQL or retirement save. */
public final class PetLootCheck {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static final class Owner extends User {
        final Bag bag = new Bag(this);
        @Override public CUserInventory getInventory() {
            return bag==null ? super.getInventory() : bag;
        }
    }
    static final class Bag extends CUserInventory {
        int status=OK;
        Bag(Owner owner) { super(owner); }
        @Override public int CheckAddableTransfer(CItem item,int count) { return status; }
        @Override public int CheckAddableTransfer(CItem item,int count,boolean message) { return status; }
        @Override public int CheckAddable(CItem item,int count) { return status; }
    }
    static final class Source extends CInventory {
        final List<Integer> ownerItems=new ArrayList<>(), groundItems=new ArrayList<>();
        final Set<Integer> delivered=new HashSet<>();
        final Bag bag;
        final int x;
        int refused=-1;
        boolean groundRefused;
        int groundAttempts,ownerAttempts;
        Source(Bag bag,int x) { this.bag=bag; this.x=x; }
        void add(int id) {
            var t=new CEtcItem();
            t.setItemId(501);
            t.set_stackable(true);
            var item=new CItem(t,id+2);
            item.setId(id);
            _items.Push(item);
        }
        @Override public CItem tradeItem(CItem item,int count,CInventory target) {
            int id=item.getId();
            check(count==id+2 && _items.Have(item));
            if(target==bag) {
                ownerAttempts++;
                if (bag.status!=OK || id==refused) return null;
                ownerItems.add(id);
            } else {
                check(target instanceof CGroundInventory);
                check(target==CWorld.getInstance().getInventory(x,32762,(short)0));
                groundAttempts++;
                if(groundRefused) return null;
                groundItems.add(id);
            }
            check(delivered.add(id) && _items.Pop(item));
            return item;
        }
    }
    static final class Trial {
        final CPet pet;
        final Owner owner=new Owner();
        final Source source;
        Trial(int x,boolean training,int... ids) throws Exception {
            var ctor=CPet.class.getDeclaredConstructor();
            ctor.setAccessible(true);
            pet=ctor.newInstance();
            pet.setX(x);
            pet.setY(32762);
            pet.setMap((short)0);
            source=new Source(owner.bag,x);
            for(int id:ids) source.add(id);
            var master=CPet.class.getDeclaredField("m_master");
            master.setAccessible(true);
            master.set(pet,owner);
            var inv=CNPC.class.getDeclaredField("_inventory");
            inv.setAccessible(true);
            inv.set(pet,source);
            var mode=CPet.class.getDeclaredField("trainingRetirement");
            mode.setAccessible(true);
            mode.setBoolean(pet,training);
        }
        boolean normalReturn() throws Exception {
            var drop=CPet.class.getDeclaredMethod("do_drop_items");
            drop.setAccessible(true);
            try { drop.invoke(pet); return true; }
            catch(InvocationTargetException failure) {
                if(failure.getCause() instanceof IllegalStateException) return false;
                throw failure;
            }
        }
        void remaining(int... ids) {
            check(source.getItems().size()==ids.length);
            for(int i=0;i<ids.length;i++) check(source.getItems().get(i).getId()==ids[i]);
        }
    }
    static void observe(String name,boolean yes) {
        boolean expected=switch(name) {
            case "fullBagToGround","orderedRetry","groundRetryDelivered" -> !Boolean.getBoolean("rkern.baseline");
            case "ordinaryReturnedWithLoot","groundRefusalReturnedWithLoot","partialReturnedWithLoot" -> Boolean.getBoolean("rkern.baseline");
            default -> throw new AssertionError(name);
        };
        check(yes==expected);
        System.out.println("OBSERVATION "+name+"="+(yes?1:0));
    }
    static final class Candidate extends CItem {
        int rightsChecks;
        Candidate() { super(new CEtcItem(), 1); setId(32001); }
        @Override public boolean TryPickContributedItem(l1j.server.server.model.CCreature actor) {
            rightsChecks++;
            return false; // stop at the first pickup step, before any persistent trade
        }
    }
    static void latePickup() throws Exception {
        boolean old=Boolean.getBoolean("rkern.baseline");
        var trial=new Trial(32758,false,17);
        var pet=trial.pet;
        var candidate=new Candidate();
        pet._targetItem=candidate;
        pet.pickupTargetItem(candidate);
        check(candidate.rightsChecks==1);
        var retiring=CPet.class.getDeclaredField("retiring");
        retiring.setAccessible(true);
        retiring.setBoolean(pet,true);
        pet._targetItem=candidate;
        pet.pickupTargetItem(candidate);
        check(candidate.rightsChecks==(old?2:1));
        trial.source.refused=17;
        pet.onGetItem(trial.source.GetByServerID(17));
        var drain=CPet.class.getDeclaredMethod("do_drain_items");
        drain.setAccessible(true);
        drain.invoke(pet);
        trial.remaining(17);
        check(trial.source.ownerAttempts==(old?2:0));
        if(!old)check(pet.noTarget() && pet.checkCondition());
        System.out.printf("OBSERVATION latePickupEntered=%d lateAIPayoutsAttempted=%d%n",
                candidate.rightsChecks-1,trial.source.ownerAttempts);
        System.out.println("PASS active pickup enters normal rights check, pending stack remains intact");
    }
    static void run() throws Exception {
        latePickup();
        var simple=new Trial(32750,false,1,2);
        check(simple.normalReturn() && simple.source.ownerItems.equals(List.of(1,2)));
        simple.remaining();
        check(simple.normalReturn() && simple.source.groundAttempts==0);
        System.out.println("PASS owner receives both stacks in order, empty second pass");

        var denied=new Trial(32751,false,3);
        denied.source.refused=3;
        observe("ordinaryReturnedWithLoot",denied.normalReturn());
        denied.remaining(3);
        check(denied.source.groundAttempts==0);
        denied.source.refused=-1;
        check(denied.normalReturn() && denied.source.ownerItems.equals(List.of(3)));
        denied.remaining();

        var full=new Trial(32752,false,4);
        full.owner.bag.status=CInventory.SIZE_OVER;
        check(full.normalReturn() && full.source.ownerItems.isEmpty());
        boolean sent=full.source.groundItems.equals(List.of(4));
        observe("fullBagToGround",sent);
        if(sent) full.remaining(); else full.remaining(4);

        var blocked=new Trial(32753,false,5);
        blocked.owner.bag.status=CInventory.WEIGHT_OVER;
        blocked.source.groundRefused=true;
        observe("groundRefusalReturnedWithLoot",blocked.normalReturn());
        blocked.remaining(5);
        blocked.source.groundRefused=false;
        check(blocked.normalReturn());
        boolean retried=blocked.source.groundItems.equals(List.of(5));
        observe("groundRetryDelivered",retried);
        if(retried) blocked.remaining(); else blocked.remaining(5);

        var partial=new Trial(32754,false,6,7,8);
        partial.source.refused=7;
        boolean returned=partial.normalReturn();
        check(partial.source.groundAttempts==0);
        observe("partialReturnedWithLoot",returned);
        if(returned) partial.remaining(7); else partial.remaining(7,8);
        partial.source.refused=-1;
        check(partial.normalReturn());
        partial.remaining();
        check(partial.source.delivered.equals(Set.of(6,7,8)));
        observe("orderedRetry",partial.source.ownerItems.equals(List.of(6,7,8)));
        System.out.println("PASS ordinary refusal retains failed row, retries never double credit");

        var training=new Trial(32755,true,9);
        training.source.refused=9;
        training.source.groundRefused=true;
        check(!training.normalReturn());
        training.remaining(9);
        training.source.groundRefused=false;
        check(training.normalReturn() && training.source.groundItems.equals(List.of(9)));
        training.remaining();
        System.out.println("PASS training refusal, failed ground and retry, one delivery");
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable e){e.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
