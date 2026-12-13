package l1j.server.server.model.character.itemreuse;
import java.nio.file.Path;
import java.util.Arrays;
import l1j.server.server.model.character.skill.CSkillReuseDelay;

public final class DelayTime {
    static volatile long sink;
    static long trial(SharedReuseDelaysOfItems items, CSkillReuseDelay skills, int n) {
        long total=0;
        for(int i=0;i<300_000;i++) {
            int id=1+(i&(n-1));
            total+=items.GetReuseRemainTime(id);
            if(skills.isActive(id)) total+=1;
        }
        return total;
    }
    public static void main(String[] args) throws Exception {
        var cpu=java.lang.management.ManagementFactory.getThreadMXBean();
        var data=DelayLiveCheck.spells(Path.of(args[0]));
        for(int n : new int[]{1,8}) {
            var skills=new CSkillReuseDelay();
            var items=new SharedReuseDelaysOfItems();
            for(int i=0;i<n;i++) {
                skills.tryStart(data.get(i));
                items.UseDelayShareItem(i+1,Integer.MAX_VALUE);
            }
            long[] samples=new long[9];
            for(int i=-4;i<samples.length;i++) {
                long start=cpu.getCurrentThreadCpuTime();
                sink=trial(items,skills,n);
                if(i>=0) samples[i]=cpu.getCurrentThreadCpuTime()-start;
            }
            Arrays.sort(samples);
            System.out.printf("%d %.3f%n",n,samples[4]/300000.0);
        }
    }
}
