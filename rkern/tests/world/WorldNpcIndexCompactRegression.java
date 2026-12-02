package l1j.server.server.model;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1NpcShopInstance;
import l1j.server.server.templates.L1Npc;
import sun.misc.Unsafe;

/** Direct production index regression without starting the game world or database. */
public final class WorldNpcIndexCompactRegression {
    private static final Unsafe U;
    private static final Field TEMPLATE_ID;
    static {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            U = (Unsafe) f.get(null);
            TEMPLATE_ID = L1Npc.class.getDeclaredField("_npcid");
            TEMPLATE_ID.setAccessible(true);
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    private static final class Npc extends L1NpcInstance {
        String name;
        L1Npc template;
        Npc() { super(null); }
        @Override public String getName() { return name; }
        @Override public L1Npc getNpcTemplate() { return template; }
    }
    private static final class Shop extends L1NpcShopInstance {
        String name;
        L1Npc template;
        Shop() { super(null); }
        @Override public String getName() { return name; }
        @Override public L1Npc getNpcTemplate() { return template; }
    }
    private static L1Npc template(int id) throws Exception {
        L1Npc t = (L1Npc) U.allocateInstance(L1Npc.class);
        TEMPLATE_ID.setInt(t,id);
        return t;
    }
    private static Npc npc(int id,String name,L1Npc t) throws Exception {
        Npc n = (Npc) U.allocateInstance(Npc.class);
        n.setId(id); n.name=name; n.template=t; return n;
    }
    private static Shop shop(int id,String name,L1Npc t) throws Exception {
        Shop n = (Shop) U.allocateInstance(Shop.class);
        n.setId(id); n.name=name; n.template=t; return n;
    }
    private static Map<?,?> map(CWorldNpcIndex index,String field) throws Exception {
        Field f=CWorldNpcIndex.class.getDeclaredField(field); f.setAccessible(true);
        return (Map<?,?>) f.get(index);
    }
    private static void check(boolean value,String message) {
        if(!value) throw new AssertionError(message);
    }
    private static void empty(CWorldNpcIndex index) throws Exception {
        check(index.all.isEmpty() && index.allShops.isEmpty(),"primary registries drained");
        check(map(index,"registrations").isEmpty() && map(index,"sharedKeys").isEmpty(),"registration keys drained");
        check(map(index,"names").isEmpty() && map(index,"shops").isEmpty(),"name buckets drained");
    }
    private static void boundaries() throws Exception {
        var index=new CWorldNpcIndex();
        var t=template(7); var other=template(7);
        var a=npc(-1,"Orc",t); var b=npc(0,"orc",t);
        var c=npc(Integer.MIN_VALUE,"ORC",other); var d=shop(1,"Orc",t);
        index.add(a); index.add(b); index.add(c); index.add(d);
        index.add(a);
        check(index.find("oRc")==b && index.find(7)==b && index.findShop("orc")==d,"unsigned first and shop filter");
        var before=index.findAll(7);
        check(before.equals(List.of(b,d,c,a)),"unsigned snapshot order");
        check(index.findAll(7)==before,"snapshot reuse");
        try { before.clear(); throw new AssertionError("mutable snapshot"); } catch (UnsupportedOperationException expected) {}
        b.name="ORC"; index.changed(b);
        check(index.findAll(7)==before,"case only update does not invalidate template");
        b.name="Renamed"; b.template=null; index.changed(b);
        check(index.find("renamed")==b && index.find(7)==d,"name and null template update");
        check(before.equals(List.of(b,d,c,a)),"old snapshot retained after mutation");
        TEMPLATE_ID.setInt(t,9); index.templateChanged(t,7);
        check(index.findAll(7).equals(List.of(c)) && index.findAll(9).equals(List.of(d,a)),"only changed prototype reindexed");
        c.template=t; index.changed(c);
        check(index.findAll(7).isEmpty() && index.findAll(9).equals(List.of(d,c,a)),"prototype replacement");
        c.name=null; index.changed(c);
        check(index.find("orc")==d,"null name removed");
        d.name="Store"; index.changed(d);
        check(index.findShop("orc")==null && index.findShop("store")==d,"shop rename");
        for(var n: List.of(a,b,c,d)) index.remove(n);
        index.remove(a);
        check(index.find(9)==null && index.findAll(9).isEmpty(),"last template member removed");
        empty(index);
    }
    private static void sharedAndChurn() throws Exception {
        var index=new CWorldNpcIndex();
        var t=template(900);
        int count=34523;
        Npc[] actors=new Npc[count];
        for(int i=0;i<count;i++) { actors[i]=npc(i+1,"Shared",t); index.add(actors[i]); }
        check(map(index,"registrations").size()==count && map(index,"sharedKeys").size()==1,"34523 equal keys share one object");
        var snapshot=index.findAll(900);
        check(snapshot.size()==count && snapshot.get(0)==actors[0] && snapshot.get(count-1)==actors[count-1],"large bucket");
        for(int i=count-1;i>=1;i--) index.remove(actors[i]);
        check(index.findAll(900).equals(List.of(actors[0])) && snapshot.size()==count,"singleton collapse and immutable old snapshot");
        index.remove(actors[0]); empty(index);
        System.out.println("PASS 34523 shared registration keys, large bucket growth/collapse and release");
    }
    private static void randomized() throws Exception {
        var index=new CWorldNpcIndex(); var random=new Random(20261202L);
        String[] names={null,"Orc","ORC","Elf","ELF","\u0130","i","\u212a","k"};
        L1Npc[] templates={null,template(0),template(2),template(2),template(-1)};
        Npc[] actors=new Npc[512]; boolean[] live=new boolean[actors.length];
        for(int i=0;i<actors.length;i++) actors[i]=npc(i%2==0?i:Integer.MIN_VALUE+i,"Orc",templates[1]);
        Comparator<L1NpcInstance> order=(a,b)->Integer.compareUnsigned(a.getId(),b.getId());
        for(int step=0;step<18000;step++) {
            int i=random.nextInt(actors.length); var actor=actors[i];
            switch(random.nextInt(4)) {
                case 0 -> { if(!live[i]) { index.add(actor); live[i]=true; } }
                case 1 -> { if(live[i]) { index.remove(actor); live[i]=false; } }
                case 2 -> { actor.name=names[random.nextInt(names.length)]; actor.template=templates[random.nextInt(templates.length)]; index.changed(actor); }
                case 3 -> { L1Npc t=templates[1+random.nextInt(templates.length-1)]; int old=t.get_npcId(); TEMPLATE_ID.setInt(t,random.nextInt(7)-3); index.templateChanged(t,old); }
            }
            int wanted=random.nextInt(7)-3; String name=names[1+random.nextInt(names.length-1)];
            var expected=new ArrayList<L1NpcInstance>(); L1NpcInstance first=null;
            for(int j=0;j<actors.length;j++) if(live[j]) {
                var n=actors[j];
                if(n.template!=null && n.template.get_npcId()==wanted) expected.add(n);
                if(n.name!=null && n.name.equalsIgnoreCase(name) && (first==null || order.compare(n,first)<0)) first=n;
            }
            expected.sort(order);
            check(expected.equals(index.findAll(wanted)),"random template membership at "+step);
            check(index.find(wanted)==(expected.isEmpty()?null:expected.get(0)),"random first at "+step);
            check(index.find(name)==first,"random name membership at "+step);
        }
        for(int i=0;i<actors.length;i++) if(live[i]) index.remove(actors[i]);
        empty(index);
        System.out.println("PASS 18000 randomized add/remove/rekey/prototype mutations");
    }
    private static void concurrent() throws Exception {
        var index=new CWorldNpcIndex(); var t=template(5);
        Npc[] actors=new Npc[256];
        for(int i=0;i<actors.length;i++) actors[i]=npc(i+1,"Crowd",t);
        var failure=new AtomicReference<Throwable>();
        Thread[] readers=new Thread[4];
        for(int i=0;i<readers.length;i++) {
            readers[i]=new Thread(()->{
                try { for(int j=0;j<40000;j++) {
                    var snapshot=index.findAll(5);
                    for(int k=1;k<snapshot.size();k++) check(Integer.compareUnsigned(snapshot.get(k-1).getId(),snapshot.get(k).getId())<0,"concurrent immutable snapshot order");
                    var n=index.find("Crowd"); if(n!=null) check(n.getId()>0,"valid first");
                }} catch(Throwable ex) { failure.compareAndSet(null,ex); }
            });
            readers[i].start();
        }
        for(int cycle=0;cycle<80;cycle++) {
            for(Npc n:actors) index.add(n);
            for(Npc n:actors) index.remove(n);
        }
        for(Thread reader:readers) reader.join();
        if(failure.get()!=null) throw new AssertionError(failure.get());
        empty(index);
        System.out.println("PASS concurrent immutable snapshots and lock-free first publication");
    }
    public static void main(String[] args) throws Exception {
        boundaries(); sharedAndChurn(); randomized(); concurrent();
        System.out.println("PASS CWorldNpcIndex compact storage regression");
    }
}
