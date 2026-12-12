import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import l1j.server.server.IdFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.world.instance.*;
import l1j.server.server.model.world.instance.shared.*;
import l1j.server.server.model.item.treasure.L1TreasureChest;
import l1j.server.server.shared.observer.*;

public final class ZoneTest {
  static final CWorld world = CWorld.getInstance();
  static final int x = 32768;
  static final L1WorldMap maps = L1WorldMap.getInstance();
  static final CopyMapObservable obs = CopyMapObservable.getInstance();
  static final CInstantZoneManager<Object> manager = new CInstantZoneManager<>(1);
  static final List<WeakReference<Object>> retired = new ArrayList<>();
  static int nextId(){return IdFactory.getInstance().nextId();}
  static void check(boolean ok, String text){if (!ok)throw new AssertionError(text);}
  static void track(Object value){retired.add(new WeakReference<>(value));}
  static void observerCycle(){
    var observer = new AbstractCopyMapObserver(){};
    var id = obs.register((short)0,observer);
    check(id!=null && obs.get(id)==observer,"observer registration");
    var terrain = maps.findMap(id);
    track(observer);track(terrain);
    var gate = new CLiftGate(nextId(),1,x,x,2,id,true,3);
    var chest = new L1TreasureChest(nextId(),"chest",1,x+1,x,2,id,null,null,null);
    world.storeAndEnterWorld(gate);
    world.storeAndEnterWorld(chest);
    track(gate);track(chest);
    check(world.snapshotZoneOccupants(terrain).size()==2,"objects absent before close");
    observer.notifyObservable();
    check(obs.get(id)==null && obs.values().isEmpty() && obs.keys().isEmpty(),"observer retained");
    check(maps.findMap(id)==null && CInstantZoneManager.destination(id)==null,"map retained");
    check(world.findObject(gate.getId())==null && world.findObject(chest.getId())==null,"object retained");
    check(world.snapshotZoneOccupants(terrain).isEmpty(),"visible object retained");
  }
  static void cancelCycle(){
    var zone = manager.tryOpen(0,-1,30001,30001);
    var owner = new Object();
    zone.bind(owner);
    track(zone);track(zone.map());track(owner);
    AtomicInteger count = new AtomicInteger();
    Future<?> event = zone.start(()->{throw new AssertionError("early start");},count::incrementAndGet,600000L);
    event.cancel(true);
    manager.reap();
    check(event.isCancelled() && count.get()==1 && manager.size()==0,"cancel failed");
    check(maps.findMap(30001)==null && CInstantZoneManager.destination(30001)==null,"zone not retired");
    check(CInstanceEvents.pendingEvents()==0,"event not retired");
  }
  static void run() throws Exception {
    CompanionClassInfo.do_load();
    int before = world.objectCount();
    int n=200;
    for(int i=0; i<n;i++) observerCycle();
    System.out.println("observerCycles="+n+" liftAndChestRetained="+(world.objectCount()-before)+" observers="+obs.values().size());
    for(int i=0; i<n;i++) cancelCycle();
    System.out.println("cancelCycles="+n+" pendingEvents="+CInstanceEvents.pendingEvents()+" zones="+manager.size());
    for (int i=0;i<8;i++) {System.gc();Thread.sleep(50);}
    System.out.println("retiredWeakRefs="+retired.size()+" aliveAfterGC="+retired.stream().filter(v->v.get()!=null).count());
  }
  public static void main(String[] args) throws Exception {
    try{run();}finally{l1j.server.server.model.network.thread.CIOThreadCallback.getInstance().shutdown();}
  }
}
