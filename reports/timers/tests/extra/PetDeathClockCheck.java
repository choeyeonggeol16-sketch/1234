import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.Deque;
import java.util.concurrent.RejectedExecutionException;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.task.COwnedWork;
import l1j.server.server.templates.CNPCClassConst;

public final class PetDeathClockCheck {
    static final boolean REPAIRED=Boolean.getBoolean("rkern.repaired");
    static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
    static Field field(Class<?> type,String name) throws Exception {
        Field f=type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static CPet register() throws Exception {
        PetRetirementCheck.initGuards();
        var ctor=CPet.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        CPet p=ctor.newInstance();
        var n=new CNPCClassConst();
        n.set_hp(100); n.set_level(3); n.set_name("펫"); n.set_nameid("$100"); n.setImpl("CNPC");
        var init=CNPC.class.getDeclaredMethod("CopyFrom",CNPCClassConst.class);
        init.setAccessible(true);
        init.invoke(p,n);
        p.setId(570051); p.set_control_object_id(580051);
        p.setX(32758); p.setY(32762); p.setMap((short)0); p.setCurrentHp(100);
        check(CPetDB.beginSummon(580051),"collar admission");
        CPetDB.confirmBound(580051); CPetDB.activate(p);
        CWorld.getInstance().storeAndEnterWorld(p);
        return p;
    }
    static void run() throws Exception {
        var world=CWorld.getInstance();
        CPet p=register();
        long sid=world.smartIdOf(p);
        check(sid!=0 && world.findObjectBySmartId(sid)==p,"pet registration");
        var death=CPet.class.getDeclaredMethod("onDeath",CCreature.class);
        death.setAccessible(true);
        var work=(COwnedWork)field(CWorldWork.class,"WORK").get(null);
        int regular=work.pendingTimers();
        check(regular==1 && !work.isClosed(),"expected clock timer only");
        int held=0; Runnable callback=null;
        boolean refused=false;
        try {
            while (work.reserveTimer()) held++;
            check(held>0 && CWorldWork.schedule(()->{},1L)==null,"expected timer rejection");
            long start=System.nanoTime();
            try { death.invoke(p,new Object[]{null}); }
            catch (InvocationTargetException wrapped) {
                if (!(wrapped.getCause() instanceof RejectedExecutionException)) throw wrapped;
                refused=true;
            }
            long end=System.nanoTime();
            check(refused!=REPAIRED,"unexpected death timer exception");
            check(p.isDead() && p.getCurrentHp()==0 && !p.isDestroyed(),"death state");
            death.invoke(p,new Object[]{null});
            if (REPAIRED) {
                Class<?> type=Class.forName(CWorldWork.class.getName()+"$ActorTimer");
                var pending=(Deque<?>)field(type,"PENDING").get(null);
                Object entry;
                synchronized (pending) {
                    check(pending.size()==1,"duplicate death timer");
                    entry=pending.peekFirst();
                }
                long origin=field(type,"deadlineNs").getLong(entry)-60_000_000_000L;
                check(origin>=start && origin<=end,"lost original sixty-second deadline");
                check(field(type,"identity").getLong(entry)==sid,"wrong smart id");
                callback=(Runnable)entry;
                for (Field f:type.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    Object value=f.get(entry);
                    check(value!=p,"timer retained companion");
                    if (value!=null) for (Field capture:value.getClass().getDeclaredFields()) {
                        if (Modifier.isStatic(capture.getModifiers())) continue;
                        capture.setAccessible(true);
                        check(capture.get(value)!=p,"callback retained companion");
                    }
                }
            }
        } finally {
            while (held>0) { work.releaseTimer(); held--; }
        }
        long until=System.nanoTime()+4_000_000_000L;
        while (work.pendingTimers()==regular && System.nanoTime()<until) Thread.sleep(20);
        int restored=work.pendingTimers()-regular;
        check(restored==(REPAIRED?1:0),"timer count after release "+restored);
        check(world.findObjectBySmartId(sid)==p && p.isDead(),"early corpse deletion");
        p.resurrect(50);
        check(!p.isDead() && p.getCurrentHp()>0 && !p.isDestroyed(),"resurrection");
        if (REPAIRED) callback.run();
        check(world.findObjectBySmartId(sid)==p && !p.isDestroyed() && !CPetDB.beginSummon(580051),
                "prior corpse deadline detached resurrected pet");
        System.out.println("OBSERVATION petDeathTimerRejected="+(refused?1:0));
        System.out.println("OBSERVATION petDeathTimerRestored="+restored);
        System.out.println("PASS death deadline admission, repeated death and resurrection guard checked");
    }
    public static void main(String[] args) {
        try { CGameTime.start(); try { run(); } finally { CGameTime.stop(); } }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
