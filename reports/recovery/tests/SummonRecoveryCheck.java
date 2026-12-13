import java.lang.reflect.*;
import java.util.*;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.inventory.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.CSkillEffectActivation;

public final class SummonRecoveryCheck {
    static final boolean fixed=Boolean.getBoolean("rkern.recovery");
    static final CWorld world=CWorld.getInstance();
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static SummonCheck.Owner owner(int id) {
        var o=new SummonCheck.Owner();
        o.setId(id); o.setName("Tester"+id);
        o.setMap((short)0); o.setX(32768); o.setY(32768);
        o.setGm(true); o.setElfAttr(1);
        return o;
    }
    static final class NextStage extends RuntimeException {}
    static final class Cast extends CSkillUse {
        @Override public int hdSkillId() { throw new NextStage(); }
    }
    // Stop just before elemental selection. No NPC database is needed.
    static boolean cast(User owner) throws Exception {
        var skill=CSkillEffectActivation.class.getDeclaredMethod("onElementalSummon",
                CSkillUse.class,CCreature.class,int.class,Iterator.class);
        skill.setAccessible(true);
        try { skill.invoke(null,new Cast(),owner,0,null); return false; }
        catch(InvocationTargetException e) {
            if(e.getCause() instanceof NextStage) return true;
            throw e;
        }
    }
    static void logout(User owner) throws Exception {
        var release=User.class.getDeclaredMethod("releaseOwnedActors");
        release.setAccessible(true);
        release.invoke(owner);
    }
    static void replace() throws Exception {
        var pc=owner(830001);
        var s=new SummonCheck.Summon(pc);
        var a=new SummonCheck.Token(1);
        var b=new SummonCheck.Token(2);
        var source=new SummonCheck.Source(pc,a,b);
        source.refuse=2;
        s.setInventory(source);
        s.returnToNature();
        SummonCheck.state(s,pc,true);
        check(source.accepted.equals(List.of("owner1")) && a.notices==1 && b.notices==0);
        boolean next=cast(pc);
        System.out.println("OBSERVATION rejectedReplacementContinued="+next+" discarded="+source.discarded);
        check(next!=fixed && source.discarded.size()==(fixed?0:1));
        SummonCheck.state(s,pc,fixed);
        if(fixed) {
            check(source.GetByServerID(2)==b && !cast(pc));
            source.refuse=0;
            check(cast(pc));
            check(source.accepted.equals(List.of("owner1","owner2")) && b.notices==1);
            check(source.discarded.isEmpty());
        }
        SummonCheck.state(s,pc,false);
        check(a.notices==1 && pc.getPetList().isEmpty());
        var empty=new SummonCheck.Summon(pc);
        check(cast(pc));
        SummonCheck.state(empty,pc,false);
        System.out.println("PASS elemental replacement, blocked and empty cases");
    }
    static void logoutPending() throws Exception {
        var pc=owner(830002);
        var s=new SummonCheck.Summon(pc);
        var b=new SummonCheck.Token(7);
        var source=new SummonCheck.Source(pc,b);
        source.refuse=7;
        s.setInventory(source);
        synchronized(s) {
            logout(pc);
            check(s.isDead() && s.isDeathProcessing() && !s.isDestroyed());
            check(source.GetByServerID(7)==b && world.findObject(s.getId())==s);
            System.out.println("OBSERVATION deadRetainsOwner="+(s.getMaster()==pc)+" ownerList="+pc.getPetList().size());
            check((s.getMaster()==pc)!=fixed && pc.getPetList().size()==(fixed?0:1));
            s.deleteMe();
            check(!s.isDestroyed() && source.GetByServerID(7)==b);
            source.refuse=0;
        }
        long end=System.nanoTime()+8_000_000_000L;
        while(!s.isDestroyed() && System.nanoTime()<end) Thread.sleep(10);
        synchronized(s) {
            check(s.isDestroyed() && world.findObject(s.getId())==null && pc.getPetList().isEmpty());
            check(source.accepted.equals(List.of("ground7")) && source.discarded.isEmpty());
        }
        System.out.println("PASS real timer settles a pending logout exactly once");
    }
    static final class WarOwner extends User {
        final CUserInventory bag=new CUserInventory(this) {
            @Override public int CheckAddableTransfer(CItem item,int count) { return OK; }
        };
        @Override public boolean isInWarArea() { return true; }
        @Override public CUserInventory getInventory() { return bag==null ? super.getInventory() : bag; }
    }
    static void war() {
        var pc=new WarOwner();
        pc.setId(830005); pc.setName("WarTester");
        pc.setMap((short)0); pc.setX(32768); pc.setY(32768);
        var summon=new CSummon(SummonCheck.template(),pc) {
            @Override protected synchronized void startAI() {}
        };
        var item=new SummonCheck.Token(12);
        class Loot extends CInventory {
            boolean refuse=true;
            int discarded,accepted;
            Loot() { _items.Push(item); }
            @Override public CItem tradeItem(CItem input,int count,CInventory target) {
                check(input==item && target==pc.bag && count==13);
                if(refuse) return null;
                check(_items.Pop(input));
                accepted++;
                return input;
            }
            @Override public void clearItems() {
                discarded+=getItems().size();
                super.clearItems();
            }
        }
        var bag=new Loot();
        summon.setInventory(bag);
        check(summon.checkCondition());
        System.out.println("OBSERVATION warEntryDiscarded="+bag.discarded);
        check(bag.discarded==(fixed?0:1));
        if(fixed) {
            check(!summon.isDestroyed() && summon.getMaster()==pc);
            check(bag.GetByServerID(12)==item && pc.getPetList().get(summon.getId())==summon);
            bag.refuse=false;
            check(summon.checkCondition() && bag.accepted==1 && item.notices==1);
        }
        check(pc.getPetList().isEmpty() && summon.isDestroyed());
        check(world.findObject(summon.getId())==null && summon.getMaster()==null);
        System.out.println("PASS war-area check, item ownership and eventual removal");
    }
    static void stale() throws Exception {
        var old=owner(830003);
        var next=owner(830003);
        var s=new SummonCheck.Summon(old);
        next.addPet(s);
        s.setMaster(next);
        logout(old);
        System.out.println("OBSERVATION staleLogoutDestroyedNewOwnerActor="+s.isDestroyed());
        check(s.isDestroyed()!=fixed);
        if(fixed) {
            SummonCheck.state(s,next,true);
            check(old.getPetList().isEmpty());
        }
        old.getPetList().clear();
        s.deleteMe();
        check(next.getPetList().isEmpty());
        System.out.println("PASS stale owner snapshot, replacement owner and final cleanup");
    }
    static void timeout() throws Exception {
        var pc=owner(830004);
        world.storeObject(pc);
        check(world.getPlayer(pc.getName())==pc);
        var s=new SummonCheck.Summon(pc);
        var a=new SummonCheck.Token(8);
        var b=new SummonCheck.Token(9);
        pc.incompatible.add(8);
        var source=new SummonCheck.Source(pc,a,b);
        s.setInventory(source);
        s.TimerExpired(1,0);
        SummonCheck.state(s,pc,true);
        s.TimerExpired(1,1);
        s.TimerExpired(1,1);
        SummonCheck.state(s,pc,false);
        System.out.println("OBSERVATION expiryDestinations="+source.accepted);
        check(source.accepted.equals(List.of(fixed?"ground8":"owner8","owner9")));
        check(a.notices==(fixed?0:1) && b.notices==1 && source.discarded.isEmpty());
        var pending=new SummonCheck.Summon(pc);
        var held=new SummonCheck.Token(10);
        var delayed=new SummonCheck.Source(pc,held);
        delayed.noProgress=10;
        pending.setInventory(delayed);
        synchronized(pending) {
            pending.TimerExpired(1,1);
            check(!pending.isDestroyed() && delayed.GetByServerID(10)==held);
            System.out.println("OBSERVATION pendingNotices="+held.notices);
            check(held.notices==(fixed?0:1));
            delayed.noProgress=0;
        }
        long end=System.nanoTime()+8_000_000_000L;
        while(!pending.isDestroyed() && System.nanoTime()<end)Thread.sleep(10);
        synchronized(pending) {
            SummonCheck.state(pending,pc,false);
            check(delayed.accepted.equals(List.of("owner10")) && delayed.discarded.isEmpty());
            check(held.notices==(fixed?1:2));
        }
        world.removeObject(pc);
        System.out.println("PASS lifetime expiry, stale timer, per-stack admission and notices");
    }
    public static void main(String[] args) {
        try {
            l1j.server.server.model.npc.ai.CNPCServer.getInstance().start();
            replace(); war(); stale(); timeout(); logoutPending();
        }
        catch(Throwable e){e.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
