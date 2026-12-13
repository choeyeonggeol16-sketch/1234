import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.world.instance.*;
import l1j.server.server.model.world.instance.raid.*;
import l1j.server.server.model.world.instance.raid.spawn.RaidNpcSpawn;

public final class RaidZoneCheck {
    static final boolean fixed = Boolean.getBoolean("rkern.encounters");
    static final int MAX = 32;
    static void check(boolean value,String what) {
        if (!value) throw new AssertionError(what);
    }
    static class Player extends User {
        boolean retired;
        Player(int id,CMap map) {
            setId(id); setName("Opener"+id); setMap(map); setX(32701); setY(32702);
        }
        @Override public boolean IsTeleportingTo(int mapId) { return mapId == getMapId(); }
        @Override public boolean isLogoutStarted() { return retired; }
    }
    static class Type extends RaidType {
        @Override public int getMaxUser() { return MAX; }
        @Override public void inputRaid(User user,int map) { check(map == user.getMapId(),"map"); }
    }
    static class Portal extends CRaidPortal {
        boolean removed;
        Portal() { super(null); }
        @Override public void deleteMe() { removed = true; }
    }
    static class Raid extends RaidObject {
        final Portal portal = new Portal();
        int spawnCount;
        Raid(User owner) { super(owner,new Type()); }
        @Override protected void readyRaid() {}
        @Override protected void init() {
            setPortalSpawn(new RaidNpcSpawn() {
                @Override public CNPC spawn(int map,int x,int y) {
                    check(_owner != null && map == _owner.getMapId() && x == 32701 && y == 32702,"opening location");
                    spawnCount++;
                    return portal;
                }
            });
        }
        void disposeNow() { dispose(); }
        User strongOpener() { return _owner; }
    }
    static void open(Raid raid, User owner) throws Exception {
        var ctor = CInstantZone.class.getDeclaredConstructor(CInstantZoneManager.class,int.class,boolean.class);
        ctor.setAccessible(true);
        @SuppressWarnings("unchecked")
        var room = (CInstantZone<RaidObject>)ctor.newInstance(null,owner.getMapId(),false);
        Method publish = CInstantZone.class.getDeclaredMethod("publish",CMap.class);
        publish.setAccessible(true);
        publish.invoke(room,owner.getMap());
        room.bind(raid);
        Method attach = RaidObject.class.getDeclaredMethod("attach",CInstantZone.class);
        attach.setAccessible(true);
        attach.invoke(raid,room);
        Method open = RaidObject.class.getDeclaredMethod("open",BooleanSupplier.class);
        open.setAccessible(true);
        check((Boolean)open.invoke(raid,(BooleanSupplier)() -> raid.strongOpener()==owner),"admission");
        check(raid.spawnCount==1 && raid.portal.getRaidObject()==raid,"portal");
        check(raid.toString().contains("owner Opener41,"),"label");
        check((raid.strongOpener()==null)==fixed,"opener retention");
        System.out.println("OBSERVATION raidStrongOpener="+(raid.strongOpener()==null?0:1));
        owner.setName("Renamed");
        check(raid.toString().contains("owner Renamed,"),"live name");
        if (fixed) {
            var ref = RaidObject.class.getDeclaredField("openedOwner");
            ref.setAccessible(true);
            WeakReference<?> opened = (WeakReference<?>)ref.get(raid);
            check(opened.get()==owner,"same session");
            opened.clear();
            check(raid.toString().contains("owner Opener41,"),"opening name after reference cleared");
        }
        System.out.println("PASS opening location and acceptance, portal binding, owner diagnostics");
    }
    static void enter(Raid r,Player p) {
        check(r.RequestEnterZone(p) && r.OnEnterZone(p,true),"arrival");
    }
    static void measure(Raid raid,Player temp,int n) {
        var bean=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples=new long[5];
        for(int i=-3;i<samples.length;i++) {
            long start=bean.getCurrentThreadAllocatedBytes();
            for(int j=0;j<2500;j++) {
                enter(raid,temp);
                raid.delUser(temp);
            }
            if(i>=0) samples[i]=(bean.getCurrentThreadAllocatedBytes()-start)/2500;
        }
        Arrays.sort(samples);
        System.out.println("OBSERVATION priorMembers="+n+" bytesPerJoinAndLeave="+samples[2]+" samples="+Arrays.toString(samples));
    }
    static void run() throws Exception {
        CMap map=CMap.newNull();
        var owner=new Player(41,map);
        Raid raid=new Raid(owner);
        open(raid,owner);
        Player a=new Player(42,map),b=new Player(43,map),c=new Player(44,map);
        check(raid.RequestEnterZone(a) && !raid.RequestEnterZone(a),"duplicate reservation");
        check(!raid.OnEnterZone(a,false) && !raid.OnEnterZone(a,true),"cancel and stale ack");
        check(raid.RequestEnterZone(a),"retry");
        a.retired=true;
        check(!raid.OnEnterZone(a,true),"retired arrival"); a.retired=false;
        enter(raid,a); enter(raid,b); enter(raid,c);
        check(!raid.RequestEnterZone(b),"duplicate arrival");
        var old=raid.getUsersView();
        raid.delUser(b);
        var replacement=new Player(43,map);
        enter(raid,replacement);
        raid.delUser(b);
        check(new ArrayList<>(old).equals(List.of(a,b,c)),"old snapshot");
        check(new ArrayList<>(raid.getUsersView()).equals(List.of(a,c,replacement)),"order and identity");
        try { old.clear(); throw new AssertionError("mutable"); }
        catch(UnsupportedOperationException expected) {}
        raid.delUser(a); raid.delUser(c); raid.delUser(replacement);
        for (int i=0;i<MAX;i++) {
            if(i==0 || i==1 || i==8 || i==31) measure(raid,b,i);
            enter(raid,new Player(101+i,map));
        }
        check(raid.getUsersView().size()==MAX && !raid.RequestEnterZone(b),"capacity");
        raid.disposeNow();
        check(raid.getUsersView().isEmpty() && raid.strongOpener()==null,"release");
        check(raid.portal.removed && raid.portal.getRaidObject()==null,"portal removal");
        check(raid.toString().contains("owner -,"),"disposed");
        System.out.println("PASS cancellation, stale and duplicate arrivals, read-only snapshots, same-ID replacement, 32-player capacity and disposal");
    }
    public static void main(String[] args) {
        try { run(); }
        catch(Throwable error) { error.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
