package l1j.server.server.model;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.Instance.CCrown;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.instance.raid.util.CRaidPoison;
import l1j.server.server.templates.CNPCClassConst;

/** Offline fixture. Drive the real owner command queues, without starting AI, sockets or a DB. */
public final class NpcRetirementCheck {
    private static final int DELAY=600000, X=32768, COPIES=64;
    private static final String[] TYPES={"CEffect","CCrown","CControlTower","CDoor","CRaidPoison"};
    private static CWorld world;
    private static CMap map;
    private static CMonster boss;
    private static boolean after;
    private static Object[] shards;
    private static Method drain;
    private static int serial=830000;

    private static void check(boolean ok,String label) {
        if(!ok) throw new AssertionError(label);
    }
    private static Field field(Class<?> type,String key) throws Exception {
        Field f=type.getDeclaredField(key);
        f.setAccessible(true);
        return f;
    }
    private static void drainOwner() throws Exception {
        for(Object shard:shards) drain.invoke(shard);
    }
    private static int queued(String name) throws Exception {
        int result=0;
        for(var shard:shards) result+=((java.util.Queue<?>)field(shard.getClass(),name).get(shard)).size();
        return result;
    }
    private static int scheduled() { return CNPCServer.GetScheduledCount(); }
    private static CNPCClassConst template(String kind) {
        var t=new CNPCClassConst();
        t.set_npcId(45123); t.set_name(kind); t.set_nameid(kind); t.setImpl(kind);
        t.set_level(10); t.set_hp(250);
        return t;
    }
    private static <T extends CWorldObject> T place(T actor) {
        actor.setId(++serial);
        actor.SetPos(X,X,map);
        return actor;
    }
    private static CNPC create(int kind) {
        var t=template(TYPES[kind]);
        CNPC actor=switch(kind) {
            case 0 -> new CEffect(t);
            case 1 -> new CCrown(t);
            case 2 -> new CControlTower(t);
            case 3 -> new CDoor(t);
            default -> new CRaidPoison(t);
        };
        if(actor instanceof CRaidPoison poison) poison.setOwner(boss);
        return place(actor);
    }
    // Advance on the same wall clock as the owner. No per-NPC wheel field is read.
    private static void tick() throws Exception {
        final long now=System.currentTimeMillis();
        final long target=now/CNPCServer.TIMER_RESOLUTION_MS;
        final int mask=field(CNPCServer.class,"WHEEL_MASK").getInt(null);
        Class<?> type=shards[0].getClass();
        Field cursor=field(type,"_cursorTick");
        Method process=type.getDeclaredMethod("processBucket",int.class,long.class);
        process.setAccessible(true);
        for(Object shard:shards) {
            long next=cursor.getLong(shard);
            while(next<=target) {
                check((boolean)process.invoke(shard,(int)(next & mask),now),"fixture exceeded bucket budget");
                cursor.setLong(shard,++next);
            }
        }
        drainOwner();
    }
    private static void naturalExpiry() throws Exception {
        var actors=new CNPC[TYPES.length];
        for(int i=0;i<actors.length;i++) {
            var actor=actors[i]=create(i);
            world.storeObject(actor);
            actor.startTimedDelete(30);
        }
        var live=create(0);
        world.storeObject(live);
        live.startTimedDelete(DELAY);
        drainOwner();
        check(scheduled()==actors.length+1,"arm natural timers");
        Thread.sleep(120);
        tick();
        for(var actor:actors) check(actor.isDestroyed() && actor.npcDeleteDeadlineMs()==0,"natural expiry");
        check(scheduled()==1 && !live.isDestroyed() && world.findObject(live.getId())==live,"live timer preserved");
        live.startTimedDelete(30);
        drainOwner();
        Thread.sleep(120);
        tick();
        check(scheduled()==0 && live.isDestroyed() && world.objectCount()==0,"rearm and natural expiry");
        System.out.println("OBSERVATION natural expiry=5 live deadline preserved=1 rescheduled expiry=1");
    }
    private static void checkEarlyRemoval(int kind) throws Exception {
        int initial=scheduled();
        var actors=new CNPC[COPIES];
        for(int i=0;i<actors.length;i++) {
            var actor=actors[i]=create(kind);
            if(i==0) world.storeAndEnterWorld(actor);
            else world.storeObject(actor);
            actor.startTimedDelete(DELAY);
        }
        drainOwner();
        check(scheduled()==initial+COPIES,"registration "+TYPES[kind]);
        int retainedOwners=0;
        for(var actor:actors) {
            check(actor.getInventoryIfPresent()==null,"unexpected inventory");
            actor.deleteMe();
            check(actor.isDestroyed() && world.findObject(actor.getId())==null,"canonical removal");
            check(actor.getInventoryIfPresent()==null,"new inventory");
            if(actor instanceof CRaidPoison poison) {
                if(poison.getOwner()!=null) ++retainedOwners;
                poison.setOwner(boss);
                check((poison.getOwner()==null)==after,"late owner");
            }
        }
        check(world.getMapObjects(0).isEmpty(),"map removal");
        check(queued("_unregister")==((after && kind!=3)?COPIES:0), "unregister requests "+TYPES[kind]);
        System.out.printf("QUEUED %s register=%d unregister=%d wake=%d%n", TYPES[kind],queued("_register"),queued("_unregister"),queued("_wake"));
        drainOwner();
        int left=scheduled()-initial;
        check(left==(after||kind==3?0:COPIES),"wheel "+TYPES[kind]+" left="+left);
        check(retainedOwners==(!after && kind==4?COPIES:0),"owner retention");
        System.out.printf("OBSERVATION %s armed=%d stillScheduled=%d retainedBossLinks=%d%n",
                TYPES[kind],COPIES,left,retainedOwners);
    }

    private static void pendingDoor(boolean commit) throws Exception {
        int initial=scheduled();
        var door=(CDoor)create(3);
        world.storeAndEnterWorld(door);
        door.startTimedDelete(DELAY);
        drainOwner();
        Field pending=field(CDoor.class,"pending");
        Class<?> useType=pending.getType();
        var ctor=useType.getDeclaredConstructor(User.class,int.class,int.class,boolean.class);
        ctor.setAccessible(true);
        Object use=ctor.newInstance(place(new User()),X,X,true);
        pending.set(door,use);
        door.deleteMe();
        drainOwner();
        check(!door.isDestroyed() && world.findObject(door.getId())==door
                && scheduled()==initial+1,"premature door cancellation");
        for(String action:commit?new String[]{"Committed","Complete"}:new String[]{"Rollback"}) {
            var method=CDoor.class.getDeclaredMethod(action,useType);
            method.setAccessible(true);
            method.invoke(door,use);
        }
        drainOwner();
        check(door.isDestroyed() && world.findObject(door.getId())==null
                && scheduled()==initial,"deferred door removal "+commit);
    }

    private static final class CountedEffect extends CEffect {
        final AtomicInteger clears=new AtomicInteger();
        CountedEffect() { super(template("CEffect")); }
        @Override public void removeAllKnownObjects() {
            clears.incrementAndGet();
            super.removeAllKnownObjects();
        }
    }
    private static void repeatedDelete() throws Exception {
        int initial=scheduled();
        var actor=place(new CountedEffect());
        world.storeObject(actor);
        actor.startTimedDelete(DELAY);
        // The register ticket is pending. One delete wins even before the next drain.
        int callers=8;
        var gate=new CountDownLatch(1);
        var workers=Executors.newFixedThreadPool(callers);
        try {
            ArrayList<Future<?>> done=new ArrayList<>();
            for(int i=0;i<callers;i++) done.add(workers.submit(()->{
                gate.await(); actor.deleteMe(); return null;
            }));
            gate.countDown();
            for(var task:done) task.get(15,TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
        }
        actor.deleteMe();
        check(queued("_unregister")==((after)?1:0),"duplicate unregister");
        drainOwner();
        check(scheduled()==initial && actor.isDestroyed(),"pending registration");
        check(actor.clears.get()==(after?1:callers+1),"duplicate cleanup "+actor.clears);
        System.out.println("OBSERVATION duplicate deletion attempts=9 cleanupCalls="+actor.clears.get());
    }

    private static final class NoticeFailed extends RuntimeException {}
    private static final class BrokenViewer extends User {
        @Override public void removeKnownObject(CWorldObject actor) { throw new NoticeFailed(); }
    }
    private static void failure(int kind) throws Exception {
        var viewer=place(new BrokenViewer());
        var actor=create(kind);
        actor.addKnownObject(viewer);
        actor.setMaster(viewer);
        world.storeObject(actor);
        world.getClusterGrid().enterSilently(viewer);
        try {
            actor.deleteMe();
            throw new AssertionError("failed notice not exercised");
        } catch(NoticeFailed expected) {
            check(actor.isDestroyed() && world.findObject(actor.getId())==null,"notice world removal");
            check(actor.knownsObject(viewer)!=after,"known references "+TYPES[kind]);
            if(actor instanceof CEffect) check((actor.getMaster()==null)==after,"effect master");
            if(actor instanceof CRaidPoison poison) check((poison.getOwner()==null)==after,"boss");
        } finally {
            world.getClusterGrid().leaveSilently(viewer);
        }
        drainOwner();
    }
    private static void run(String arg) throws Exception {
        after=arg.equals("after");
        check(after || arg.equals("before"),"expected before or after");
        var server=CNPCServer.getInstance();
        shards=(Object[])field(CNPCServer.class,"_shards").get(server);
        drain=shards[0].getClass().getDeclaredMethod("drainCommands");
        drain.setAccessible(true);
        check(!field(CNPCServer.class,"started").getBoolean(server),"AI must be offline");
        map=CWorldMap.getInstance().getMap((short)0);
        world=CWorld.getInstance();
        boss=place(new CMonster(template("CMonster")));
        naturalExpiry();
        for(int i=0;i<TYPES.length;i++) checkEarlyRemoval(i);
        check(world.objectCount()==0,"factory empty");
        System.out.println("OBSERVATION earlyDelete delayMs="+DELAY+" world="+world.objectCount()
                +" stillScheduled="+scheduled());
        pendingDoor(false);
        pendingDoor(true);
        repeatedDelete();
        failure(0);
        failure(4);
        check(scheduled()==(after?0:(TYPES.length-1)*COPIES),"final wheel count");
        check(world.objectCount()==0 && world.getMapObjects(0).isEmpty(),"world clean");
        System.out.println("PASS "+arg+" five direct deletion paths, deferred door commit/rollback,"
                +" duplicate deletion, late owner and two failed notifications");
    }
    public static void main(String[] args) {
        try { run(args[0]); } catch(Throwable failure) {failure.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
