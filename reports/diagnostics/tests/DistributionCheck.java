package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import l1j.server.diagnostics.CWorldReport;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.templates.CNPCClassConst;

/** Reads actual release/registration and map transition counters using test maps only. */
public final class DistributionCheck {
    private static final int X=32768;
    private static volatile long sink;
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static void contains(String text,String part) {
        if(!text.contains(part)) throw new AssertionError("missing "+part+" in "+text);
    }

    static CMap terrain(int id) {
        return new CTileMap(id,new byte[64][64],X-32,X-32,
                false,true,true,true,true,true,true,true,true,true,true,false);
    }
    static <T extends CWorldObject> T at(T actor,int id,CMap map) {
        actor.setId(id);
        actor.SetPos(X,X,map);
        return actor;
    }
    static CMonster monster() {
        var t = new CNPCClassConst();
        t.set_npcId(45391); t.set_level(10); t.set_hp(90);
        t.set_name("Monster"); t.set_nameid("Monster"); t.setImpl("CMonster");
        return new CMonster(t);
    }
    static String read(CObjectFactory factory,CWorldMapObjects maps) {
        var result=new StringBuilder();
        factory.classWork.Report(result);
        maps.ReportDistribution(result);
        return result.toString();
    }

    static void cold() throws Exception {
        var field=CWorld.class.getDeclaredField("_instance");
        field.setAccessible(true);
        check(field.get(null)==null);
        contains(CWorldReport.GetNpcCount(),"초기화 전");
        contains(CWorldReport.ReportClassWorkRefCount(),"초기화 전");
        check(CWorldReport.GetClassWork().length == 0);
        contains(CWorldReport.ReportClassWorkDelta(CWorldReport.GetClassWork()),"초기화 전");
        check(field.get(null)==null);
        System.out.println("PASS world report cannot initialize an unstarted world");
    }

    static void lifecycle() {
        CMap a=terrain(0), b=terrain(257);
        var factory=new CObjectFactory();
        var maps=new CWorldMapObjects(List.of(0),factory);
        var first=at(new CItem(),-3,a);
        var next=at(monster(),-3,a);
        var pc=at(new User(),33,b);
        var tile=new CGroundInventory(47,X,X,a);
        factory.install(first); factory.install(first);
        check(maps.enter(first,true) && maps.enter(first,true));
        check(maps.enter(tile,false));
        check(!maps.enter(next,false));
        contains(read(factory,maps),"CItem    1 / 1 / 0");
        contains(read(factory,maps),"맵 0 / 0 / 0 / 0 / 1 / 1");
        factory.install(next);
        check(maps.enter(next,true));
        check(!factory.remove(first) && !maps.remove(first,0));
        check(!maps.enter(first,false));
        check(factory.classWork.GetItemCount()==0);
        var midway=read(factory,maps);
        contains(midway,"CItem    0 / 1 / 1");
        contains(midway,"CMonster    1 / 1 / 0");
        contains(midway,"맵 0 / 0 / 1 / 1 / 0 / 1");
        next.setClusterMapId(0);
        check(maps.move(next,0,X+1,X));
        check(maps.move(next,257,X,X));
        next.setClusterMapId(257);
        check(maps.enter(pc,true));
        check(!maps.remove(next,0));
        var afterMove=read(factory,maps);
        contains(afterMove,"점유 맵 2 · 유저 1 · 전체 NPC 1 (몬스터 1) · 바닥 아이템 0 · 바닥 칸 1");
        contains(afterMove,"맵 257 / 1 / 1 / 1 / 0 / 0");
        check(maps.remove(next,257) && maps.remove(pc,257) && maps.remove(tile,0));
        check(factory.remove(next));
        contains(read(factory,maps),"점유 맵 0");
        contains(read(factory,maps),"CMonster    0 / 1 / 1");
        System.out.println("PASS duplicate, stale owner, signed ID replacement, same-map and cross-map motion, tiles and NPC counts");
    }

    static void ranking() {
        var factory=new CObjectFactory();
        var maps=new CWorldMapObjects(List.of(),factory);
        int count=0;
        for(int id=17;id>0;--id) {
            var terrain=terrain(id);
            for(int i=0;i<id;i++) check(maps.enter(at(new CItem(),++count,terrain),true));
        }
        var summary=read(factory,maps);
        contains(summary,"바닥 아이템 153");
        var rows=summary.lines().filter(row->row.startsWith("맵 ") && !row.startsWith("맵 분포")).toList();
        check(rows.size()==10);
        for(int i=0;i<rows.size();i++) check(rows.get(i).equals("맵 "+(17-i)+" / 0 / 0 / 0 / "+(17-i)+" / 0"));
        System.out.println("PASS 17 item maps, 153 stacks and bounded top ten in descending order");
    }

    static void concurrent() throws Exception {
        var factory=new CObjectFactory();
        var maps=new CWorldMapObjects(List.of(0),factory);
        var map=terrain(0);
        final int threads=6, iterations=5000;
        var pool=Executors.newFixedThreadPool(threads+1);
        try {
            // Snapshot reads must never wait for the ID or registry lock.
            synchronized(factory.slotLock(7)) {
                synchronized(maps.registry(0,true).lockForKey(7)) {
                    contains(pool.submit(()->read(factory,maps)).get(10,TimeUnit.SECONDS),"점유 맵 0");
                }
            }
            var ready=new CyclicBarrier(threads+1);
            var tasks=new ArrayList<Future<?>>();
            for(int t=0;t<threads;t++) {
                int id=100+t;
                tasks.add(pool.submit(()->{
                    var actor=at(new CItem(),id,map);
                    ready.await(15,TimeUnit.SECONDS);
                    for(int i=0;i<iterations;i++) {
                        factory.install(actor);
                        check(maps.enter(actor,true));
                        check(maps.remove(actor,0) && factory.remove(actor));
                    }
                    return null;
                }));
            }
            ready.await(15,TimeUnit.SECONDS);
            for(int i=0;i<150;i++) {
                var report=read(factory,maps);
                check(!report.contains("CItem    -") && !report.contains("아이템 -"));
            }
            for(var task:tasks) task.get(40,TimeUnit.SECONDS);
            var summary=read(factory,maps);
            contains(summary,"CItem    0 / 30000 / 30000");
            contains(summary,"점유 맵 0");
            check(factory.size()==0 && maps.members(0).isEmpty());
        } finally {
            pool.shutdownNow();
        }
        System.out.println("PASS nonblocking while monitors held, 6 writers, 30000 registrations and retirements with concurrent reports");
    }

    static final class Probe extends CItem {
        boolean fail;
        @Override public CMap getMap() {
            if(fail) throw new AssertionError("read actor map");
            return super.getMap();
        }
        @Override public int getId() {
            if(fail) throw new AssertionError("read actor id");
            return super.getId();
        }
    }
    static void dashboard() {
        var world=CWorld.getInstance();
        var map=terrain(0);
        long[] initial=CWorldReport.GetClassWork();
        check(initial.length==25);
        contains(CWorldReport.ReportClassWorkDelta(initial),"등록과 해제 없음");
        var item=at(new Probe(),8001,map);
        world.storeAndEnterWorld(item);
        item.fail=true;
        long[] second=CWorldReport.GetClassWork();
        String captured=CWorldReport.ReportClassWorkDelta(initial,second);
        contains(captured,"CItem    1 / 1 / 0 / +1");
        contains(CWorldReport.ReportClassWorkDelta(second,initial),"순서 오류");
        contains(CWorldReport.GetNpcCount(),"등록 NPC 0 · 전체 객체 1 · 아이템 1");
        contains(CWorldReport.ReportClassWorkRefCount(),"바닥 아이템 1");
        item.fail=false;
        world.leaveAndRemoveObject(item);
        check(captured.equals(CWorldReport.ReportClassWorkDelta(initial,second)));
        contains(CWorldReport.ReportClassWorkDelta(initial),"CItem    0 / 1 / 1 / 0");
        contains(CWorldReport.ReportClassWorkDelta(second),"CItem    0 / 0 / 1 / -1");
        contains(CWorldReport.ReportClassWorkRefCount(),"CItem    0 / 1 / 1");
        var meter=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if(!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        if(!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        for(int j=0;j<2;j++) {
            int rounds=j==0 ? 4000 : 200;
            long bytes=0,ns=0,total=0;
            for(int i=-rounds;i<rounds;i++) {
                if(i==0) { bytes=meter.getCurrentThreadAllocatedBytes(); ns=meter.getCurrentThreadCpuTime(); }
                String out=j==0 ? CWorldReport.GetNpcCount() : CWorldReport.ReportClassWorkRefCount();
                total+=out.length();
            }
            sink=total;
            ns=meter.getCurrentThreadCpuTime()-ns;
            bytes=meter.getCurrentThreadAllocatedBytes()-bytes;
            System.out.println("OBSERVATION world empty "+(j==0?"summary":"report")+" cpuNsPerCall="+ns/rounds+
                    " bytesPerCall="+bytes/rounds);
        }
        world.clear();
        contains(CWorldReport.ReportClassWorkDelta(initial),"월드가 교체");
        System.out.println("PASS fixed 25-long snapshots, positive and negative deltas, frozen end, reversed and stale samples");
        contains(CWorldReport.ReportClassWorkRefCount(),"CItem    0 / 0 / 0");
        System.out.println("PASS dashboard and world lifecycle, no raw actor reads, fresh counters on world replacement");
    }
    public static void main(String[] args) {
        try { cold(); lifecycle(); ranking(); concurrent(); dashboard(); }
        catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
