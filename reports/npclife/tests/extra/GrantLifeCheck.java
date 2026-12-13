import java.lang.reflect.Field;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.thread.CIOThreadCallback;

/** Inspect owner entry, not outgoing client packets or the effect's damage. */
public final class GrantLifeCheck {
    static final boolean updated = Boolean.getBoolean("rkern.lifetime2");
    static final int HASTE=CSkillId.STATUS_HASTE;
    static int serial=17000;
    static final class Recorder extends CNPC {
        int grants;
        int removes;
        Recorder() {
            super(InboxLifetimeCheck.npc(13003).getNpcTemplate());
            setId(++serial);
            setMap((short)0);
            setX(32768);
            setY(32768);
        }
        @Override public void skillEffectSetFromOwner(int id,int millis) { grants++; }
        @Override public void skillEffectRemoveFromOwner(int id,boolean stop) { removes++; }
    }
    static byte op(String name) throws Exception {
        Field field=CIOThreadCallback.class.getDeclaredField("SKILL_OP_"+name);
        field.setAccessible(true);
        return field.getByte(null);
    }
    static void check(boolean expected,String label) {
        if (!expected) throw new AssertionError(label);
    }
    static void send(CNPC npc,String name) throws Exception {
        int id=switch(name) {
            case "ELEMENTAL_FALL_DOWN" -> 0;
            case "NPC_BERSERKERS" -> CSkillId.MOB_BERSERKERS;
            default -> HASTE;
        };
        check(InboxLifetimeCheck.server.postNpcSkill(npc,op(name),id,1000),name+" admission");
    }
    static void run() throws Exception {
        int stale=0;
        for(String name:new String[]{"SET","REPLACE","ELEMENTAL_FALL_DOWN","NPC_BERSERKERS"}) {
            Recorder actor=new Recorder();
            send(actor,name);
            actor.setDead(true);
            actor.setDead(false);
            actor.grants=actor.removes=0;
            check(!InboxLifetimeCheck.drain(),name+" old drain");
            check(actor.grants==(updated?0:1),name+" stale="+actor.grants);
            if(updated) check(actor.removes==0,name+" obsolete cleanup");
            stale+=actor.grants;
            actor.grants=actor.removes=0;
            send(actor,name);
            check(!InboxLifetimeCheck.drain() && actor.grants==1,name+" fresh");
        }
        System.out.println("OBSERVATION previous-life grant calls="+stale);
        for(String name:new String[]{"REMOVE_STOP","REMOVE_KILL"}) {
            Recorder n=new Recorder();
            send(n,name);
            n.setDead(true);
            n.setDead(false);
            n.removes=0;
            check(!InboxLifetimeCheck.drain() && n.removes==1,name);
        }
        System.out.println("PASS four queued NPC grant types, fresh entries and both owner removal modes");

        if (updated) {
            // Only check the admission decision for the pet payment handoff.
            var constructor=CPet.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            var pet=constructor.newInstance();
            var eventType=Class.forName("l1j.server.server.model.npc.ai.CNPCServer$CorpseEvent");
            var makeEvent=eventType.getDeclaredConstructor();
            makeEvent.setAccessible(true);
            Object lease=makeEvent.newInstance();
            var current=InboxLifetimeCheck.server.getClass().getDeclaredMethod("currentSkill",eventType);
            current.setAccessible(true);
            var npc=eventType.getDeclaredField("npc");
            var generation=eventType.getDeclaredField("generation");
            var operation=eventType.getDeclaredField("skillOp");
            npc.setAccessible(true);
            generation.setAccessible(true);
            operation.setAccessible(true);
            try {
                npc.set(lease,pet);
                generation.setInt(lease,pet.npcEventEpoch()-1);
                operation.setByte(lease,op("SET"));
                check((boolean)current.invoke(null,lease),"pet SET handoff");
                operation.setByte(lease,op("REPLACE"));
                check(!(boolean)current.invoke(null,lease),"pet REPLACE");
            } finally {
                npc.set(lease,null);
                generation.setInt(lease,0);
                operation.setByte(lease,(byte)0);
            }
            System.out.println("OBSERVATION pet handoff predicate SET=true REPLACE=false");
        }
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable t) {t.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
