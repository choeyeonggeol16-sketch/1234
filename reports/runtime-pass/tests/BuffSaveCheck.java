package l1j.server.server.datatables;

import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.SkillEffectContainer;
import l1j.server.server.model.character.skill.SkillEffectContainer.ActiveSnapshot;
import l1j.server.server.model.character.skill.CSkillInfo;
import static l1j.server.server.model.character.skill.CSkillId.*;
import static l1j.server.server.datatables.CharBuffTable.*;

public final class BuffSaveCheck {
    static volatile int[] escape;
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static long pack(int id, int seconds) { return (long)id<<32 | Integer.toUnsignedLong(seconds); }
    static int[] reference(ActiveSnapshot a) {
        var out=new ArrayList<Integer>();
        var matches=new ArrayList<Integer>();
        for(int id:buffSkill) {
            matches.clear();
            for(long effect:a.effects()) if((int)(effect>>>32)==id) matches.add((int)effect);
            matches.sort(Integer::compareUnsigned);
            for(int duration:matches) {
                out.add(id); out.add(duration);
                out.add(id==BERSERKERS ? (a.supportBerserkers()?CSkillInfo.BERSERKERS_SUPPORT_VARIANT:0)
                        : (id==SHAPE_CHANGE||id==POLY_RING_MASTER) ? a.spriteId():0);
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }
    static void history() {
        var random = new Random(39191);
        var input = new ArrayList<Integer>();
        for(int id:buffSkill) input.add(id);
        input.add(Integer.MIN_VALUE);
        input.add(Integer.MAX_VALUE);
        for(int i=0;i<450;i++) {
            Collections.shuffle(input, random);
            long[] data=new long[random.nextInt(input.size()+1)];
            for(int j=0;j<data.length;j++) data[j]=pack(input.get(j),random.nextInt(2500000));
            if(i%4==0 && data.length>=3) {
                data[0]=pack(BERSERKERS,7); data[1]=pack(BERSERKERS,-1); data[2]=pack(BERSERKERS,0);
            }
            var snapshot=new ActiveSnapshot(data, 27015, (i&1)==0);
            var clone=data.clone();
            check(Arrays.equals(reference(snapshot), orderBuffRows(snapshot)));
            check(Arrays.equals(clone,data));
        }
    }
    static SkillEffectContainer install(User pc) throws Exception {
        var effects = new SkillEffectContainer(pc);
        var field = CCreature.class.getDeclaredField("_skillEffects");
        field.setAccessible(true);
        field.set(pc,effects);
        return effects;
    }
    static final class Player extends User {
        Runnable onRead;
        @Override public int getCurrentSpriteId() {
            if(onRead!=null) {var r=onRead; onRead=null; r.run();}
            return 1827;
        }
    }
    static void snapshots() throws Exception {
        var pc=new Player();
        check(GetInfectedSkillsToDBSave(pc).length==0);
        var e=install(pc);
        e.put(Integer.MIN_VALUE,9999); e.put(SHAPE_CHANGE,32000);
        e.put(POLY_RING_MASTER,0); e.putBerserkers(24000,true);
        e.put(ERASE_MAGIC,15000);
        e.put(1234567,1000);
        var first=GetInfectedSkillsToDBSave(pc);
        var expected=reference(e.snapshotActive(id->true,SHAPE_CHANGE,POLY_RING_MASTER));
        check(Arrays.equals(first,expected));
        check(e.claimWard(ERASE_MAGIC)>0);
        pc.onRead=()->{e.putBerserkers(43000,false);e.put(SHAPE_CHANGE,18000);pc.publishTransform(9967);};
        var revised=GetInfectedSkillsToDBSave(pc);
        check(pc.onRead==null);
        check(Arrays.equals(revised, reference(e.snapshotActive(id->true,SHAPE_CHANGE,POLY_RING_MASTER))));
        check(!Arrays.equals(first,revised) && Arrays.equals(first,expected));
        Arrays.fill(revised,0);
        check(Arrays.equals(first,expected));
    }
    static void concurrency() throws Exception {
        var pool=Executors.newFixedThreadPool(4);
        try {
            var tasks=new ArrayList<Future<?>>();
            for(int i=0;i<4;i++) {
                int id=buffSkill[i];
                tasks.add(pool.submit(()->{
                    for(int j=1;j<=4000;j++) {
                        var a=new ActiveSnapshot(new long[]{pack(id,j)},0,false);
                        int[] rows=orderBuffRows(a);
                        check(rows[0]==id && rows[1]==j && rows[2]==0);
                    }
                }));
            }
            for(var t:tasks)t.get();
        } finally {pool.shutdownNow();}
    }
    static void measure(int n) throws Exception {
        var pc=new User();
        var effects=install(pc);
        var ids=new ArrayList<Integer>();
        for(int id:buffSkill)ids.add(id);
        Collections.shuffle(ids,new Random(3743));
        for(int i=0;i<n;i++)effects.put(ids.get(i),1000*(i+1));
        effects.put(1777777,7000);
        int[] expected=reference(effects.snapshotActive(id->true,SHAPE_CHANGE,POLY_RING_MASTER));
        var mx=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples=new long[5], times=new long[5];
        int loops=5000;
        for(int run=-3;run<5;run++){
            long prior=mx.getCurrentThreadAllocatedBytes();
            long start=System.nanoTime();
            for(int i=0;i<loops;i++)escape=GetInfectedSkillsToDBSave(pc);
            long elapsed=System.nanoTime()-start;
            long allocated=mx.getCurrentThreadAllocatedBytes()-prior;
            if(run>=0){ samples[run]=allocated; times[run]=elapsed; }
            check(Arrays.equals(escape,expected));
        }
        Arrays.sort(samples); Arrays.sort(times);
        System.out.printf("OBSERVATION saved=%d bytesPerCapture=%d nanosPerCapture=%d runs=%d%n",
            n,samples[2]/loops,times[2]/loops,loops);
    }
    public static void main(String[] args) {
        try {
            history(); snapshots(); concurrency();
            try (var async = Executors.newVirtualThreadPerTaskExecutor()) {
                async.submit(() -> {
                    check(Thread.currentThread().isVirtual());
                    history();
                    snapshots();
                    return null;
                }).get();
            }
            System.out.println("PASS virtual thread snapshot, duplicate order and revision retry");
            for(int n:new int[]{0,1,8,32,128,buffSkill.length})measure(n);
            System.out.println("PASS buff order, duplicated IDs, shape and ring, Berserkers, ward claims, revision retry, immutable output, 16000 parallel captures");
        } catch(Throwable x) { x.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
