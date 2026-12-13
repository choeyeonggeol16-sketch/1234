import java.lang.management.ManagementFactory;
import java.util.*;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.model.quest.CQuestSystem.ScriptStep;

/** Check the player progress cache after loading and replay, without a database. */
public final class QuestServiceCheck {
    static final boolean updated = Boolean.getBoolean("rkern.services");
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static void invalid(CQuestSystem q, int... pairs) {
        try { q.applySnapshot(pairs); throw new AssertionError("invalid snapshot accepted"); }
        catch (IllegalArgumentException expected) { }
        check(q.get_step(25)==9 && q.get_step(255)==255);
    }

    static void boundaries() throws Exception {
        CQuestSystem q = new CQuestSystem(null);
        var rows = CQuestSystem.class.getDeclaredField("questRows");
        rows.setAccessible(true);
        q.applyCommittedStepIfLoaded(99, 1);
        q.applyCommittedScriptSteps(22, 1, new ScriptStep[]{new ScriptStep(23,0,1)});
        check(rows.get(q)==null);
        q.applySnapshot(new int[0]);
        check(q.get_step(1)==0 && q.get_step(-1)==0 && q.get_step(0)==0);
        for (int id=255;id>=1;--id) q.applyCommittedStepIfLoaded(id,id);
        for (int id=1;id<=255;id++) check(q.get_step(id)==id);
        check((rows.get(q) instanceof char[])==updated && q.isEnd(255));
        q.applyCommittedStepIfLoaded(25,9);
        invalid(q,(int[])null);
        invalid(q,1,2,3);
        invalid(q,0,9);
        invalid(q,-1,40);
        invalid(q,5,0,4,2,5,255);
        invalid(q,257,-100,2,3,257,9);
        q.applyCommittedScriptSteps(23,11,new ScriptStep[]{
                new ScriptStep(24,24,-1),new ScriptStep(25,9,255),new ScriptStep(26,26,0)});
        check(q.get_step(23)==11 && q.get_step(24)==24 && q.isEnd(25) && q.get_step(26)==0);
        q.applyCommittedStepIfLoaded(20,256);
        check(rows.get(q) instanceof long[] && q.get_step(20)==256 && q.isEnd(255));
        q.applyCommittedStepIfLoaded(259,Integer.MIN_VALUE);
        q.applyCommittedStepIfLoaded(41,Integer.MAX_VALUE);
        check(q.get_step(41)==Integer.MAX_VALUE && q.get_step(259)==Integer.MIN_VALUE);
        int[] pairs={255,255,1,1,192,4};
        q.applySnapshot(pairs);
        Arrays.fill(pairs,0);
        check(q.get_step(1)==1 && q.isEnd(255) && q.get_step(192)==4 && q.get_step(41)==0);
        check((rows.get(q) instanceof char[])==updated);
        q.applyCommittedStepIfLoaded(256,2);
        check(q.get_step(256)==2 && q.isEnd(255) && q.get_step(192)==4);
        q.applySnapshot(new int[]{3,255,Integer.MAX_VALUE,-1,255,2,2,Integer.MIN_VALUE});
        check(q.isEnd(3) && q.get_step(Integer.MAX_VALUE)==-1 && q.get_step(2)==Integer.MIN_VALUE);
        check(q.get_step(255)==2 && q.get_step(1)==0);
        System.out.println("PASS quest unloaded, empty, invalid and duplicate rows, signed steps, script completion and reset");
    }

    static void randomReplay() {
        CQuestSystem q = new CQuestSystem(null);
        Random rng = new Random(748);
        for (int round=0;round<100;round++) {
            TreeMap<Integer,Integer> expected = new TreeMap<>();
            int[] pairs = new int[2*rng.nextInt(120)];
            for (int i=0;i<pairs.length;i+=2) {
                int id;
                do { id=1+rng.nextInt(255); } while (expected.containsKey(id));
                int step=rng.nextInt(256);
                pairs[i]=id; pairs[i+1]=step;
                expected.put(id,step);
            }
            q.applySnapshot(pairs);
            for (int i=0;i<200;i++) {
                int id=1+rng.nextInt(i<150?255:450);
                int step=i<150?rng.nextInt(256):rng.nextInt();
                q.applyCommittedStepIfLoaded(id,step);
                expected.put(id,step);
                check(q.get_step(id)==step);
            }
            for (int i=0;i<=451;i++) check(q.get_step(i)==expected.getOrDefault(i,0));
        }
        System.out.println("PASS quest randomized snapshot and 20000 progress updates vs ordered map");
    }

    static void measure() throws Exception {
        var ids = new TreeSet<Integer>(Comparator.reverseOrder());
        for (var f:CQuestSystem.class.getDeclaredFields())
            if (f.getName().startsWith("QUEST_") && !f.getName().equals("QUEST_END"))
                ids.add(f.getInt(null));
        int[] pairs = new int[ids.size()*2];
        int pos=0;
        for (int id:ids) {
            pairs[pos++]=id;
            pairs[pos++]=id%2==0?255:id;
        }
        var q = new CQuestSystem(null);
        var meter = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        long[] samples=new long[5];
        for (int pass=-2;pass<samples.length;pass++) {
            long start=meter.getCurrentThreadAllocatedBytes();
            for (int i=0;i<2048;i++) q.applySnapshot(pairs);
            long used=meter.getCurrentThreadAllocatedBytes()-start;
            if (pass>=0) samples[pass]=used/2048;
        }
        Arrays.sort(samples);
        for (int i=0;i<pairs.length;i+=2) check(q.get_step(pairs[i])==pairs[i+1]);
        int bytes=ids.size()*(updated?2:8);
        check(updated?samples[2]<ids.size()*4:samples[2]>=bytes);
        System.out.printf("OBSERVATION quest ids=%d rowPayloadBytes=%d snapshotAllocatedBytes=%d%n",
                ids.size(),bytes,samples[2]);
        // A custom value in the last pair must not allocate a short-lived compact copy.
        pairs[pairs.length-1]=Integer.MIN_VALUE;
        for (int pass=-2;pass<samples.length;pass++) {
            long start=meter.getCurrentThreadAllocatedBytes();
            for (int i=0;i<2048;i++) q.applySnapshot(pairs);
            long used=meter.getCurrentThreadAllocatedBytes()-start;
            if (pass>=0) samples[pass]=used/2048;
        }
        Arrays.sort(samples);
        check(q.get_step(pairs[pairs.length-2])==Integer.MIN_VALUE);
        check(samples[2] >= ids.size()*8L && samples[2] <= ids.size()*8L+32L);
        System.out.println("OBSERVATION customQuestSnapshotBytes="+samples[2]);
        System.out.println("PASS quest standard ID constants, lookup, completion states and custom snapshot");
    }
    public static void main(String[] args) throws Exception {
        boundaries();
        randomReplay();
        measure();
    }
}
