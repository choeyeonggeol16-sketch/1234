import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import l1j.server.server.IdFactory;
import l1j.server.server.model.*;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.character.skill.L1SkillUse;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.npc.ai.action.CSkillAction2;
import l1j.server.server.templates.L1MobSkill.SkillEntry;

public class ScratchCheck {
    private static CWorld world = CWorld.getInstance();
    private static final class EndQuery extends RuntimeException {}
    static final class Npc extends L1NpcInstance {
        int checked;
        Npc() { super(null); }
        @Override public boolean glanceCheck(int x,int y) {
            if (++checked == 2) throw new EndQuery();
            return true;
        }
    }
    static void require(boolean b, String message) {
        if (!b) throw new AssertionError(message);
    }
    static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name); f.setAccessible(true); return f;
    }
    static Object read(Object ref, String name) throws Exception {
        return field(ref.getClass(),name).get(ref);
    }
    static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        var m = type.getDeclaredMethod(name,args); m.setAccessible(true); return m;
    }
    static void position(L1Character actor, int dy) {
        actor.setId(IdFactory.getInstance().nextId());
        actor.setName("scratch" + actor.getId());
        actor.SetPos(32768,32768+dy,L1WorldMap.getInstance().findMap((short)0));
    }
    static void skills(Npc npc, L1PcInstance pc) throws Exception {
        Object pool = ((ThreadLocal<?>)field(L1SkillUse.class,"REUSE_POOL").get(null)).get();
        var acquire = method(pool.getClass(), "acquire");
        var release = method(pool.getClass(), "release", L1SkillUse.class);
        var add = method(L1SkillUse.class, "addTargetStatus", L1Character.class, boolean.class);
        L1SkillUse[] nested = new L1SkillUse[12];
        for (int cycle=0;cycle<100;cycle++) {
            for (int i=0;i<nested.length;i++) {
                var spell = nested[i] = (L1SkillUse)acquire.invoke(pool);
                field(L1SkillUse.class,"_user").set(spell,npc);
                field(L1SkillUse.class,"_npc").set(spell,npc);
                field(L1SkillUse.class,"_player").set(spell,pc);
                field(L1SkillUse.class,"_target").set(spell,pc);
                for (int j=0;j<65;j++) add.invoke(spell,pc,true);
                require(spell.exTargetCount()==64,"target limit");
                for (int j=0;j<64;j+=2) spell.exMarkTargetRemoved(j);
                spell.exCompactTargets();
                require(spell.exTargetCount()==32,"target compaction");
            }
            for (int i=nested.length-1;i>=0;i--) {
                var spell=nested[i];
                release.invoke(pool,spell);
                require(spell.exTargetCount()==0,"target count");
                for (var actor:(Object[])read(spell,"_targets")) require(actor==null, "stale target");
                for (var key: List.of("_user","_npc","_player","_target")) require(read(spell,key)==null,"stale " + key);
            }
        }
        require((int)read(pool,"depth")==0,"spell depth");
        System.out.println("skills OK cycles=100 depth=12 cap=64 staleReferences=0");
    }
    static WeakReference<?>[] check() throws Exception {
        int before = world.objectCount();
        var npc = new Npc(); position(npc,0); npc.setHeading(0);
        var first = new L1PcInstance(); position(first,-1);
        var second = new L1PcInstance(); position(second,-2);
        skills(npc,first);
        world.storeAndEnterWorld(first); world.storeAndEnterWorld(second);
        var grid = world.getClusterGrid();
        var frame = ((ThreadLocal<?>)read(grid,"_nearbyFrames")).get();
        var spell = new SkillEntry(); spell.areaWidth=6; spell.areaHeight=6;
        var aoe = method(CSkillAction2.class, "attackPhysicalArea", L1NpcInstance.class,SkillEntry.class,L1Character.class);
        try {
            for (int cycle=0;cycle<1000;cycle++) {
                List<CWorldObject> outer = world.borrowVisibleObjects(npc);
                try {
                    require(outer.size()==2,"query count=" + outer.size());
                    npc.checked=0;
                    try {
                        aoe.invoke(null,npc,spell,first);
                        throw new AssertionError("expected end of test query, visited="+npc.checked);
                    } catch (InvocationTargetException e) {
                        if (!(e.getCause() instanceof EndQuery)) throw e;
                    }
                    require(outer.size()==2 && outer.contains(first) && outer.contains(second),"outer result corrupted");
                    require((int)read(frame,"depth")==1,"nested query depth");
                } finally {
                    world.releaseVisibleObjects(outer);
                }
                require((int)read(frame,"depth")==0,"query depth");
                for (var slot:(Object[])read(frame,"slots")) require(slot==null || ((List<?>)slot).isEmpty(),"stale slot");
            }
            System.out.println("nested AOI + interrupted area filter OK cycles=1000 depth=0 staleEntries=0");
        } finally {
            world.leaveAndRemoveObject(first); world.leaveAndRemoveObject(second);
        }
        require(world.objectCount()==before,"world size");
        return new WeakReference<?>[]{new WeakReference<>(npc),new WeakReference<>(first),new WeakReference<>(second)};
    }
    public static void main(String[] args) throws Exception {
        CompanionClassInfo.do_load();
        var refs=check();
        for (int n=0;n<10 && Arrays.stream(refs).anyMatch(r -> r.get()!=null);n++) {
            System.gc(); Thread.sleep(100);
        }
        for (int i=0;i<refs.length;i++) require(refs[i].get()==null,"still reachable "+i);
        System.out.println("weak-reference check OK 3/3 cleared");
    }
}
