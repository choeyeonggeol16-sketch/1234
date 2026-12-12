import l1j.server.server.model.npc.ai.CNPCServer;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.world.instance.*;
import l1j.server.server.model.world.door.CDoor;

public final class NpcLifecycle {
    static final int xy=32768;
    static final CWorld world=CWorld.getInstance();
    static final L1WorldMap maps=L1WorldMap.getInstance();
    static final List<WeakReference<Object>> retired=new ArrayList<>();
    static final CInstantZoneManager<Object> manager=new CInstantZoneManager<>(1);
    static void check(boolean ok,String text) { if(!ok)throw new AssertionError(text); }
    static void cycle(int templateId,boolean direct) {
        int old=world.objectCount();
        var zone=manager.tryOpen(0,-1,30004,30004);
        zone.bind(new Object());
        var map=zone.map();
        var actor=CObjectDB.CreateNPC(templateId);
        check(actor!=null,"missing actor");
        if(templateId==1) check(actor instanceof L1MonsterInstance,"not a monster");
        if(templateId==5147) check(actor instanceof CDoor,"not a door");
        actor.setId(IdFactory.getInstance().nextId());
        actor.SetPos(xy,xy,map);
        if(actor instanceof CDoor door) door.setDoorId(8001);
        retired.add(new WeakReference<>(actor));
        retired.add(new WeakReference<>(map));
        world.storeAndEnterWorld(actor);
        if(actor instanceof CDoor door) check(door.Open(),"door did not open");
        long smart=world.smartIdOf(actor);
        check(smart!=0L && world.findObjectBySmartId(smart)==actor,"smart ID absent");
        check(world.getNpcsByTemplateId(templateId).contains(actor),"not indexed");
        check(world.snapshotZoneOccupants(map).contains(actor),"not on map");
        if(direct) actor.deleteMe();
        zone.close(()->{});
        manager.reap();
        check(actor.isDestroyed(),"actor still active");
        check(manager.size()==0 && maps.findMap(30004)==null,"zone retained");
        check(world.objectCount()==old && world.findObject(actor.getId())==null && world.findObjectBySmartId(smart)==null,"identity retained");
        check(world.getNpcsByTemplateId(templateId).isEmpty(),"template index retained");
        check(world.snapshotZoneOccupants(map).isEmpty(),"visible actor retained");
    }
    static void test(int template,int n) throws Exception {
        retired.clear();
        int before=world.objectCount();
        for(int i=0;i<n;i++)cycle(template,(i%2==0));
        for(int i=0;i<6;i++){System.gc();Thread.sleep(40);}
        long live=retired.stream().filter(v->v.get()!=null).count();
        System.out.printf("template=%d cycles=%d directDelete=%d zoneCleanup=%d worldDelta=%d activeZones=%d tracked=%d aliveAfterGC=%d%n",template,n,n/2,n/2,world.objectCount()-before,manager.size(),retired.size(),live);
        if(!Boolean.getBoolean("skipWorkers")) check(live==0,"unexpected retained actor or map");
    }
    public static void main(String[] args) throws Exception {
        try{
            Config.ALT_ITEM_DELETION_TYPE="off";
            Config.MAX_NPC_ITEM=100;
            Config.RATE_WEIGHT_LIMIT_PET=1;
            CompanionClassInfo.do_load();
            if(!Boolean.getBoolean("skipWorkers")) CNPCServer.getInstance().start();
            test(13,200);
            test(1,200);
            test(5147,200);
        }finally{CNPCServer.getInstance().shutdown(); CNPCServer.getInstance().awaitTermination(5,java.util.concurrent.TimeUnit.SECONDS); l1j.server.server.model.network.thread.CIOThreadCallback.getInstance().shutdown();}
    }
}
