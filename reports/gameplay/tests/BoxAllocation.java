package boxcheck;
import java.lang.invoke.*;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import com.sun.management.ThreadMXBean;
import l1j.server.Config;
import l1j.server.server.model.item.L1TreasureBox;
import l1j.server.server.model.Instance.L1PcInstance;

/** Measure one unannounced reward with unchanged lists. No network calls or transaction work. */
public class BoxAllocation {
    static MethodHandle call(boolean baseline) throws Exception {
        String pkg = "l1j.server.server.model.item.";
        Class<?> notice = Class.forName(pkg + (baseline ? "L1TreasureBox$TreasureNotice" : "RandomBoxItemAnnouncer$Announcement"));
        var ctor = notice.getDeclaredConstructor(int.class, int.class, String.class, String.class, boolean.class);
        ctor.setAccessible(true);
        var reward = ctor.newInstance(1, 40308, "name", "name", true);
        var box = new L1TreasureBox();
        var type = Class.forName(pkg+"L1TreasureBox$TYPE");
        var field = type.getField("RANDOM");
        field.setAccessible(true);
        Object random = field.get(null);
        Field mode = L1TreasureBox.class.getDeclaredField("_type");
        mode.setAccessible(true);
        mode.set(box,random);
        Method method = baseline
            ? L1TreasureBox.class.getDeclaredMethod("announceCommitted",L1PcInstance.class,int.class,notice,boolean.class,boolean.class)
            : Class.forName(pkg+"RandomBoxItemAnnouncer").getDeclaredMethod("broadcast",L1PcInstance.class,int.class,type,notice);
        method.setAccessible(true);
        var handle = MethodHandles.lookup().unreflect(method);
        return baseline ? MethodHandles.insertArguments(handle, 0, box, null, 871231, reward, false, false)
                        : MethodHandles.insertArguments(handle, 0, null, 871231, random, reward);
    }
    public static void main(String[] args) throws Throwable {
        var mx=(ThreadMXBean)ManagementFactory.getThreadMXBean();
        if (!mx.isThreadAllocatedMemoryEnabled()) mx.setThreadAllocatedMemoryEnabled(true);
        Config.BossAreaDropBossIds3="871231,871232,871233,871234";
        Config.BossAreaDropBossIds2="20049,20050,222306,222304,20271,41148";
        var one=call(args[0].equals("before"));
        for(int i=0;i<30000;i++) one.invokeExact();
        int n=100000;
        long begin=mx.getCurrentThreadAllocatedBytes();
        for(int i=0;i<n;i++) one.invokeExact();
        long bytes=mx.getCurrentThreadAllocatedBytes()-begin;
        System.out.printf("%s configured miss, boxes=4 rewards=6 n=%d allocationBytes=%d perCall=%.3f%n",
                args[0],n,bytes,(double)bytes/n);
    }
}
