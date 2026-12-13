import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.action.CNpcController.*;

/** Re-enter one action at a time without network traffic or running a game loop. */
public final class CombatLifetimeCheck {
    static final boolean fixed=Boolean.getBoolean("rkern.lifetime2");
    static int serial=2100, probes, obsolete, oldHits;

    static void verify(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    static CNPCClassConst template() {
        var type=new CNPCClassConst();
        type.set_hp(100);
        type.set_level(10);
        type.set_name("Guard");
        type.set_nameid("Guard");
        type.setImpl("CNPC");
        return type;
    }

    static final class Actor extends CNPC {
        String point="";
        Runnable switchCommand;
        CCreature lastHit;
        int hits;
        boolean near=true;
        boolean movable=false;
        boolean actionable=true;

        Actor() {
            super(template());
            setId(++serial);
            setMap((short)0);
            setX(32768);
            setY(32768);
            setSleepTime(412L);
            npcActionNextGeneration();
        }
        void fire(String here) {
            if (switchCommand==null || !point.equals(here)) return;
            var action=switchCommand;
            switchCommand=null;
            action.run();
        }
        @Override public boolean isActionable() { fire("dispatch"); return actionable; }
        @Override public boolean isAttackPosition(CCreature target,int range) { fire("range"); return near; }
        @Override public int targetDirection(int x,int y) { fire("direction"); return 2; }
        @Override public void setHeading(int heading) { super.setHeading(heading); fire("heading"); }
        @Override public boolean isMovable() { fire("flee"); return movable; }
        @Override public void attackTarget(CCreature target) { lastHit=target; hits++; }
        @Override public boolean isDead() { fire("validity"); return super.isDead(); }
    }

    static void observed(String label,Actor actor,boolean preserved) {
        probes++;
        oldHits+=actor.hits;
        if (!preserved) obsolete++;
        if (preserved!=fixed) throw new AssertionError(label+" preserved="+preserved+" hits="+actor.hits);
    }

    static void ordinary() {
        var npc=new Actor();
        var target=new Actor();
        npc._target=target;
        set(npc,ACTION_ATTACK);
        executeTargetAction(npc,target);
        verify(npc.hits==1 && npc.lastHit==target && currentAction(npc)==ACTION_ATTACK);
        verify(npc.getHeading()==2);
        npc.near=false;
        executeTargetAction(npc,target);
        verify(npc.hits==1 && currentAction(npc)==ACTION_THINK);
        set(npc,ACTION_ESCAPE);
        executeTargetAction(npc,target);
        verify(npc.getSleepTime()==1000L && currentAction(npc)==ACTION_ESCAPE);
        target.setX(32768+15);
        executeTargetAction(npc,target);
        verify(currentAction(npc)==ACTION_THINK && npc.getTarget()==null && npc.hits==1);
        System.out.println("PASS ordinary attack once, range exit, immobile flee 1000ms, normal flee ends at 15 tiles");
    }

    static void attack() {
        for (String point:new String[]{"dispatch","validity","range","direction","heading"}) {
            for (int kind=0;kind<3;kind++) {
                final int change=kind;
                var npc=new Actor();
                var a=new Actor();
                var b=new Actor();
                npc._target=a;
                set(npc,ACTION_ATTACK);
                Actor hook=point.equals("validity") ? a : npc;
                hook.point=point;
                hook.switchCommand=()->{
                    if (change==0) npc._target=b;
                    if (change==1) npc.npcActionNextGeneration();
                    if (change==2) set(npc,ACTION_STAND,ACTION_MOVE);
                };
                executeTargetAction(npc,a);
                verify(hook.switchCommand==null);
                verify(npc.getTarget()==(kind==0?b:a));
                verify(currentAction(npc)==(kind==2?ACTION_STAND:ACTION_ATTACK));
                if(kind==2) verify(pendingAction(npc)==ACTION_MOVE);
                observed(point+" "+kind,npc,npc.hits==0);
                if(fixed && kind==0) {
                    executeTargetAction(npc,b);
                    verify(npc.hits==1 && npc.lastHit==b);
                }
            }
        }
    }

    static void escape() {
        var npc=new Actor();
        var a=new Actor();
        var b=new Actor();
        npc._target=a;
        set(npc,ACTION_ESCAPE);
        npc.point="flee";
        npc.switchCommand=()->{
            npc.npcActionNextGeneration();
            set(npc,ACTION_STAND,ACTION_MOVE);
            npc.setSleepTime(271L);
        };
        executeTargetAction(npc,a);
        verify(npc.switchCommand==null && currentAction(npc)==ACTION_STAND);
        observed("retired flee delay",npc,npc.getSleepTime()==271L);
        set(npc,ACTION_ESCAPE);
        a.point="validity";
        a.setX(32768+15);
        a.switchCommand=()->npc._target=b;
        executeTargetAction(npc,a);
        verify(a.switchCommand==null && npc.getTarget()==b);
        observed("retired flee end",npc,currentAction(npc)==ACTION_ESCAPE);
    }

    public static void main(String[] args) {
        try {
            ordinary();
            attack();
            escape();
            System.out.printf("OBSERVATION callbacks=%d staleResults=%d oldAttacks=%d%n",probes,obsolete,oldHits);
            System.out.println("PASS dispatch, validity, range, direction, heading, flee delay and completion checked");
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
