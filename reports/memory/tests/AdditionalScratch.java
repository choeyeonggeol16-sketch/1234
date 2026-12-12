import java.lang.ref.WeakReference;
import java.util.*;
import l1j.server.server.IdFactory;
import l1j.server.server.model.*;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.item.Exp.CalcExp;

public class AdditionalScratch extends ScratchCheck {
    static final class EndQuery extends RuntimeException {}
    static CWorld world = CWorld.getInstance();
    static class Player extends L1PcInstance {
        public int getLevel() { return 10; }
        public int getCurrentHp() { return 20; }
    }
    static class Source extends L1NpcInstance {
        Source() { super(null); }
        boolean interrupt;
        public int getLawful() {
            if (!interrupt) return 0;
            try {
                require((int)read(local(CalcExp.class,"TARGETS"),"count")==65,"missing contributors");
            }
            catch(Exception e) { throw new RuntimeException(e); }
            throw new EndQuery();
        }
    }
    static Object local(Class<?> c,String name) throws Exception {
        return ((ThreadLocal<?>)field(c,name).get(null)).get();
    }
    static void noReferences(Object scratch, String... arrays) throws Exception {
        for (String name : arrays) {
            for (Object value : (Object[])read(scratch,name)) require(value==null,"stale " + name);
        }
    }
    static List<WeakReference<?>> runAll() throws Exception {
        int start = world.objectCount();
        var refs = new ArrayList<WeakReference<?>>();
        var players = new ArrayList<Player>();
        var source = new Source(); position(source,0);
        refs.add(new WeakReference<>(source));
        world.storeObject(source);
        try {
            var known = new CKnownObjectContainer();
            var hate = new HateInfoList();
            for (int i=0;i<65;i++) {
                var player = new Player();
                position(player,-1-i%6);
                world.storeAndEnterWorld(player);
                players.add(player);
                known.add(player);
                hate.AddHateInfo(player,10);
                refs.add(new WeakReference<>(player));
            }
            var exp = local(CalcExp.class,"TARGETS");
            var snapshot = hate.CopySnapshot();
            source.interrupt=true;
            for (int cycle=0;cycle<500;cycle++) {
                try {
                    CalcExp.calcExp(players.getFirst(),source.getId(),snapshot,10);
                    throw new AssertionError("no award attempt");
                } catch (EndQuery expected) {}
                require((int)read(exp,"count")==0 && !(boolean)read(exp,"busy"),"award state");
                noReferences(exp,"members","owners");
            }
            source.interrupt=false;
            System.out.println("EXP interruption OK 500 cycles x 65 contributors, retained owners=0 members=0");
            var sort = local(CWorld.class,"WORLD_ID_SORT");
            var vis = local(CWorld.class,"VISIBLE_SCRATCH");
            for (int cycle=0;cycle<500;cycle++) {
                var outer = world.borrowVisibleObjects(source);
                try {
                    require(outer.size()==65,"visible count=" + outer.size());
                    for (int i=0;i<65;i++) require(outer.get(i)==players.get(i),"world order");
                    var recipients=world.borrowVisiblePlayerFast(source);
                    try {
                        require(recipients.size()==65,"recipient count");
                        var move=world.borrowMoveBroadcastPlayers(source);
                        try {require(move.size()==65,"movement count");}
                        finally {world.releaseVisiblePlayerFast(move);}
                        require(recipients.size()==65,"outer recipient count");
                    } finally {world.releaseVisiblePlayerFast(recipients);}
                } finally {world.releaseVisibleObjects(outer);}
                require((int)read(vis,"depth")==0,"recipient depth");
                for (var list:(Object[])read(vis,"lists")) require(list==null||((List<?>)list).isEmpty(),"stale recipient");
                noReferences(sort,"snapshot");
            }
            require(((Object[])read(sort,"snapshot")).length>=65,"sort scratch unused");
            System.out.println("spatial sort + nested broadcast scans OK 500 cycles x 65 players, retained actors=0");
            for (int i=0;i<2000;i++) {
                var obj = new CWorldObject();
                obj.setId(IdFactory.getInstance().nextId());
                known.add(obj);
            }
            var objects = known.borrowObjects();
            var people = known.borrowPlayers();
            try {
                require(objects.size()==2065,"known count");
                require(people.size()==65,"known players");
                known.clear();
                require(objects.size()==2065 && people.size()==65,"snapshots changed");
            } finally {
                CKnownObjectContainer.releasePlayers(people);
                CKnownObjectContainer.releaseObjects(objects);
            }
            var scans=local(CKnownObjectContainer.class,"SCAN");
            require(objects.isEmpty() && people.isEmpty(),"stale known");
            noReferences(scans,"objects");
            System.out.println("known object scan OK 2065 objects including 65 players, oversized slot discarded");
        } finally {
            for (var p:players) world.leaveAndRemoveObject(p);
            world.leaveAndRemoveObject(source);
        }
        require(world.objectCount()==start,"world delta");
        return refs;
    }
    public static void main(String[] args) throws Exception {
        CompanionClassInfo.do_load();
        var refs=runAll();
        for (int n=0;n<10 && refs.stream().anyMatch(r->r.get()!=null);n++) {
            System.gc(); Thread.sleep(100);
        }
        long remaining=refs.stream().filter(r->r.get()!=null).count();
        require(remaining==0,"actors still reachable="+remaining);
        System.out.println("weak-reference check OK 66/66 cleared");
    }
}
