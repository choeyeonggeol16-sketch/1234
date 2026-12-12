import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.character.TileOccupancy.*;
import l1j.server.server.model.map.*;
import l1j.server.server.model.npc.ai.action.*;
import static l1j.server.server.model.npc.ai.action.CNpcController.*;
import java.lang.reflect.Method;
import java.util.concurrent.*;

public class TileTest {
  static int checks;
  static void check(boolean ok){if(!ok)throw new AssertionError("failed assertion "+checks);checks++;}
  static final short map=0;
  static final int x=32768, y=32769;
  static final long key=((long)x<<32)|y;
  static final TileOccupancy p=TileOccupancy.getInstance();
  static final TileOccupancyNpc n=TileOccupancyNpc.getInstance();
  static CMap terrain;
  static final class Actor extends CNPC {
    Runnable duringLookup;
    Actor() {
      super(CObjectDB.GetNPC(13));
      setId(IdFactory.getInstance().nextId());
      SetPos(x,y,terrain);
      CWorld.getInstance().storeObject(this);
    }
    public boolean isPassableNpc(){
      if(duringLookup==null) return false;
      Runnable task=duringLookup;
      duringLookup=null;
      task.run();
      return true;
    }
  }
  static Object invoke(Object target,String name,Object... args) throws Exception {
    for (Class<?> c=target.getClass();c!=null;c=c.getSuperclass()){
      for (Method m:c.getDeclaredMethods()) {
        if(m.getName().equals(name)&&m.getParameterCount()==args.length){
          m.setAccessible(true);return m.invoke(target,args);
        }
      }
    }
    throw new NoSuchMethodException(name);
  }
  static void reservations(Object layer)throws Exception{
    Object ctx=invoke(layer,"getContext",0);
    check(ctx!=null);
    for(long now:new long[]{0,0x7fffffffL-42L,0xffffffffL-42L,0x1ffffffffL,Long.MAX_VALUE-35L}) {
      for(long ttl:new long[]{-1,0,139,140,141,15000}){
        long end=now+Math.max(140,ttl);
        check((boolean)invoke(ctx,"tryReserve",key,-75,ttl,now));
        check((int)invoke(ctx,"getReservedBy",key,end-1)==-75);
        check(!(boolean)invoke(ctx,"tryReserve",key,36,ttl,end-1));
        invoke(ctx,"releaseReserve",key,36);
        check((int)invoke(ctx,"getReservedBy",key,end-1)==-75);
        check((int)invoke(ctx,"getReservedBy",key,end)==0);
        check((boolean)invoke(ctx,"tryReserve",key,36,ttl,end));
        check((boolean)invoke(ctx,"tryReserve",key,36,ttl,end+5));
        check((int)invoke(ctx,"getReservedBy",key,end+Math.max(140,ttl))==36);
        invoke(ctx,"releaseReserve",key,36);
        check((int)invoke(ctx,"getReservedBy",key,end+5)==0);
      }
    }
    System.out.println("PASS expiry, renew, release, wrap "+layer.getClass().getSimpleName()+" cases=30");
  }
  static void action(Actor actor){
    int calls=0;
    for(boolean stand:new boolean[]{false,true})for(int i=-128;i<128;i++){
      byte result=(byte)i;
      byte current=stand?ACTION_STAND:ACTION_GET_ITEM;
      for(byte pending: new byte[]{ACTION_MOVE,ACTION_NONE}){
        currentAction(actor,current);
        pendingAction(actor,pending);
        if(stand){ CStandAction.onEnd(null,result); CStandAction.onEnd(actor,result); }
        else { CNpcGetItemAction.onEnd(null,result); CNpcGetItemAction.onEnd(actor,result); }
        boolean resume=result==RESULT_DONE || result==RESULT_INVALID;
        check(pendingAction(actor)==(resume?ACTION_NONE:pending));
        check(currentAction(actor)==(resume?(pending==ACTION_NONE?ACTION_THINK:pending):current));
        calls+=2;
      }
    }
    System.out.println("PASS stand + get-item all result bytes with pending, empty and null calls="+calls);
  }
  static void retry(Object layer, Actor ghost,int actor) throws Exception {
    boolean player=layer==p;
    Object ctx=invoke(layer,"getContext",0);
    int old=ghost.getId();
    for(String op:new String[]{"tryReserve","move","tryOccupy","getOccupier"}){
      invoke(ctx,"clear");
      check((boolean)invoke(ctx,"tryOccupy",key,old));
      ghost.duringLookup=()->{
        if(player){p.releaseNow(map,x,y,old);check(p.tryOccupyNow(map,x,y,actor));}
        else{n.releaseNow(map,x,y,old);check(n.tryOccupyNow(map,x,y,actor));}
      };
      switch(op){
        case "tryOccupy" -> check((boolean)invoke(ctx,op,key,actor));
        case "move" -> check((boolean)invoke(ctx,op,key+1,key,actor)==player);
        case "tryReserve" -> check((boolean)invoke(ctx,op,key,actor,1000L,123L)==player);
        case "getOccupier" -> check((player?p.getOccupier(map,x,y):n.getOccupier(map,x,y))==0);
      }
      check(ghost.duringLookup==null);
      check((int)invoke(ctx,"getOccupier",key)==actor);
    }
    invoke(ctx,"clear");
    System.out.println("PASS ghost replacement during unlocked lookup layer="+layer.getClass().getSimpleName()+" retryMoveReserve="+player);
  }
  static void transitions(int a,int b) throws Exception {
    p.resetAll();n.resetAll();
    check(p.getOccupier(-1,x,y)==0 && !p.tryOccupyNow(32768,x,y,a));
    check(n.getOccupier((short)-1,x,y)==0 && !n.tryOccupyNow((short)-1,x,y,a));
    check(p.getOccupier(map,x,y)==0 && n.getOccupier(map,x,y)==0);
    check(p.tryOccupyNow(terrain,x,y,a));
    check(!n.tryOccupyNow(terrain,x,y,b));
    check(!n.canMoveTo(map,x,y,b,60000));
    check(n.canMoveTo(map,x+1,y,b,60000));
    check(!p.teleportRelaxed(map,x,y,map,x+1,y,a));
    check(p.getOccupier(map,x,y)==a);
    check(n.getReservedBy(map,x+1,y)==b);
    n.cancelMove(map,x+1,y,b);
    check(p.teleportRelaxed(map,x,y,map,x+1,y,a));
    check(p.getOccupier(map,x,y)==0 && p.getOccupier(map,x+1,y)==a);
    check(n.tryOccupyNow(map,x,y,b));
    check(!n.teleportRelaxed(map,x,y,map,x+1,y,b));
    check(n.teleportRelaxed(map,x,y,map,x+2,y,b));
    check(p.canMoveTo(map,x+3,y,a,60000));
    check(!n.moveRelaxed(map,x+2,y,x+3,y,b));
    check(p.commitMove(map,x+1,y,x+3,y,a));
    check(p.getReservedBy(map,x+3,y)==0);
    check(p.getOccupier(map,x+3,y)==a);
    check(n.canMoveTo(map,x+4,y,b,60000));
    check(n.commitMove(map,x+2,y,x+4,y,b));
    check(n.getReservedBy(map,x+4,y)==0);
    check(n.getOccupier(map,x+4,y)==b);
    p.retireMap(terrain);
    check(p.getOccupier(map,x+3,y)==0 && n.getOccupier(map,x+4,y)==b);
    check(p.tryOccupyNow(map,x,y,a));
    n.retireMap(terrain);
    check(n.getOccupier(map,x+4,y)==0 && p.getOccupier(map,x,y)==a);
    p.resetAll();n.resetAll();
    int missing=987654321;
    check(p.tryOccupyNow(map,x,y,missing));check(p.getOccupier(map,x,y)==0);
    check(n.tryOccupyNow(map,x,y,missing));check(n.getOccupier(map,x,y)==0);
    check(n.canMoveTo(map,x,y,missing,60000));check(n.getReservedBy(map,x,y)==0);
    check(p.canMoveTo(map,x,y,missing,60000));check(p.getReservedBy(map,x,y)==missing);
    p.resetAll();n.resetAll();
    System.out.println("PASS occupancy, cross-layer moves, reservations, ghosts, teleport, retire + reset");
  }
  static void concurrent(int a,int b) throws Exception{
    try(var pool=Executors.newFixedThreadPool(2)){
      for(int i=0;i<500;i++){
        var barrier=new CyclicBarrier(2);
        var player=pool.submit(()->{barrier.await();return p.tryOccupyNow(map,x,y,a);});
        var npc=pool.submit(()->{barrier.await();return n.tryOccupyNow(map,x,y,b);});
        check(player.get()^npc.get());
        check((p.getOccupier(map,x,y)==a)^(n.getOccupier(map,x,y)==b));
        p.releaseNow(map,x,y,a);n.releaseNow(map,x,y,b);
      }
    }
    System.out.println("PASS simultaneous claims, exactly one owner rounds=500");
  }
  public static void main(String[] args){
    try{
      Config.ALT_ITEM_DELETION_TYPE="off";Config.MAX_NPC_ITEM=100;Config.RATE_WEIGHT_LIMIT_PET=1;
      CompanionClassInfo.do_load();terrain=CWorldMap.getInstance().findMap(0);
      Actor first=new Actor(),second=new Actor(),ghost=new Actor();
      reservations(p); reservations(n); action(first);
      retry(p,ghost,first.getId());retry(n,ghost,second.getId());
      transitions(first.getId(),second.getId()); concurrent(first.getId(),second.getId());
      System.out.println("PASS total assertions="+checks);
      System.exit(0);
    }catch(Throwable t){t.printStackTrace();System.exit(1);}
  }
}
