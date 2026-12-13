import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.npc.ai.CNPCAIManager;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.CDesirePQ.*;

public final class ParameterAiCheck {
    static final String HEADER = "npcid\tattack_decay\tattack_boost\tskill_decay\tsight_attack\tattacked_scale\tclan_attacked_scale\n";
    static final String RULE = "1\t9.5\t431\t24\t310\t1400\t850\n";
    static final String PROPERTY = "rkern.npc_ai_param";
    static final Path FILE = Path.of("profile.tsv").toAbsolutePath();
    static Method find, read;
    static int serial = 96000;
    static final long T = System.currentTimeMillis() + 100000L;

    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    static CMonster actor(int id) {
        var template = new CNPCClassConst();
        template.set_hp(100);
        template.set_level(10);
        template.set_name("Probe");
        template.set_nameid("Probe");
        template.setImpl("CMonster");
        template.set_npcId(id);
        var creature = new CMonster(template);
        creature.setId(++serial);
        return creature;
    }

    static void score(CMonster actor, byte state, int id, float expected) throws Exception {
        int slot = (int) find.invoke(actor._desirePQ, state, id);
        check(slot >= 0);
        float got = (float) read.invoke(actor._desirePQ, slot);
        if (Float.floatToRawIntBits(expected)!=Float.floatToRawIntBits(got))
            throw new AssertionError("Expected " + expected + " got " + got);
    }

    static void test(CMonster npc, float sight, float attack, float clan,
            float boost, float decay, float skillDecay) throws Exception {
        var target = actor(2);
        npc._target = target;
        int id = target.getId();
        addSightAttack(npc, target, T);
        score(npc, PS_ATTACK, id, sight);
        check(topAttackTarget(npc,T)==target && activeAttackAuxFloat(npc)==boost);
        boostExecutedAttack(npc,target);
        boostExecutedAttack(npc,target);
        score(npc, PS_ATTACK, id, sight+boost);
        // Allocating the first unrelated skill must retain the attack's implicit bonus.
        check(addUseSkillDesire(npc,0,41,0,0,1,11,0,T));
        check(activeAttackAuxFloat(npc)==boost);
        check(removeUseSkillDesire(npc,0,41));
        check(topState(npc,T+4999)==PS_ATTACK);
        score(npc, PS_ATTACK, id, sight+boost);
        check(topState(npc,T+5000)==PS_ATTACK);
        score(npc, PS_ATTACK, id, sight+boost-decay);
        clear(npc);
        addAttacked(npc,target,0,T);
        score(npc, PS_ATTACK, id, 0);
        addAttacked(npc,target,50,T);
        score(npc, PS_ATTACK, id, attack/2);
        clear(npc);
        check(!addClanAttacked(npc,target,50,npc._desireCreatedAtMs+7000));
        check(npc._desirePQ==null);
        check(addClanAttacked(npc,target,50,npc._desireCreatedAtMs+7001));
        score(npc, PS_ATTACK, id, clan/2);
        clear(npc);
        check(addAttackDesire(npc,target,1,T));
        check(ensureAttackCandidate(npc,target,T) && ensureAttackCandidate(npc,target,T));
        score(npc, PS_ATTACK, id, sight);
        clear(npc);
        check(addAttackDesire(npc,target,2,true,50,13.5f,20,T));
        check(topAttackTarget(npc,T)==target && activeAttackAuxFloat(npc)==13.5f);
        check(addAttackDesire(npc,target,-1,T));
        check(topAttackTarget(npc,T)==target && activeAttackAuxFloat(npc)==boost);
        clear(npc);
        check(addUseSkillDesire(npc,0,42,0,0,100000,0,0,T));
        check(topState(npc,T+5000)==PS_USE_SKILL);
        score(npc, PS_USE_SKILL, 0, 100000-skillDecay);
        clear(npc);
    }

    static void stock(CMonster npc) throws Exception { test(npc,200,2000,600,300,6.6f,66000); }

    static void load(String data) throws Exception {
        Files.writeString(FILE,data);
        check(CNPCAIManager.LoadNPCAI()==6);
    }

    static void profiles(Path source) throws Exception {
        check(Files.readString(source.resolve("script/npc_ai_param.tsv")).startsWith(HEADER));
        System.setProperty(PROPERTY,FILE.toString());
        load("\uFEFF"+HEADER+"# opt in\n"+RULE);
        test(actor(1),310,1400,850,431,9.5f,24);
        stock(actor(2));

        var live = actor(1);
        var target = actor(2);
        live._target = target;
        addSightAttack(live,target,T);
        var second = actor(1);
        onNoDesire(second,T);
        var field=CDesirePQ.class.getDeclaredField("parameters");
        field.setAccessible(true);
        check(field.get(live._desirePQ)==field.get(second._desirePQ));
        load(HEADER+"1\t*\t400\t*\t*\t*\t*\n");
        check(topAttackTarget(live,T)==target && activeAttackAuxFloat(live)==431);
        addSightAttack(live,target,T);
        score(live,PS_ATTACK,target.getId(),620);
        clear(live);
        test(live,200,2000,600,400,6.6f,66000);

        // Invalid candidates must not publish either the tuning or the new event bindings.
        var special = Path.of("special.tsv").toAbsolutePath();
        String original=Files.readString(source.resolve("script/definitions/npc_ai.tsv"));
        String candidate=original.replace("\t90\t4\t200\t","\t90\t4\t321\t");
        check(!original.equals(candidate));
        Files.writeString(special,candidate);
        System.setProperty("rkern.definition.npc_ai",special.toString());
        int rejected=0;
        for(String data:new String[]{"", "bad\n", HEADER+RULE+RULE,
                HEADER+RULE.replace("1\t9.5","5095\t9.5"), HEADER+RULE.replace("1\t9.5","2147483647\t9.5"),
                HEADER+RULE.replace("9.5","NaN"), HEADER+RULE.replace("431","Infinity"),
                HEADER+RULE.replace("310","5"),HEADER+RULE.replace("850","-1"), HEADER+"1\t0\t0\n"}) {
            boolean invalid=false;
            try { load(data); } catch (IllegalArgumentException | IllegalStateException expected) { invalid=true; }
            check(invalid);
            rejected++;
            var fresh=actor(1);
            fresh._target=target;
            addSightAttack(fresh,target,T);
            check(topAttackTarget(fresh,T)==target && activeAttackAuxFloat(fresh)==400);
            check(waitMillis()==200);
        }
        load(HEADER);
        check(waitMillis()==321);
        stock(actor(1));
        System.clearProperty(PROPERTY);
        System.clearProperty("rkern.definition.npc_ai");
        check(CNPCAIManager.LoadNPCAI()==6 && waitMillis()==200);
        System.out.println("OBSERVATION custom profile, fallback, pinned queue, paired reload, rejected="+rejected);
    }

    static long waitMillis() {
        var guard=actor(707026);
        check(l1j.server.server.model.npc.ai.CNpcSpecialAction.CheckCondition(guard));
        return guard.getSleepTime();
    }

    public static void main(String[] args) {
        try {
            find=CDesirePQ.class.getDeclaredMethod("findKey",byte.class,int.class);
            read=CDesirePQ.class.getDeclaredMethod("valueAt",int.class);
            find.setAccessible(true);
            read.setAccessible(true);
            stock(actor(1));
            check(CNPCAIManager.LoadNPCAI()==6 && waitMillis()==200);
            stock(actor(1));
            if(Boolean.getBoolean("rkern.npcai")) profiles(Path.of(args[0]));
            System.out.println("PASS stock AI weights, 0 damage, 7s gate, 5s decay, explicit boost, immediate attack and blocked floor");
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
