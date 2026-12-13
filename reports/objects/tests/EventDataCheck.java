import java.lang.reflect.*;
import l1j.server.server.model.*;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.npc.ai.*;
import l1j.server.server.model.npc.ai.action.CNpcAI;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.NpcEventFactory.*;

public final class EventDataCheck {
    static class Wearer extends User {
        @Override public boolean isCloakInvisible() {return true;}
    }
    static final CWorld world=CWorld.getInstance();
    static int nextId = 620000;
    static boolean after;
    static void check(boolean ok, String msg) {if (!ok) throw new AssertionError(msg);}
    static <T extends CCreature> T place(T actor) {
        actor.setId(++nextId);
        actor.setMap((short)0);
        actor.setX(32768); actor.setY(32768);
        actor.setMaxHp(100); actor.setCurrentHp(100);
        return actor;
    }
    static CMonster monster() {
        var t=new CNPCClassConst();
        t.set_npcId(45570); t.set_hp(100); t.set_level(10);
        t.set_name("EventProbe"); t.set_nameid("EventProbe"); t.setImpl("CMonster");
        return place(new CMonster(t));
    }
    static void cloak(int hits, boolean detached) throws Exception {
        var npc=monster();
        var pc=place(new Wearer());
        npc._target=monster();
        world.storeAndEnterWorld(npc);
        world.storeAndEnterWorld(pc);
        pc.addKnownObject(npc);
        try {
            CNPCEvent.ReleaseChain(npc.TakeNpcEvents());
            onCloakedPlayerWalk(pc);
            check(npc.hasPendingHate(),"cloak event from actual walk handler");
            if(hits>0) npc.setAttackHate(pc,37);
            npc.setDead(true);
            if (detached) {
                npc.setDeathProcessing(true);
                handle(npc);
            } else CNpcAI.DrainDeathContribution(npc);
            var h=npc.GetHateInfoListOrEmpty();
            var d=h.CopyDropSnapshot();
            int hate=h.GetHateValue(pc);
            System.out.printf("RESULT %s cloak+%d attack death, XP hate=%d, drop count=%d, drop hate=%d, damage=%d, first=%s%n",detached?"owner":"drain",hits,hate,d.GetCount(),d.GetCount()==0?0:d.GetHateValue(0),d.GetCount()==0?0:d.GetTemp(0),npc.isFirstAttack());
            int expected=(after?0:CNPC.HATE_EVENT_CLOAK_FOCUS+10)+(hits==0?0:after?47:37);
            check(hate==expected && d.GetCount()==(after?hits:1), "death contribution mismatch");
            check(npc.isFirstAttack()==(!after || hits>0),"first strike");
            if(d.GetCount()>0) check(d.GetHateValue(0)==expected && d.GetTemp(0)==hits*37,"drop contribution");
        } finally {
            world.leaveAndRemoveObject(pc);
            world.leaveAndRemoveObject(npc);
        }
    }
    static void handle(CNPC npc) throws Exception {
        Method handle=CNpcAI.class.getDeclaredMethod("HandleEvent", CNPC.class,long.class);
        handle.setAccessible(true);
        handle.invoke(null, npc, System.currentTimeMillis());
    }

    static void checkReleased(CNPCEvent event) throws Exception {
        check(event.cha==null && event.next==null && event.epoch==0 && event.value==0, "lease reset");
        if (after) {
            check(((Number)CNPCEvent.class.getMethod("GetDamage").invoke(event)).intValue()==0, "damage reset");
            check(((Number)CNPCEvent.class.getMethod("GetEventID").invoke(event)).intValue()==0, "event ID reset");
        }
    }
    static void payload() throws Exception {
        var npc=monster();
        var source=monster();
        var events=new CNPCEvent[] {
            CreateSeeCreatureEvent(npc,source), CreateAttackedEvent(npc,source,Integer.MAX_VALUE),
            CreateClanAttackedEvent(npc,source,37), CreateHelpEvent(npc,source),
            CreateHateEvent(npc,source,-123), CreateInvisibilityEvent(npc,source)
        };
        int[] legacy={CNPC.HATE_EVENT_SIGHT, CNPC.HATE_EVENT_ATTACKED_TAG | CNPC.HATE_EVENT_DAMAGE_VALUE_MASK,
            CNPC.HATE_EVENT_CLAN_TAG | 37,CNPC.HATE_EVENT_GROUP_LINK,-123,CNPC.HATE_EVENT_INVISIBILITY};
        for(var event:events) check(npc.PostNpcEvent(event),"admission");
        var head=npc.TakeNpcEvents();
        var current=head;
        int[] offIds={5,1,22};
        for(int i=0;i<events.length;i++) {
            check(current==events[i] && current.value==legacy[i] && current.cha==source &&
                current.epoch==npc.npcEventEpoch(),"FIFO/legacy payload");
            if(after && i<3) {
                check(((Number)CNPCEvent.class.getMethod("GetEventID").invoke(current)).intValue()==offIds[i],"OFF id");
                check(((Number)CNPCEvent.class.getMethod("GetDamage").invoke(current)).intValue()==(i==1?16777215:i==2?37:0),"damage");
            }
            current=current.next;
        }
        check(current==null && npc.TakeNpcEvents()==null,"exact count");
        CNPCEvent.ReleaseChain(head);
        for(var event:events) checkReleased(event);
        System.out.println("PASS event order, legacy payload, clamped damage, chain release");
    }

    static void contributions(boolean live) throws Exception {
        var npc=monster();
        var source=monster();
        world.storeObject(source);
        try {
            npc._target=source;
            npc.setAttackHate(source,-10);
            npc.setClanHate(source,0);
            check(!npc.hasPendingHate(),"negative direct damage and zero clan not admitted");
            npc.setAttackHate(source,0);
            npc.setAttackHate(source,37);
            npc.setHate(source,-4);
            npc.setAttackHate(source,Integer.MAX_VALUE);
            if (live) handle(npc);
            else {
                npc.setClanHate(source,68);
                check(npc.PostNpcEvent(CreateHelpEvent(npc,source)),"help");
                check(npc.PostNpcEvent(CreateSeeCreatureEvent(npc,source)),"sight");
                check(npc.PostNpcEvent(CreateInvisibilityEvent(npc,source)),"invis");
                npc.setDead(true);
                CNpcAI.DrainDeathContribution(npc);
            }
            var h=npc.GetHateInfoListOrEmpty();
            var d=h.CopyDropSnapshot();
            check(h.GetHateValue(source)==16777215+37+10-4 && d.GetCount()==1 &&
                  d.GetTemp(0)==16777215+37 && d.GetHateValue(0)==h.GetHateValue(source),"legacy contribution sum");
            check(!npc.hasPendingHate(),"drained");
            System.out.println("PASS "+(live?"live":"death")+" hits 0,37,max, signed hate -4, first bonus retained");
        } finally {
            world.removeObject(source);
        }
    }
    static void sameBits(int raw, int previousHate, int previousDamage) {
        var npc=monster();
        var source=monster();
        npc.setFirstAttack(true);
        npc.setHate(source,raw);
        npc.setDead(true);
        CNpcAI.DrainDeathContribution(npc);
        var h=npc.GetHateInfoListOrEmpty();
        var d=h.CopyDropSnapshot();
        int expected=after?raw:previousHate;
        check(h.GetHateValue(source)==expected && d.GetCount()==(expected==0?0:1),"hate bits "+raw);
        if (d.GetCount()>0) check(d.GetHateValue(0)==expected && d.GetTemp(0)==(after?0:previousDamage), "damage bits");
        System.out.println("RESULT signed hate "+raw+" recorded="+h.GetHateValue(source)+" damage="+(d.GetCount()==0?0:d.GetTemp(0)));
    }

    static void lifecycle() throws Exception {
        var npc=monster();
        var source=monster();
        for (int i=1;i<=5000;i++) check(npc.PostNpcEvent(CreateHateEvent(npc,source,i)),"post");
        var head=npc.TakeNpcEvents();
        var e=head;
        for(int i=1;i<=5000;i++) {
            check(e!=null && e.cha==source && e.value==i,"overflow FIFO "+i);
            e=e.next;
        }
        check(e==null,"overrun");
        CNPCEvent.ReleaseChain(head);
        checkReleased(head);
        var stale=CreateAttackedEvent(npc,source,55);
        npc.setDead(true);
        var dead=CreateClanAttackedEvent(npc,source,51);
        check(!npc.PostNpcEvent(dead),"dead rejection");
        checkReleased(dead);
        npc.setDead(false);
        check(!npc.PostNpcEvent(stale),"epoch rejection");
        checkReleased(stale);
        npc.setHiddenStatus(CNPC.HIDDEN_STATUS_FLY);
        var hidden=CreateAttackedEvent(npc,source,49);
        check(!npc.PostNpcEvent(hidden),"hidden rejection");
        checkReleased(hidden);
        var alias=CreateHateEvent(npc,source,CNPC.HATE_EVENT_AIR_LAND);
        check(npc.PostNpcEvent(alias)==!after,"actual event kind controls hidden admission");
        CNPCEvent.ReleaseChain(npc.TakeNpcEvents());
        checkReleased(alias);
        var closed=CreateAttackedEvent(npc,source,53);
        npc.TakeDeathEvents();
        check(!npc.PostNpcEvent(closed),"closed rejection");
        checkReleased(closed);
        var constructor=CPet.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        var pet=constructor.newInstance();
        check(pet.PostNpcEvent(CreateHateEvent(pet,source,CPet.PET_ATTACK)),"pet attack");
        check(pet.PostNpcEvent(CreateHateEvent(pet,source,CPet.PET_PULL_BACK)),"pet recall");
        CNpcAI.DrainDeathContribution(pet);
        check(pet.GetHateInfoListOrEmpty().IsEmpty(),"pet command must not create hate");
        System.out.println("PASS 5000 FIFO, rejection, lease reset, pet orders excluded");
    }
    static void run() throws Exception {
        cloak(0,false); cloak(1,false); cloak(0,true); cloak(1,true);
        payload(); contributions(false); contributions(true);
        var npc=monster();
        var actor=monster();
        int[] edges={0,1,32767,32768,65535,65536,65537,0x7fffff,0x800000,0xfe0001,0xffffff,Integer.MAX_VALUE};
        for(int edge:edges) {
            for(CNPCEvent event:new CNPCEvent[]{CreateAttackedEvent(npc,actor,edge),CreateClanAttackedEvent(npc,actor,edge)}) {
                int expected=Math.min(edge,0xffffff);
                check((event.value&0xffffff)==expected,"legacy damage");
                if(after) {
                    event.value=0; // legacy mirror cannot change the authoritative damage
                    check(((Number)CNPCEvent.class.getMethod("GetDamage").invoke(event)).intValue()==expected,"unsigned damage");
                }
                CNPCEvent.Release(event);
                checkReleased(event);
            }
        }
        System.out.println("PASS damage boundaries and release, direct and clan");
        sameBits(CNPC.HATE_EVENT_SIGHT,0,0);
        sameBits(CNPC.HATE_EVENT_ATTACKED_TAG|48,48,48);
        sameBits(CNPC.HATE_EVENT_CLAN_TAG|82,0,0);
        lifecycle();
    }
    public static void main(String[] args) {
        after=args[0].equals("after");
        try {run(); System.out.println("PASS "+args[0]);}
        catch(Throwable t) {t.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
