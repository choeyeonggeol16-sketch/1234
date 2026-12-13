import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.templates.CNPCClassConst;

import static l1j.server.server.model.npc.ai.CDesirePQ.*;

public final class AiLiveCheck {
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation in) { inst = in; }
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static void measure(String name, CMonster npc) throws Exception {
        CDesirePQ queue = npc._desirePQ;
        long bytes = inst.getObjectSize(queue);
        int arrays = 0;
        for (Field field : CDesirePQ.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || !field.getType().isArray()) continue;
            check(field.getType().componentType().isPrimitive());
            field.setAccessible(true);
            Object array = field.get(queue);
            if (array != null) {
                bytes += inst.getObjectSize(array);
                arrays++;
            }
        }
        System.out.printf("SIZE %s bytes=%d arrays=%d%n", name, bytes, arrays);
    }
    private static CMonster actor(int id) {
        var template = new CNPCClassConst();
        template.set_hp(100);
        template.set_level(10);
        template.set_name("AI");
        template.set_nameid("AI");
        template.setImpl("CMonster");
        var actor = new CMonster(template);
        actor.setId(id);
        return actor;
    }
    private static final long NOW = 123000L;
    static void cycle(CMonster npc, CMonster target) {
        clear(npc);
        onNoDesire(npc,NOW);
        addSightAttack(npc,target,NOW);
        check(topAttackTarget(npc,NOW)==target);
        boostExecutedAttack(npc,target);
        check(topState(npc,NOW)==PS_ATTACK);
    }
    static void batch(CMonster npc, CMonster target) {
        var bean=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples=new long[5];
        for(int n=-2;n<samples.length;n++) {
            long start=bean.getCurrentThreadAllocatedBytes();
            for(int i=0;i<10000;i++) cycle(npc,target);
            if(n>=0)samples[n]=bean.getCurrentThreadAllocatedBytes()-start;
        }
        Arrays.sort(samples);
        System.out.println("ALLOC pqCycles bytes="+samples[2]+" cycles=10000 runs="+Arrays.toString(samples));
    }
    static int id(CCreature c) { return c==null ? 0 : c.getId(); }
    public static void main(String[] args) throws Exception {
        var npc=actor(4000);
        var first=actor(4001);
        npc._target=first;
        onNoDesire(npc,NOW);
        measure("patrol",npc);
        addSightAttack(npc,first,NOW);
        check(topAttackTarget(npc,NOW)==first);
        measure("beforeHit",npc);
        boostExecutedAttack(npc,first);
        measure("combat",npc);
        batch(npc,first);

        var world=CWorld.getInstance();
        var targets=new CMonster[97];
        for(int i=0;i<targets.length;i++){
            targets[i]=i==0 ? first : actor(4001+i);
            world.storeObject(targets[i]);
            check(world.findObject(targets[i].getId())==targets[i]);
        }
        // 200 + 300 once. A second boost must not overtake a fresh 501.
        boostExecutedAttack(npc,first);
        check(addAttackDesire(npc,targets[1],501,NOW));
        check(topAttackTarget(npc,NOW)==targets[1]);
        blockAttackForMoveAround(npc,targets[1],42,42);
        check(topAttackTarget(npc,NOW)==first);
        releaseBlockedAttackGateOnly(npc,targets[1]);
        check(removeAttack(npc,targets[1]));
        for(int i=1;i<targets.length;i++) check(addAttackDesire(npc,targets[i],1000+i,NOW));
        check(topAttackTarget(npc,NOW)==targets[96]);
        boostExecutedAttack(npc,targets[96]);
        measure("crowded97",npc);
        for(int i=96;i>=1;i--) {
            check(topAttackTarget(npc,NOW)==targets[i]);
            check(removeAttack(npc,targets[i]));
        }
        check(topAttackTarget(npc,NOW)==first);
        boostExecutedAttack(npc,first);
        check(addAttackDesire(npc,targets[1],501,NOW));
        check(topAttackTarget(npc,NOW)==targets[1]);
        removeAllAttack(npc);
        check(isMoveAroundTop(npc,NOW));
        check(addAttackDesire(npc,first,7,true,12,17.75f,-3,NOW));
        check(topAttackTarget(npc,NOW)==first);
        boostExecutedAttack(npc,first);
        check(activeAttackMoveType(npc)==7 && activeAttackFlag(npc)
                && activeAttackAuxFloat(npc)==17.75f && activeAttackAuxInt(npc)==-3);
        check(addAttackDesire(npc,targets[1],29,NOW));
        check(topAttackTarget(npc,NOW)==first);
        boostExecutedAttack(npc,first);
        check(addAttackDesire(npc,targets[1],1,NOW));
        check(topAttackTarget(npc,NOW)==targets[1]);
        check(removeAttack(npc,first));
        boostExecutedAttack(npc,targets[1]);
        targets[1].setCurrentHp(0);
        check(isMoveAroundTop(npc,NOW));
        targets[1].setCurrentHp(100);
        check(addAttackDesire(npc,first,6,NOW));
        check(topAttackTarget(npc,NOW)==first);
        check(isMoveAroundTop(npc,NOW+5000));
        for(int i=-128;i<128;i++){
            clear(npc);
            addImmediateDesire(npc,(byte)i,first.getId(),NOW);
            check(topState(npc,NOW)==(byte)i);
        }
        clear(npc);
        System.out.println("PASS initial and repeated boosts, blocked switch, 97 targets, custom flags, invalidation, decay, all 256 immediate codes");
        var rng = new Random(5522);
        var hash = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),hash));
        for(int i=0;i<12000;i++){
            long t=NOW+i*13L;
            var target=targets[rng.nextInt(targets.length)];
            int skill=rng.nextInt(16)+1;
            switch (rng.nextInt(20)) {
                case 0 -> removeAttack(npc,target);
                case 1 -> prioritizeMoveAroundAttacker(npc,target,t);
                case 2 -> promotePhysicalBlocker(npc,target,t);
                case 3 -> addUseSkillDesire(npc,0,skill,0,rng.nextInt(),rng.nextInt(1800),rng.nextFloat(),0,t);
                case 4 -> UseSkillFinished(npc,0,skill,rng.nextBoolean());
                case 5 -> blockAttackForMoveAroundRing(npc,target);
                case 6 -> releaseBlockedAttackGateOnly(npc,target);
                case 7 -> addAttackDesire(npc,target,-1.0f,t);
                case 8 -> addAttacked(npc,target,rng.nextInt(100),t);
                case 9 -> { if (rng.nextInt(7)==0) removeAllAttack(npc); }
                case 10 -> addAttackDesire(npc,target,rng.nextInt(),rng.nextBoolean(),rng.nextInt(700),rng.nextFloat()*600f,rng.nextInt(),t);
                default -> addSightAttack(npc,target,t);
            }
            out.writeByte(topState(npc,t));
            var top=topAttackTarget(npc,t);
            if ((i&1)==0) boostExecutedAttack(npc,top);
            out.writeInt(id(top));
            out.writeInt(id(GetTopDesire(npc,target.getId())));
            out.writeInt(activeSkillId(npc));
            out.writeInt(activeAttackMoveType(npc));
            out.writeBoolean(activeAttackFlag(npc));
            out.writeInt(Float.floatToRawIntBits(activeAttackAuxFloat(npc)));
            out.writeInt(activeAttackAuxInt(npc));
        }
        for(var t:targets) world.removeObject(t);
        System.out.println("PASS mixed actions=12000 SHA256="+HexFormat.of().formatHex(hash.digest()));
    }
}
