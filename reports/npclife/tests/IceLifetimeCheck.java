import java.lang.reflect.Field;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.thread.CIOThreadCallback.WheelTask;
import l1j.server.server.model.npc.CIceMan;
import l1j.server.server.templates.CNPCClassConst;

/** No worker threads started. Dispatch the accepted wheel callback on this thread. */
public final class IceLifetimeCheck {
    static final int B = 32768;
    static final boolean FIXED = Boolean.getBoolean("rkern.lifetime2");
    static int casts, stale, tested;
    static final CWorld world = CWorld.getInstance();
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    static final class Terrain extends CTileMap {
        Runnable hook;
        Terrain() { super(1, new byte[128][128], B-64, B-64, false,true,true,true,true,true,true,true,true,true,true,false); }
        @Override public boolean isRayTraceable(int a,int b,int c,int d) {
            if (hook!=null) { var h=hook; hook=null; h.run(); }
            return true;
        }
    }
    static final Terrain map = new Terrain();
    static final class Player extends User {
        // Count entries into the real skill handler and stop at its existing effect check.
        @Override public boolean hasSkillEffect(int id) {
            if (id==CSkillId.ICE_LANCE) { casts++; return true; }
            return super.hasSkillEffect(id);
        }
    }
    static void publish(CWorldObject o, int id, int x) {
        o.setId(id); o.SetPos(B+x,B,map);
        world.storeObject(o);
        world.getClusterGrid().relocate(o);
        check(o.publishedTileOn(map)!=CWorldObject.NO_PUBLISHED_TILE && world.smartIdOf(o)!=0,"publish");
    }
    static Player player(int id,int x) {
        var p=new Player();
        p.setName("Ice"+id);
        p.setMaxHp(100); p.setCurrentHp(100);
        publish(p,id,x);
        return p;
    }
    static void advance(User p, String key) {
        try {
            Field f=User.class.getDeclaredField(key);
            f.setAccessible(true);
            f.setInt(p,f.getInt(p)+1);
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
    static void newLife(User player) {
        // Reproduce the death generation change without scheduling real death processing.
        player.setDead(true);
        advance(player,"_deathTaskGeneration");
        player.setDead(false);
    }
    static void observe(String event, WheelTask task, boolean expected, boolean oldStale) {
        int before=casts;
        task.run();
        int count=casts-before;
        if (oldStale) { stale+=count; tested++; }
        check(count==((expected || oldStale && !FIXED) ? 1:0),event+" casts="+count);
    }
    static void scenarios() throws Exception {
        CWorldMap.getInstance().addMap(map);
        var t=new CNPCClassConst();
        t.set_npcId(45207); t.set_hp(100); t.set_level(10); t.setImpl("CMonster");
        t.set_name("Ice"); t.set_nameid("Ice");
        var ice=new CIceMan(t);
        publish(ice,8001,0);
        ice.setAiRunning(true);
        var primary=player(8002,6);
        var crossing=player(8003,3);
        var field=CIceMan.class.getDeclaredField("followUp");
        field.setAccessible(true);
        for (String event : new String[]{"ordinary","walk","different action","clear","caster moved",
                "primary replacement","crossing replacement","different session","teleport",
                "primary life","crossing life","primary session","during ray"}) {
            ice._target=primary;
            ice.beginIceLanceFollowUp(primary,primary.publishedTileOn(map),7,93,60000);
            check(ice.isCastAnimationActive(),"active "+event);
            var task=(WheelTask)field.get(ice);
            int x=crossing.getX();
            ice.onPlayerWalk(crossing,map,x,B-1,x,B,System.nanoTime());
            boolean staleCase=false, accepted=false;
            switch(event) {
                case "ordinary" -> accepted=true;
                case "walk" -> {
                    crossing.SetPos(B+4,B,map); world.getClusterGrid().relocate(crossing);
                    accepted=true;
                }
                case "different action" -> ice.npcActionNextGeneration();
                case "different session" -> crossing.nextSessionStamp();
                case "teleport" -> advance(crossing,"teleportTimerEpoch");
                case "clear" -> ice.clearIceLanceFollowUp();
                case "caster moved" -> { ice.SetPos(B-1,B,map); world.getClusterGrid().relocate(ice); }
                case "primary life" -> { newLife(primary); staleCase=true; }
                case "crossing life" -> { newLife(crossing); staleCase=true; }
                case "primary session" -> { primary.nextSessionStamp(); staleCase=true; }
                case "primary replacement" -> {
                    primary=replace(primary,6); ice._target=primary; staleCase=true;
                }
                case "crossing replacement" -> {
                    crossing=replace(crossing,4); staleCase=true;
                }
                case "during ray" -> {
                    var p=crossing;
                    map.hook=()->newLife(p);
                    staleCase=true;
                }
            }
            observe(event,task,accepted,staleCase);
            if (event.equals("caster moved")) { ice.SetPos(B,B,map); world.getClusterGrid().relocate(ice); }
        }
        System.out.println("OBSERVATION ice staleEntries="+stale+" cases="+tested);
        System.out.println("PASS ice initial cast, same-map walk, cancellation, session, teleport, replacements and life revisions");
    }
    static Player replace(Player old,int x) {
        long id=world.smartIdOf(old), life=User.focusWaveLifeOf(old);
        int session=old.getSessionStamp(), teleport=old.teleportTimerEpoch();
        var next=player(old.getId(),x);
        check(world.smartIdOf(next)!=id && User.focusWaveLifeOf(next)==life
            && next.getSessionStamp()==session && next.teleportTimerEpoch()==teleport,"only registration differs");
        return next;
    }
    public static void main(String[] args) {
        try { scenarios(); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
