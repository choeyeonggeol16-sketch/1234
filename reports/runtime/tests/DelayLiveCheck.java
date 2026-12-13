package l1j.server.server.model.character.itemreuse;

import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Modifier;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.character.skill.CSkillReuseDelay;
import l1j.server.server.model.character.skill.MagicSkillNumbers;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CEtcItem;
import l1j.server.server.templates.CSkillData;

public final class DelayLiveCheck {
    static Instrumentation inst;
    public static void premain(String options, Instrumentation agent) { inst = agent; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static final int MAX = Integer.MAX_VALUE;
    static final MagicSkillNumbers NUM = new MagicSkillNumbers(0,0,0,0,0,0);

    // The first 65 entries live for the maximum duration to keep JVM scheduling
    // outside the skill assertions. Other rows cover invalid and expired spells.
    static List<CSkillData> spells(Path root) throws Exception {
        var lines = Files.readAllLines(root.resolve("script/definitions/skills.tsv"));
        var fields = lines.get(3).split("\t",-1);
        var columns = Arrays.asList(lines.get(1).substring(9).split("\t",-1));
        var fixture = Path.of("delay.tsv").toAbsolutePath();
        var rows = new ArrayList<String>(List.of(lines.get(1),"@keys"));
        int[] ids = {0, -2, 7, 7, MAX, 81};
        int[] delays = {MAX, MAX, 0, -1, 1, 1};
        for (int i=0;i<65+ids.length;i++) {
            fields[columns.indexOf("skill_id")] = ""+(i<65 ? i==64 ? MAX : i+1 : ids[i-65]);
            fields[columns.indexOf("reuseDelay")] = ""+(i<65 ? MAX : delays[i-65]);
            rows.add(String.join("\t",fields));
        }
        Files.write(fixture,rows);
        System.setProperty("rkern.definition.delay",fixture.toString());
        var result=new ArrayList<CSkillData>();
        try(var data=CDefinitionScript.open("delay")) {
            while(data.next()) result.add(new CSkillData(data,NUM));
        }
        check(result.size()==71);
        return result;
    }

    static long size(Object target) throws Exception {
        long n=inst.getObjectSize(target);
        for (var f:target.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType().isArray()) {
                f.setAccessible(true);
                Object a=f.get(target);
                if (a!=null) n+=inst.getObjectSize(a);
            }
        }
        return n;
    }

    static void calls(List<CSkillData> data) throws Exception {
        var skills=new CSkillReuseDelay();
        var items=new SharedReuseDelaysOfItems();
        long empty=size(skills)+size(items);
        check(!skills.tryStart(data.get(65)) && !skills.tryStart(data.get(66)));
        check(skills.tryStart(data.get(67)) && skills.tryStart(data.get(68)) && !skills.isActive(7));
        items.UseDelayShareItem(null);
        check(!items.UseDelayShareItem(0,1) && !items.UseDelayShareItem(-1,1) && !items.UseDelayShareItem(1,0));
        check(size(skills)+size(items)==empty);
        System.out.println("SIZE empty bytes="+empty);
        for (int i=0;i<65;i++) {
            var spell=data.get(i);
            int id=spell.getSkillId();
            check(skills.tryStart(spell) && skills.isActive(id) && !skills.tryStart(spell));
            check(items.UseDelayShareItem(id,MAX) && !items.UseDelayShareItem(id,MAX) && items.GetReuseRemainTime(id)>0);
            if(i==0 || i==1 || i==3 || i==7 || i==64) {
                System.out.printf("SIZE both%d bytes=%d skill=%d item=%d%n",i+1,size(skills)+size(items),size(skills),size(items));
            }
        }
        check(!skills.tryStart(data.get(67)) && !skills.tryStart(data.get(68)));
        for (int i=0;i<65;i++) {
            int id=data.get(i).getSkillId();
            check(skills.isActive(id) && items.GetReuseRemainTime(id)>0);
        }
        skills.clear();
        items.RemoveReuseDelayAll();
        check(!skills.isActive(MAX) && items.GetReuseRemainTime(MAX)==0 && size(skills)+size(items)==empty);
        check(skills.tryStart(data.get(69)) && skills.tryStart(data.get(70)));
        long oldSize=size(skills);
        long timeout=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        while (skills.isActive(MAX) || skills.isActive(81)) {
            if(System.nanoTime()-timeout>0) throw new AssertionError("expired skills");
            Thread.sleep(1);
        }
        check(skills.tryStart(data.get(0)) && skills.tryStart(data.get(64)) && size(skills)==oldSize);
        var def=new CEtcItem();
        def.set_delayid(8); def.set_delaytime(MAX); def.setType2(1);
        var item=new CItem(def);
        items.UseDelayShareItem(item);
        check(items.GetReuseRemainTime(8)==0);
        def.setType2(0);
        items.UseDelayShareItem(item);
        check(items.GetReuseRemainTime(8)>0);
        items.RemoveReuseDelayAll();
        check(items.GetReuseRemainTime(8)==0);
        System.out.println("PASS invalid input, item template, active and expired retries, 65 live IDs, clear and refill");
    }

    static void simulated() throws Exception {
        var state=new SharedReuseDelaysOfItems();
        var oracle=new HashMap<Integer,Long>();
        var rng=new Random(342988);
        var digest=MessageDigest.getInstance("SHA-256");
        var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest));
        long now=Long.MAX_VALUE-400_000;
        check(state.useAt(MAX,1,now));
        check(state.remainingAt(MAX,now+999_999)==1 && state.remainingAt(MAX,now+1_000_000)==0);
        check(!state.useAt(MAX,MAX,now+999_999) && state.useAt(MAX,MAX,now+1_000_000));
        check(state.remainingAt(MAX,now+1_000_000)==MAX);
        state.RemoveReuseDelayAll();
        for (int n=0;n<50_000;n++) {
            if (n%197==0) { state.RemoveReuseDelayAll(); oracle.clear(); }
            int group=rng.nextInt(37)-2;
            int millis=n%17==0 ? MAX : rng.nextInt(10)-2;
            now+=rng.nextInt(1_100_000);
            boolean allow=group>0 && millis>0 && oracle.getOrDefault(group,now)-now<=0;
            if (allow) oracle.put(group,now+millis*1_000_000L);
            check(state.useAt(group,millis,now)==allow);
            out.writeBoolean(allow);
            for (int id=0;id<35;id++) {
                long left=oracle.getOrDefault(id,now)-now;
                long value=state.remainingAt(id,now);
                check(value==(left<=0 ? 0 : (left+999_999)/1_000_000));
                out.writeLong(value);
            }
        }
        System.out.printf("PASS wraparound, rounding, remove, refill, 50000 operations SHA256=%s%n",HexFormat.of().formatHex(digest.digest()));
    }

    static void race(CSkillData spell) throws Exception {
        var skills=new CSkillReuseDelay();
        var items=new SharedReuseDelaysOfItems();
        try (var pool=Executors.newFixedThreadPool(8)) {
            for(int n=0;n<100;n++) {
                skills.clear();
                items.RemoveReuseDelayAll();
                var start=new CyclicBarrier(8);
                Callable<Integer> work=() -> {
                    start.await(10,TimeUnit.SECONDS);
                    int win=skills.tryStart(spell) ? 1 : 0;
                    start.await(10,TimeUnit.SECONDS);
                    return win+(items.UseDelayShareItem(19,MAX)?100:0);
                };
                int wins=0;
                for(var f:pool.invokeAll(Collections.nCopies(8,work))) wins+=f.get();
                check(wins==101 && skills.isActive(spell.getSkillId()) && items.GetReuseRemainTime(19)>0);
            }
        }
        System.out.println("PASS 8 concurrent writers, 100 rounds, one winner for each deadline");
    }

    static volatile Object sink;
    static void allocation(List<CSkillData> data) {
        var bean=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] delta=new long[5];
        for (int n=-2;n<5;n++) {
            long start=bean.getCurrentThreadAllocatedBytes();
            for (int k=0;k<10_000;k++) {
                var skills=new CSkillReuseDelay();
                var items=new SharedReuseDelaysOfItems();
                for (int i=0;i<7;i++) {
                    check(skills.tryStart(data.get(i)) && items.UseDelayShareItem(i+1,MAX));
                }
                sink=skills;
                sink=items;
            }
            if(n>=0) delta[n]=bean.getCurrentThreadAllocatedBytes()-start;
        }
        Arrays.sort(delta);
        System.out.println("ALLOC growth bytes="+delta[2]+" samples="+Arrays.toString(delta));
    }

    public static void main(String[] args) throws Exception {
        var data=spells(Path.of(args[0]));
        calls(data);
        simulated();
        race(data.get(0));
        allocation(data);
    }
}
