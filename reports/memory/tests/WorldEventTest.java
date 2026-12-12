package l1j.server.server.model.world.instance.inn;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.TimeUnit;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.shared.observer.CopyMapObservable;

public final class WorldEventTest {
    static final CEventManager events=CEventManager.getInstance();
    static final CopyMapObservable observers=CopyMapObservable.getInstance();
    static final List<WeakReference<Object>> retired=new ArrayList<>();
    static int replacements;
    static int deactivated;
    static final class Definition extends CEvent {
        Definition(){super("lifecycle-test", Type.ET_WORLD,true);}
        @Override protected long Init(long now){return now+3600_000L;}
        @Override protected long DoTickAction(long now){throw new AssertionError("Unexpected early action");}
        @Override protected void ReplacedBy(CEvent replacement){replacements++;}
        @Override protected void Deactivate(){deactivated++;}
    }
    static void check(boolean condition,String test){if(!condition) throw new AssertionError(test);}
    static void runEvents() {
        events.Init();
        for(int i=0;i<200;i++){
            var definition=new Definition();
            retired.add(new WeakReference<>(definition));
            check(events.Reload(definition),"reload");
            check(events.GetEvent("lifecycle-test")==definition,"wrong event");
            check(events.SetEventEnable("lifecycle-test",false),"deactivate");
            check(events.SetEventEnable("lifecycle-test",true),"activate");
            events.OnWallClockAdjusted();
            events.RetryTimers();
        }
        check(events.ReloadAll("lifecycle-test",List.of(),()->{}),"remove");
        check(events.GetEvents(CEvent.Type.ET_WORLD).isEmpty(),"event retained");
        check(replacements==199 && deactivated==201,"lifecycle count");
        System.out.println("worldEventReloads=200 replacements="+replacements+" deactivations="+deactivated+" active=0");
    }
    static void runInns() throws Exception {
        InnHelper.USAGECOUNT=1;
        InnMapInfo info;
        try(var rows=CDefinitionScript.open("inn_mapinfo")){
            check(rows.next(),"inn metadata");
            info=InnMapInfo.create(rows);
        }
        info.mapId=0;
        for(int i=0;i<200;i++){
            var room=InnRoom.reserve(info);
            check(room!=null && info.usageCount.get()==1 && observers.values().size()==1,"reserve");
            retired.add(new WeakReference<>(room));
            var mapId=observers.keys().iterator().next();
            var terrain=L1WorldMap.getInstance().findMap(mapId);
            retired.add(new WeakReference<>(terrain));
            var first=new L1ItemInstance();
            var second=new L1ItemInstance();
            first.setId(IdFactory.getInstance().nextId());
            second.setId(IdFactory.getInstance().nextId());
            room.finishRental(new int[]{first.getId(),second.getId()});
            InnRoom.remove(first);
            check(info.usageCount.get()==1,"room retired while another key exists");
            if(i%2==0)InnRoom.remove(second);
            else room.run();
            room.notifyObservable();
            check(info.usageCount.get()==0 && observers.values().isEmpty(),"room retained");
            check(L1WorldMap.getInstance().findMap(mapId)==null,"terrain retained");
        }
        System.out.println("innCycles=200 keys=400 finalKeyRemoval=100 timedCloseCallback=100 slots="+info.usageCount.get());
    }
    public static void main(String[] args) throws Exception {
        try{
            runEvents();
            runInns();
            for(int i=0;i<8;i++){System.gc();Thread.sleep(50);}
            long live=retired.stream().filter(v->v.get()!=null).count();
            System.out.println("tracked="+retired.size()+" aliveAfterGC="+live);
            check(live==0,"stale reference");
        }finally{
            events.Stop();
            CWorldWork.stopAccepting();
            CInstanceWork.stopAccepting();
            CWorldWork.awaitDrained(5,TimeUnit.SECONDS);
            CInstanceWork.awaitDrained(5,TimeUnit.SECONDS);
            l1j.server.server.model.network.thread.CIOThreadCallback.getInstance().shutdown();
        }
    }
}
