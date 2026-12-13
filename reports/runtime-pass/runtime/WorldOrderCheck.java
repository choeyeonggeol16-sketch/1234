package l1j.server.server.model;

import com.sun.management.ThreadMXBean;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;

public final class WorldOrderCheck {
    static final int X=32768;
    static final ThreadMXBean ALLOC=(ThreadMXBean)ManagementFactory.getThreadMXBean();
    static final Comparator<CWorldObject> BY_ID=(a,b)->Integer.compareUnsigned(a.getId(),b.getId());
    static final ArrayList<CWorldObject> placed=new ArrayList<>();
    static MethodHandle sort;
    static CWorld world;
    static CMap map;
    static LocalWorldMap grid;
    static CWorldObject origin,target;
    static CLocation location;
    static long digest;
    static int checks;
    static volatile long sink;
    static final AssertionError ERROR=new AssertionError("forced error");
    static final IllegalStateException FAILURE=new IllegalStateException("forced failure");

    static void require(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
    }

    static CWorldObject object(int id,int x,int y){
        CWorldObject object=new CWorldObject();
        object.setId(id);
        object.SetPos(x,y,map);
        return object;
    }

    static void sorted(List<CWorldObject> actual,List<CWorldObject> expected){
        require(actual.size()==expected.size(),"size");
        for(int i=0;i<actual.size();i++)require(actual.get(i)==expected.get(i),"stable order");
    }

    static void compare(List<CWorldObject> actual,List<CWorldObject> expected){
        sorted(actual,expected);
        ++checks;
        digest=digest*31+actual.size();
        for(int i=0;i<actual.size();i++)digest=(digest^actual.get(i).getId())*1099511628211L;
    }

    static List<CWorldObject> direct(int n,int order) {
        List<CWorldObject> list=new ArrayList<>();
        for(int i=0;i<n;i++){
            int id=switch(i%7) {
                case 0->0;case 1->-1;case 2->Integer.MIN_VALUE;case 3->Integer.MAX_VALUE;
                case 4->-52;default->i;
            };
            list.add(object(id,X+1,X));
        }
        if(order==0)list.sort(BY_ID);
        if(order==1)list.sort(BY_ID.reversed());
        if(order==2)Collections.shuffle(list,new Random(n));
        if(order==3)for(int i=0;i<n;i++)list.get(i).setId(n-i);
        if(order==4)for(int i=0;i<n;i++)list.get(i).setId(-3);
        return list;
    }

    static void arrange(List<CWorldObject> input) {
        try {sort.invokeExact(input);}
        catch(RuntimeException|Error e){throw e;}
        catch(Throwable t){throw new AssertionError(t);}
    }

    static final class Trigger extends CWorldObject {
        int action;
        @Override public int getId(){
            int current=action;
            action=0;
            if(current==1){
                var expected=direct(128,2);
                var nested=new ArrayList<>(expected);
                expected.sort(BY_ID);
                arrange(nested);
                sorted(nested,expected);
            }
            if(current==2)throw FAILURE;
            if(current==3)throw ERROR;
            return super.getId();
        }
    }

    static void cleared() throws Exception {
        Field slot=CWorld.class.getDeclaredField("WORLD_ID_SORT");
        slot.setAccessible(true);
        Object scratch=((ThreadLocal<?>)slot.get(null)).get();
        Field active=scratch.getClass().getDeclaredField("inUse");
        active.setAccessible(true);
        require(!active.getBoolean(scratch),"scratch still active");
        Field refs=scratch.getClass().getDeclaredField("snapshot");
        refs.setAccessible(true);
        Object[] objects=(Object[])refs.get(scratch);
        require(objects.length<=512,"retention cap");
        for(Object o:objects)require(o==null,"retained object");
    }

    static void directChecks() throws Exception {
        for(int n:new int[]{0,1,2,30,31,32,33,63,64,65,127,128,255,256,511,512,513,1024}){
            for(int kind=0;kind<5;kind++){
                List<CWorldObject> list=direct(n,kind);
                var expected=new ArrayList<>(list);
                expected.sort(BY_ID);
                arrange(list);
                compare(list,expected);
            }
        }
        for(int action=1;action<=3;action++){
            List<CWorldObject> list=direct(200,2);
            Trigger trap=new Trigger();
            trap.setId(-1);
            list.set(97,trap);
            var expected=new ArrayList<>(list);
            expected.sort(BY_ID);
            trap.action=action;
            Throwable got=null;
            try{arrange(list);}catch(Throwable t){got=t;}
            require(got==(action==1?null:(action==2?FAILURE:ERROR)),"exception");
            if(action==1)compare(list,expected);
            require(trap.action==0,"trigger not hit");
            cleared();
        }
    }

    static void plant(int count,int kind) {
        for(CWorldObject old:placed)grid.leaveSilently(old);
        placed.clear();
        for(int i=0;i<count;i++){
            int id=kind==0?i+10:kind==1?count-i+10:kind==2?(i*7919+13)%100003+10:(i%2==0?-i-5:i+10);
            CWorldObject o=object(id,X+1,X);
            grid.enterSilently(o);
            placed.add(o);
        }
    }

    static void publicChecks() throws Exception {
        require(world.getVisibleLineObjects(origin,target)==null,"null line");
        require(world.getVisibleBoxObjects(origin,2,1,10)==null,"null box");
        world.getVisibleObjects(0).put(origin.getId(),origin);
        try{world.getVisibleBoxObjects(origin,2,-1,10);throw new AssertionError();}catch(IllegalArgumentException ok){}
        try{world.getVisibleBoxObjects(origin,8,1,10);throw new AssertionError();}catch(ArrayIndexOutOfBoundsException ok){}
        for(int n:new int[]{0,1,2,31,32,33,64,128,256,511,512,513,1024})for(int k=0;k<4;k++){
            plant(n,k);
            List<CWorldObject> expected=new ArrayList<>(placed);
            expected.sort(BY_ID);
            var independent=world.getVisibleObjects(origin);
            compare(independent,expected);
            compare(world.getVisibleLineObjects(origin,target),expected);
            compare(world.getVisibleBoxObjects(origin,2,2,10),expected);
            compare(world.getVisiblePoint(location,5),expected);
            compare(world.getVisiblePoint(origin,5),expected);
            var outer=world.borrowVisibleObjects(origin);
            try{
                compare(outer,expected);
                var line=world.borrowVisibleLineObjects(origin,target);
                try{compare(line,expected);}finally{world.releaseVisibleLineObjects(line);}
                var box=world.borrowVisibleBoxObjects(origin,2,2,10);
                try{compare(box,expected);}finally{world.releaseVisibleObjects(box);}
                compare(outer,expected);
            }finally{world.releaseVisibleObjects(outer);}
            compare(independent,expected);
            independent.clear();
            independent.add(target);
            compare(world.getVisibleObjects(origin),expected);
            cleared();
        }
        plant(128,2);
        List<CWorldObject> expected=new ArrayList<>(placed);
        expected.sort(BY_ID);
        CountDownLatch start=new CountDownLatch(1);
        AtomicReference<Throwable> failed=new AtomicReference<>();
        List<Thread> ts=new ArrayList<>();
        for(int t=0;t<6;t++){
            Thread worker=new Thread(()->{
                try {
                    start.await();
                    for(int i=0;i<500;i++){
                        var snapshot=world.borrowVisibleObjects(origin);
                        try{
                            sorted(world.getVisibleObjects(origin),expected);
                            sorted(snapshot,expected);
                        }finally{world.releaseVisibleObjects(snapshot);}
                    }
                    cleared();
                }catch(Throwable failure){failed.compareAndSet(null,failure);}
            });
            ts.add(worker);worker.start();
        }
        start.countDown();
        for(Thread t:ts)t.join();
        if(failed.get()!=null)throw new AssertionError(failed.get());
        System.out.printf("RESULT checks=%d concurrent=6000 digest=%016x%n",checks,digest);
    }

    static long exercise(boolean borrowed,int count) {
        long sum=0;
        for(int i=0;i<count;i++){
            List<CWorldObject> out=borrowed?world.borrowVisibleObjects(origin):world.getVisibleObjects(origin);
            try{sum+=out.size()+out.get(i%out.size()).getId();}
            finally{if(borrowed)world.releaseVisibleObjects(out);}
        }
        return sum;
    }

    static void profile(int n,int kind,boolean borrowed){
        plant(n,kind);
        int loops=Math.max(1400,250000/n);
        for(int i=0;i<3;i++)sink=exercise(borrowed,loops);
        long thread=Thread.currentThread().threadId();
        double[] elapsed=new double[5],bytes=new double[5];
        for(int i=0;i<5;i++){
            long alloc=ALLOC.getThreadAllocatedBytes(thread);
            long start=ALLOC.getCurrentThreadCpuTime();
            sink=exercise(borrowed,loops);
            elapsed[i]=(ALLOC.getCurrentThreadCpuTime()-start)/(double)loops;
            bytes[i]=(ALLOC.getThreadAllocatedBytes(thread)-alloc)/(double)loops;
        }
        Arrays.sort(elapsed);
        Arrays.sort(bytes);
        System.out.printf(Locale.ROOT,"BENCH %s n=%d order=%d cpuNs=%.1f B=%.1f sink=%d%n",borrowed?"borrow":"owned",n,kind,elapsed[2],bytes[2],sink);
    }

    static void run() throws Exception {
        sort=MethodHandles.privateLookupIn(CWorld.class,MethodHandles.lookup())
                .findStatic(CWorld.class,"sortByWorldId",MethodType.methodType(void.class,List.class));
        map=CWorldMap.getInstance().getMap((short)0);
        world=CWorld.getInstance();
        grid=world.getClusterGrid();
        origin=object(200005,X,X);
        target=object(200006,X+6,X);
        location=new CLocation(X,X,map);
        directChecks();
        publicChecks();
        ALLOC.setThreadAllocatedMemoryEnabled(true);
        for(int n:new int[]{31,32,128,512,513})profile(n,2,false);
        for(int kind:new int[]{0,1,2}) {
            if(kind<2)profile(128,kind,false);
            profile(128,kind,true);
        }
        plant(0,0);
        System.out.println("PASS");
    }
    public static void main(String[] args) {
        try{run();}catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
