package l1j.server.server.model;

import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.types.Point;

/** Compare sorted cell traversal to a separate model, including map identity and swap removal. */
public final class PlayerIndexCheck {
    static final boolean updated=Boolean.getBoolean("rkern.world");
    static final CMap A=map(0), B=map(0), C=map(9);
    static final int X=32768, MAX=(1<<19)-1;
    static final LocalWorldMap grid=new LocalWorldMap();
    static final NavigableMap<Long,List<User>> cells=new TreeMap<>();
    static MessageDigest digest;
    static int checks, id=200000;
    static CMap map(int number) {
        return new CTileMap(number,new byte[64][64],X-32,X-32,
                false,true,true,true,true,true,true,true,true,true,true,false);
    }
    static void check(boolean v) { if (!v) throw new AssertionError(); }
    static <T extends CWorldObject> T at(T o,CMap map,int x,int y) {
        o.setId(++id); o.SetPos(x,y,map); return o;
    }
    static long key(CMap map,int x,int y) {
        return ((long)map.getId()<<32)|((long)(x>>>3)<<16)|(y>>>3);
    }
    static long key(CWorldObject u) { return key(u.getMap(),u.getX(),u.getY()); }
    static void add(User u) {
        grid.enterSilently(u);
        cells.computeIfAbsent(key(u),k->new ArrayList<>()).add(u);
    }
    static void removeModel(User u) {
        var group=cells.get(key(u));
        int pos=group.indexOf(u);
        check(pos>=0);
        User tail=group.removeLast();
        if (pos<group.size()) group.set(pos,tail);
        if (group.isEmpty()) cells.remove(key(u));
    }
    static void remove(User u) { removeModel(u); grid.leaveSilently(u); }
    static void move(User u,CMap map,int x,int y) {
        boolean transfer=key(u)!=key(map,x,y);
        if (transfer) removeModel(u);
        synchronized (u) { grid.movePcSilently(u,x,y,map); }
        if (transfer) cells.computeIfAbsent(key(u),k->new ArrayList<>()).add(u);
    }
    static void mix(int value) {
        for (int shift=0;shift<32;shift+=8) digest.update((byte)(value>>>shift));
    }
    static void ordered(List<? extends CWorldObject> got,List<User> expected) {
        if (got.size()!=expected.size()) throw new AssertionError("check "+checks+" got "+got.size()+" expected "+expected.size());
        mix(got.size());
        for(int i=0;i<got.size();i++) {
            check(got.get(i)==expected.get(i));
            mix(got.get(i).getId());
        }
        ++checks;
    }
    static void verify(CWorldObject origin,int radius) {
        int x=origin.getX(),y=origin.getY();
        var expected=new ArrayList<User>();
        for (var group:cells.values()) for(User u:group) {
            if (u.getMap()!=origin.getMap() || u.getId()==origin.getId()) continue;
            if (radius<0 ? Point.isInScreen(x,y,u.getX(),u.getY())
                    : Math.max(Math.abs(x-u.getX()),Math.abs(y-u.getY()))<=radius)
                expected.add(u);
        }
        ordered(grid.queryNearbyPlayers(origin,radius),expected);
        check(grid.hasNearbyPlayer(origin,radius)==!expected.isEmpty());
    }

    static Object get(Object owner,String name) throws Exception {
        var f=owner.getClass().getDeclaredField(name);
        f.setAccessible(true); return f.get(owner);
    }
    static void empty() throws Exception {
        check(cells.isEmpty() && grid.getCellCount()==0);
        check(((Map<?,?>)get(grid,"_moveBroadcastCells")).isEmpty());
        if (updated) {
            Object index=get(grid,"playerDensity");
            for (Object stripe:(Object[])get(index,"stripes"))
                check(((Map<?,?>)get(stripe,"bits")).isEmpty());
        }
    }

    // Sight reconciliation first collects numeric-map cells, including terrain aliases.
    static void sight(int minX,int maxX,int minY,int maxY) throws Exception {
        Method m=Arrays.stream(LocalWorldMap.class.getDeclaredMethods())
                .filter(v->v.getName().equals("collectSightRect")).findFirst().orElseThrow();
        m.setAccessible(true);
        var got=new ArrayList<CWorldObject>();
        m.invoke(grid,0,minX,maxX,minY,maxY,0,4095,4096,4096,4097,
                true,false,-1L,-1L,-1,got);
        var expected=new ArrayList<User>();
        for(var group:cells.values()) for(User u:group) {
            int cx=u.getX()>>>3,cy=u.getY()>>>3;
            if(u.getMap().getId()==0 && minX<=cx && cx<=maxX && minY<=cy && cy<=maxY
                    && !(4095<=cx && cx<=4096 && 4096<=cy && cy<=4097)) expected.add(u);
        }
        ordered(got,expected);
    }

    static void mixed() throws Exception {
        var random=new Random(88371);
        var users=new ArrayList<User>();
        var ground=new ArrayList<CItem>();
        CMap[] terrains={A,B,C};
        int[] edges={0,1,7,8,503,504,511,512,513,1023,1024,X-1,X,X+1,MAX-8,MAX};
        for (int v:edges) {
            for (var t:terrains) {
                var u=at(new User(),t,v,v);
                add(u); users.add(u);
            }
        }
        for(int i=0;i<450;i++) {
            int x=X-72+random.nextInt(144), y=X-72+random.nextInt(144);
            var item=at(new CItem(),A,x,y);
            grid.enterSilently(item); ground.add(item);
            if(i%2==0) {
                var u=at(new User(),terrains[i%3],x,y);
                add(u); users.add(u);
            }
        }
        var eye=at(new CWorldObject(),A,X,X);
        int[] radii={0,1,7,8,9,15,19,20,-1,22,31,55,64,2000,Integer.MAX_VALUE};
        for(var t:terrains) for(int edge:edges) {
            eye.SetPos(edge,edge,t);
            for(int radius:radii) verify(eye,radius);
        }
        for(int i=0;i<1800;i++) {
            var u=users.get(random.nextInt(users.size()));
            int x=X-60+random.nextInt(120), y=X-60+random.nextInt(120);
            if (i%11==0) { remove(u); u.SetPos(x,y,A); add(u); }
            else move(u,terrains[random.nextInt(3)],x,y);
            verify(u,radii[i%radii.length]);
            if(i%30==0) {
                sight(4091,4100,4092,4101);
                sight(0,65535,0,65535);
            }
        }
        for(User u:users) remove(u);
        check(grid.getCellCount()>0);
        verify(eye,Integer.MAX_VALUE);
        for(CItem item:ground) grid.leaveSilently(item);
        empty();
        System.out.println("PASS mixed cells, map identity, screen bounds, 1800 moves, ordinary and wide sight skips");
    }

    static void staleAndCrowded() throws Exception {
        var crowd=new ArrayList<User>();
        for (int i=0;i<2050;i++) {
            User u=at(new User(),A,X,X);
            add(u); crowd.add(u);
        }
        var eye=crowd.getFirst();
        var got=new ArrayList<User>();
        for(int size:new int[]{2050,2049,2048,1025,1024,128,96,95,4}) {
            while(crowd.size()>size) remove(crowd.removeLast());
            verify(eye,-1); verify(eye,Integer.MAX_VALUE);
            sight(0,65535,0,65535);
            check(grid.collectMoveBroadcastPlayers(eye,got)==(size<=1024));
            if(size>1024) {
                check(got.isEmpty());
                grid.collectCanonicalMoveBroadcastPlayers(eye,got);
            }
            ordered(got,crowd.subList(1,size));
            User old=crowd.getLast();
            var stale=at(new User(),A,X,X);
            stale.setId(old.getId());
            grid.enterSilently(stale);
            grid.leaveSilently(stale);
            verify(eye,-1);
            var replacement=at(new User(),A,X,X);
            replacement.setId(old.getId());
            replacement.setName("replacement");
            var world=CWorld.getInstance();
            world.storeObject(replacement);
            try {
                check(world.findObject(old.getId())==replacement);
                grid.enterSilently(replacement);
                removeModel(old);
                cells.get(key(eye)).add(replacement);
                crowd.set(size-1,replacement);
                grid.leaveSilently(old);
                verify(eye,-1);
            } finally { remove(crowd.removeLast()); world.removeObject(replacement); }
        }
        for(User u:crowd) remove(u);
        empty();
        System.out.println("PASS 2050 same-cell players, oversized fallback, dense transitions, replacement and stale leave");
    }

    static final class Hook extends User {
        Runnable callback;
        @Override public CMap getMap() {
            Runnable f=callback;
            callback=null;
            if(f!=null) f.run();
            return super.getMap();
        }
    }
    static int stripe(long key) throws Exception {
        Method m=LocalWorldMap.class.getDeclaredMethod("canonicalStripeIndex",long.class);
        m.setAccessible(true);
        return (int)m.invoke(null,key);
    }

    // The object-only destination belongs to the original canonical walk but
    // not the first indexed key set. Move mid-scan on other lock stripes.
    static void broadRetry() throws Exception {
        var trigger=at(new Hook(),A,X-2048,X);
        int held=stripe(key(trigger));
        int oldX=X, newX=X+1024;
        while (stripe(key(A,oldX,X))==held) oldX+=8;
        while (stripe(key(A,newX,X))==held) newX+=8;
        check(trigger.getX()<oldX && oldX<newX);
        var mover=at(new User(),A,oldX,X);
        var item=at(new CItem(),A,newX,X);
        var eye=at(new CWorldObject(),A,X,X);
        final int destination=newX;
        add(trigger);
        add(mover);
        grid.enterSilently(item);
        trigger.callback=()->move(mover,A,destination,X);
        ordered(grid.queryNearbyPlayers(eye,Integer.MAX_VALUE),List.of(trigger,mover));
        check(trigger.callback==null && mover.getX()==destination);

        // A retried visibility rectangle must preserve the previous prefix.
        move(mover,A,oldX,X);
        var prefix=at(new User(),B,0,0);
        ArrayList<CWorldObject> got=new ArrayList<>() {
            boolean once=true;
            @Override public boolean add(CWorldObject o) {
                if(once && o==trigger) {
                    once=false;
                    move(mover,A,destination,X);
                }
                return super.add(o);
            }
        };
        got.add(prefix);
        Method m=Arrays.stream(LocalWorldMap.class.getDeclaredMethods())
                .filter(v->v.getName().equals("collectSightRect")).findFirst().orElseThrow();
        m.setAccessible(true);
        m.invoke(grid,0,0,65535,0,65535,-1,0,0,0,0,true,false,-1L,-1L,-1,got);
        ordered(got,List.of(prefix,trigger,mover));
        check(mover.getX()==destination);
        remove(trigger);
        remove(mover);
        grid.leaveSilently(item);
        empty();
        System.out.println("PASS mid-scan arrival in object-only cell, wide player result and sight prefix");
    }

    // Distinct Y slots in a shared 64-bit word. Compare at barriers only, so
    // deterministic ordering does not rely on any thread winning the race.
    static void concurrent() throws Exception {
        int threads=8, rounds=100;
        var peers=new ArrayList<User>();
        var workers=Executors.newFixedThreadPool(threads);
        var tasks=new ArrayList<Future<?>>();
        var step=new CyclicBarrier(threads+1);
        var eye=at(new CWorldObject(),A,X,X);
        try {
            for(int n=0;n<threads;n++) {
                int slot=n;
                var u=at(new User(),A,X,X+n*8);
                peers.add(u);
                tasks.add(workers.submit(()->{
                    for(int r=0;r<rounds;r++) {
                        step.await(10,TimeUnit.SECONDS);
                        u.SetPos(X,X+slot*8,A);
                        grid.enterSilently(u);
                        step.await(10,TimeUnit.SECONDS);
                        step.await(10,TimeUnit.SECONDS);
                        synchronized(u) { grid.movePcSilently(u,X,X-(slot+1)*8,A); }
                        step.await(10,TimeUnit.SECONDS);
                        step.await(10,TimeUnit.SECONDS);
                        grid.leaveSilently(u);
                        step.await(10,TimeUnit.SECONDS);
                    }
                    return null;
                }));
            }
            for(int round=0;round<rounds;round++) {
                for(int phase=0;phase<3;phase++) {
                    step.await(10,TimeUnit.SECONDS);
                    var live=grid.queryNearbyPlayers(eye,58);
                    check(peers.containsAll(live) && new HashSet<>(live).size()==live.size());
                    step.await(10,TimeUnit.SECONDS);
                    List<User> expected=phase==0 ? peers : phase==1 ? peers.reversed() : List.of();
                    ordered(grid.queryNearbyPlayers(eye,64),expected);
                    ordered(grid.queryNearbyPlayers(eye,Integer.MAX_VALUE),expected);
                    check(grid.hasNearbyPlayer(eye,-1)==(phase!=2));
                    for(int i=0;i<threads;i++) {
                        int y=X+(phase==1 ? -i-1 : i)*8;
                        eye.SetPos(X,y,A);
                        ordered(grid.queryNearbyPlayers(eye,8),expected.stream()
                                .filter(p->Math.abs(p.getY()-y)<=8).toList());
                    }
                    eye.SetPos(X,X,A);
                    if(phase==2) empty();
                }
            }
            for(var task:tasks) task.get(10,TimeUnit.SECONDS);
        } finally { workers.shutdownNow(); }
        System.out.println("PASS 8 writers sharing a column, 100 enter/move/leave rounds, quiescent index reclamation");
    }

    public static void main(String[] args) {
        try {
            digest=MessageDigest.getInstance("SHA-256");
            mixed();
            staleAndCrowded();
            broadRetry();
            concurrent();
            System.out.println("PASS player order checks="+checks+" sha256="+HexFormat.of().formatHex(digest.digest()));
        } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
