import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;

/** Exercise the actual index and HTTP JSON encoder without starting the HTTP server or a DB. */
public final class MarketLiveCheck {
    static final boolean AFTER=Boolean.getBoolean("rkern.community");
    static final String PKG="l1j.server.server.appcenter.";
    static Constructor<?> index, listing, shop;
    static Method publish, find, json;
    static MessageDigest hash;
    static volatile Object sink;
    static int pages;
    static void check(boolean ok,String msg) { if(!ok) throw new AssertionError(msg); }
    static void setup() throws Exception {
        var type=Class.forName(PKG+"AppCenterMarketIndex");
        var service=Class.forName(PKG+"AppCenterService");
        index=type.getDeclaredConstructor();
        listing=Class.forName(PKG+"AppCenterService$Market").getDeclaredConstructors()[0];
        shop=Class.forName(PKG+"CPrivateStoreMarket$Shop").getDeclaredConstructors()[0];
        publish=type.getDeclaredMethod("publish",CWorld.class,List.class,List.class);
        find=type.getDeclaredMethod("find",String.class,String.class,int.class);
        json=service.getDeclaredMethod("markets",type,Map.class);
        for(var a:List.of(index,listing,shop,publish,find,json)) a.setAccessible(true);
        hash=MessageDigest.getInstance("SHA-256");
    }
    static Object row(int owner,int order,int i) throws Exception {
        String name=switch(i%5) {case 0 -> "룬 Stone"; case 1 -> "Rune Stone"; default -> "RuneStone";};
        return listing.newInstance(name,"Trader"+(i%3),i%7,i%2,1,100L+(i%4),1L+i,
                owner+1,order,6000+i,owner,order);
    }
    static List<Object> npc(int n) throws Exception {
        var rows=new ArrayList<>();
        for(int i=0;i<n;i++) rows.add(row(0,i,n-i));
        return rows;
    }
    static List<?> query(Object idx,String term,String type,int limit) throws Exception {
        return (List<?>)find.invoke(idx,term,type,limit);
    }
    static void compare(Object idx) throws Exception {
        for(String term:List.of("stone","rune stone","룬 s","absent")) {
            for(String type:List.of("","0","1")) {
                List<?> full=query(idx,term,type,30001);
                for(int page=1;page<=10;page++) {
                    int end=20*page;
                    List<?> first=query(idx,term,type,end+1);
                    check(first.equals(full.subList(0,Math.min(end+1,full.size()))),"order or page mismatch");
                    String text=(String)json.invoke(null,idx,Map.of("q",term,"page",String.valueOf(page),"type",type));
                    check(text.endsWith("\"more\":"+(full.size()>end)+"}"),"page flag");
                    hash.update(text.getBytes(StandardCharsets.UTF_8));
                    pages++;
                }
                int size=full.size();
                full.clear();
                check(query(idx,term,type,30001).size()==size,"caller mutated published index");
            }
        }
    }
    static long measure(Object idx,String term,int limit) throws Exception {
        var bean=(ThreadMXBean)ManagementFactory.getThreadMXBean();
        if(!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long tid=Thread.currentThread().threadId(), best=Long.MAX_VALUE;
        for(int pass=0;pass<4;pass++) {
            long start=bean.getThreadAllocatedBytes(tid);
            for(int r=0;r<400;r++) sink=query(idx,term,"",limit);
            long used=bean.getThreadAllocatedBytes(tid)-start;
            if(pass>0) best=Math.min(best,used);
        }
        return Math.round(best/400.0);
    }
    static void run(boolean directory) throws Exception {
        Object idx=index.newInstance();
        var world=CWorld.getInstance();
        var updates=new ArrayList<>();
        var users=new ArrayList<User>();
        for(int i=0;i<14;i++) {
            User u=new User();
            u.setId(805001+i); u.setName("Trader"+i); world.storeObject(u);
            users.add(u);
            var offers=new ArrayList<>();
            for(int j=0;j<14;j++) offers.add(row(u.getId(),j,i*14+j+1));
            updates.add(shop.newInstance(u.getId(),world.smartIdOf(u),directory,offers));
        }
        var source=npc(1024);
        publish.invoke(idx,world,updates,source);
        source.clear();
        check(query(idx,"stone",null,30001).size()==1220,"detached publication");
        compare(idx);
        if (!directory) {
            long first=measure(idx,"stone",21), deep=measure(idx,"stone",201);
            System.out.println("OBSERVATION marketPage1Bytes="+first);
            System.out.println("OBSERVATION marketPage10Bytes="+deep);
            check((deep<2800)==AFTER,"unexpected search allocation");
        }
        updates.clear();
        for(User u:users) {
            world.removeObject(u);
            updates.add(shop.newInstance(u.getId(),0L,false,List.of()));
        }
        publish.invoke(idx,world,updates,npc(47));
        check(query(idx,"stone",null,30001).size()==47,"stale private store after removal");
        compare(idx);
        var capped=npc(30000);
        capped.add(listing.newInstance("A special row","Vendor",0,0,1,1L,1L,0,0,77,0,30000));
        publish.invoke(idx,world,null,capped);
        check(query(idx,"special",null,21).isEmpty(),"cap applied after sorting");
        publish.invoke(idx,world,null,List.of());
        check(query(idx,"stone",null,21).isEmpty(),"stale NPC rows");
    }
    public static void main(String[] args) {
        try {
            setup(); run(false); run(true);
            System.out.println("PASS market pages="+pages+" sha256="+HexFormat.of().formatHex(hash.digest()));
            System.out.println("PASS market tie order, filter, page limits, caller isolation and closure");
        } catch(Throwable failure) {failure.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
