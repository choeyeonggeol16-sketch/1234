import java.lang.reflect.*;
import java.util.Queue;
import java.util.logging.*;
import java.util.concurrent.TimeUnit;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.npc.ai.*;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.templates.CNPCClassConst;

public final class InboxLifetimeCheck {
    static final CNPCServer server = CNPCServer.getInstance();
    static final boolean updated = Boolean.getBoolean("rkern.lifetime2");
    static final int SKILL = CSkillId.STATUS_HASTE;

    static CNPC npc(int id) {
        var template = new CNPCClassConst();
        template.set_npcId(45601); template.set_hp(50); template.set_level(10);
        template.set_name("Inbox"); template.set_nameid("Inbox"); template.setImpl("CNPC");
        var n = new CNPC(template);
        n.setId(id); n.setMap((short)0); n.setX(32768); n.setY(32768);
        return n;
    }
    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    static Object get(Object obj, String name) throws Exception {
        Field f=obj.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj);
    }
    static Object[] shards() throws Exception {return (Object[])get(server,"_shards");}
    static int count(String name) throws Exception {return ((Queue<?>)get(server,name)).size();}
    static int pending() throws Exception {
        int sum=0;
        for (Object shard:shards()) sum+=((Queue<?>)get(shard,"_corpse")).size();
        return sum;
    }
    // Run one real owner pass without racing an asynchronous worker.
    static boolean drain() throws Exception {
        boolean failed=false;
        for (Object shard:shards()) {
            var m=shard.getClass().getDeclaredMethod("drainCommands");
            m.setAccessible(true);
            try { m.invoke(shard); }
            catch (InvocationTargetException e) {
                if (!(e.getCause() instanceof Injected)) throw e;
                failed=true;
            }
        }
        return failed;
    }
    static final class Injected extends RuntimeException {}
    static final class Tick implements CIOThreadCallback.RetainedWheelTask {
        int retained, released, calls;
        boolean failRelease, failRun, failRetain;
        Tick(boolean failRelease) {this.failRelease=failRelease;}
        @Override public boolean isCancelled() {return false;}
        @Override public void run() {calls++; if (failRun) throw new Injected();}
        @Override public void retainWheelReference() {if (failRetain) throw new Injected(); retained++;}
        @Override public void releaseWheelReference() {released++; if (failRelease) throw new Injected();}
    }
    static void death() throws Exception {
        CNPC n=npc(61000), attacker=npc(61001);
        int epoch=n.npcEventEpoch();
        CNPCEvent stale=NpcEventFactory.CreateHateEvent(n,attacker,40);
        for(int i=1;i<=5000;i++) server.HandleEvent(n,NpcEventFactory.CreateHateEvent(n,attacker,i));
        n.setDead(true);
        CNPCEvent first=n.TakeDeathEvents(), it=first;
        for(int i=1;i<=5000;i++) {
            check(it!=null && it.value==i && it.epoch==epoch && it.cha==attacker,"death FIFO");
            it=it.next;
        }
        check(it==null && n.TakeNpcEvents()==null,"no duplicate");
        CNPCEvent.ReleaseChain(first);
        check(first.cha==null && first.next==null && first.epoch==0,"event references");
        n.setDead(false);
        check(n.npcEventEpoch()!=epoch,"reopen");
        server.HandleEvent(n,stale);
        check(stale.epoch==0 && stale.cha==null && !n.hasPendingHate(),"stale producer");
        server.HandleEvent(n,NpcEventFactory.CreateSeeCreatureEvent(n,attacker));
        var fresh=n.TakeNpcEvents();
        check(fresh!=null && fresh.next==null && fresh.epoch==n.npcEventEpoch(),"reopened");
        CNPCEvent.Release(fresh);
        drain();
        System.out.println("PASS death FIFO 5000, epoch rejection and new-life delivery");
    }
    static void skill() throws Exception {
        var n=npc(62000);
        check(n.trySetSkillEffect(SKILL,0),"skill admitted");
        n.setDead(true);
        n.setDead(false);
        drain();
        System.out.println("OBSERVATION prior-life effect applied="+n.hasSkillEffect(SKILL));
        check(n.hasSkillEffect(SKILL)==!updated,"stale effect on re-open");
        n.skillEffectClearFromOwner();
        check(n.trySetSkillEffect(SKILL,0),"fresh skill");
        drain();
        check(n.hasSkillEffect(SKILL),"new life effect");
        check(n.tryClearSkillEffect(),"clear admitted");
        n.setDead(true);
        n.setDead(false);
        drain();
        check(!n.hasSkillEffect(SKILL),"cleanup survives life transition");
        System.out.println("PASS queued grant diagnostics, fresh effect and teardown across revival");
    }
    static void pressure() throws Exception {
        final int base=count("_corpseFree"), reserve=count("_skillReserveFree");
        check(base==4096 && reserve==512,"initial pool");
        CNPC n=npc(61004);
        Tick tick=new Tick(false);
        for(int i=0;i<base;i++)check(server.postNpcWheelTask(n,tick),"common lease");
        check(!server.postNpcWheelTask(n,tick) && count("_skillReserveFree")==reserve,"isolated reserve");
        for(int i=0;i<reserve;i++)check(n.tryClearSkillEffect(),"reserve admission");
        check(!n.tryClearSkillEffect() && pending()==base+reserve,"reserve limit");
        for(int pass=0;pending()!=0 && pass<100;pass++)check(!drain(),"saturation drain");
        check(pending()==0 && tick.calls==base && tick.retained==base && tick.released==base,"saturation calls");
        check(count("_corpseFree")==base && count("_skillReserveFree")==reserve,"saturation returns");
        System.out.println("PASS common 4096 and reserve 512 saturation, refusal and complete return");
    }
    static void cleanup() throws Exception {
        final int capacity=count("_corpseFree");
        final int reserve=count("_skillReserveFree");
        CNPC n=npc(63000);
        Tick refused=new Tick(false);
        refused.failRetain=true;
        try {server.postNpcWheelTask(n,refused); throw new AssertionError("missing retain fault");}
        catch(Injected expected) {}
        check(count("_corpseFree")==capacity && pending()==0,"retain rejection returned");
        Tick a=new Tick(true), b=new Tick(false), c=new Tick(false);
        c.failRun=true;
        for(Tick t:new Tick[]{a,b,c})check(server.postNpcWheelTask(n,t),"admission");
        boolean failed=drain();
        int deferred=pending();
        drain();
        final int missing=capacity-count("_corpseFree");
        check(a.calls==1 && b.calls==1 && c.calls==1 && a.released==1 && b.released==1 && c.released==1,"exact delivery");
        System.out.println("OBSERVATION owner release escaped="+failed+" deferred="+deferred+" lostLeases="+missing);
        check(failed==!updated && deferred==(updated?0:2) && missing==(updated?0:1),"steady-state leases");
        System.out.println("PASS admission failure, owner callback failure, FIFO follow-up and exact-once release");
        var destroyed=npc(63004);
        destroyed.skillEffectSetFromOwner(SKILL,0);
        check(destroyed.hasSkillEffect(SKILL),"destroy effect setup");
        destroyed.deleteMe();
        check(destroyed.isDestroyed(),"NPC retired");
        Tick x=new Tick(true), y=new Tick(false), z=new Tick(false);
        check(server.postNpcWheelTask(n,x) && server.postNpcWheelTask(n,y) && server.postNpcWheelTask(npc(63001),z),"stop queue");
        boolean aborted=false;
        try { server.shutdown(); } catch(Injected e) { aborted=true; }
        int lost=capacity-count("_corpseFree");
        System.out.println("OBSERVATION stop aborted="+aborted+" pending="+pending()+" lostLeases="+lost+" destroyedEffect="+destroyed.hasSkillEffect(SKILL));
        check(destroyed.hasSkillEffect(SKILL)==!updated,"retired effect ownership");
        check(x.calls==0 && y.calls==0 && z.calls==0 && x.released==1 && y.released==(updated?1:0) && z.released==(updated?1:0),"discard release");
        check(aborted==!updated && pending()==(updated?0:2) && lost==(updated?0:4),"shutdown leases");
        check(count("_skillReserveFree")==reserve,"reserved pool");
        check(server.awaitTermination(1,TimeUnit.SECONDS),"shutdown completion");
        var closed=NpcEventFactory.CreateHateEvent(n,destroyed,30);
        server.HandleEvent(n,closed);
        check(closed.cha==null && closed.epoch==0 && !n.hasPendingHate(),"stopped server rejection");
        System.out.println("PASS shutdown diagnostics, no task execution on discard, reserve pool and stopped admission");
    }
    public static void main(String[] args) {
        try {
            Logger.getLogger(CNPCServer.class.getName()).setLevel(Level.OFF);
            death(); skill(); pressure(); cleanup();
        } catch(Throwable e) {e.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
