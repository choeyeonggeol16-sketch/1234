import java.lang.reflect.*;
import java.util.concurrent.RejectedExecutionException;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.templates.CEtcItem;
import l1j.server.server.templates.CNPCClassConst;

public final class PetRelogCheck {
    static final int OWNER=740100, COLLAR=740131, SECOND=740132;
    static final CWorld world=CWorld.getInstance();
    static int submits;
    static boolean accepting;
    static void check(boolean ok,String msg) { if(!ok) throw new AssertionError(msg); }
    static Field field(Class<?> type,String name) throws Exception {
        Field f=type.getDeclaredField(name); f.setAccessible(true); return f;
    }
    static void initGuards() throws Exception {
        Field f=field(CPetDB.class,"stripes");
        Class<?> slot=f.getType().getComponentType();
        var ctor=slot.getDeclaredConstructor(); ctor.setAccessible(true);
        Object[] table=(Object[])Array.newInstance(slot,field(CPetDB.class,"STRIPES").getInt(null));
        for(int i=0;i<table.length;i++) table[i]=ctor.newInstance();
        f.set(null,table);
    }
    static final class Source extends CInventory {
        int attempted;
        void put(CItem item) { _items.Push(item); }
        @Override public CItem tradeItem(CItem item,int count,CInventory target) {
            attempted++; return null;
        }
    }
    static CItem item(int id) {
        CEtcItem t=new CEtcItem(); t.setItemId(501); t.set_stackable(true);
        CItem item=new CItem(t,7); item.setId(id); return item;
    }
    static User login() {
        User u=new User(); u.setId(OWNER); u.setName("OfflineOwner");
        world.storeObject(u); check(world.findObject(OWNER)==u,"user registration"); return u;
    }
    static CPet summon(User u,int collar) throws Exception {
        var ctor=CPet.class.getDeclaredConstructor(); ctor.setAccessible(true);
        CPet p=ctor.newInstance();
        var n=new CNPCClassConst(); n.set_hp(100); n.set_level(3);
        n.set_name("펫"); n.set_nameid("$100"); n.setImpl("CNPC");
        var init=CNPC.class.getDeclaredMethod("CopyFrom",CNPCClassConst.class);
        init.setAccessible(true); init.invoke(p,n);
        p.setId(collar+10); p.set_control_object_id(collar); p.set_master_id(OWNER);
        p.set_master(u); p.setX(32761); p.setY(32762); p.setMap((short)0);
        check(CPetDB.beginSummon(collar),"admission");
        CPetDB.confirmBound(collar); CPetDB.activate(p); u.set_companion(p);
        world.storeAndEnterWorld(p); return p;
    }
    static void run() throws Exception {
        initGuards();
        User old=login();
        CPet p=summon(old,COLLAR);
        var follow=new CIOThreadCallback.WheelTask() {
            public void run() { throw new AssertionError("expired follow task"); }
            public boolean isCancelled() { return old.isLogoutComplete(); }
        };
        p.deferFollowTransferRetry(follow);
        Source source=new Source();
        CItem loot=item(740200); source.put(loot); world.storeObject(loot);
        field(CNPC.class,"_inventory").set(p,source);
        field(CPet.class,"retiring").setBoolean(p,true);
        field(CPet.class,"retirementSaved").setBoolean(p,true);
        CCachedItem.submit=(owner,item)->{
            check(owner==OWNER && item==loot && Thread.holdsLock(source),"offline identity");
            ++submits;
            if(!accepting) throw new RejectedExecutionException("offline owner busy");
        };
        synchronized (p) {
            field(CPet.class,"retirementCleanupPending").setBoolean(p,true);
            old.remove_companion();
            check(old.get_companion()==null && source.attempted==1 && !p.isDestroyed(),"initial refusal");
            check(p.get_master()==old && !CPetDB.beginSummon(COLLAR),"live owner held during rejection");
            world.removeObject(old);
            field(User.class,"logoutOwner").set(old,field(User.class,"LOGOUT_COMPLETE").get(null));
            check(old.isLogoutComplete() && world.findObject(OWNER)==null,"logout completed");
            for(int i=1;i<=3;i++) {
                p.deleteMe();
                check(submits==i && source.GetByServerID(loot.getId())==loot,"retry count or ownership");
                check(world.findObject(loot.getId())==loot && world.findObject(p.getId())==p,"world registration");
                check(!CPetDB.beginSummon(COLLAR),"premature guard release");
            }
            CPetDB active=CPetDB.get(item(COLLAR));
            CPet retained=(CPet)field(CPetDB.class,"source").get(active);
            check(retained==p && active.get_is_summoned(),"active guard");
            boolean stale=retained.get_master()==old;
            boolean queued=field(CPet.class,"pendingFollowTransfer").get(retained)==follow;
            System.out.println("OBSERVATION offlineRetainedOldUser="+(stale?1:0));
            System.out.println("OBSERVATION offlineRetainedCancelledFollow="+(queued?1:0));
            boolean expected= !Boolean.getBoolean("rkern.recovery");
            check(stale==expected && queued==expected,"logout references");
            check(p.get_master_id()==OWNER,"offline routing identity lost");
            // A successor User exists in the registry before its socket is published.
            User next=login(); CPet replacement=summon(next,SECOND);
            accepting=true;
            p.deleteMe();
            check(submits==4 && source.getItems().isEmpty() && world.findObject(loot.getId())==null,"settlement");
            check(p.isDestroyed() && world.findObject(p.getId())==null,"old pet unregistered");
            check(next.get_companion()==replacement && world.findObject(replacement.getId())==replacement,"replacement lost");
            check(CPetDB.beginSummon(COLLAR) && !CPetDB.beginSummon(SECOND),"wrong guard released");
            CPetDB.cancelSummon(COLLAR,false);
            System.out.println("PASS three blocked offline retries, old collar released only after settlement, replacement intact");
        }
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable t) {t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
