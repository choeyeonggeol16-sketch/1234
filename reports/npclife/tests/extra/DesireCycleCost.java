import java.lang.management.ManagementFactory;
import java.util.Arrays;
import l1j.server.server.model.Instance.CMonster;
import static l1j.server.server.model.npc.ai.CDesirePQ.*;

/** Exact same queue, no new actors or actual time waits inside the measured loops. */
public final class DesireCycleCost {
    static final long T=200000L;
    static final int CYCLES=1000;
    static final com.sun.management.ThreadMXBean mx=ManagementFactory.getPlatformMXBean(
            com.sun.management.ThreadMXBean.class);
    static void check(boolean good) { if (!good) throw new AssertionError(); }

    static void cycle(CMonster npc, int count) {
        for (int i=1;i<=count;i++) DesireLifetimeCheck.skill(npc,0,i,100+i);
        check(topState(npc,T)==PS_USE_SKILL && activeSkillId(npc)==count);
        for (int i=count;i>=1;i--) check(UseSkillFinished(npc,0,i,true));
        check(isMoveAroundTop(npc,T));
    }
    static void measure(int count) throws Exception {
        var npc=DesireLifetimeCheck.actor(1000+count);
        cycle(npc,count);
        final var queue=npc._desirePQ;
        final long retained=DesireLifetimeCheck.bytes(npc);
        check((retained==0)==(DesireLifetimeCheck.AFTER && count>=32));
        final long[] samples=new long[5];
        for (int run=-2; run<samples.length; run++) {
            long start=mx.getCurrentThreadAllocatedBytes();
            for (int n=0;n<CYCLES;n++) cycle(npc,count);
            if (run>=0) samples[run]=mx.getCurrentThreadAllocatedBytes()-start;
        }
        check(npc._desirePQ==queue && isMoveAroundTop(npc,T+4999));
        long burst=DesireLifetimeCheck.bytes(npc);
        boolean releaseEveryTime=Boolean.getBoolean("rkern.prototype");
        check((burst==0)==(releaseEveryTime && count>=32));
        check(isMoveAroundTop(npc,T+5000));
        check(npc._desirePQ==queue && retained==DesireLifetimeCheck.bytes(npc));
        if (DesireLifetimeCheck.AFTER && !releaseEveryTime && count>=32) {
            // An active queue must not lose its remaining skills on a second decay boundary.
            for(int i=1;i<=count;i++) check(addUseSkillDesire(npc,0,i,0,DF_ONE_TIME_METHOD,
                    80000+i,0,0,T+5001));
            check(topState(npc,T+10000)==PS_USE_SKILL && activeSkillId(npc)==count);
            for(int i=count;i>=1;i--) check(UseSkillFinished(npc,0,i,true));
            check(DesireLifetimeCheck.bytes(npc)==0);
        }
        Arrays.sort(samples);
        System.out.println("MEASURE skills="+count+" idle="+retained+" burst="+burst+" allocatedPer1000="+samples[2]
                +" samples="+Arrays.toString(samples));
        clear(npc);
    }

    public static void main(String[] args) {
        try {
            for(int n:new int[]{1,16,31,32,63,64,97}) measure(n);
            System.out.println("PASS 7 queue sizes, 49000 fill-drain cycles, top skill, idle selection and queue reuse");
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
