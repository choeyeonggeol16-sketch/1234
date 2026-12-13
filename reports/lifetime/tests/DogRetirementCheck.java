import java.util.*;
import java.lang.reflect.Field;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGame;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameManager;
import l1j.server.server.model.character.combat.arena.dogfight.instance.CDogFightFighter;
import l1j.server.server.model.world.instance.CInstantZoneWork;
import l1j.server.server.templates.CNPCClassConst;

public final class DogRetirementCheck {
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static Field field(Class<?> type,String name) throws Exception {
        Field f=type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static CNPCClassConst template(int id) {
        var t=new CNPCClassConst();
        t.set_npcId(id); t.set_name("Test"); t.set_nameid("Test");
        t.setImpl("CNPC"); t.set_level(10); t.set_hp(100);
        return t;
    }
    static final class Fighter extends CDogFightFighter {
        int deletions;
        boolean fail,beforeRemoval;
        Fighter(int id,int corner) {
            CopyFrom(template(71001)); setId(id); set_corner_id(corner);
            setLocation(32768+corner,32768,0);
        }
        @Override public void deleteMe() {
            if(beforeRemoval) throw new IllegalStateException("injected before removal");
            deletions++;
            super.deleteMe();
            if(fail) throw new IllegalStateException("injected");
        }
    }
    public static void main(String[] args) throws Exception {
        try {
            exercise();
        } finally {
            l1j.server.server.model.npc.ai.CNPCServer.getInstance().shutdown();
            l1j.server.server.model.network.thread.CIOThreadCallback.getInstance().shutdown();
        }
    }
    private static void exercise() throws Exception {
        var world=CWorld.getInstance();
        DogFightSettings.CASTER_NPC_ID=71000;
        var caster=new CNPC(template(71000));
        caster.setId(77000);
        world.storeObject(caster);
        var ctor=DogFightGame.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        Field running=field(DogFightGame.class,"m_is_run");
        Field all=field(DogFightGame.class,"m_all_fighters");
        Field down=field(DogFightGame.class,"m_down_fighters");
        Field handler=field(CDogFightFighter.class,"m_dead_notify_handler");
        Field current=field(DogFightGameManager.class,"m_current_game");
        CInstantZoneWork.stopAccepting(); // Dedicated JVM: produce real countdown rejection.
        int kept=0,eliminated=0,callbacks=0;
        for (int pass=0;pass<2;pass++) {
            var game=ctor.newInstance();
            var manager=DogFightGameManager.newInstance(new ArrayList<>(List.of(1)),1);
            current.set(manager,game);
            var roster=new ArrayList<Fighter>();
            for(int i=0;i<6;i++) {
                var f=new Fighter(80000+pass*10+i,i/2+1);
                f.do_store_object();
                game.add_fighter(f);
                roster.add(f);
                check(world.findObject(f.getId())==f && handler.get(f)==game);
                check(manager.get_leader(i/2+1)==roster.get(i&~1));
            }
            if(pass==0) {
                running.setBoolean(game,true);
                roster.get(0).setDead(true);
                game.on_dead_fighter(roster.get(0));
                check(((Map<?,?>)down.get(game)).isEmpty());
                roster.get(1).setDead(true);
                game.on_dead_fighter(roster.get(1));
                check(((Map<?,?>)down.get(game)).size()==1 && game.is_run());
                game.dispose();
            } else {
                game.execute();
                check(current.get(manager)==game);
            }
            check(!game.is_run() && !game.is_fight());
            kept+=((List<?>)all.get(game)).size();
            eliminated+=((Map<?,?>)down.get(game)).size();
            game.dispose();
            for(Fighter f:roster) {
                if(handler.get(f)!=null) callbacks++;
                check(f.deletions==1 && f.isDestroyed() && world.findObject(f.getId())==null);
                check(game.get_leader(f.get_corner_id())==null);
                game.on_dead_fighter(f);
            }
        }
        boolean old=Boolean.getBoolean("rkern.baseline");
        check(kept==(old?12:0) && eliminated==(old?1:0) && callbacks==(old?12:0));
        var game=ctor.newInstance();
        var first=new Fighter(81000,1);
        var second=new Fighter(81001,1);
        first.do_store_object();
        second.do_store_object();
        game.add_fighter(first);
        game.add_fighter(second);
        first.fail=true;
        boolean thrown=false;
        try { game.dispose(); }
        catch(IllegalStateException failure) { check("injected".equals(failure.getMessage())); thrown=true; }
        check(thrown==old && (world.findObject(second.getId())==second)==old);
        check((game.get_leader(1)!=null)==old);
        System.out.println("OBSERVATION skippedAfterNotificationFailure="+(thrown?1:0));
        if(thrown) { first.fail=false; game.dispose(); }
        check(world.findObject(first.getId())==null && world.findObject(second.getId())==null);
        var retry=ctor.newInstance();
        var held=new Fighter(81100,1);
        var peer=new Fighter(81101,1);
        held.do_store_object();
        peer.do_store_object();
        retry.add_fighter(held);
        retry.add_fighter(peer);
        held.beforeRemoval=true;
        try { retry.dispose(); throw new AssertionError(); }
        catch(IllegalStateException failure) { check("injected before removal".equals(failure.getMessage())); }
        check(world.findObject(held.getId())==held && retry.get_leader(1)==held);
        check((world.findObject(peer.getId())==peer)==old);
        System.out.println("OBSERVATION skippedAfterWorldRemovalFailure="+(peer.isDestroyed()?0:1));
        held.beforeRemoval=false;
        retry.dispose();
        check(world.findObject(held.getId())==null && world.findObject(peer.getId())==null);
        check(retry.get_leader(1)==null);
        System.out.println("PASS failed world removal keeps retry path, then both fighters gone");
        world.removeObject(caster);
        System.out.printf("OBSERVATION roster=%d downCorners=%d callbacks=%d%n",kept,eliminated,callbacks);
        System.out.println("PASS 2 matches, 3 corners each, partial elimination, countdown rejection, 12 world removals, repeat dispose");
    }
}
