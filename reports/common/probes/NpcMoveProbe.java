package l1j.server.server.model;
import java.lang.management.ManagementFactory;
import java.util.*;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.map.*;
import l1j.server.server.templates.CNPCClassConst;
public final class NpcMoveProbe {
    static final int X=32768;
    static final com.sun.management.ThreadMXBean alloc=
        (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    static final long thread=Thread.currentThread().threadId();
    static CWorld world;
    static LocalWorldMap grid;
    static CMap map;
    static CMonster npc;
    static final ArrayList<User> pcs=new ArrayList<>();
    static int serial=710000;
    static volatile int checksum;
    static boolean raw;
    static final ArrayList<User> reuse=new ArrayList<>(1100);
    static void require(boolean condition,String name) {
        if(!condition)throw new AssertionError(name);
    }
    static User add(int dx,int dy) {
        User pc=new User();
        pc.setId(++serial);pc.SetPos(X+dx,X+dy,map);grid.enterSilently(pc);pcs.add(pc);
        return pc;
    }
    static void clear() {
        for(User pc:pcs)grid.leaveSilently(pc);
        pcs.clear();
    }
    static void plant(int count,boolean clump) {
        clear();
        for(int i=0;i<count;i++) add(clump?1:(i*73%19)-5,clump?2:(i*37%17)-4);
    }
    static void same(List<User> a,List<User> b,String label) {
        require(a.size()==b.size(),label+" count "+a.size()+" vs "+b.size());
        for(int i=0;i<a.size();i++)require(a.get(i)==b.get(i),label+" order "+i);
    }
    static int compare(String label,Boolean fastExpected) {
        ArrayList<User> slow=new ArrayList<>(),fast=new ArrayList<>();
        grid.queryNearbyPlayers(npc,-1,slow);
        boolean accepted=grid.collectMoveBroadcastPlayers(npc,fast);
        if(fastExpected!=null)require(accepted==fastExpected,label+" accepted="+accepted);
        if(!accepted) {
            require(fast.isEmpty(),label+" stale results");
            grid.collectCanonicalMoveBroadcastPlayers(npc,fast);
        }
        same(slow,fast,label);
        var a=world.borrowVisiblePlayerFast(npc,-1);
        try {
            var b=world.borrowMoveBroadcastPlayers(npc);
            try {same(a,b,label);same(a,slow,label);}
            finally {world.releaseVisiblePlayerFast(b);}
        } finally {world.releaseVisiblePlayerFast(a);}
        return fast.size();
    }
    static void correctness() {
        require(compare("empty",true)==0,"empty");
        var pc=add(1,2);
        require(compare("one",true)==1,"one");
        CMap other=map.copyMap(7),clone=map.copyMap(0);
        npc.SetPos(X,X,other);
        require(compare("npc changing map",false)==0,"pending NPC");
        grid.relocateSilently(npc);require(compare("other region",true)==0,"other region");
        synchronized(pc){grid.movePcSilently(pc,X+1,X,other);}
        require(compare("other PC",true)==1,"other pc");
        npc.SetPos(X,X,map);grid.relocateSilently(npc);
        synchronized(pc){grid.movePcSilently(pc,X+1,X,clone);}
        require(compare("same id different terrain",true)==0,"instance");
        synchronized(pc){grid.movePcSilently(pc,X+1,X,map);}
        pc.SetPos(X+1,X,other);compare("unstable viewer",false);
        pc.SetPos(X+1,X,map);
        grid.leaveSilently(npc);compare("unpublished npc",false);grid.enterSilently(npc);
        clear();
        Random random=new Random(20261214);
        for(int i=0;i<224;i++) add(random.nextInt(63)-31,random.nextInt(63)-31);
        for(int i=0;i<512;i++) {
            User actor=pcs.get(i%pcs.size());
            synchronized(actor){grid.movePcSilently(actor,X+random.nextInt(63)-31,X+random.nextInt(63)-31,i%7==0?other:map);}
            npc.SetPos(X+random.nextInt(33)-16,X+random.nextInt(33)-16,map);
            grid.relocateSilently(npc);
            compare("move "+i,true);
        }
        npc.SetPos(X+4,X+4,map);grid.relocateSilently(npc);
        clear();
        System.out.println("PASS exact identity/order empty, unpublished, map transition, terrain generation, 512 moves");
    }
    static double[] measure(boolean fast,int count) {
        int sum=0;
        long bytes=alloc.getThreadAllocatedBytes(thread),start=System.nanoTime();
        for(int i=0;i<count;i++) {
            List<User> list;
            if(raw) {
                list=reuse;
                if(fast) {
                    if(!grid.collectMoveBroadcastPlayers(npc,list))grid.collectCanonicalMoveBroadcastPlayers(npc,list);
                } else grid.queryNearbyPlayers(npc,-1,list);
            } else list=fast?world.borrowMoveBroadcastPlayers(npc):world.borrowVisiblePlayerFast(npc,-1);
            try {
                int n=list.size();sum+=n;
                if(n!=0)sum+=list.get(i%n).getId();
            }finally{if(raw)list.clear();else world.releaseVisiblePlayerFast(list);}
        }
        long dt=System.nanoTime()-start;
        bytes=alloc.getThreadAllocatedBytes(thread)-bytes;
        checksum=sum;
        return new double[]{dt/(double)count,bytes/(double)count};
    }
    static double median(double[] values){Arrays.sort(values);return values[values.length/2];}
    static void trial(String name,int count,boolean clump,int loops,int reps) {
        plant(count,clump);
        require(compare(name,count<=1024)==count,name+" expected recipients");
        int warm=Math.max(2500,loops/2);
        for(int i=0;i<2;i++) {measure(false,warm);measure(true,warm);}
        double[] normal=new double[reps],trial=new double[reps],a=new double[reps],b=new double[reps],ratio=new double[reps];
        for(int i=0;i<reps;i++) {
            boolean first=(i&1)>0;
            var x=measure(first,loops);int verify=checksum;
            var y=measure(!first,loops);require(checksum==verify,"checksum");
            normal[i]=(first?y:x)[0];trial[i]=(first?x:y)[0];
            a[i]=(first?y:x)[1];b[i]=(first?x:y)[1];
            ratio[i]=trial[i]/normal[i];
        }
        System.out.printf(Locale.ROOT,"%-15s n=%4d fast=%5s ns/op=%8.1f -> %8.1f pairedMedianRatio=%5.2f B/op=%7.1f -> %7.1f loops=%d pairs=%d%n",
                name,count,count<=1024,median(normal),median(trial),median(ratio),median(a),median(b),loops,reps);
    }
    static void run(String[] args) {
        int reps=args.length==0?5:Integer.parseInt(args[0]);
        raw=args.length>1 && args[1].equals("raw");
        System.out.println(raw?"REUSED public canonical vs snapshot+fallback, identical 1100-capacity list":"WORLD borrowVisiblePlayerFast vs borrowMoveBroadcastPlayers, both released");
        world=CWorld.getInstance();grid=world.getClusterGrid();
        map=CWorldMap.getInstance().getMap((short)0);
        var t=new CNPCClassConst();
        t.set_npcId(45123);t.set_name("test");t.set_nameid("test");t.setImpl("CMonster");t.set_hp(250);t.set_level(10);
        npc=new CMonster(t);npc.setId(++serial);npc.SetPos(X+4,X+4,map);grid.enterSilently(npc);
        correctness();
        trial("empty",0,false,60000,reps);
        trial("single",1,false,50000,reps);
        trial("few",6,false,40000,reps);
        trial("few-clustered",6,true,40000,reps);
        trial("normal",32,false,20000,reps);
        trial("dense",160,false,7000,reps);
        trial("threshold",512,false,2600,reps);
        trial("heavy",600,false,1800,reps);
        trial("limit",1024,false,900,reps);
        trial("over-all",1025,false,850,reps);
        trial("over-cell",1025,true,850,reps);
        clear();
        System.out.println("PASS recipient counts, order, 1024/1025 boundary, both fallback paths");
    }
    public static void main(String[] args){
        try{run(args);}catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
