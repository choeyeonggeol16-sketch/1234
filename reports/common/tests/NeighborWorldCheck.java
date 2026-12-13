package l1j.server.server.model;
import java.lang.reflect.Method;
import java.util.*;
import l1j.server.Config;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.map.*;
import l1j.server.server.model.npc.spawn.group.CMobGroupSpawn;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.CSpawnUtil;

/** Runs unchanged on both builds. Real trap/group decisions and frame unwinding during effect deletion. */
public final class NeighborWorldCheck {
    static final int X=32768;
    static final int[] ranges={Integer.MIN_VALUE,-2,-1,0,1,3,8,19,20,21,22,23,47,1000,Integer.MAX_VALUE};
    static int next=401000;
    static CWorld world;
    static LocalWorldMap grid;
    static CMap map,other,clone;
    static int cases,triggers,inactive,waiting;
    static long digest=1;
    static Method trapDecision,groupDecision;
    static Trap trap;
    static CMonster mob;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static CNPCClassConst template(String kind){
        var t=new CNPCClassConst();
        t.set_npcId(45123);t.set_name(kind);t.set_nameid(kind);t.setImpl(kind);
        t.set_hp(250);t.set_level(10);
        return t;
    }
    static final class Trap extends CMobTrap {
        int deletes;
        Trap(){super(template("CMobTrap"));}
        @Override public void deleteMe(){deletes++;}
    }
    static <T extends CWorldObject> T position(T obj,int dx,int dy,CMap terrain) {
        obj.setId(++next);obj.SetPos(X+dx,X+dy,terrain);return obj;
    }
    static void move(User pc,int dx,int dy,CMap terrain){
        synchronized(pc){grid.movePcSilently(pc,X+dx,X+dy,terrain);}
    }
    static void decisions() throws Exception {
        boolean displayed=!world.getVisiblePlayer(mob).isEmpty();
        boolean passable=mob.getMap().isInMap(mob.getX(),mob.getY()) && mob.getMap().isPassable(mob.getX(),mob.getY());
        boolean occupies=!world.getVisiblePlayer(trap,0).isEmpty();
        for(int radius:ranges) {
            Config.PC_RECOGNIZE_RANGE=radius;
            boolean recognized=!world.getRecognizePlayer(trap).isEmpty();
            boolean active=recognized && occupies;
            boolean expectedStop=!recognized || occupies;
            int spawns=CSpawnUtil.calls,removed=trap.deletes;
            boolean stop=(boolean)trapDecision.invoke(trap);
            boolean spawned=CSpawnUtil.calls!=spawns;
            check(stop==expectedStop && spawned==active && CSpawnUtil.calls-spawns==(active?3:0)
                    && trap.deletes-removed==(active?1:0),"trap mismatch "+radius+" case="+cases);
            boolean ordinary=(boolean)groupDecision.invoke(CMobGroupSpawn.getInstance(),mob,false);
            boolean forced=(boolean)groupDecision.invoke(CMobGroupSpawn.getInstance(),mob,true);
            check(ordinary==(passable&&!displayed) && forced==passable,"group mismatch "+radius+" case="+cases);
            check(world.hasRecognizePlayerFast(mob)==displayed,"screen predicate");
            check((radius>=-1 && grid.hasNearbyPlayer(trap,radius))==recognized,"recognize predicate");
            if(active)triggers++;else if(stop)inactive++;else waiting++;
            digest=31*digest+(spawned?1:0)+(stop?2:0)+(ordinary?4:0)+(forced?8:0);
            cases++;
        }
    }
    static void presence()throws Exception {
        trap=position(new Trap(),0,0,map);
        mob=position(new CMonster(template("CMonster")),0,0,map);
        check(map.isPassable(X,X),"passable fixture");
        trapDecision=CMobTrap.class.getDeclaredMethod("onTrapAi");
        groupDecision=CMobGroupSpawn.class.getDeclaredMethod("isDoSpawn",CNPC.class,boolean.class);
        trapDecision.setAccessible(true);groupDecision.setAccessible(true);
        decisions();
        var pc=position(new User(),0,0,map);
        grid.enterSilently(pc);
        // Every offset across and around the asymmetric screen boundary.
        for(int dx=-24;dx<=24;dx++)for(int dy=-24;dy<=24;dy++){move(pc,dx,dy,map);decisions();}
        move(pc,0,0,clone);decisions();
        move(pc,0,0,other);decisions();
        move(pc,0,0,map);decisions();
        mob.SetPos(X+200,X+200,map);decisions();mob.SetPos(X,X,map);
        var second=position(new User(),-6,2,map);
        grid.enterSilently(second);
        var third=position(new User(),6,2,map);
        grid.enterSilently(third);
        var rng=new Random(0x631);
        for(int i=0;i<180;i++){
            move(pc,i%9==0?0:rng.nextInt(70)-35,i%9==0?0:rng.nextInt(70)-35,map);
            move(second,rng.nextInt(80)-40,rng.nextInt(80)-40,i%4==0?clone:map);
            move(third,rng.nextInt(40)-20,rng.nextInt(40)-20,i%3==0?other:map);
            decisions();
        }
        check(triggers>0 && waiting>0 && inactive>0,"all branches");
        System.out.println("membership cases="+cases+" trigger="+triggers+" waiting="+waiting+" inactive="+inactive+" digest="+digest);
    }

    static CEffect[] chain;
    static List<Observer> observers;
    static final ArrayList<String> trace=new ArrayList<>();
    static Throwable fail;
    static int stopDepth;
    static final class Observer extends User {
        int rank;
        @Override public void removeKnownObject(CWorldObject object) {
            int d=0;
            while(d<chain.length && chain[d]!=object)++d;
            check(d<chain.length,"unknown observed object");
            trace.add(d+"/"+rank);
            if(rank==0 && d+1<chain.length) {
                final var mixed=world.borrowVisiblePlayerFast(object);
                try {
                    if(d==stopDepth){
                        if(fail instanceof Error err)throw err;
                        if(fail instanceof RuntimeException ex)throw ex;
                    }
                    chain[d+1].deleteMe();
                    check(mixed.equals(observers),"nested list overwritten "+d);
                }finally{world.releaseVisiblePlayerFast(mixed);}
            }
            super.removeKnownObject(object);
        }
    }
    static void deletion(Throwable injected,int limit) {
        fail=injected;stopDepth=limit;
        trace.clear();chain=new CEffect[11];
        for(int i=0;i<chain.length;i++){
            var effect=chain[i]=position(new CEffect(template("CEffect")),0,0,map);
            world.storeObject(effect);
            effect.setMaster(observers.get(0));
            for(var pc:observers)effect.addKnownObject(pc);
        }
        var list=world.borrowVisiblePlayerFast(chain[0]);
        world.releaseVisiblePlayerFast(list);
        Throwable caught=null;
        try{chain[0].deleteMe();}catch(Throwable abnormal){caught=abnormal;}
        if(caught!=injected)throw new AssertionError("exception identity",caught);
        var again=world.borrowVisiblePlayerFast(chain[0]);
        try{check(again==list && again.equals(observers),"snapshot stack not unwound");}
        finally{world.releaseVisiblePlayerFast(again);}
        var expected=new ArrayList<String>();
        int visited=injected==null?chain.length:limit+1;
        for(int d=0;d<visited;d++){
            expected.add(d+"/0");
            check(chain[d].isDestroyed() && chain[d].getMaster()==null && world.findObject(chain[d].getId())==null,
                    "effect still owned");
            for(var pc:observers)check(!chain[d].knownsObject(pc),"known reference");
        }
        if(injected==null)for(int d=visited-1;d>=0;--d)
            for(int i=1;i<observers.size();i++)expected.add(d+"/"+i);
        check(trace.equals(expected),"callback order "+trace);
        System.out.println("nested CEffect levels="+visited+" callbacks="+trace.size()+" failure="+
            (injected==null?"none":injected.getClass().getSimpleName())+" stack=clean");
        for(int i=visited;i<chain.length;i++)world.removeObject(chain[i]);
    }
    static void callbacks() {
        observers=new ArrayList<>();
        for(int i=0;i<4;i++)grid.enterSilently(position(new Observer(),i,i,map));
        for(User pc:world.getVisiblePlayer(position(new CWorldObject(),0,0,map))) {
            var observer=(Observer)pc;observer.rank=observers.size();observers.add(observer);
        }
        check(observers.size()==4,"observers");
        deletion(null,-1);
        deletion(new IllegalStateException("test"),7);
        deletion(new AssertionError("test"),6);
        deletion(null,-1);
    }
    static void run(String mode)throws Exception{
        world=CWorld.getInstance();grid=world.getClusterGrid();
        byte[][] tiles=new byte[128][128];
        for(var row:tiles)Arrays.fill(row,(byte)3);
        map=new CTileMap(0,tiles,X-64,X-64,false,true,true,true,true,true,true,true,true,true,true,false);
        other=map.copyMap(7);clone=map.copyMap(0);
        if(mode.equals("presence"))presence();else if(mode.equals("callbacks"))callbacks();else throw new AssertionError(mode);
        System.out.println("PASS "+mode);
    }
    public static void main(String[] args){
        try{run(args[0]);}catch(Throwable failure){failure.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
