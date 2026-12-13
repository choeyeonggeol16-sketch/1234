package l1j.server.server.model;
import java.util.*;
import java.util.logging.*;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.map.*;
import l1j.server.server.templates.CNPCClassConst;

/** Exercise CNPC.deleteMe's snapshot lifetime across leave, nested notifications and disposal. */
public class NpcDeleteReentry {
    static final CWorld world=CWorld.getInstance();
    static final LocalWorldMap grid=world.getClusterGrid();
    static final CMap map=CWorldMap.getInstance().getMap((short)0);
    static int serial=721000;
    static final List<String> events=new ArrayList<>();
    static NPC first,nested;
    static PC leader,retired,arrived;
    static boolean fatal;
    static final Error ERROR=new AssertionError("intentional");
    static int expectedNotices;
    static final IllegalStateException FAILURE=new IllegalStateException("intentional");
    static void check(boolean ok){if(!ok)throw new AssertionError(events);}
    static CNPCClassConst template(){
        var t=new CNPCClassConst();
        t.set_npcId(45123);t.set_name("npc");t.set_nameid("npc");t.setImpl("CNPC");t.set_hp(100);t.set_level(10);
        return t;
    }
    static <T extends CWorldObject>T at(T actor){
        actor.setId(++serial);actor.SetPos(32768,32768,map);return actor;
    }
    static final class NPC extends CNPC{
        final String name;
        int disposals;
        NPC(String name){super(template());this.name=name;}
        @Override public void dispose(){
            ++disposals;
            var players=world.borrowVisiblePlayerFast(this);
            try{check(players.equals(List.of(leader,arrived)));events.add(name+"-dispose");}
            finally{world.releaseVisiblePlayerFast(players);}
            super.dispose();
        }
    }
    static final class PC extends User {
        final String name;
        PC(String name){this.name=name;}
        @Override public void removeKnownObject(CWorldObject target){
            check(world.findObject(target.getId())==null);
            events.add(((NPC)target).name+"-"+name);
            if(target==first&&this==leader) {
                grid.leaveSilently(retired);
                grid.enterSilently(arrived);
                nested.deleteMe();
                if(fatal)throw ERROR;
                throw FAILURE;
            }
            super.removeKnownObject(target);
        }
    }
    static void iteration(boolean error){
        fatal=error;events.clear();
        leader=at(new PC("A"));retired=at(new PC("B"));arrived=at(new PC("C"));
        grid.enterSilently(leader);grid.enterSilently(retired);
        first=at(new NPC("outer"));nested=at(new NPC("inner"));
        world.storeObject(first);world.storeObject(nested);
        var initial=world.borrowVisiblePlayerFast(first);
        check(initial.equals(List.of(leader,retired)));
        world.releaseVisiblePlayerFast(initial);
        Throwable caught=null;
        try{first.deleteMe();}catch(Throwable t){caught=t;}
        check(caught==(fatal?ERROR:null));
        check(first.disposals==1&&nested.disposals==1);
        var identity=world.borrowVisiblePlayerFast(first);
        try{check(identity==initial&&identity.equals(List.of(leader,arrived)));}
        finally{world.releaseVisiblePlayerFast(identity);}
        var expected=new ArrayList<>(List.of("outer-A","inner-A","inner-C","inner-dispose"));
        if(!fatal)expected.add("outer-B");
        expected.add("outer-dispose");
        check(expected.equals(events));
        System.out.println("PASS CNPC deletion "+(fatal?"error":"recipient failure")+" "+events);
        grid.leaveSilently(leader);grid.leaveSilently(arrived);
    }
    public static void main(String[] args){
        try{
            var log=Logger.getLogger(CNPC.class.getName());
            log.setUseParentHandlers(false);
            log.addHandler(new Handler(){
                public void publish(LogRecord record){if(record.getThrown()==FAILURE)expectedNotices++;}
                public void flush(){}
                public void close(){}
            });
            iteration(false);iteration(true);iteration(false);
            check(expectedNotices==2);
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
