import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.inventory.*;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.templates.CEtcItem;

public final class SummonCheck {
    static void check(boolean good) { if(!good) throw new AssertionError(); }

    static final class Owner extends User {
        final Set<Integer> full = new HashSet<>();
        final Set<Integer> incompatible = new HashSet<>();
        final CUserInventory bag = new CUserInventory(this) {
            @Override public int CheckAddable(CItem item,int amount) {
                return full.contains(item.getId()) ? SIZE_OVER : OK;
            }
            @Override public int CheckAddableTransfer(CItem item,int amount) {
                return incompatible.contains(item.getId()) ? SIZE_OVER : CheckAddable(item,amount);
            }
        };
        @Override public CUserInventory getInventory() { return bag; }
    }
    static final class Token extends CItem {
        int notices;
        boolean throwNotice;
        Token(int id) { setId(id); setCount(id+1); }
        @Override public String getLogName() {
            notices++;
            if (throwNotice) throw new IllegalStateException("injected notice error");
            return "Test"+getId();
        }
    }
    // A controllable transfer boundary, no real database writes. Each full stack
    // is either accepted exactly once, refused, or deliberately left in place.
    static final class Source extends CInventory {
        final Owner owner;
        final List<CItem> remaining=new ArrayList<>();
        final List<String> accepted=new ArrayList<>();
        final List<Integer> discarded=new ArrayList<>();
        int refuse, noProgress;
        Source(Owner owner,Token... rows) { this.owner=owner; remaining.addAll(Arrays.asList(rows)); }
        @Override public List<CItem> getItems(){ return List.copyOf(remaining); }
        @Override public CItem GetByServerID(int id) {
            for(var item:remaining) if (item.getId()==id) return item;
            return null;
        }
        @Override public CItem tradeItem(CItem item,int count,CInventory dest) {
            check(remaining.contains(item) && count==item.getCount() && count==item.getId()+1);
            check(dest==owner.bag || dest instanceof CGroundInventory);
            if (item.getId()==refuse) return null;
            if (item.getId()==noProgress) return item;
            check(remaining.remove(item));
            accepted.add((dest==owner.bag?"owner":"ground")+item.getId());
            return item;
        }
        @Override public void clearItems(){
            for(var item:remaining) discarded.add(item.getId());
            remaining.clear();
        }
    }
    static final class Summon extends CSummon {
        Summon(Owner owner) { super(template(),owner); }
        @Override protected synchronized void startAI() {}
    }
    static CNPCClassConst template() {
        var t=new CNPCClassConst();
        t.set_name("Servant");t.set_nameid("Servant");t.set_npcId(41000);
        t.setImpl("CSummon");t.set_hp(100);t.set_level(10);
        return t;
    }
    static void state(Summon s,Owner owner,boolean active) {
        check(s.isDestroyed()!=active && (s.getMaster()==owner)==active);
        check((owner.getPetList().get(s.getId())==s)==active);
        check((CWorld.getInstance().findObject(s.getId())==s)==active);
    }
    static void observe(String name,Summon s,Source source) {
        System.out.println("OBSERVATION "+name+" destroyed="+s.isDestroyed()+" transfer="+source.accepted+
            " retained="+source.remaining.size()+" discarded="+source.discarded);
    }
    static void exercise() throws Exception {
        boolean old;
        try { CSummon.class.getDeclaredMethod("returnSummonItems"); old=false; }
        catch(NoSuchMethodException missing) { old=true; }
        check(old==Boolean.getBoolean("rkern.baseline"));
        Owner o=new Owner(); o.setName("OwnerTest"); o.setId(800008); o.setMap((short)0); o.setX(32768);o.setY(32768);
        for(int n=0;n<3;n++) {
            Summon s=new Summon(o);
            state(s,o,true);
            var item=new Token(1);
            var source=new Source(o,item);
            if(n==1) o.full.add(1);
            if(n!=2) s.setInventory(source);
            s.returnToNature();s.returnToNature();
            state(s,o,false);
            check(n==2 || (source.accepted.equals(List.of(n==0?"owner1":"ground1")) && source.discarded.isEmpty()));
            check(item.notices==(n==0?1:0));
            o.full.clear();
        }
        // Actual CInventory transfer refused by another thread's equipment lock.
        var live=new CInventory();
        var real=new Token(178001);
        var template=new CEtcItem();
        template.setItemId(40074);
        template.setName("Return");
        real.setItem(template);
        real.setCount(3);
        check(live.getItems().add(real));
        var blocked=new Summon(o);
        blocked.setInventory(live);
        check(o.bag.tryBeginEquipmentChange());
        try(var executor=Executors.newSingleThreadExecutor()) {
            executor.submit(blocked::returnToNature).get(10,TimeUnit.SECONDS);
        } finally { o.bag.endEquipmentChange(); }
        boolean held=live.GetByServerID(real.getId())==real;
        System.out.printf("OBSERVATION equipment-gate destroyed=%s retained=%s notices=%d%n",
                blocked.isDestroyed(),held,real.notices);
        check(held==!old && real.getCount()==3 && real.notices==(old?1:0));
        state(blocked,o,!old);
        if(!old) {
            check(live.getItems().remove(real)); // explicit test cleanup
            blocked.returnToNature();
            state(blocked,o,false);
        }
        Summon split=new Summon(o);
        var separate=new Source(o,new Token(8));
        o.incompatible.add(8);
        split.setInventory(separate);split.returnToNature();
        state(split,o,false);
        check(separate.accepted.equals(List.of(old?"owner8":"ground8")));
        observe("transfer-incompatible",split,separate);
        o.incompatible.clear();
        Summon mixed=new Summon(o);
        var first=new Token(1);var second=new Token(2);
        var source=new Source(o,first,second);
        o.full.add(1); mixed.setInventory(source); mixed.returnToNature();
        state(mixed,o,false);
        observe("full-then-allowed",mixed,source);
        check(source.accepted.equals(List.of("ground1",old?"ground2":"owner2")));
        check(first.notices==0 && second.notices==1);
        o.full.clear();
        for(int n=0;n<3;n++) {
            Summon s=new Summon(o);
            var a=new Token(1);var b=new Token(2);
            var src=new Source(o,a,b);
            if(n==1)o.full.add(2);
            if(n==2)src.noProgress=2; else src.refuse=2;
            s.setInventory(src);s.returnToNature();
            observe(new String[]{"owner-refusal","ground-refusal","no-progress"}[n],s,src);
            state(s,o,!old);
            check(src.accepted.equals(List.of("owner1")) && a.notices==1);
            if(old) check(src.discarded.equals(List.of(2)));
            else {
                check(src.discarded.isEmpty() && src.GetByServerID(2)==b && b.notices==0);
                src.refuse=src.noProgress=0;
                s.returnToNature();s.returnToNature();
                state(s,o,false);
                check(src.discarded.isEmpty() && src.accepted.equals(List.of("owner1",n==1?"ground2":"owner2")));
                check(a.notices==1 && b.notices==(n==1?0:1));
            }
            o.full.clear();
        }
        var notices=new Summon(o);
        var noisy=new Token(6); noisy.throwNotice=true;
        var quiet=new Token(7);
        var notifications=new Source(o,noisy,quiet);
        notices.setInventory(notifications);
        try { notices.returnToNature(); check(!old); }
        catch(IllegalStateException expected){ check(old && expected.getMessage().equals("injected notice error")); }
        observe("notice-failure",notices,notifications);
        state(notices,o,old);
        if (old) notices.returnToNature();
        state(notices,o,false);
        check(notifications.accepted.equals(List.of("owner6","owner7")) && notifications.discarded.isEmpty());
        check(o.getPetList().isEmpty());
        System.out.println("PASS ordinary return, full inventory, empty source, mixed admission, refusal, transfer progress and removal");
    }
    public static void main(String[] args) {
        try { exercise(); } catch(Throwable t) { t.printStackTrace();System.exit(1); }
        System.exit(0);
    }
}
